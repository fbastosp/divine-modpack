package divine.scaling;

import divine.scaling.mixin.MobEffectInstanceAccessor;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.entity.PartEntity;

/**
 * What a mob does, as strong as the design says (D-106, D-110): one number is changed, once, as it passes through the game.
 * The number is the one the mob spawned with (a player's is the one in force: Players); it carries it in the game's own saved
 * data, under the same mark (Spawned.MARK), and hands it to what it brings into the world, so that an arrow is as strong as its
 * shooter was, also when the shooter is gone. docs/systems/scaling.md, sections 4.2 and 4.6.
 * <p>
 * An item's doing is the item's as well: what happens while the game runs the item's own code (Turn.item), or is done by what it
 * brought into the world, which carries the item's numbers the same way. Its number comes first, then that of whoever uses it.
 * <p>
 * Nothing here looks around: each method is called by the game's own step for that kind of thing, as it happens. Damage and
 * healing through Forge's events (DivineScaling); effects, burning and explosions, which have none that lets the number be
 * changed, through one hook each (mixin/LivingEntityMixin, EntityMixin, ServerLevelMixin). Server thread.
 */
public final class Deeds {
    static final String DAMAGE = "damage", EFFECTS = "effects", HEALING = "healing", EXPLOSION = "explosion", POWER = "power", COOLDOWN = "cooldown";

    /** in the mark of a thing an item brought into the world: that item's numbers */
    private static final String ITEM = "item";

    private Deeds() { }

    // ------------------------------------------------------------------ whose it is, and its number
    /** The number this creature or thing carries for one kind of deed, or null: as the mod made it. */
    static Change carried(Entity e, String deed) {
        if (e instanceof Player) return Players.deed(deed); // follows the stages, not the day they came
        CompoundTag data = e.getPersistentData();
        if (!data.contains(Spawned.MARK, Tag.TAG_COMPOUND)) return null;
        return Change.load(data.getCompound(Spawned.MARK).getCompound(deed));
    }

    /** The number of the item that brought this thing into the world, or null. */
    private static Change itemsOwn(Entity thing, String deed) {
        if (thing == null || thing instanceof LivingEntity) return null;
        CompoundTag data = thing.getPersistentData();
        return data.contains(Spawned.MARK, Tag.TAG_COMPOUND) ? Change.load(data.getCompound(Spawned.MARK).getCompound(ITEM).getCompound(deed)) : null;
    }

    /** The number of the item whose doing this is, or null: of the thing that touched ({@code thing}, an arrow), else of the item whose code runs, else of the thing whose turn it is. */
    private static Change items(Entity thing, String deed) {
        Change its = itemsOwn(thing, deed);
        if (its != null) return its;
        return Turn.item() != null ? Turn.item().get(deed) : itemsOwn(Turn.whose(), deed);
    }

    /**
     * Something joins the world for the first time: what a mob brings carries the mob's numbers. By whose it says it is, or
     * else by whose turn it is. A creature doesn't: it follows its own line of the design (Spawned).
     */
    static void brought(Entity thing) {
        if (thing instanceof LivingEntity || thing instanceof ItemEntity || thing instanceof ExperienceOrb) return;
        Entity by = thing instanceof TraceableEntity t ? t.getOwner() : null;
        if (by == null) by = Turn.whose();
        CompoundTag carries = by == null || by == thing ? new CompoundTag() : by.getPersistentData().getCompound(Spawned.MARK).copy();
        if (Turn.item() != null) { // an item's own code brings it: a bow's arrow, a thrown potion
            CompoundTag its = new CompoundTag();
            Turn.item().forEach((deed, number) -> its.put(deed, number.save()));
            carries.put(ITEM, its);
        } else if (Turn.whose() != null && Turn.whose() != by && !(Turn.whose() instanceof LivingEntity)) { // what an item's thing brings in turn: a thrown potion's cloud
            CompoundTag its = Turn.whose().getPersistentData().getCompound(Spawned.MARK).getCompound(ITEM);
            if (!its.isEmpty()) carries.put(ITEM, its.copy());
        }
        if (!carries.isEmpty()) thing.getPersistentData().put(Spawned.MARK, carries);
    }

    /** Whose doing it is that something happens: who is named, else whose turn it is, or null. */
    private static Entity doer(Entity named) {
        Entity who = named != null ? named : Turn.whose();
        return who instanceof PartEntity<?> part ? part.getParent() : who; // a dragon's wing
    }

    /** What a hit, or an explosion, names: whoever is behind it, else what touched (an arrow whose shooter is gone), or null. */
    private static Entity named(DamageSource source) { return source.getEntity() != null ? source.getEntity() : source.getDirectEntity(); }

