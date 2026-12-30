package divine.tools.testkit;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * What creatures and items do beside their hits (step 5, D-110), each written down twice: as it is asked of the game, outside
 * every other mod's hook (mixin/), and as it comes out inside them all. The mod under test stands in between, so the
 * difference is what it did. For tools\StrengthTest.java, which knows from the design what each should have become.
 * <p>
 * Kinds: "effect" (how long, in ticks), "burning" (seconds), "healing" (health), "explosion" (how big), "cooldown" (ticks).
 * What comes out as 0 never happened. Nothing here asks the mod under test. Server thread, and only while a fight or a player's
 * tries are being read.
 */
public final class StrengthPowers {
    /** One thing asked of the game. {@code own}: a creature does it to itself (its own turn, or it says so). */
    static final class Asked {
        final String kind, what;
        final double before;
        final Entity on, by;
        final Vec3 at;
        final boolean own;
        double after;

        Asked(String kind, String what, double before, Entity on, Entity by, Vec3 at, boolean own) { this.kind = kind; this.what = what; this.before = before; this.on = on; this.by = by; this.at = at; this.own = own; }
    }

    /** those begun and not over: one may set off another */
    private static final Deque<Asked> OPEN = new ArrayDeque<>();
    private static float healing;

    private StrengthPowers() { }

    private static boolean reads() { return StrengthFights.busy() || StrengthUses.busy(); }

    private static void written(Asked a) { StrengthFights.power(a); StrengthUses.power(a); }

    static void forget() { OPEN.clear(); }

    // ------------------------------------------------------------------ asked: outside every other hook
    public static boolean effectAsked(LivingEntity on, MobEffectInstance e, Entity by) {
        if (!reads() || on.level().isClientSide || by == null && stray(on)) return false;
        // given as another takes hold, for as long as that one came out: made from it
        boolean made = OPEN.stream().anyMatch(outer -> outer.kind.equals("effect") && outer.after != outer.before && outer.after == e.getDuration());
        OPEN.push(new Asked("effect", BuiltInRegistries.MOB_EFFECT.getKey(e.getEffect()) + " " + (e.getAmplifier() + 1) + (made ? " made from another" : e.getEffect().isInstantenous() ? " instant" : ""), e.getDuration(), on, by, on.position(), own(on, by)));
        return true;
    }

    public static boolean fireAsked(Entity on, int seconds) {
        if (!reads() || on.level().isClientSide || !(on instanceof LivingEntity) || stray(on)) return false;
        OPEN.push(new Asked("burning", "burning", seconds, on, null, on.position(), own(on, null)));
        return true;
    }

    public static boolean explosionAsked(Entity source, DamageSource damage, double x, double y, double z, float radius) {
        if (!reads()) return false;
        Entity by = source != null ? source : damage == null ? null : damage.getEntity() != null ? damage.getEntity() : damage.getDirectEntity();
        OPEN.push(new Asked("explosion", "explosion", radius, null, by, new Vec3(x, y, z), false));
        return true;
    }

    public static boolean cooldownAsked(Item item, int ticks) {
        if (!reads()) return false;
        OPEN.push(new Asked("cooldown", String.valueOf(BuiltInRegistries.ITEM.getKey(item)), ticks, null, null, Vec3.ZERO, false));
        return true;
    }

    // ------------------------------------------------------------------ came out: inside them all
    public static void given(String kind, double after) { if (!OPEN.isEmpty() && OPEN.peek().kind.equals(kind)) OPEN.peek().after = after; }

    public static void done() {
        Asked a = OPEN.poll();
        if (a != null) written(a);
    }

    static void explodes(ExplosionEvent.Start e) {
        if (reads()) given("explosion", ObfuscationReflectionHelper.<Float, Explosion>getPrivateValue(Explosion.class, e.getExplosion(), "f_46017_")); // radius
    }

    /** Healing has an event of Forge's, so it is read as the hits are: before the last listeners, and after them. */
    static void healsBefore(LivingHealEvent e) { healing = e.getAmount(); }

    static void healsAfter(LivingHealEvent e) {
        if (!reads() || e.getEntity().level().isClientSide || stray(e.getEntity()) || born(e.getEntity())) return;
        Asked a = new Asked("healing", "healing", healing, e.getEntity(), null, e.getEntity().position(), true);
        a.after = e.isCanceled() ? 0 : e.getAmount();
        written(a);
    }

    /** A creature heals as it is made, in nobody's turn: many fill up so (dragons, a sea serpent). That is no healing, and stays as it is. */
    private static boolean born(Entity on) {
        if (on instanceof Villager || on instanceof net.minecraft.world.entity.player.Player) return false;
        return StackWalker.getInstance().walk(l -> l.noneMatch(f -> f.getMethodName().equals("m_8119_") || f.getMethodName().equals("m_6083_"))); // tick, rideTick
    }

    /**
     * Something happens to a creature of a fight, not to the villager or a player, that names nobody and comes from another creature
     * or thing, by its class among the calls: a fireball from the next floor. Whose it was can't be told: not read.
     */
    private static boolean stray(Entity on) {
        if (on instanceof Villager || on instanceof net.minecraft.world.entity.player.Player) return false;
        return StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE).walk(l -> l.anyMatch(f -> Entity.class.isAssignableFrom(f.getDeclaringClass()) && !f.getDeclaringClass().isInstance(on)));
    }

    /** By its own doing: it says so, or nobody is named and it is its own turn (for the villager, whose own tick() is then among the calls that led here; the others give themselves what names nobody). */
    private static boolean own(Entity on, Entity by) {
        if (by != null) return by == on;
        return !(on instanceof Villager) || StackWalker.getInstance().walk(l -> l.anyMatch(x -> x.getClassName().equals(Villager.class.getName())));
    }
}
