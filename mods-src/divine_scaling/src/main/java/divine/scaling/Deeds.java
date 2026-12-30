package divine.scaling;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.scaling.mixin.MobEffectInstanceAccessor;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.entity.PartEntity;

import java.util.UUID;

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
 * changed, through one hook each (mixin/LivingEntityMixin, EntityMixin, ServerLevelMixin).
 * <p>
 * The server's own thread only (here()): a player's game does the same things in its own world, and creatures are made on the
 * threads that make land too, where some give themselves an effect. Whose turn it is says nothing there.
 */
public final class Deeds {
    static final String DAMAGE = "damage", EFFECTS = "effects", HEALING = "healing", EXPLOSION = "explosion", POWER = "power", COOLDOWN = "cooldown";

    /** in the mark of a thing an item brought into the world: that item's numbers */
    private static final String ITEM = "item";
    /** in the mark of a thing a player brought: it goes by the player's number, the one in force as it lands */
    private static final String PLAYERS = "player";
    /** in the mark of anything brought into the world: the creature that brought it, by the game's own id */
    private static final String BY = "by";

    private Deeds() { }

    /** Whether this happens in a server's world, on the server's own thread. */
    static boolean here(Level level) { return level instanceof ServerLevel s && s.getServer().isSameThread(); }

    // ------------------------------------------------------------------ whose it is, and its number
    /** The number this creature or thing carries for one kind of deed, or null: as the mod made it. */
    static Change carried(Entity e, String deed) {
        if (e instanceof Player) return Players.deed(deed); // follows the stages, not the day they came
        CompoundTag data = e.getPersistentData();
        if (!data.contains(Spawned.MARK, Tag.TAG_COMPOUND)) return null;
        CompoundTag mark = data.getCompound(Spawned.MARK);
        return mark.contains(PLAYERS) ? Players.deed(deed) : Change.load(mark.getCompound(deed));
    }

    /** The number of the item that brought this thing into the world, or null. */
    private static Change itemsOwn(Entity thing, String deed) {
        if (thing == null || thing instanceof LivingEntity) return null;
        CompoundTag data = thing.getPersistentData();
        return data.contains(Spawned.MARK, Tag.TAG_COMPOUND) ? Change.load(data.getCompound(Spawned.MARK).getCompound(ITEM).getCompound(deed)) : null;
    }

    /**
     * The number of the item whose doing this is, or null: of the thing that touched ({@code thing}, an arrow), else of the item
     * whose code runs, else of the thing whose turn it is. {@code named}: who does it, as the game says. Another creature than the
     * item's user answers what the item did, with thorns or a poisoned skin: that is its own doing.
     */
    private static Change items(Entity thing, Entity named, String deed) {
        Change its = itemsOwn(thing, deed);
        if (its != null) return its;
        Entity whose = Turn.whose(); // an item's code runs in its user's turn, what it brought has its own
        if (named instanceof LivingEntity && whose != null && whose != named) {
            UUID user = whose instanceof LivingEntity ? whose.getUUID() : maker(whose);
            if (user != null && !user.equals(named.getUUID())) return null;
        }
        return Turn.item() != null ? Turn.item().get(deed) : itemsOwn(whose, deed);
    }

    /** The creature a thing in the world belongs to, by its id: who the game says owns it, else who brought it; or null. */
    private static UUID maker(Entity thing) {
        if (thing instanceof TraceableEntity t && t.getOwner() != null) return t.getOwner().getUUID();
        CompoundTag mark = thing.getPersistentData().getCompound(Spawned.MARK);
        return mark.hasUUID(BY) ? mark.getUUID(BY) : null;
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
        if (by instanceof Player && Players.speaks()) carries.putBoolean(PLAYERS, true);
        if (Turn.item() != null) { // an item's own code brings it: a bow's arrow, a thrown potion
            CompoundTag its = new CompoundTag();
            Turn.item().forEach((deed, number) -> its.put(deed, number.save()));
            carries.put(ITEM, its);
        } else if (Turn.whose() != null && Turn.whose() != by && !(Turn.whose() instanceof LivingEntity)) { // what an item's thing brings in turn: a thrown potion's cloud
            CompoundTag its = Turn.whose().getPersistentData().getCompound(Spawned.MARK).getCompound(ITEM);
            if (!its.isEmpty()) carries.put(ITEM, its.copy());
        }
        if (carries.isEmpty()) return;
        if (by instanceof LivingEntity) carries.putUUID(BY, by.getUUID()); // (what a thing brings has its maker's in the copy)
        thing.getPersistentData().put(Spawned.MARK, carries);
    }

