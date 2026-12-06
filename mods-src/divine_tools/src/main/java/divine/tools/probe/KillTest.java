package divine.tools.probe;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Boss trials, in batches, each boss on its own stone platform in the sky above the spawn chunks:
 * <ol>
 *   <li><b>Arena</b> (optional, {@code arenaTicks}): the boss fights a target dummy (a still villager with 1000
 *       health, topped up every tick). Every hit the boss lands is recorded with its damage type, so bosses whose
 *       damage comes from projectiles, spells or scripted attacks get a measured number, not just their melee stat.</li>
 *   <li><b>Kill</b>: a (fake) player kills it. Everything dropped in the next {@code killWindowTicks} is recorded:
 *       the LivingDropsEvent list, items spawned later (death animations), xp, minions or next phases spawned on
 *       death, and containers placed on death.</li>
 * </ol>
 */
final class KillTest {
    static final int SETTLE_TICKS = 3;

    static final class Subject {
        final String id;
        final EntityType<?> type;
        final BlockPos slot;
        LivingEntity entity, dummy;
        Vec3 deathPos;
        boolean spawned, killed, dropsEvent;
        String method, error;
        double maxHealth;
        int xp, dummyRespawns, firstHitTick = -1;
        final List<Float> hits = new ArrayList<>();
        final Map<String, float[]> hitTypes = new TreeMap<>();    // damage type -> [count, max]
        final Map<String, float[]> otherAttackers = new TreeMap<>(); // minions etc. -> [count, max]
        final Map<String, Integer> drops = new TreeMap<>(), laterItems = new TreeMap<>(), spawnedOther = new TreeMap<>(), summoned = new TreeMap<>();
        final List<String> notes = new ArrayList<>();
        final List<Entity> cleanup = new ArrayList<>();
        final JsonArray containers = new JsonArray();

        DatapackBosses.Boss datapack;
        JsonObject stats; // datapack bosses: their stats as summoned (they have no entity type of their own)

        Subject(String id, EntityType<?> type, BlockPos slot) { this.id = id; this.type = type; this.slot = slot; }
    }

    /** A registered entity type, or a datapack boss (a summon command). */
    record Candidate(String id, EntityType<?> type, DatapackBosses.Boss datapack) { }

    private final MinecraftServer server;
    private final ServerLevel level;
    private final FakePlayer player;
    private final Options opt;
    private final List<Candidate> queue;
    private Subject pending; // a datapack boss being summoned: the next living entity of its type to join is it
    private final List<BlockPos> slots = new ArrayList<>();
    private final List<Subject> batch = new ArrayList<>();
    private final Set<Entity> fromDropsEvent = Collections.newSetFromMap(new IdentityHashMap<>());
    final JsonArray out = new JsonArray();
    private int next, tick, warmup = 40;
    private boolean spawning;
    String current = "";

    KillTest(MinecraftServer server, ServerLevel level, FakePlayer player, Options opt, List<Candidate> queue, BlockPos center) {
        this.server = server;
        this.level = level;
        this.player = player;
        this.opt = opt;
        this.queue = queue;
        for (int i = 0; i < opt.killBatch; i++) {
            BlockPos p = center.offset((i % 4) * 48 - 72, 0, (i / 4) * 48 - 24);
            slots.add(p);
            for (int cx = (p.getX() - 8) >> 4; cx <= (p.getX() + 8) >> 4; cx++)
                for (int cz = (p.getZ() - 8) >> 4; cz <= (p.getZ() + 8) >> 4; cz++) { level.setChunkForced(cx, cz, true); level.getChunk(cx, cz); }
        }
    }

    int total() { return queue.size(); }
    int done() { return Math.max(0, next - batch.size()); }
    /** The bosses in the running batch: if the server hangs, the orchestrator skips the culprit among them. */
    List<String> batchIds() { List<String> ids = new ArrayList<>(); for (Subject s : batch) ids.add(s.id); return ids; }
    private int killTick() { return SETTLE_TICKS + opt.arenaTicks; }

