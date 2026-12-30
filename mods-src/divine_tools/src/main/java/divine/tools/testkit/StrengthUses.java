package divine.tools.testkit;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Every item that has code of its own is tried by a test player (step 5, D-110): worn if it is worn, else held; a villager
 * is hit with it; it is used on the villager, on the floor and in the air, held in use for as long as a bow or a drink takes, let go, and used once more (a loaded crossbow). What
 * happens is written down twice, as asked and as it came out (hits as in StrengthFights, the rest by StrengthPowers), and
 * whether it was the item's doing, which the kit tells by itself: a method of an item's class is among the calls that led
 * there, or it comes from a thing that such a call brought into the world. For tools\StrengthTest.java.
 * <p>
 * uses LABEL [PATTERN]: sixteen players at a time, each on a stone floor of its own high above the spawn, about three seconds an item.
 * Server thread.
 */
final class StrengthUses {
    private static final int PLAYERS = 16, HEIGHT = 200, LENGTH = 66, PAIRS = 12;
    /**
     * the methods an item's own code is in, as the running game names them: use, useOn, finishUsingItem, hurtEnemy, releaseUsing,
     * onUseTick, interactLivingEntity, inventoryTick; and Forge's. (Not by their readable names: a method called "use" of an item's
     * class may be its mod's event handler, as the bandage's of Majrusz's Difficulty is.)
     */
    private static final Set<String> CODE = Set.of("m_7203_", "m_6225_", "m_5922_", "m_7579_", "m_5551_", "m_5929_", "m_6880_", "m_6883_",
            "onArmorTick", "onInventoryTick", "onLeftClickEntity", "onEntitySwing", "onStopUsing", "onItemUseFirst");
    /** on a thing an item brought into the world, and on what that brings in turn */
    private static final String BROUGHT = "divine_kit_item";

    private static final class Try {
        final Item item;
        final ServerPlayer player;
        final BlockPos at;
        Villager target;
        String error;
        boolean attacking;
        /** the kinds of thing this item brought into the world: some are gone before what they do is done */
        final Set<Class<?>> brought = new java.util.HashSet<>();
        final Map<String, JsonObject> seen = new TreeMap<>();

        Try(Item item, ServerPlayer player, BlockPos at) { this.item = item; this.player = player; this.at = at; }
    }

    private static ServerLevel level;
    private static String label;
    private static List<Item> items;
    private static final List<ServerPlayer> players = new ArrayList<>();
    private static final List<Try> batch = new ArrayList<>();
    private static JsonArray out;
    private static int next, ticks;
    /** the one whose player acts now; what their item brings may enter the world somewhere else (a breath at the world's centre, moved to its caster later) */
    private static Try running;
    private static float before;

    private StrengthUses() { }

    static boolean busy() { return items != null; }

    static String status() { return "uses " + next + "/" + items.size(); }

    static void forget() { running = null; level = null; items = null; out = null; batch.clear(); players.clear(); }

    /** {@code only}: a pattern for the items' ids, to try some again (null: every one with code of its own). */
    static String start(ServerLevel in, String name, String only) {
        if (busy()) return "busy: " + status();
        forget();
        List<Item> all = new ArrayList<>();
        java.util.function.Predicate<String> wanted = only == null ? x -> true : java.util.regex.Pattern.compile(only).asMatchPredicate();
        for (Item i : ForgeRegistries.ITEMS) if (wanted.test(String.valueOf(ForgeRegistries.ITEMS.getKey(i))) && hasCode(i)) all.add(i);
        for (int i = 0; i < PLAYERS; i++) {
            String who = "Trier" + i;
            String said = TestPlayers.spawn(in.getServer(), who);
            ServerPlayer p = TestPlayers.get(who);
            if (p == null) { forget(); return "no player " + who + ": " + said; }
            players.add(p);
        }
        level = in;
        label = name;
        next = 0;
        out = new JsonArray();
        items = all; // last: from now on it goes on with every tick, and a joining player can take several
        return items.size() + " items with code of their own, tried by " + PLAYERS + " players";
    }

