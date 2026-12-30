package divine.tools.testkit;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Every kind of living creature fights a still villager (step 5, the damage of everything a mob does), and each hit the
 * villager takes is written down twice: as it comes to the last of Forge's listeners, and after them. The mod under test is
 * the last of them, so the difference is what it did. For tools\StrengthTest.java, which knows from the design what each hit
 * should have become.
 * <ul>
 * <li>fight LABEL SECONDS [DIMENSION]: 24 at a time, each on a stone floor of its own high above the spawn, provoked and set
 * on its villager; so many seconds each. By damage type, who the hit names (a creature, a thing, nobody), and whether it
 * came in the villager's own turn (poison, burning: an effect at work, not a hit).</li>
 * <li>In the same fights, what is done beside hits (StrengthPowers): effects and burning, on whom and by whom; healing; explosions.</li>
 * <li>orphan LABEL MOB: one that shoots does so and is taken away while its shot flies.</li>
 * </ul>
 * Server thread.
 */
final class StrengthFights {
    private static final int BATCH = 24, HEIGHT = 200, PAIRS = 12;

    private static final class Fight {
        final String id;
        final BlockPos at;
        Mob mob;
        Villager dummy;
        String error;
        int hits, dummies;
        /** "type|who|by|turn" -> its hits: how many, and the first few as [before, after] */
        final Map<String, JsonObject> seen = new TreeMap<>();
        /** the same for what is done beside hits (StrengthPowers): "kind|what|on|who|by|own" */
        final Map<String, JsonObject> powers = new TreeMap<>();

        Fight(String id, BlockPos at) { this.id = id; this.at = at; }
    }

    private static ServerLevel level;
    private static String label;
    private static List<EntityType<?>> kinds;
    private static int next, ticks, length;
    private static final List<Fight> batch = new ArrayList<>();
    private static JsonArray out;
    private static float before;

    private StrengthFights() { }

    static boolean busy() { return kinds != null; }

    static String status() { return "fight " + next + "/" + kinds.size(); }

    static void forget() { level = null; kinds = null; out = null; batch.clear(); }

    static String start(ServerLevel in, String name, int seconds) { return start(in, name, seconds, null); }

    /** {@code only}: a pattern for the creatures' ids, to see some again (null: every kind). */
    static String start(ServerLevel in, String name, int seconds, String only) {
        if (busy()) return "busy: " + status();
        level = in;
        label = name;
        length = seconds * 20;
        kinds = new ArrayList<>();
        for (EntityType<?> t : ForgeRegistries.ENTITY_TYPES) if (DefaultAttributes.hasSupplier(t) && t != EntityType.PLAYER && t != EntityType.ARMOR_STAND) kinds.add(t);
        if (only != null) kinds.removeIf(t -> !EntityType.getKey(t).toString().matches(only));
        kinds.sort(Comparator.comparing(t -> EntityType.getKey(t).toString()));
        next = 0;
        out = new JsonArray();
        return kinds.size() + " kinds fight for " + seconds + " s each in " + in.dimension().location();
    }

    static String orphan(ServerLevel in, String name, EntityType<?> kind) {
        if (busy()) return "busy: " + status();
        level = in;
        label = name;
        length = 60;
        kinds = List.of();
        out = new JsonArray();
        Fight f = new Fight(EntityType.getKey(kind).toString(), spot(0));
        batch.add(f);
        ticks = 0;
        begin(f, kind);
        if (!(f.mob instanceof RangedAttackMob shooter) || f.dummy == null) { finish(); return "that one can't shoot: " + f.error; }
        shooter.performRangedAttack(f.dummy, 1);
        f.mob.discard();
        return f.id + " shot and is gone";
    }

