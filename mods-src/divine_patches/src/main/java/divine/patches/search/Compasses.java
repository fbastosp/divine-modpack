package divine.patches.search;

import divine.patches.DivinePatches;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * What the fixes for a searching compass share (D-084; docs/systems/patches.md). A compass mod of the kind we know
 * (Explorer's Compass, Nature's Compass) keeps one search for its whole item, so for every compass of every player on
 * the server; it remembers only x and z of what it found; and it never looks again at a search the server ended. This
 * class names no mod: a mod's folder (fixes/MOD) hooks its compass's item and uses what is here.
 * <ul>
 * <li><b>A search of its own for each compass</b> (own, setOwn, forgetOwn): the mod's "my one search" kept per compass
 * instead, so one player's search doesn't end another's. Held only while the server runs (C-08), one entry per compass
 * that searched and hasn't finished; a compass that no longer exists, or whose player left, has none (C-26).</li>
 * <li><b>Notes in the compass</b> (begins): the dimension its search began in, which is the dimension of what it then
 * finds, and whether the search was a "search for next" (with what it was the next of). They are entries of ours in the
 * compass's own data, saved and sent to the client with it.</li>
 * <li><b>Found elsewhere</b> (elsewhere): whether what a compass found is in another dimension than this one. The mod
 * points at the x and z anywhere; its folder's client hooks ask here.</li>
 * <li><b>A search begun again</b> (Resumable): when a player joins, each compass they carry is asked to begin again
 * the search it says is running, which ended with the server or with the player's leaving.</li>
 * </ul>
 * Threads: the server thread, except elsewhere (the client's render thread reads a compass's data there).
 */
@Mod.EventBusSubscriber(modid = DivinePatches.MOD_ID)
public final class Compasses {
    /** In a compass's data: the dimension its search began in (an id, "minecraft:the_nether"). */
    public static final String DIMENSION = "DivineDimension";
    /** In a compass's data: its running search is a "search for next". */
    public static final String NEXT = "DivineNext";
    /** In a compass's data: what the compass named as found when that "search for next" began. */
    public static final String NEXT_OF = "DivineNextOf";

    /** Each compass's own search, as its mod keeps one (the mod's own object for it). The server thread. */
    private static final Map<ItemStack, Object> OWN = new IdentityHashMap<>();

    private Compasses() { }

    /**
     * A compass's item that can begin again the search its data says is running. A mod's folder puts this on the
     * compass's item class with a hook; the item decides by its own switch and its own data.
     */
    public interface Resumable {
        /** Called on the server thread when the player carrying this compass has joined. */
        void divine$resume(ServerPlayer player, ItemStack compass);
    }

    /** This compass's own search, or null when it has none yet. The server thread. */
    public static Object own(ItemStack compass) {
        return OWN.get(compass);
    }

    /**
     * This compass's own search from now on. The server thread. Searches kept for compasses that no longer exist (the
     * item moved or dropped: the game empties the old item object and makes another) go at the same time (C-26).
     */
    public static void setOwn(ItemStack compass, Object search) {
        OWN.keySet().removeIf(ItemStack::isEmpty);
        OWN.put(compass, search);
    }

    /** The compass's search is over: nothing is kept for it. The server thread. */
    public static void forgetOwn(ItemStack compass) {
        OWN.remove(compass);
    }

    /**
     * A compass begins a search in this dimension: noted in its data, with whether it is a "search for next" and of
     * what (null: a search from the list). The server thread.
     */
    public static void begins(ItemStack compass, Level level, String nextOf) {
        if (compass.isEmpty()) return;
        CompoundTag tag = compass.getOrCreateTag();
        tag.putString(DIMENSION, level.dimension().location().toString());
        if (nextOf == null) {
            tag.remove(NEXT);
            tag.remove(NEXT_OF);
        } else {
            tag.putBoolean(NEXT, true);
            tag.putString(NEXT_OF, nextOf);
        }
    }

    /**
     * Whether the compass's search belongs to another dimension than this one. False for a compass without the note
     * (one that searched before this fix, or with the fix off): it behaves as its mod wrote it. Any thread (it reads).
     */
    public static boolean elsewhere(ItemStack compass, Level here) {
        CompoundTag tag = compass.getTag();
        if (tag == null || here == null) return false;
        String dimension = tag.getString(DIMENSION);
        return !dimension.isEmpty() && !dimension.equals(here.dimension().location().toString());
    }

    /** A player has joined: each compass they carry may begin its search again. One compass failing doesn't stop the next (C-31). */
    @SubscribeEvent
    public static void joined(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer player)) return;
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty() || !(stack.getItem() instanceof Resumable compass)) continue;
            try {
                compass.divine$resume(player, stack);
            } catch (RuntimeException | LinkageError error) {
                DivinePatches.LOG.error("divine_patches: a compass ({}) could not begin its search again when {} joined; it is left as it was",
                        stack.getItem(), player.getGameProfile().getName(), error);
            }
        }
    }

    /**
     * A player has left: the searches of the compasses they carry end with their leaving (SearchThread), and nothing
     * is kept for those compasses; when the player joins again the game makes new item objects for them (C-26).
     */
    @SubscribeEvent
    public static void left(PlayerEvent.PlayerLoggedOutEvent e) {
        if (OWN.isEmpty() || !(e.getEntity() instanceof ServerPlayer player)) return;
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) OWN.remove(inventory.getItem(slot));
    }

    /** The server has stopped: its compasses' searches are gone with it (C-08). */
    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        OWN.clear();
    }
}