    /** Whose doing it is that something happens: who is named, else whose turn it is, or null. */
    private static Entity doer(Entity named) {
        Entity who = named != null ? named : Turn.whose();
        return who instanceof PartEntity<?> part ? part.getParent() : who; // a dragon's wing
    }

    /** What a hit, or an explosion, names: whoever is behind it, else what touched (an arrow whose shooter is gone), or null. */
    private static Entity named(DamageSource source) { return source.getEntity() != null ? source.getEntity() : source.getDirectEntity(); }

    /**
     * The number for what is done to a creature by another; null for what it does to itself: poison, burning, a fall come in its
     * own turn, and what a thing of its own does to it is its own doing too (the ender pearl it threw).
     */
    private static Change onAnother(Entity on, Entity named, String deed) {
        Entity who = doer(named);
        if (who == null || who == on || !(who instanceof LivingEntity) && on.getUUID().equals(maker(who))) return null;
        return carried(who, deed);
    }

    // ------------------------------------------------------------------ as it happens
    /** A hit lands, after every other mod's say in it and before armour: what it comes to with its dealer's number. */
    static float hit(LivingEntity victim, DamageSource source, float amount) {
        Change item = items(source.getDirectEntity(), source.getEntity(), POWER), number = onAnother(victim, named(source), DAMAGE);
        if (item != null) amount = changed(amount, item);
        return number == null ? amount : changed(amount, number);
    }

    /**
     * An effect is about to be given to a creature. Returns it lasting as long as its giver's number makes it, or null: not
     * given at all. The one the mod made is left alone, it may give it to others too. What works in an instant (a healing
     * potion's) has no length to change.
     * <p>
     * Two are left as asked. A good one on a player that names nobody, in another's turn: what they wear or hold answers a blow
     * with it (a Totem of Undying). And one made from another as that one takes hold, for as long as it lasts: its length was
     * changed already.
     */
    public static MobEffectInstance effect(LivingEntity on, MobEffectInstance given, Entity by) {
        if (!here(on.level()) || given.getClass() != MobEffectInstance.class) return given;
        Change item = items(by, by, EFFECTS), number = by == null && on instanceof Player && given.getEffect().isBeneficial() ? null : onAnother(on, by, EFFECTS);
        if (item == null && number == null || given.getDuration() == 0 || given.getDuration() == taking) return given;
        int now = item == null ? given.getDuration() : lasting(given.getDuration(), item);
        if (number != null) now = lasting(now, number);
        if (now == 0) return null;
        if (now == given.getDuration() || given.getEffect().isInstantenous()) return given;
        MobEffectInstance e = new MobEffectInstance(given);
        ((MobEffectInstanceAccessor) e).divine$duration(now);
        return e;
    }

    /** how long the effect lasts that takes hold now, when its length was changed; else 0. Server thread. */
    private static int taking;

    /** Gives a creature an effect as effect() left it ({@code now}): the rest of the game's own step ({@code give}). */
    public static <R> R given(MobEffectInstance asked, MobEffectInstance now, Entity by, Operation<R> give) {
        if (now == asked) return give.call(now, by);
        int before = taking;
        taking = now.getDuration();
        try { return give.call(now, by); } finally { taking = before; }
    }

    /** A creature is about to be set on fire: for how many seconds, with the number of whoever does it for the effects they leave. */
    public static int fire(Entity on, int seconds) {
        if (seconds <= 0 || !(on instanceof LivingEntity) || !here(on.level())) return seconds;
        Change item = items(null, null, EFFECTS), number = onAnother(on, null, EFFECTS);
        if (item != null) seconds = burning(seconds, item);
        return number == null ? seconds : burning(seconds, number);
    }

    /**
     * A creature is healed: by how much, with the number of whoever's turn it is, itself nearly always, or of the item that does
     * it. A player healed in another's turn heals by what they wear or hold, not by who strikes them. The Wither's filling up
     * before its fight is no healing: without it, it would begin at a third of its health (Spawned.healthAfter).
     */
    static float healed(LivingEntity who, float amount) {
        if (who instanceof WitherBoss w && w.getInvulnerableTicks() > 0) return amount;
        Entity healer = doer(null);
        Change item = items(null, null, HEALING), number = healer == null || who instanceof Player && healer != who ? null : carried(healer, HEALING);
        if (item != null) amount = changed(amount, item);
        return number == null ? amount : changed(amount, number);
    }

    /** Something is about to explode: how big, with the number of whoever is named, or whose turn it is. */
    public static float explosion(ServerLevel in, Entity source, DamageSource damage, float radius) {
        if (!here(in)) return radius;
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
