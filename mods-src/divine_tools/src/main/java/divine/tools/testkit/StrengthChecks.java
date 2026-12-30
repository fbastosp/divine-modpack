package divine.tools.testkit;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WitherSkullBlock;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * How strong creatures are as the game has them (step 5, divine_scaling), written down for tools\StrengthTest.java, which
 * works out by itself what they should be. Nothing here asks the mod under test: only the creature's own stats are read.
 * Each writes divine_testkit/strength-LABEL-WHAT.json; `status` says whether it is done.
 * <ul>
 * <li>dump LABEL [DIMENSION]: every kind of living creature, spawned as a command does it, a batch at a time high above the
 * world's spawn, each in its own place; read as it joins, and again half a second later (some change their own stats once
 * they live), then taken away with whatever it brought.</li>
 * <li>keep: a few kinds that stay, still and unharmed; kept LABEL reads them again, wherever they are now: after a stage, a
 * restart of the server, a portal, their strength must be what it was.</li>
 * <li>wither LABEL: one summoned from soul sand and skulls, read when it is born and when it is done charging.</li>
 * <li>raid LABEL: three raiders joining a raid the way the game does it: what the raid counts, and what they have.</li>
 * <li>gear LABEL COUNT: what the game makes of its local difficulty (D-109) at a place, and how many of so many zombies made
 * ready there wear armour or lead others.</li>
 * <li>sight PLAYER MOB DISTANCE LABEL: whether a creature notices that player from that far, within ten seconds.</li>
 * </ul>
 * Server thread.
 */
final class StrengthChecks {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().serializeSpecialFloatingPointValues().create();
    private static final int BATCH = 24, SETTLE = 10, HEIGHT = 200;
    static final String KEPT = "divine_strength_kept";
    private static final List<String> STAY = List.of("minecraft:zombie", "minecraft:cow", "minecraft:husk", "minecraft:enderman", "minecraft:skeleton", "minecraft:sheep", "minecraft:iron_golem", "minecraft:pillager", "minecraft:goat");

    private record One(JsonObject record, LivingEntity mob) { }

    private static String job;                     // what runs now, or null
    static String said = "nothing asked";  // what the last one said when it was done
    // dump
    private static ServerLevel level;
    private static String label;
    private static List<EntityType<?>> kinds;
    private static int next, wait;
    private static final List<One> batch = new ArrayList<>();
    private static final List<Entity> brought = new ArrayList<>();
    private static JsonArray out;
    // wither, sight
    private static WitherBoss wither;
    private static JsonObject record;
    private static Mob watcher;
    private static ServerPlayer watched;

    private StrengthChecks() { }

    static String status() { return StrengthFights.busy() ? StrengthFights.status() : StrengthItems.busy() ? "wield" : StrengthUses.busy() ? StrengthUses.status() : job == null ? "idle; " + said : job + (kinds == null ? "" : " " + next + "/" + kinds.size()); }

    static void forget() {
        job = null; level = null; kinds = null; out = null; wither = null; record = null; watcher = null; watched = null;
        batch.clear();
        brought.clear();
    }

    /** Whatever joins while a batch is alive goes away with it. */
    static void joined(Entity e) { if (kinds != null && !(e instanceof ServerPlayer) && !e.level().isClientSide) brought.add(e); }

    static void tick(MinecraftServer server) {
        if (job == null) return;
        try {
            if (kinds != null) dumpTick();
            else if (wither != null) witherTick();
            else if (watcher != null) sightTick();
        } catch (RuntimeException | LinkageError ex) {
            DivineTestkit.LOG.error("divine_testkit: strength {} failed", job, ex);
            done("FAILED: " + ex);
        }
    }

    private static void done(String what) {
        said = job + ": " + what;
        forget();
    }

    // ------------------------------------------------------------------ every kind
    static String dump(ServerLevel in, String name) {
        if (job != null) return "busy: " + status();
        job = "dump";
        level = in;
        label = name;
        kinds = new ArrayList<>();
        for (EntityType<?> t : ForgeRegistries.ENTITY_TYPES) if (DefaultAttributes.hasSupplier(t) && t != EntityType.PLAYER) kinds.add(t);
        kinds.sort(Comparator.comparing(t -> EntityType.getKey(t).toString()));
        next = 0;
        out = new JsonArray();
        for (int i = 0; i < BATCH; i++) hold(spot(i));
        return "reading " + kinds.size() + " kinds of living creature in " + in.dimension().location();
    }