    static void tick() {
        if (kinds == null) return;
        if (batch.isEmpty()) {
            if (next >= kinds.size()) { finish(); return; }
            ticks = 0;
            for (int i = 0; i < BATCH && next < kinds.size(); i++) {
                EntityType<?> kind = kinds.get(next++);
                Fight f = new Fight(EntityType.getKey(kind).toString(), spot(i));
                batch.add(f);
                begin(f, kind);
            }
            return;
        }
        ticks++;
        for (Fight f : batch) {
            if (f.dummy == null) continue;
            try { spur(f); } catch (RuntimeException | LinkageError ex) { f.error = "while it fought: " + ex; }
        }
        if (ticks < length) return;
        for (Fight f : batch) end(f);
        batch.clear();
        if (next >= kinds.size()) finish();
    }

    private static BlockPos spot(int i) {
        BlockPos s = level.getSharedSpawnPos();
        return new BlockPos(s.getX() + (i % 6) * 48 - 120, HEIGHT, s.getZ() + (i / 6) * 48 - 72);
    }

    private static void begin(Fight f, EntityType<?> kind) {
        for (int dx = -8; dx <= 8; dx += 8) for (int dz = -8; dz <= 8; dz += 8) { // the floor's land kept loaded, asked once a place
            ChunkPos c = new ChunkPos(f.at.offset(dx, 0, dz));
            if (!level.getForcedChunks().contains(c.toLong())) level.setChunkForced(c.x, c.z, true);
            level.getChunk(c.x, c.z);
        }
        for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) level.setBlock(f.at.offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 3);
        try {
            LivingEntity made = StrengthChecks.put(level, kind, f.at);
            if (!(made instanceof Mob mob)) { f.error = made == null ? "not let into the world" : "not a creature that acts"; if (made != null) made.discard(); return; }
            mob.setPersistenceRequired();
            f.mob = mob;
            f.dummy = dummy(f);
            // "hit" by the villager: what only fights back does
            if (f.dummy != null) mob.hurt(level.damageSources().mobAttack(f.dummy), 1);
            if (mob.isAlive()) mob.setHealth(Math.max(1, mob.getMaxHealth() * 0.6F)); // wounded: what heals itself has something to heal
        } catch (RuntimeException | LinkageError ex) { f.error = "spawning: " + ex; }
    }

    private static Villager dummy(Fight f) {
        Villager v = EntityType.VILLAGER.create(level);
        if (v == null) return null;
        v.moveTo(f.at.getX() + 5.5, f.at.getY(), f.at.getZ() + 0.5, 90, 0);
        v.setNoAi(true);
        v.setPersistenceRequired();
        AttributeInstance health = v.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) health.setBaseValue(20); // a player's: some hits are a share of it
        if (!level.addFreshEntity(v)) return null;
        v.setHealth(v.getMaxHealth());
        f.dummies++;
        return v;
    }

    private static void spur(Fight f) {
        if (f.dummy.isRemoved() || !f.dummy.isAlive()) f.dummy = dummy(f);
        if (f.dummy == null) return;
        f.dummy.setHealth(f.dummy.getMaxHealth());
        if (f.mob.isAlive() && ticks % 20 == 1 && f.mob.getTarget() != f.dummy) f.mob.setTarget(f.dummy);
    }

    private static void end(Fight f) {
        JsonObject o = new JsonObject();
        o.addProperty("id", f.id);
        if (f.error != null) o.addProperty("error", f.error);
        o.addProperty("hits", f.hits);
        o.addProperty("dummies", f.dummies);
        JsonArray by = new JsonArray();
        f.seen.values().forEach(by::add);
        o.add("by", by);
        JsonArray powers = new JsonArray();
        f.powers.values().forEach(powers::add);
        if (powers.size() > 0) o.add("powers", powers);
        out.add(o);
        for (Entity e : level.getEntities((Entity) null, new AABB(f.at).inflate(23), e -> !(e instanceof Player) && !e.getTags().contains(StrengthChecks.KEPT)))
            try { e.discard(); } catch (RuntimeException | LinkageError ex) { DivineTestkit.LOG.warn("divine_testkit: could not take {} away", e, ex); }
        if (f.mob != null && !f.mob.isRemoved()) f.mob.discard();
    }

    private static void finish() {
        for (Fight f : batch) end(f);
        JsonObject root = new JsonObject();
        root.addProperty("dimension", level.dimension().location().toString());
        root.add("fights", out);
        int hits = 0, hitters = 0;
        for (var f : out) { int n = f.getAsJsonObject().get("hits").getAsInt(); hits += n; if (n > 0) hitters++; }
        StrengthChecks.said = "fight: " + StrengthChecks.write(label + "-fight", root, hits + " hits by " + hitters + " of " + out.size() + " kinds");
        forget();
    }

    // ------------------------------------------------------------------ the hits
    /** Before the last listeners: what the hit comes to without the mod under test. */
    static void before(LivingHurtEvent e) { if (kinds != null) before = e.getAmount(); }

    /** After them all. */
    static void after(LivingHurtEvent e) {
        if (kinds == null || !(e.getEntity() instanceof Villager v)) return;
        for (Fight f : batch) {
            if (f.dummy != v) continue;
            DamageSource s = e.getSource();
            // in the villager's own turn an effect is at work on it; its own tick() is then among the calls that led here
            boolean own = StackWalker.getInstance().walk(l -> l.anyMatch(x -> x.getClassName().equals(Villager.class.getName())));
            String key = s.getMsgId() + "|" + kind(s.getEntity()) + "|" + kind(s.getDirectEntity()) + "|" + (own ? "own" : "");
            JsonObject o = f.seen.computeIfAbsent(key, k -> {
                JsonObject n = new JsonObject();
                n.addProperty("type", s.getMsgId());
                n.addProperty("who", kind(s.getEntity()));
                n.addProperty("creature", s.getEntity() instanceof LivingEntity);
                n.addProperty("by", kind(s.getDirectEntity()));
                n.addProperty("own", own);
                n.addProperty("hits", 0);
                n.add("pairs", new JsonArray());
                return n;
            });
            f.hits++;
            o.addProperty("hits", o.get("hits").getAsInt() + 1);
            JsonArray pairs = o.getAsJsonArray("pairs");
            if (pairs.size() < PAIRS) {
                JsonArray p = new JsonArray();
                p.add(before);
                p.add(e.getAmount());
                pairs.add(p);
            }
            return;
        }
    }

    // ------------------------------------------------------------------ and what is done beside them
    /** One effect, burning, healing or explosion, as asked and as it came out: whose arena it was in. */
    static void power(StrengthPowers.Asked a) {
        if (kinds == null) return;
        for (Fight f : batch) {
            if (!new AABB(f.at).inflate(23).contains(a.at)) continue;
            String on = kind(a.on), who = a.by instanceof LivingEntity ? kind(a.by) : "-", by = a.by == null || a.by instanceof LivingEntity ? "-" : kind(a.by);
            JsonObject o = f.powers.computeIfAbsent(String.join("|", a.kind, a.what, on, who, by, a.own ? "own" : ""), k -> {
                JsonObject n = new JsonObject();
                n.addProperty("kind", a.kind);
                n.addProperty("what", a.what);
                n.addProperty("on", on);
                n.addProperty("who", who);
                n.addProperty("by", by);
                n.addProperty("own", a.own);
                n.addProperty("times", 0);
                n.add("pairs", new JsonArray());
                return n;
            });
            o.addProperty("times", o.get("times").getAsInt() + 1);
            JsonArray pairs = o.getAsJsonArray("pairs");
            if (pairs.size() < PAIRS) {
                JsonArray p = new JsonArray();
                p.add(a.before);
                p.add(a.after);
                pairs.add(p);
            }
            return;
        }
    }

    private static String kind(Entity e) { return e == null ? "-" : String.valueOf(EntityType.getKey(e.getType())); }
}