    /** Whether an item does something by code of its own class, or gives an effect when eaten. Placing a block doesn't count. */
    private static boolean hasCode(Item item) {
        if (item instanceof SpawnEggItem) return false; // the creature has its own line
        FoodProperties food = item.getFoodProperties();
        if (food != null && !food.getEffects().isEmpty()) return true;
        for (Class<?> c = item.getClass(); c != null && c != Item.class; c = c.getSuperclass()) {
            if (c == BlockItem.class) continue;
            if (OWN.computeIfAbsent(c, StrengthUses::ownCode)) return true;
        }
        return false;
    }

    /** a class of items -> whether it has such a method itself */
    private static final Map<Class<?>, Boolean> OWN = new java.util.HashMap<>();

    /** Read from the class's file: asked of the class itself, one that names a class of the client can't list its methods here (a quarter of a big pack's items). */
    private static boolean ownCode(Class<?> c) {
        boolean[] has = new boolean[1];
        try (java.io.InputStream in = c.getResourceAsStream(c.getName().substring(c.getName().lastIndexOf('.') + 1) + ".class")) {
            if (in == null) return true; // made while the game runs: tried
            new org.objectweb.asm.ClassReader(in).accept(new org.objectweb.asm.ClassVisitor(org.objectweb.asm.Opcodes.ASM9) {
                @Override
                public org.objectweb.asm.MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] thrown) {
                    has[0] |= CODE.contains(name) && (access & org.objectweb.asm.Opcodes.ACC_ABSTRACT) == 0;
                    return null;
                }
            }, org.objectweb.asm.ClassReader.SKIP_CODE | org.objectweb.asm.ClassReader.SKIP_DEBUG | org.objectweb.asm.ClassReader.SKIP_FRAMES);
            return has[0];
        } catch (java.io.IOException | RuntimeException | LinkageError ex) { return true; } // can't be read: tried
    }

    // ------------------------------------------------------------------ one try after another
    static void tick() {
        if (items == null) return;
        if (batch.isEmpty()) {
            if (next >= items.size()) { finish(); return; }
            ticks = 0;
            for (int i = 0; i < PLAYERS && next < items.size(); i++) {
                BlockPos s = level.getSharedSpawnPos();
                players.set(i, TestPlayers.alive(players.get(i)));
                Try t = new Try(items.get(next++), players.get(i), new BlockPos(s.getX() + (i % 4) * 48 - 72, HEIGHT, s.getZ() + (i / 4) * 48 - 72));
                attempt(t, () -> begin(t));
                batch.add(t); // from now on it is read
            }
            return;
        }
        ticks++;
        for (Try t : batch) {
            running = t;
            attempt(t, () -> step(t));
        }
        running = null;
        if (ticks < LENGTH) return;
        for (Try t : batch) end(t);
        batch.clear();
        if (next >= items.size()) finish();
    }

    private static void attempt(Try t, Runnable what) {
        try { what.run(); }
        catch (RuntimeException | LinkageError ex) { if (t.error == null) t.error = ex.toString(); }
    }

    private static void begin(Try t) {
        for (int dx = -8; dx <= 8; dx += 8) for (int dz = -8; dz <= 8; dz += 8) { // the floor's land kept loaded, asked once a place
            ChunkPos c = new ChunkPos(t.at.offset(dx, 0, dz));
            if (!level.getForcedChunks().contains(c.toLong())) level.setChunkForced(c.x, c.z, true);
            level.getChunk(c.x, c.z);
        }
        for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) for (int dy = -1; dy <= 3; dy++)
            level.setBlock(t.at.offset(dx, dy, dz), (dy < 0 ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 2);
        ServerPlayer p = t.player;
        p.setGameMode(GameType.SURVIVAL);
        p.removeAllEffects();
        p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 4, false, false)); // whatever the item calls, it doesn't kill who tries it; hits are read before this counts
        p.clearFire();
        p.getInventory().clearContent();
        p.getInventory().setItem(9, new ItemStack(Items.ARROW, 64)); // for a bow
        p.teleportTo(level, t.at.getX() + 0.5, t.at.getY(), t.at.getZ() + 0.5, 0, 10); // looking at the villager
        p.setOnGround(true);
        p.fallDistance = 0;
        p.setHealth(p.getMaxHealth() * 0.6F);
        p.getFoodData().setFoodLevel(10);
        ItemStack stack = new ItemStack(t.item);
        if (t.item instanceof PotionItem) PotionUtils.setPotion(stack, t.item instanceof ThrowablePotionItem ? Potions.POISON : Potions.HEALING); // an empty bottle does nothing
        EquipmentSlot home = LivingEntity.getEquipmentSlotForItem(stack);
        p.setItemSlot(home.isArmor() ? home : EquipmentSlot.MAINHAND, stack);
        target(t);
    }

    private static void target(Try t) {
        Villager v = EntityType.VILLAGER.create(level);
        if (v == null) return;
        v.moveTo(t.at.getX() + 0.5, t.at.getY(), t.at.getZ() + 2.5, 180, 0);
        v.setNoAi(true);
        v.setPersistenceRequired();
        AttributeInstance health = v.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) health.setBaseValue(200); // it takes several hits
        level.addFreshEntity(v);
        v.setHealth(100);
        t.target = v;
    }

    private static void step(Try t) {
        ServerPlayer p = t.player;
        if (p.isRemoved() || p.isDeadOrDying()) { if (t.error == null) t.error = "the player died of it"; return; }
        if (p.getHealth() < 4) p.setHealth(p.getMaxHealth() * 0.6F); // some items hurt whoever uses them
        if (t.target == null || !t.target.isAlive()) target(t);
        ItemStack held = p.getMainHandItem();
        switch (ticks) {
            case 8 -> {
                t.attacking = true;
                try { p.swing(InteractionHand.MAIN_HAND, true); p.attack(t.target); } finally { t.attacking = false; }
            }
            case 12 -> { if (!held.isEmpty()) held.interactLivingEntity(p, t.target, InteractionHand.MAIN_HAND); }
            case 14 -> { if (!held.isEmpty()) p.gameMode.useItemOn(p, level, held, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(t.at.offset(1, -1, 1)).add(0, 0.5, 0), Direction.UP, t.at.offset(1, -1, 1), false)); }
            case 18 -> { p.getCooldowns().removeCooldown(t.item); if (!p.getMainHandItem().isEmpty()) p.gameMode.useItem(p, level, p.getMainHandItem(), InteractionHand.MAIN_HAND); } // so that one use is ready after the others
            case 45 -> { if (p.isUsingItem() && (p.getUseItem().getUseDuration() > 60 || p.getUseItem().useOnRelease())) p.releaseUsingItem(); }
            case 52 -> { if (!p.isUsingItem() && !held.isEmpty()) p.gameMode.useItem(p, level, held, InteractionHand.MAIN_HAND); }
            default -> { }
        }
    }

    private static void end(Try t) {
        JsonObject o = new JsonObject();
        o.addProperty("item", String.valueOf(ForgeRegistries.ITEMS.getKey(t.item)));
        JsonArray tags = new JsonArray();
        t.item.builtInRegistryHolder().tags().forEach(x -> tags.add(x.location().toString()));
        o.add("tags", tags);
        if (t.error != null) o.addProperty("error", t.error);
        JsonArray seen = new JsonArray();
        t.seen.values().forEach(seen::add);
        o.add("seen", seen);
        out.add(o);
        attempt(t, () -> {
            t.player.stopUsingItem();
            t.player.removeAllEffects();
            t.player.stopRiding();
            if (t.player.level() != level) t.player.teleportTo(level, t.at.getX() + 0.5, t.at.getY(), t.at.getZ() + 0.5, 0, 0);
        });
        for (Entity e : level.getEntities((Entity) null, new AABB(t.at).inflate(23), e -> !(e instanceof Player) && !e.getTags().contains(StrengthChecks.KEPT)))
            try { e.discard(); } catch (RuntimeException | LinkageError ex) { DivineTestkit.LOG.warn("divine_testkit: could not take {} away", e, ex); }
    }

    private static void finish() {
        for (Try t : batch) end(t);
        JsonObject root = new JsonObject();
        root.addProperty("dimension", level.dimension().location().toString());
        root.add("tries", out);
        int did = 0;
        for (var t : out) if (t.getAsJsonObject().getAsJsonArray("seen").size() > 0) did++;
        for (ServerPlayer p : players) TestPlayers.remove(level.getServer(), p.getGameProfile().getName());
        StrengthChecks.said = "uses: " + StrengthChecks.write(label + "-uses", root, did + " of " + out.size() + " items did something that is read");
        forget();
    }

    // ------------------------------------------------------------------ what happens
    private static Try of(Vec3 at) {
        for (Try t : batch) if (new AABB(t.at).inflate(23).contains(at)) return t;
        return null;
    }

    /** Whether an item's code led here: one of its class's methods is among the calls. */
    private static boolean itemsCode() {
        return StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE).walk(l -> l.anyMatch(f -> Item.class.isAssignableFrom(f.getDeclaringClass()) && CODE.contains(f.getMethodName()) || f.getDeclaringClass() == Item.class && f.getMethodName().equals("m_5922_")));
    }

    /** Whether something an item brought into the world is doing this now: it is among the calls, by its class. */
    private static boolean itemsThing(Try t) {
        if (t.brought.isEmpty()) return false;
        return StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE).walk(l -> l.anyMatch(f -> f.getDeclaringClass() != Entity.class && f.getDeclaringClass() != LivingEntity.class
                && t.brought.stream().anyMatch(c -> f.getDeclaringClass().isAssignableFrom(c))));
    }

    /** Whether this happens as a player touches a thing (playerTouch): the player's own step, nobody's turn. */
    private static boolean touched() { return StackWalker.getInstance().walk(l -> l.anyMatch(f -> f.getMethodName().equals("m_6123_"))); }

    /** A thing joins the world: whether an item brought it, or a thing that an item brought. */
    static void joins(EntityJoinLevelEvent e) {
        if (items == null || e.getLevel() != level || e.getEntity() instanceof LivingEntity) return;
        Try t = running != null ? running : of(e.getEntity().position());
        if (t != null) attempt(t, () -> {
            if (!itemsCode() && !itemsThing(t)) return;
            e.getEntity().addTag(BROUGHT);
            t.brought.add(e.getEntity().getClass());
        });
    }

    static void before(LivingHurtEvent e) { if (items != null) before = e.getAmount(); }

    static void after(LivingHurtEvent e) {
        if (items == null || e.getEntity().level() != level) return;
        Try t = of(e.getEntity().position());
        if (t == null) return;
        DamageSource s = e.getSource();
        Entity thing = s.getDirectEntity() instanceof LivingEntity ? null : s.getDirectEntity();
        boolean items = thing != null ? thing.getTags().contains(BROUGHT) || itemsCode() : itemsCode() || itemsThing(t);
        // poison, burning, a fall: in the hurt one's own turn (a player's tick isn't among the calls when it hits)
        boolean own = !items && s.getEntity() == null && !(t.attacking);
        note(t, "hit", s.getMsgId(), e.getEntity(), s.getEntity(), thing, items, own, before, e.getAmount());
    }

    static void power(StrengthPowers.Asked a) {
        if (items == null) return;
        Try t = a.kind.equals("cooldown") ? batch.stream().filter(x -> a.what.equals(String.valueOf(ForgeRegistries.ITEMS.getKey(x.item)))).findFirst().orElse(null) : of(a.at);
        if (t == null) return;
        boolean items = itemsCode() || itemsThing(t);
        note(t, a.kind, a.what, a.on, a.by instanceof LivingEntity ? a.by : null, a.by instanceof LivingEntity ? null : a.by, items, !items && a.own, a.before, a.after);
    }

    private static void note(Try t, String kind, String what, Entity on, Entity who, Entity by, boolean items, boolean own, double asked, double came) {
        JsonObject o = t.seen.computeIfAbsent(String.join("|", kind, what, kind(on), kind(who), kind(by), items ? "item" : "", own ? "own" : "", on == t.player ? "self" : ""), k -> {
            JsonObject n = new JsonObject();
            n.addProperty("kind", kind);
            n.addProperty("what", what);
            n.addProperty("on", kind(on));
            n.addProperty("self", on == t.player);
            n.addProperty("who", kind(who));
            n.addProperty("by", kind(by));
            n.addProperty("item", items);
            n.addProperty("own", own);
            if (touched()) n.addProperty("touch", true);
            n.addProperty("times", 0);
            n.add("pairs", new JsonArray());
            return n;
        });
        o.addProperty("times", o.get("times").getAsInt() + 1);
        JsonArray pairs = o.getAsJsonArray("pairs");
        if (pairs.size() < PAIRS) {
            JsonArray p = new JsonArray();
            p.add(asked);
            p.add(came);
            pairs.add(p);
        }
    }

    private static String kind(Entity e) { return e == null ? "-" : String.valueOf(EntityType.getKey(e.getType())); }
}
