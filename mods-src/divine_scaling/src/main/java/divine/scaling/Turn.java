package divine.scaling;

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
 * Server thread only: a client's creatures have turns of their own and note nothing. A player's own doings mostly don't come
 * in a turn (the game runs them as the player's messages arrive), so nobody's turn it is then.
 * <p>
 * And which item's doing it is (D-110): while the game runs an item's own code, because somebody uses it, hits with it, holds or
 * wears it, what happens is that item's (mixin/ItemStackMixin and its neighbours). Only for items whose doings the design says
 * something of; the others leave what was noted as it was.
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

    /** Whose turn it is now, or null. */
    static Entity whose() { return whose; }

    // ------------------------------------------------------------------ an item's doing
    /** what the design says of the item whose own code the game runs now, by kind of deed; or null */
    private static Map<String, Change> item;

    /** The game begins to run an item's own code. Returns what was noted before, for itemEnds(). A player's own game notes nothing. */
    public static Map<String, Change> itemBegins(ItemStack stack, Level level) {
        if (level.isClientSide) return null;
        Map<String, Change> before = item, its = Items.deeds(stack.getItem());
        if (its != null) item = its;
        return before;
    }

    public static void itemEnds(Map<String, Change> before, Level level) { if (!level.isClientSide) item = before; }

    /** What the design says of the item whose doing this is, or null. */
    static Map<String, Change> item() { return item; }
}