    /** One server tick of work; true once every candidate has been tested. */
    boolean tick() {
        if (warmup > 0) { warmup--; return false; } // let the forced chunks reach entity-ticking level
        if (batch.isEmpty()) {
            if (next >= queue.size()) { release(); return true; }
            tick = 0; // before spawning: joins during startBatch must not look like post-kill spawns
            spawning = true;
            try { startBatch(); } finally { spawning = false; }
            return false;
        }
        tick++;
        if (opt.arenaTicks > 0 && tick >= SETTLE_TICKS && tick < killTick()) arenaTick();
        if (tick == killTick()) killAll();
        if (tick >= killTick() + opt.killWindowTicks) finishBatch();
        return false;
    }

    // ------------------------------------------------------------------ batch lifecycle
    private void startBatch() {
        int n = Math.min(slots.size(), queue.size() - next);
        for (int i = 0; i < n; i++) {
            Candidate c = queue.get(next++);
            EntityType<?> t = c.type();
            Subject s = new Subject(c.id(), t, slots.get(i));
            s.datapack = c.datapack();
            batch.add(s);
            current = s.id;
            platform(s.slot);
            if (s.datapack != null) { summonDatapack(s); continue; }
            try {
                Entity e = t.create(level);
                if (!(e instanceof LivingEntity le)) { s.error = "not a living entity"; continue; }
                le.moveTo(s.slot.getX() + 0.5, s.slot.getY(), s.slot.getZ() + 0.5, 0f, 0f);
                if (le instanceof Mob mob) {
                    mob.setPersistenceRequired();
                    ForgeEventFactory.onFinalizeSpawn(mob, level, level.getCurrentDifficultyAt(s.slot), DumpJob.spawnType(opt), null, null);
                }
                if (!level.addFreshEntity(le)) { s.error = "spawn refused (a mod cancelled it)"; continue; }
                s.entity = le;
                s.spawned = true;
                s.maxHealth = le.getMaxHealth();
            } catch (Throwable th) {
                s.error = "spawn failed: " + th;
            }
        }
    }

    /** Runs the datapack's own summon command in the slot and adopts the living entity it creates. */
    private void summonDatapack(Subject s) {
        try {
            CommandSourceStack src = server.createCommandSourceStack().withLevel(level).withPosition(Vec3.atBottomCenterOf(s.slot)).withPermission(4).withSuppressedOutput();
            pending = s;
            int r;
            try { r = server.getCommands().performPrefixedCommand(src, s.datapack.command()); } finally { pending = null; }
            if (s.entity == null) { s.error = "summon command made no living entity (result " + r + ")"; return; }
            if (s.entity instanceof Mob mob) mob.setPersistenceRequired();
            s.spawned = true;
            s.maxHealth = s.entity.getMaxHealth();
            s.stats = Stats.entityLive(s.entity);
        } catch (Throwable th) {
            s.error = "summon failed: " + th;
        }
    }

    /** A 15x15 stone floor under the slot, so bosses and their dummy stand on something during the arena. */
    private void platform(BlockPos c) {
        for (int dx = -7; dx <= 7; dx++)
            for (int dz = -7; dz <= 7; dz++) {
                BlockPos p = c.offset(dx, -1, dz);
                if (level.getBlockState(p).isAir()) level.setBlock(p, Blocks.STONE.defaultBlockState(), 3);
            }
    }

    private void arenaTick() {
        for (Subject s : batch) {
            if (s.entity == null || s.entity.isRemoved() || !s.entity.isAlive()) continue;
            current = s.id;
            try {
                if (s.dummy == null || s.dummy.isRemoved() || !s.dummy.isAlive()) {
                    if (s.dummy != null) s.dummyRespawns++;
                    s.dummy = spawnDummy(s);
                    if (s.dummy == null) continue;
                    // a light provoking hit "from the dummy": bosses that wake up when hurt now retaliate against it
                    if (tick == SETTLE_TICKS) s.entity.hurt(level.damageSources().mobAttack(s.dummy), 1.0f);
                }
                s.dummy.setHealth(s.dummy.getMaxHealth());
                if (s.entity instanceof Mob mob && (tick == SETTLE_TICKS || tick % 20 == 0) && mob.getTarget() != s.dummy) mob.setTarget(s.dummy);
            } catch (Throwable th) {
                s.notes.add("arena error: " + th);
            }
        }
    }

