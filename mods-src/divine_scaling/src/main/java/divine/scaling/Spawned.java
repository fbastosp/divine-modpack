package divine.scaling;

import divine.scaling.mixin.NearestAttackableTargetGoalAccessor;
import divine.scaling.mixin.RaidAccessor;
import divine.scaling.mixin.TargetGoalInvoker;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.raid.Raider;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * A mob is given its strength once, as it joins the world for the first time, and keeps it (the owner, 2026-12-02): the
 * numbers in force then stay on it as modifiers the game saves with it, and what it does (Deeds) goes by the ones it carries
 * in its own saved data. docs/systems/scaling.md, section 4.1.
 * <p>
 * A mob that crosses a portal is a new creature to the game, with everything copied; one that comes back with its land is
 * read from disk. So a mob of a kind the design names carries a mark that it has had its strength, whatever it was.
 * <p>
 * Server thread.
 */
final class Spawned {
    /** in the creature's own saved data, a compound: it has had its strength; in it, the number for each kind of deed (Deeds) */
    static final String MARK = "divine_scaling";

    // what it did, for /divine strength; the numbers of this world only
    private static long asked, askedNanos, given, givenNanos;
    /** "minecraft:zombie, minecraft:generic.max_health" -> what the design asked and the game allows */
    private static final Map<String, String> CUT = new TreeMap<>();
    private static final Set<EntityType<?>> FAILED = new HashSet<>();

    private Spawned() { }

    /** A creature is about to join the world, after everything other mods do to it then. {@code fromDisk}: it was in it before. */
    static void joining(LivingEntity mob, boolean fromDisk) {
        long t0 = System.nanoTime();
        Mobs.Strength strength = Mobs.of(mob.getType(), mob.level().dimension());
        boolean gave = false;
        if (strength != null) {
            try { gave = give(mob, strength, fromDisk); }
            catch (RuntimeException ex) { // another mod's creature may refuse what any other takes: never a crash in play (C-33)
                if (FAILED.add(mob.getType())) DivineScaling.LOG.error("divine_scaling: could not give {} all of its strength; what is missing stays as its mod made it (said once for its kind)", mob.getType(), ex);
            }
        }
        long took = System.nanoTime() - t0;
        if (gave) { given++; givenNanos += took; } else { asked++; askedNanos += took; }
    }

    /** Returns whether the mob got something. */
    private static boolean give(LivingEntity mob, Mobs.Strength strength, boolean fromDisk) {
        CompoundTag data = mob.getPersistentData();
        if (fromDisk || data.contains(MARK, Tag.TAG_COMPOUND)) {
            look(mob); // its behaviour is made anew each time it is read, its stats are not
            return false;
        }
        CompoundTag carries = new CompoundTag();
        strength.deeds().forEach((deed, number) -> carries.put(deed, number.save()));
        data.put(MARK, carries);
        if (strength.nothing()) return false;
        float health = mob.getHealth(), before = mob.getMaxHealth();
        for (Mobs.Gift g : strength.gifts()) {
            AttributeInstance stat = mob.getAttribute(g.stat());
            if (stat == null) continue; // its kind has it, this one doesn't
            stat.removeModifier(Change.MARK);
            stat.addPermanentModifier(g.modifier());
            if (g.stat() instanceof RangedAttribute r && stat.getValue() >= r.getMaxValue()) cut(mob, stat, r);
        }
        float after = mob.getMaxHealth();
        if (after != before && health > 0) {
            mob.setHealth(healthAfter(health, before, after, mob instanceof WitherBoss w && w.getInvulnerableTicks() > 0));
            if (mob instanceof Raider r && r.getCurrentRaid() != null) // counted before it joined (Raid.addWaveMob)
                ((RaidAccessor) r.getCurrentRaid()).divine$totalHealth(r.getCurrentRaid().getTotalHealth() + mob.getHealth() - health);
        }
        look(mob);
        return true;
    }

    /**
     * What a mob's health becomes with its new maximum: full stays full, a wounded one keeps its share. {@code fillsUp}:
     * it is summoned with little health and gains a fixed amount before it fights (vanilla's Wither: a third, and 220
     * while it charges); it misses the same amount, so that it is full when it is done.
     */
    static float healthAfter(float health, float oldMax, float newMax, boolean fillsUp) {
        if (health >= oldMax) return newMax;
        float share = newMax * (health / oldMax);
        return fillsUp ? Math.max(share, newMax - (oldMax - health)) : share;
    }

    /** One given `sight` hunts from that far. The game copies the distance into its behaviour before its stats can change. */
    private static void look(LivingEntity creature) {
        if (!(creature instanceof Mob mob)) return;
        AttributeInstance sight = mob.getAttribute(Attributes.FOLLOW_RANGE);
        if (sight == null || sight.getModifier(Change.MARK) == null) return;
        for (WrappedGoal g : mob.targetSelector.getAvailableGoals())
            if (g.getGoal() instanceof NearestAttackableTargetGoal<?> hunt)
                ((NearestAttackableTargetGoalAccessor) hunt).divine$conditions().range(((TargetGoalInvoker) hunt).divine$followDistance());
    }

    // ------------------------------------------------------------------ the game's limits
    /** The stat stands at the most the game allows: whether the design asked for more, said once per kind and stat. */
    private static void cut(LivingEntity mob, AttributeInstance stat, RangedAttribute limit) {
        double wanted = withoutLimit(stat.getBaseValue(), stat.getModifiers());
        if (wanted <= limit.getMaxValue() * (1 + 1e-9)) return;
        String what = EntityType.getKey(mob.getType()) + ", " + net.minecraftforge.registries.ForgeRegistries.ATTRIBUTES.getKey(limit);
        String how = Change.plain(wanted) + " wanted, " + Change.plain(limit.getMaxValue()) + " allowed";
        if (CUT.put(what, how) == null)
            DivineScaling.LOG.warn("divine_scaling: {}: {} by the game (a mod can lift its limits: docs/mods/attribute-limits.md)", what, how);
    }

    /** A stat as the game works it out (AttributeInstance.calculateValue), before the limit. */
    static double withoutLimit(double base, Collection<AttributeModifier> modifiers) {
        double added = base;
        for (AttributeModifier m : modifiers) if (m.getOperation() == AttributeModifier.Operation.ADDITION) added += m.getAmount();
        double value = added;
        for (AttributeModifier m : modifiers) if (m.getOperation() == AttributeModifier.Operation.MULTIPLY_BASE) value += added * m.getAmount();
        for (AttributeModifier m : modifiers) if (m.getOperation() == AttributeModifier.Operation.MULTIPLY_TOTAL) value *= 1 + m.getAmount();
        return value;
    }

    // ------------------------------------------------------------------ the record
    /** What was said to be cut belongs to the settings it was cut from. */
    static void newSettings() { CUT.clear(); }

    /** The server stopped (C-08). */
    static void forget() {
        asked = askedNanos = given = givenNanos = 0;
        CUT.clear();
        FAILED.clear();
    }

    private static String cuts() {
        List<String> out = new ArrayList<>();
        CUT.forEach((what, how) -> out.add(what + ": " + how));
        return String.join("; ", out);
    }

    static String summary() {
        return "given to " + given + " mob(s) as they spawned" + (given == 0 ? "" : ", " + Math.round(givenNanos / 100.0 / given) / 10.0 + " microseconds each")
                + "; looked up for " + asked + " more" + (asked == 0 ? "" : ", " + Math.round(askedNanos / 10.0 / asked) / 100.0 + " microseconds each")
                + "; cut by the game's limits: " + (CUT.isEmpty() ? "nothing" : cuts());
    }
}
