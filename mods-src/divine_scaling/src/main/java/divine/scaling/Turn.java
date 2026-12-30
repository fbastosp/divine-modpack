package divine.scaling;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.Map;

/**
 * Whose turn it is. The game gives every creature, projectile and thing in the world its turn, 20 times a second, one after
 * another. What happens in a turn is nearly always its doing, also when the mod's code doesn't say whose: a boss's ice
 * breath that hurts "by magic", a spell's lightning (docs/systems/scaling.md, section 5: the one idea that makes it general).
 * <p>
 * Noted by one hook around the game's own turn (mixin/ServerLevelMixin), and undone at its end whatever happens in it (C-06).
 * Server thread only, writing and reading (Deeds.here): a client's creatures have turns of their own and note nothing. A player's own doings mostly don't come
 * in a turn (the game runs them as the player's messages arrive): nobody's turn it is then, but for what their item does (item()).
 * <p>
 * And which item's doing it is (D-110): while the game runs an item's own code, because somebody uses it, hits with it, holds or
 * wears it, what happens is that item's (mixin/ItemDoingMixin and its neighbours), in the turn of whoever uses it.
 */
public final class Turn {
    private static Entity whose;

    private Turn() { }

    /** A turn begins. Returns whose it was before (a rider's comes inside its mount's), for ends(). */
    public static Entity begins(Entity e) {
        Entity before = whose;
        whose = e;
        return before;
    }

    public static void ends(Entity before) { whose = before; }

    /**
     * A creature sees to where whoever it carries sits. The game has that done in the rider's turn, but it is the carrier's doing:
     * a boss that holds what it has caught burns it there, and drinks from it (Cataclysm's Ignis).
     */
    public static void carries(Entity carrier, Entity rider, Operation<Void> code) {
        if (!Deeds.here(carrier.level())) { code.call(rider); return; }
        Entity before = begins(carrier);
        try { code.call(rider); } finally { ends(before); }
    }

    /** Whose turn it is now, or null. */
    static Entity whose() { return whose; }

    // ------------------------------------------------------------------ an item's doing
    /** what the design says of the item whose own code the game runs now, by kind of deed; or null */
    private static Map<String, Change> item;

    /**
     * Runs an item's own code ({@code code}, with {@code args}) for whoever uses it: what happens in it is that item's doing and
     * theirs, also when nobody is named. An item the design says nothing of leaves the one noted before, whose code may have led
     * here. Undone at its end whatever happens in it (C-06). A player's own game notes nothing. {@code user}: null when nobody does.
     */
    public static <R> R item(ItemStack stack, Level level, Entity user, Operation<R> code, Object... args) {
        if (level.isClientSide) return code.call(args);
        Map<String, Change> itemBefore = item, its = Items.deeds(stack.getItem());
        Entity whoseBefore = whose;
        if (its != null) item = its;
        if (user != null) whose = user;
        try { return code.call(args); } finally { item = itemBefore; whose = whoseBefore; }
    }

    /** What the design says of the item whose doing this is, or null. */
    static Map<String, Change> item() { return item; }
}