    private LivingEntity spawnDummy(Subject s) {
        Villager v = EntityType.VILLAGER.create(level);
        if (v == null) return null;
        v.moveTo(s.slot.getX() + 5.5, s.slot.getY(), s.slot.getZ() + 0.5, 90f, 0f);
        v.setNoAi(true);
        v.setPersistenceRequired();
        // a player's 20 health: some bosses add a share of the target's max health to every hit (Cataclysm),
        // so a beefier dummy would inflate their damage. A hit that kills it is still recorded; it respawns.
        AttributeInstance hp = v.getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(20.0);
        v.setHealth(v.getMaxHealth());
        if (!level.addFreshEntity(v)) return null;
        s.cleanup.add(v);
        return v;
    }

    private void killAll() {
        for (Subject s : batch) {
            if (s.dummy != null && !s.dummy.isRemoved()) s.dummy.discard(); // villagers pick up loot: remove it first
            if (s.entity == null) continue;
            current = s.id;
            LivingEntity le = s.entity;
            try {
                if (le.isRemoved() || !le.isAlive()) { s.notes.add("gone before the kill (despawned, fell out of the world or removed itself)"); continue; }
                player.moveTo(le.getX(), le.getY() + 2, le.getZ(), 0f, 90f);
                DamageSource src = level.damageSources().playerAttack(player);
                le.setLastHurtByPlayer(player);
                le.hurt(src, (float) Math.max(1000.0, le.getMaxHealth() * 10.0));
                s.method = "hurt";
                if (le.isAlive() && !le.isDeadOrDying()) {
                    // damage cap, immunity phase, or a mod cancelled the hurt: force the death the way vanilla does it
                    s.notes.add("survived a " + (int) Math.max(1000.0, le.getMaxHealth() * 10.0) + " damage player hit (health " + le.getHealth() + ")");
                    le.setLastHurtByPlayer(player);
                    le.setHealth(0f);
                    le.die(src);
                    s.method = "die()";
                }
                s.killed = le.isDeadOrDying() || le.isRemoved();
                s.deathPos = le.position();
            } catch (Throwable th) {
                s.error = "kill failed: " + th;
            }
        }
    }

    private void finishBatch() {
        for (Subject s : batch) {
            current = s.id;
            try { scanContainers(s); } catch (Throwable ignored) { }
            if (s.entity != null && s.entity.isAlive() && !s.entity.isDeadOrDying()) s.notes.add("still alive at the end of the window");
            out.add(record(s));
        }
        for (Subject s : batch) {
            // empty and remove containers placed on death, so the next boss in this slot doesn't inherit them
            for (BlockPos p : containerPositions(s.slot)) {
                try {
                    if (level.getBlockEntity(p) instanceof Container cont) cont.clearContent();
                    level.removeBlock(p, false);
                } catch (Throwable ignored) { }
            }
            for (Entity e : s.cleanup) if (!e.isRemoved()) e.discard();
            if (s.entity != null && !s.entity.isRemoved()) s.entity.discard();
            for (Entity e : level.getEntities((Entity) null, new AABB(s.slot).inflate(40), x -> !(x instanceof Player))) e.discard();
        }
        batch.clear();
        fromDropsEvent.clear();
    }

    private List<BlockPos> containerPositions(BlockPos c) {
        List<BlockPos> out = new ArrayList<>();
        for (int cx = (c.getX() - 16) >> 4; cx <= (c.getX() + 16) >> 4; cx++)
            for (int cz = (c.getZ() - 16) >> 4; cz <= (c.getZ() + 16) >> 4; cz++)
                for (BlockPos p : level.getChunk(cx, cz).getBlockEntities().keySet())
                    if (p.getY() >= c.getY() - 40 && p.distSqr(c) <= 24 * 24) out.add(p.immutable());
        return out;
    }