    private static BlockPos spot(int i) {
        BlockPos spawn = level.getSharedSpawnPos();
        return new BlockPos(spawn.getX() + (i % 6) * 32 - 80, HEIGHT, spawn.getZ() + (i / 6) * 32 - 48);
    }

    /**
     * The place's land is kept loaded, so that what is put there lives. Asked once a place: asked again, the game marks its
     * list of such places as saved when it isn't (ServerLevel.setChunkForced), and after a restart nothing is loaded.
     */
    private static void hold(BlockPos at) {
        if (!level.getForcedChunks().contains(new ChunkPos(at).toLong())) level.setChunkForced(at.getX() >> 4, at.getZ() >> 4, true);
        level.getChunk(at);
    }

    private static void dumpTick() {
        if (!batch.isEmpty()) {
            if (--wait > 0) return;
            for (One o : batch) {
                o.record().add("later", read(o.mob()));
                o.record().addProperty("alive", o.mob().isAlive());
                o.record().addProperty("hurt", o.mob().getLastDamageSource() != null);
            }
            for (Entity e : List.copyOf(brought)) if (!e.isRemoved()) try { e.discard(); } catch (RuntimeException | LinkageError ex) { DivineTestkit.LOG.warn("divine_testkit: could not take {} away", e, ex); }
            batch.clear();
            brought.clear();
            return;
        }
        if (next >= kinds.size()) {
            JsonObject root = new JsonObject();
            root.addProperty("dimension", level.dimension().location().toString());
            root.add("limits", limits());
            root.add("mobs", out);
            done(write(label + "-mobs", root, out.size() + " kinds"));
            return;
        }
        for (int i = 0; i < BATCH && next < kinds.size(); i++) {
            EntityType<?> kind = kinds.get(next++);
            JsonObject o = new JsonObject();
            o.addProperty("id", EntityType.getKey(kind).toString());
            JsonArray tags = new JsonArray();
            kind.builtInRegistryHolder().tags().forEach(t -> tags.add(t.location().toString()));
            o.add("tags", tags);
            out.add(o);
            try {
                o.add("made", made(kind));
                LivingEntity mob = put(level, kind, spot(i));
                if (mob == null) { o.addProperty("error", "not let into the world, or not a living thing"); continue; }
                o.add("spawned", read(mob));
                if (label.startsWith("norules")) o.add("samples", samples(kind, spot(i)));
                batch.add(new One(o, mob));
            } catch (RuntimeException | LinkageError ex) { o.addProperty("error", ex.toString()); }
        }
        wait = SETTLE;
        if (batch.isEmpty()) brought.clear();
    }