    /** The number for what is done to a creature by another; null for what it does to itself (poison, burning, a fall come in its own turn). */
    private static Change onAnother(Entity on, Entity named, String deed) {
        Entity who = doer(named);
        return who == null || who == on ? null : carried(who, deed);
    }

    // ------------------------------------------------------------------ as it happens
    /** A hit lands, after every other mod's say in it and before armour: what it comes to with its dealer's number. */
    static float hit(LivingEntity victim, DamageSource source, float amount) {
        Change item = items(source.getDirectEntity(), POWER), number = onAnother(victim, named(source), DAMAGE);
        if (item != null) amount = changed(amount, item);
        return number == null ? amount : changed(amount, number);
    }

    /**
     * An effect is about to be given to a creature. Returns it lasting as long as its giver's number makes it, or null: not
     * given at all. The one the mod made is left alone, it may give it to others too. What works in an instant (a healing
     * potion's) has no length to change.
     */
    public static MobEffectInstance effect(LivingEntity on, MobEffectInstance given, Entity by) {
        if (on.level().isClientSide || given.getClass() != MobEffectInstance.class) return given;
        Change item = items(by, EFFECTS), number = onAnother(on, by, EFFECTS);
        if (item == null && number == null || given.getDuration() == 0) return given;
        int now = item == null ? given.getDuration() : lasting(given.getDuration(), item);
        if (number != null) now = lasting(now, number);
        if (now == 0) return null;
        if (now == given.getDuration() || given.getEffect().isInstantenous()) return given;
        MobEffectInstance e = new MobEffectInstance(given);
        ((MobEffectInstanceAccessor) e).divine$duration(now);
        return e;
    }

    /** A creature is about to be set on fire: for how many seconds, with the number of whoever does it for the effects they leave. */
    public static int fire(Entity on, int seconds) {
        if (seconds <= 0 || on.level().isClientSide || !(on instanceof LivingEntity)) return seconds;
        Change item = items(null, EFFECTS), number = onAnother(on, null, EFFECTS);
        if (item != null) seconds = burning(seconds, item);
        return number == null ? seconds : burning(seconds, number);
    }

    /**
     * A creature is healed: by how much, with the number of whoever's turn it is, itself nearly always, or of the item that does
     * it. The Wither's filling up before its fight is no healing: without it, it would begin at a third of its health
     * (Spawned.healthAfter).
     */
    static float healed(LivingEntity who, float amount) {
        if (who instanceof WitherBoss w && w.getInvulnerableTicks() > 0) return amount;
        Entity healer = doer(null);
        Change item = items(null, HEALING), number = healer == null ? null : carried(healer, HEALING);
        if (item != null) amount = changed(amount, item);
        return number == null ? amount : changed(amount, number);
    }

    /** Something is about to explode: how big, with the number of whoever is named, or whose turn it is. */
    public static float explosion(Entity source, DamageSource damage, float radius) {
        Entity who = doer(source != null ? source : damage != null ? named(damage) : null);
        Change number = who == null ? null : carried(who, EXPLOSION);
        return number == null ? radius : changed(radius, number);
    }

    // ------------------------------------------------------------------ the sums
    /** An amount with a number. Nothing stays nothing (a snowball's hit, a flinch); certain death stays a number the game can count with. */
    static float changed(float amount, Change number) {
        if (amount <= 0 || Float.isInfinite(amount) || Float.isNaN(amount)) return amount;
        return (float) Math.max(0, Math.min(Float.MAX_VALUE, number.of(amount)));
    }

    /**
     * How long something lasts, in ticks, with a number: "plus" is in seconds. What lasts still lasts a tick, unless nothing is
     * left of it; what never ends (below 0, as the game writes it) still doesn't, unless it is taken away altogether.
     */
    static int lasting(int ticks, Change number) {
        if (ticks == 0 || !number.adds() && number.amount() == 0) return 0;
        if (ticks < 0) return ticks;
        double now = number.adds() ? ticks + 20 * number.amount() : number.of(ticks);
        return now <= 0 ? 0 : (int) Math.max(1, Math.min(Integer.MAX_VALUE, Math.round(now)));
    }

    /** How long something burns, in whole seconds as the game counts it. */
    static int burning(int seconds, Change number) {
        if (seconds <= 0) return seconds;
        int ticks = lasting((int) Math.min(Integer.MAX_VALUE, seconds * 20L), number);
        return ticks == 0 ? 0 : Math.max(1, Math.round(ticks / 20F));
    }
}