    private void release() {
        for (BlockPos p : slots)
            for (int cx = (p.getX() - 8) >> 4; cx <= (p.getX() + 8) >> 4; cx++)
                for (int cz = (p.getZ() - 8) >> 4; cz <= (p.getZ() + 8) >> 4; cz++) level.setChunkForced(cx, cz, false);
    }

    // ------------------------------------------------------------------ event capture (from DumpJob)
    /** A hit on one of our dummies: credit it to the boss (also through its projectiles) or to whoever else hit. */
    void onHurt(LivingEntity victim, DamageSource src, float amount) {
        for (Subject s : batch) {
            if (s.dummy != victim) continue;
            Entity attacker = src.getEntity();
            String dtype = src.type().msgId();
            if (attacker != null && attacker == s.entity) {
                s.hits.add(amount);
                if (s.firstHitTick < 0) s.firstHitTick = tick;
                float[] a = s.hitTypes.computeIfAbsent(dtype, k -> new float[2]);
                a[0]++; a[1] = Math.max(a[1], amount);
            } else if (attacker != null && attacker != s.dummy) {
                float[] a = s.otherAttackers.computeIfAbsent(Stats.id(attacker.getType()), k -> new float[2]);
                a[0]++; a[1] = Math.max(a[1], amount);
            }
            return;
        }
    }

    void onDrops(LivingEntity dead, List<ItemEntity> drops) {
        for (Subject s : batch) {
            if (s.entity != dead) continue;
            s.dropsEvent = true;
            for (ItemEntity ie : drops) {
                ItemStack st = ie.getItem();
                s.drops.merge(Stats.id(st.getItem()), st.getCount(), Integer::sum);
                fromDropsEvent.add(ie);
                s.cleanup.add(ie);
            }
        }
    }

    void onJoin(Entity e) {
        if (pending != null && pending.entity == null && e instanceof LivingEntity le) {
            ResourceLocation want = ResourceLocation.tryParse(pending.datapack.type());
            if (want == null || want.equals(ForgeRegistries.ENTITY_TYPES.getKey(e.getType()))) { pending.entity = le; return; }
        }
        if (spawning || batch.isEmpty() || e.level() != level || e instanceof Player) return;
        for (Subject s : batch) if (s.entity == e || s.dummy == e) return;
        if (e instanceof Villager v && v.isNoAi()) return; // a dummy being (re)spawned
        Subject near = null;
        double best = 40 * 40;
        for (Subject s : batch) {
            Vec3 ref = s.deathPos != null ? s.deathPos : Vec3.atCenterOf(s.slot);
            double d = e.position().distanceToSqr(ref);
            if (d < best) { best = d; near = s; }
        }
        if (near == null) return;
        near.cleanup.add(e);
        boolean afterKill = tick >= killTick();
        if (e instanceof ItemEntity ie) {
            if (afterKill && !fromDropsEvent.contains(ie)) near.laterItems.merge(Stats.id(ie.getItem().getItem()), ie.getItem().getCount(), Integer::sum);
        } else if (e instanceof ExperienceOrb orb) {
            if (afterKill) near.xp += orb.getValue();
        } else if (e instanceof LivingEntity) {
            if (afterKill) near.spawnedOther.merge(Stats.id(e.getType()), 1, Integer::sum);
            else if (tick >= SETTLE_TICKS) near.summoned.merge(Stats.id(e.getType()), 1, Integer::sum);
        }
    }