    /** Every stat a kind of creature is registered with, and its number: what one starts from before chance, its size or its mod's settings. */
    @SuppressWarnings("unchecked")
    private static JsonObject made(EntityType<?> kind) {
        JsonObject o = new JsonObject();
        if (!net.minecraft.world.entity.ai.attributes.DefaultAttributes.hasSupplier(kind)) return o;
        var has = net.minecraft.world.entity.ai.attributes.DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) kind);
        for (Attribute a : ForgeRegistries.ATTRIBUTES) if (has.hasAttribute(a)) o.addProperty(String.valueOf(ForgeRegistries.ATTRIBUTES.getKey(a)), has.getBaseValue(a));
        return o;
    }

    /**
     * What else each stat comes to when more of the kind are made ready, not let into the world: some mods give their creatures
     * stats by chance (an elephant with tusks or without), and two readings can agree by it. Only what differs is kept.
     */
    private static JsonObject samples(EntityType<?> kind, BlockPos at) {
        java.util.Map<Attribute, java.util.Set<Double>> seen = new java.util.HashMap<>();
        for (int i = 0; i < 8; i++) {
            if (!(kind.create(level) instanceof Mob m)) break;
            m.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
            ForgeEventFactory.onFinalizeSpawn(m, level, level.getCurrentDifficultyAt(at), MobSpawnType.COMMAND, null, null);
            for (Attribute a : ForgeRegistries.ATTRIBUTES) if (m.getAttributes().hasAttribute(a)) seen.computeIfAbsent(a, k -> new java.util.TreeSet<>()).add(m.getAttributeValue(a));
            m.discard();
        }
        JsonObject o = new JsonObject();
        seen.forEach((a, values) -> {
            if (values.size() < 2) return;
            JsonArray l = new JsonArray();
            values.forEach(l::add);
            o.add(String.valueOf(ForgeRegistries.ATTRIBUTES.getKey(a)), l);
        });
        return o;
    }

    /** One creature the way a command spawns it: made ready (its variant, what it wears), then let into the world. */
    static LivingEntity put(ServerLevel in, EntityType<?> kind, BlockPos at) {
        Entity e = kind.create(in);
        if (!(e instanceof LivingEntity mob)) return null;
        mob.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        if (mob instanceof Mob m) ForgeEventFactory.onFinalizeSpawn(m, in, in.getCurrentDifficultyAt(at), MobSpawnType.COMMAND, null, null);
        return in.addFreshEntity(mob) ? mob : null;
    }

    /** What the game itself allows each stat: a mod may have lifted it. */
    private static JsonObject limits() {
        JsonObject o = new JsonObject();
        for (Attribute a : ForgeRegistries.ATTRIBUTES) if (a instanceof RangedAttribute r) {
            JsonArray l = new JsonArray();
            l.add(r.getMinValue());
            l.add(r.getMaxValue());
            o.add(String.valueOf(ForgeRegistries.ATTRIBUTES.getKey(a)), l);
        }
        return o;
    }

    /** A creature's health and every stat it has: the base, what is on it, what it comes to; and how far its hunting looks. */
    private static JsonObject read(LivingEntity mob) {
        JsonObject o = new JsonObject();
        o.addProperty("health", mob.getHealth());
        o.addProperty("maxHealth", mob.getMaxHealth());
        JsonObject stats = new JsonObject();
        for (Attribute a : ForgeRegistries.ATTRIBUTES) {
            if (!mob.getAttributes().hasAttribute(a)) continue;
            AttributeInstance s = mob.getAttribute(a);
            if (s == null) continue;
            JsonObject v = new JsonObject();
            v.addProperty("base", s.getBaseValue());
            v.addProperty("value", s.getValue());
            JsonArray on = new JsonArray();
            for (AttributeModifier m : s.getModifiers()) {
                JsonArray x = new JsonArray();
                x.add(m.getName());
                x.add(m.getOperation().name());
                x.add(m.getAmount());
                on.add(x);
            }
            if (on.size() > 0) v.add("on", on);
            stats.add(String.valueOf(ForgeRegistries.ATTRIBUTES.getKey(a)), v);
        }
        o.add("stats", stats);
        // what the mod under test saved with it: as the world file will hold it
        if (mob.getPersistentData().contains("divine_scaling")) o.add("carries", JsonParser.parseString(new com.google.gson.Gson().toJson(plain(mob.getPersistentData().getCompound("divine_scaling")))));
        if (mob instanceof Mob m) {
            JsonArray hunts = new JsonArray();
            for (WrappedGoal g : m.targetSelector.getAvailableGoals())
                if (g.getGoal() instanceof NearestAttackableTargetGoal<?> hunt) {
                    TargetingConditions c = ObfuscationReflectionHelper.getPrivateValue(NearestAttackableTargetGoal.class, hunt, "f_26051_"); // targetConditions
                    Double range = c == null ? null : ObfuscationReflectionHelper.<Double, TargetingConditions>getPrivateValue(TargetingConditions.class, c, "f_26873_"); // range
                    hunts.add(range);
                }
            if (hunts.size() > 0) o.add("hunts", hunts);
        }
        return o;
    }

    /** A saved compound of numbers and compounds as plain maps. */
    private static java.util.Map<String, Object> plain(net.minecraft.nbt.CompoundTag t) {
        java.util.Map<String, Object> out = new java.util.TreeMap<>();
        for (String k : t.getAllKeys()) out.put(k, t.get(k) instanceof net.minecraft.nbt.CompoundTag c ? plain(c) : t.get(k) instanceof net.minecraft.nbt.NumericTag n ? n.getAsDouble() : String.valueOf(t.get(k)));
        return out;
    }

    // ------------------------------------------------------------------ some that stay
    static String keep(ServerLevel in) {
        level = in;
        int n = 0;
        for (String id : STAY) {
            BlockPos at = spot(n).above(20);
            hold(at);
            LivingEntity mob = put(in, ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.tryParse(id)), at);
            if (mob == null) continue;
            mob.addTag(KEPT);
            mob.setInvulnerable(true);
            if (mob instanceof Mob m) { m.setNoAi(true); m.setPersistenceRequired(); }
            n++;
        }
        return n + " creatures stay, high above the spawn (tag " + KEPT + ")";
    }

    static String kept(MinecraftServer server, String name) {
        JsonArray list = new JsonArray();
        for (ServerLevel in : server.getAllLevels())
            for (Entity e : in.getAllEntities())
                if (e instanceof LivingEntity mob && e.getTags().contains(KEPT)) {
                    JsonObject o = new JsonObject();
                    o.addProperty("id", EntityType.getKey(e.getType()).toString());
                    o.addProperty("uuid", e.getStringUUID());
                    o.addProperty("dimension", in.dimension().location().toString());
                    o.add("spawned", read(mob));
                    list.add(o);
                }
        JsonObject root = new JsonObject();
        root.add("limits", limits());
        root.add("mobs", list);
        return "kept: " + write(name + "-kept", root, list.size() + " creatures");
    }

    /** The test player's own stats, as they are now. */
    static String player(ServerPlayer p, String name) {
        JsonObject root = new JsonObject();
        root.add("limits", limits());
        root.add("player", read(p));
        return "player: " + write(name + "-player", root, p.getHealth() + " of " + p.getMaxHealth() + " health");
    }

    // ------------------------------------------------------------------ the Wither, from blocks
    static String wither(ServerLevel in, String name) {
        if (job != null) return "busy: " + status();
        level = in;
        BlockPos foot = spot(0).above(40);
        hold(foot);
        in.setBlockAndUpdate(foot, Blocks.SOUL_SAND.defaultBlockState());
        for (int dx = -1; dx <= 1; dx++) in.setBlockAndUpdate(foot.offset(dx, 1, 0), Blocks.SOUL_SAND.defaultBlockState());
        for (int dx = -1; dx <= 1; dx++) in.setBlockAndUpdate(foot.offset(dx, 2, 0), Blocks.WITHER_SKELETON_SKULL.defaultBlockState());
        BlockPos last = foot.offset(1, 2, 0);
        if (!(in.getBlockEntity(last) instanceof SkullBlockEntity skull)) return "no skull was placed";
        WitherSkullBlock.checkSpawn(in, last, skull);
        List<WitherBoss> born = in.getEntitiesOfClass(WitherBoss.class, new AABB(foot).inflate(8));
        if (born.isEmpty()) return "no Wither came of the blocks";
        job = "wither";
        label = name;
        wither = born.get(0);
        record = new JsonObject();
        record.add("limits", limits());
        record.add("born", read(wither));
        return "a Wither was summoned from blocks: " + wither.getHealth() + " of " + wither.getMaxHealth();
    }

    private static void witherTick() {
        if (wither.isAlive() && wither.getInvulnerableTicks() > 0) return;
        record.add("ready", read(wither));
        String what = wither.getHealth() + " of " + wither.getMaxHealth() + " when it is done charging";
        wither.discard();
        done(write(label + "-wither", record, what));
    }

    // ------------------------------------------------------------------ a raid's count
    static String raid(ServerLevel in, String name) {
        level = in;
        BlockPos at = spot(1).above(40);
        hold(at);
        Raid raid = new Raid(990099, in, at);
        List<Raider> raiders = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Raider r = EntityType.PILLAGER.create(in);
            if (r == null) continue;
            raid.joinRaid(1, r, at, false);
            raiders.add(r);
        }
        JsonObject o = new JsonObject();
        float have = 0;
        for (Raider r : raiders) have += r.getHealth();
        o.addProperty("counted", raid.getTotalHealth());
        o.addProperty("have", have);
        o.addProperty("raiders", raiders.size());
        raiders.forEach(Entity::discard);
        return "raid: " + write(name + "-raid", o, "counted " + raid.getTotalHealth() + ", they have " + have);
    }

    // ------------------------------------------------------------------ vanilla's local difficulty, and what zombies wear by it
    static String gear(ServerLevel in, String name, int count) {
        level = in;
        BlockPos at = spot(2);
        hold(at);
        DifficultyInstance d = in.getCurrentDifficultyAt(at);
        int armour = 0, leaders = 0;
        for (int i = 0; i < count; i++) {
            Zombie z = EntityType.ZOMBIE.create(in);
            if (z == null) return "no zombie can be made here";
            z.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
            ForgeEventFactory.onFinalizeSpawn(z, in, in.getCurrentDifficultyAt(at), MobSpawnType.COMMAND, null, null);
            for (EquipmentSlot s : EquipmentSlot.values()) if (s.isArmor() && !z.getItemBySlot(s).isEmpty()) { armour++; break; }
            AttributeInstance health = z.getAttribute(Attributes.MAX_HEALTH);
            if (health != null && health.getModifiers().stream().anyMatch(m -> m.getName().equals("Leader zombie bonus"))) leaders++;
        }
        JsonObject o = new JsonObject();
        o.addProperty("difficulty", in.getDifficulty().getId());
        o.addProperty("days", in.getDayTime());
        o.addProperty("lived", in.getChunkAt(at).getInhabitedTime());
        o.addProperty("moon", in.getMoonBrightness());
        o.addProperty("effective", d.getEffectiveDifficulty());
        o.addProperty("zombies", count);
        o.addProperty("armour", armour);
        o.addProperty("leaders", leaders);
        return "gear: " + write(name + "-gear", o, "local difficulty " + d.getEffectiveDifficulty() + "; of " + count + " zombies " + armour + " wear armour, " + leaders + " lead");
    }

    // ------------------------------------------------------------------ from how far it notices
    static String sight(ServerPlayer player, EntityType<?> kind, int distance, String name) {
        if (job != null) return "busy: " + status();
        level = player.serverLevel();
        BlockPos a = spot(0).above(60), b = a.relative(Direction.EAST, distance);
        for (BlockPos p : List.of(a, b)) {
            hold(p);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) level.setBlockAndUpdate(p.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
        }
        TestPlayers.teleport(player, level, b.getX() + 0.5, b.getY(), b.getZ() + 0.5);
        if (!(put(level, kind, a) instanceof Mob mob)) return "that can't be put there";
        mob.setPersistenceRequired();
        job = "sight";
        label = name;
        watcher = mob;
        watched = player;
        wait = 200;
        record = new JsonObject();
        record.addProperty("id", EntityType.getKey(kind).toString());
        record.addProperty("distance", distance);
        record.addProperty("sees", mob.getAttributeValue(Attributes.FOLLOW_RANGE)); // vanilla itself lets some zombies see farther, by chance
        return EntityType.getKey(kind) + " looks for " + player.getGameProfile().getName() + " " + distance + " blocks away";
    }

    private static void sightTick() {
        boolean noticed = watcher.getTarget() == watched;
        if (!noticed && --wait > 0) return;
        record.addProperty("noticed", noticed);
        record.addProperty("ticks", 200 - wait);
        String what = noticed ? "noticed after " + (200 - wait) + " ticks" : "not noticed in 200 ticks";
        watcher.discard();
        done(write(label + "-sight", record, what));
    }

    // ------------------------------------------------------------------ what the note of whose turn it is costs
    /**
     * The game's own turn of a thing that does nothing (a marker), with what mods put around it, against the same steps
     * written out here (ServerLevel.tickNonPassenger as the game has it): the difference is the mods' share of every turn.
     * On a server with our mods only, that is divine_scaling's note (Turn). Rounds taken in turns, after a warm-up.
     */
    static String bench(ServerLevel in, int rounds) {
        Entity thing = EntityType.MARKER.create(in);
        if (thing == null) return "no marker can be made";
        BlockPos s = in.getSharedSpawnPos();
        thing.moveTo(s.getX(), s.getY(), s.getZ(), 0, 0);
        int n = 200_000;
        long[] with = new long[rounds], without = new long[rounds];
        for (int r = -5; r < rounds; r++) {
            long t0 = System.nanoTime();
            for (int i = 0; i < n; i++) in.tickNonPassenger(thing);
            long t1 = System.nanoTime();
            for (int i = 0; i < n; i++) turn(in, thing);
            long t2 = System.nanoTime();
            if (r >= 0) { with[r] = t1 - t0; without[r] = t2 - t1; }
        }
        java.util.Arrays.sort(with);
        java.util.Arrays.sort(without);
        double a = with[rounds / 2] / (double) n, b = without[rounds / 2] / (double) n;
        return String.format(java.util.Locale.ROOT, "a turn: %.1f ns as the game runs it with the mods, %.1f ns by itself: %.1f ns more. For 1000 creatures: %.3f ms of every second",
                a, b, a - b, (a - b) * 1000 * 20 / 1e6) + powers(in, rounds);
    }

    /**
     * What the powers cost (D-110), the middle of the rounds: a carried thing's tick, through the game's own loop over the pockets
     * and by the same calls made here, past the hook; an effect given, and a creature set on fire, by a cave spider (the test
     * design names it) and by nobody.
     */
    private static String powers(ServerLevel in, int rounds) {
        ServerPlayer p = TestPlayers.get("Tester");
        LivingEntity on = EntityType.VILLAGER.create(in), by = EntityType.CAVE_SPIDER.create(in);
        if (p == null || on == null || by == null) return "";
        BlockPos s = in.getSharedSpawnPos();
        for (LivingEntity e : List.of(on, by)) { e.moveTo(s.getX(), 250, s.getZ(), 0, 0); e.setNoGravity(true); in.addFreshEntity(e); }
        var inv = p.getInventory();
        for (int i = 0; i < 36; i++) inv.setItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE));
        int n = 5_000;
        double[][] took = new double[6][rounds];
        for (int r = -10; r < rounds; r++) {
            long[] t = new long[7];
            t[0] = System.nanoTime();
            for (int i = 0; i < n; i++) inv.tick();
            t[1] = System.nanoTime();
            for (int i = 0; i < n; i++) for (int slot = 0; slot < 36; slot++) { var stack = inv.items.get(slot); if (!stack.isEmpty()) stack.onInventoryTick(in, p, slot, inv.selected); }
            t[2] = System.nanoTime();
            for (int i = 0; i < n; i++) on.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS, 100), by);
            t[3] = System.nanoTime();
            for (int i = 0; i < n; i++) on.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS, 100), null);
            t[4] = System.nanoTime();
            for (int i = 0; i < n; i++) on.setSecondsOnFire(1);
            t[5] = System.nanoTime();
            for (int i = 0; i < n; i++) on.heal(1);
            t[6] = System.nanoTime();
            if (r >= 0) for (int k = 0; k < 6; k++) took[k][r] = (t[k + 1] - t[k]) / (double) n / (k < 2 ? 36 : 1);
        }
        for (double[] k : took) java.util.Arrays.sort(k);
        inv.clearContent();
        on.discard();
        by.discard();
        int m = rounds / 2;
        return String.format(java.util.Locale.ROOT, ". A carried thing's tick: %.1f ns as the game runs it, %.1f past the hook: %.1f more. For one player with full pockets: %.4f ms of every second. An effect given: %.0f ns by one with a number, %.0f by nobody; a creature set on fire: %.0f ns; healed: %.0f ns",
                took[0][m], took[1][m], took[0][m] - took[1][m], (took[0][m] - took[1][m]) * 36 * 20 / 1e6, took[2][m], took[3][m], took[4][m], took[5][m]);
    }

    private static void turn(ServerLevel in, Entity e) {
        e.setOldPosAndRot();
        net.minecraft.util.profiling.ProfilerFiller p = in.getProfiler();
        e.tickCount++;
        in.getProfiler().push(() -> EntityType.getKey(e.getType()).toString());
        p.incrementCounter("tickNonPassenger");
        if (e.canUpdate()) e.tick();
        in.getProfiler().pop();
        for (Entity rider : e.getPassengers()) throw new IllegalStateException("a marker has no riders: " + rider);
    }

    static String write(String file, JsonObject o, String what) {

        Path path = FMLPaths.GAMEDIR.get().resolve(DivineTestkit.NAME).resolve("strength-" + file + ".json");
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(o), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            DivineTestkit.LOG.error("divine_testkit: could not write {}", path, ex);
            return "FAILED: could not write " + path;
        }
        return what + " -> " + path.getFileName();
    }
}
