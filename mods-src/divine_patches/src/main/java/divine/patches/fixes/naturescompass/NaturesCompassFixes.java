package divine.patches.fixes.naturescompass;

import divine.patches.DivinePatches;
import divine.patches.search.Compasses;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;

/**
 * Nature's Compass's fixes (docs/systems/patches.md, docs/mods/natures-compass.md): everything divine_patches knows about
 * Nature's Compass is in this folder. Its hooks are in mixin/ (config divine/patches/fixes/naturescompass/mixins.json);
 * they do nothing when it isn't installed. Checked against Nature's Compass 1.12.0 (1.20.1-1.12.0-forge). (What makes
 * its searches and its list follow our rules is a feature of divine_worldgen, in its own folder there: D-050.)
 */
@Mod.EventBusSubscriber(modid = DivinePatches.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class NaturesCompassFixes {
    /** Its biome search runs in slices on the server thread. */
    public static final String SEARCH_OFF_THREAD = "naturescompass_search_off_thread";
    /** It keeps one search for the whole server: a second player's search ends the first's. */
    public static final String OWN_SEARCH = "naturescompass_search_per_compass";
    /** A search the server ended (it stopped, the player left) is never begun again: the compass says "Searching" for good. */
    public static final String SEARCH_RESUMES = "naturescompass_search_resumes";
    /** It remembers x and z of what it found, not the dimension, and points at them anywhere. */
    public static final String FOUND_DIMENSION = "naturescompass_found_dimension";

    /** The compass's own states, as it writes them into its item (its CompassState). */
    public static final int STATE_INACTIVE = 0, STATE_SEARCHING = 1, STATE_FOUND = 2;

    private static volatile boolean logged, loggedOwn, loggedResumed;

    private NaturesCompassFixes() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        DivinePatches.add(SEARCH_OFF_THREAD, "Nature's Compass 1.12.0: its biome search runs on the server thread, a slice at the end of every tick "
                + "(all the tick's spare time, 10 ms at the least), asking the biome map at every 64 blocks out to its limit. The search now runs "
                + "on a thread of our own, the same search step for step (it reads the biome map as world generation does); what it writes "
                + "into the compass is sent to the server thread. It ends with the server, when another search starts, and when its compass "
                + "is let go.");
        DivinePatches.add(OWN_SEARCH, "Nature's Compass 1.12.0: the compass keeps one search for the whole server, so one player's search ends "
                + "another's, whose compass then says 'Searching' for good. Each compass now has a search of its own; a new search with a "
                + "compass ends only that compass's earlier one.");
        DivinePatches.add(SEARCH_RESUMES, "Nature's Compass 1.12.0: a search that ended with the server (or with its player leaving) is never begun "
                + "again, and the compass says 'Searching' until it is used again. When its player joins, a compass that says it is searching "
                + "now begins that search again, from where the player stands, at no cost in levels.");
        DivinePatches.add(FOUND_DIMENSION, "Nature's Compass 1.12.0: the compass remembers x and z of what it found but not the dimension, and "
                + "points at them in every dimension. It now notes the dimension its search began in; in another one its needle spins (as a "
                + "lodestone compass does there) and no coordinates or distance are shown, and it points again back in its own.");
    }

    /** Whether the fix is on (its switch, read at mod setup). */
    public static boolean searchOffThread() {
        return DivinePatches.on(SEARCH_OFF_THREAD);
    }

    public static boolean ownSearch() {
        return DivinePatches.on(OWN_SEARCH);
    }

    public static boolean searchResumes() {
        return DivinePatches.on(SEARCH_RESUMES);
    }

    public static boolean foundDimension() {
        return DivinePatches.on(FOUND_DIMENSION);
    }

    /** A search begins with this compass: what the two fixes that need it note in the compass (Compasses.begins). The server thread. */
    public static void begins(ItemStack compass, Level level, String nextOf) {
        if (searchResumes() || foundDimension()) Compasses.begins(compass, level, nextOf);
    }

    /** Whether the compass points at something found in another dimension than this one: there it points nowhere. Any thread. */
    public static boolean foundElsewhere(ItemStack compass, Level here) {
        if (!foundDimension()) return false;
        CompoundTag tag = compass.getTag();
        return tag != null && tag.getInt("State") == STATE_FOUND && Compasses.elsewhere(compass, here);
    }

    /** Said once, the first time a search is handed over: the hook is in place (C-19). */
    public static void handedOver() {
        if (logged) return;
        logged = true;
        DivinePatches.LOG.info("divine_patches: Nature's Compass searches on a thread of our own, off the server thread (naturescompass_search_off_thread)");
    }

    /** Said once, the first time a compass gets a search of its own (C-19). */
    public static void gotItsOwn() {
        if (loggedOwn) return;
        loggedOwn = true;
        DivinePatches.LOG.info("divine_patches: each Nature's Compass has a search of its own (naturescompass_search_per_compass)");
    }

    /** Said for the first search begun again; the others at debug. */
    public static void resumed(String player, String what) {
        if (loggedResumed) {
            DivinePatches.LOG.debug("divine_patches: Nature's Compass: {}'s search for {} begun again", player, what);
            return;
        }
        loggedResumed = true;
        DivinePatches.LOG.info("divine_patches: Nature's Compass: {}'s search for {} begun again as they joined (naturescompass_search_resumes)", player, what);
    }
}