    /** Block entities placed near the slot (the sky was empty before the batch, so the boss's death placed them). */
    private void scanContainers(Subject s) {
        for (BlockPos p : containerPositions(s.slot)) {
            BlockEntity be = level.getBlockEntity(p);
            if (be == null) continue;
            JsonObject o = new JsonObject();
            ResourceLocation block = ForgeRegistries.BLOCKS.getKey(be.getBlockState().getBlock());
            o.addProperty("block", block == null ? "?" : block.toString());
            CompoundTag tag = be.saveWithoutMetadata();
            if (tag.contains("LootTable")) o.addProperty("lootTable", tag.getString("LootTable"));
            if (be instanceof Container cont) {
                JsonObject items = new JsonObject();
                for (int i = 0; i < cont.getContainerSize(); i++) {
                    ItemStack st = cont.getItem(i);
                    if (!st.isEmpty()) {
                        String k = Stats.id(st.getItem());
                        items.addProperty(k, (items.has(k) ? items.get(k).getAsInt() : 0) + st.getCount());
                    }
                }
                if (items.size() > 0) o.add("items", items);
            }
            s.containers.add(o);
        }
    }

    private JsonObject record(Subject s) {
        JsonObject o = new JsonObject();
        o.addProperty("id", s.id);
        o.addProperty("spawned", s.spawned);
        o.addProperty("maxHealth", s.maxHealth);
        if (s.datapack != null) {
            JsonObject dp = new JsonObject();
            dp.addProperty("type", s.datapack.type());
            dp.addProperty("name", s.datapack.name());
            dp.addProperty("function", s.datapack.function());
            dp.addProperty("source", s.datapack.source());
            o.add("datapack", dp);
            if (s.stats != null) o.add("stats", s.stats);
        }
        if (opt.arenaTicks > 0) {
            JsonObject a = new JsonObject();
            a.addProperty("ticks", opt.arenaTicks);
            a.addProperty("hits", s.hits.size());
            if (!s.hits.isEmpty()) {
                List<Float> sorted = new ArrayList<>(s.hits);
                Collections.sort(sorted);
                double total = 0;
                for (float h : sorted) total += h;
                a.addProperty("median", sorted.get(sorted.size() / 2));
                a.addProperty("max", sorted.get(sorted.size() - 1));
                a.addProperty("total", total);
                a.addProperty("dps", total / Math.max(1, (opt.arenaTicks - Math.max(0, s.firstHitTick - SETTLE_TICKS))) * 20.0);
                a.addProperty("firstHitSec", (s.firstHitTick - SETTLE_TICKS) / 20.0);
                JsonObject types = new JsonObject();
                s.hitTypes.forEach((k, v) -> { JsonObject t = new JsonObject(); t.addProperty("hits", (int) v[0]); t.addProperty("max", v[1]); types.add(k, t); });
                a.add("types", types);
            }
            if (!s.otherAttackers.isEmpty()) {
                JsonObject others = new JsonObject();
                s.otherAttackers.forEach((k, v) -> { JsonObject t = new JsonObject(); t.addProperty("hits", (int) v[0]); t.addProperty("max", v[1]); others.add(k, t); });
                a.add("otherAttackers", others);
            }
            if (!s.summoned.isEmpty()) a.add("summoned", map(s.summoned));
            if (s.dummyRespawns > 0) a.addProperty("dummyRespawns", s.dummyRespawns);
            o.add("arena", a);
        }
        o.addProperty("killed", s.killed);
        if (s.method != null) o.addProperty("method", s.method);
        o.addProperty("dropsEvent", s.dropsEvent);
        o.add("drops", map(s.drops));
        if (!s.laterItems.isEmpty()) o.add("laterItems", map(s.laterItems));
        if (s.xp > 0) o.addProperty("xpApprox", s.xp);
        if (!s.spawnedOther.isEmpty()) o.add("spawnedOnDeath", map(s.spawnedOther));
        if (s.containers.size() > 0) o.add("containers", s.containers);
        if (!s.notes.isEmpty()) o.add("notes", Stats.arr(s.notes));
        if (s.error != null) o.addProperty("error", s.error);
        return o;
    }

    private static JsonObject map(Map<String, Integer> m) {
        JsonObject o = new JsonObject();
        m.forEach(o::addProperty);
        return o;
    }
}
