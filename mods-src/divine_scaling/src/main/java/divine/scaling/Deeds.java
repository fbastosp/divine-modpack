package divine.scaling;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.entity.PartEntity;

/**
 * What a mob does, as strong as the design says (D-106): one number is changed, once, as it passes through the game. The
 * number is the one the mob spawned with (a player's is the one in force: Players); it carries it in the game's own saved data, under the same mark (Spawned.MARK),
 * and hands it to what it brings into the world, so that an arrow is as strong as its shooter was, also when the shooter is
 * gone. docs/systems/scaling.md, section 4.2.
 * <p>
 * Built so far: damage, of plain hits, projectiles, spells, breath and explosions. Not through the damage stat: half of the
 * places where the mods' creatures hurt another don't follow it. Server thread.
 */
final class Deeds {
    static final String DAMAGE = "damage";

    private Deeds() { }

    /** The number this creature or thing carries for one kind of deed, or null: as the mod made it. */
    static Change carried(Entity e, String deed) {
        if (e instanceof Player) return Players.deed(deed); // follows the stages, not the day they came
        CompoundTag data = e.getPersistentData();
        if (!data.contains(Spawned.MARK, Tag.TAG_COMPOUND)) return null;
        return Change.load(data.getCompound(Spawned.MARK).getCompound(deed));
    }

    /**
     * Something joins the world for the first time: what a mob brings carries the mob's numbers. By whose it says it is, or
     * else by whose turn it is. A creature doesn't: it follows its own line of the design (Spawned).
     */
    static void brought(Entity thing) {
        if (thing instanceof LivingEntity || thing instanceof ItemEntity || thing instanceof ExperienceOrb) return;
        Entity by = thing instanceof TraceableEntity t ? t.getOwner() : null;
        if (by == null) by = Turn.whose();
        if (by == null || by == thing) return;
        CompoundTag data = by.getPersistentData();
        if (data.contains(Spawned.MARK, Tag.TAG_COMPOUND) && !data.getCompound(Spawned.MARK).isEmpty())
            thing.getPersistentData().put(Spawned.MARK, data.getCompound(Spawned.MARK).copy());
    }

    /** A hit lands, after every other mod's say in it and before armour: what it comes to with its dealer's number. */
    static float hit(LivingEntity victim, DamageSource source, float amount) {
        Entity dealer = dealer(victim, source);
        Change number = dealer == null ? null : carried(dealer, DAMAGE);
        return number == null ? amount : changed(amount, number);
    }

    /** A hit of nothing stays nothing (a snowball, a flinch); certain death stays a number the game can count with. */
    static float changed(float amount, Change number) {
        if (amount <= 0 || Float.isInfinite(amount) || Float.isNaN(amount)) return amount;
        return (float) Math.max(0, Math.min(Float.MAX_VALUE, number.of(amount)));
    }

    /**
     * Who dealt a hit: whoever the hit names as behind it, else what it names as having touched (an arrow whose shooter is
     * gone), else whose turn it is. Null for what a creature does to itself (poison, burning, a fall come in its own turn).
     */
    static Entity dealer(LivingEntity victim, DamageSource source) {
        Entity who = source.getEntity();
        if (who == null) who = source.getDirectEntity();
        if (who == null) who = Turn.whose();
        if (who instanceof PartEntity<?> part) who = part.getParent(); // a dragon's wing
        return who == victim ? null : who;
    }
}
