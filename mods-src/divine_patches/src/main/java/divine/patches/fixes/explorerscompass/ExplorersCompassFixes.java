package divine.patches.fixes.explorerscompass;

import divine.patches.DivinePatches;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;

/**
 * Explorer's Compass's fixes (docs/systems/patches.md, docs/mods/explorers-compass.md): everything divine_patches knows
 * about Explorer's Compass is in this folder. Its hooks are in mixin/ (config
 * divine/patches/fixes/explorerscompass/mixins.json); they do nothing when it isn't installed. Checked against
 * Explorer's Compass 1.4.0 (1.20.1-1.4.0-forge). (What makes its searches and its list follow the stages is a feature
 * of divine_worldgen, in its own folder there: D-050.)
 */
@Mod.EventBusSubscriber(modid = DivinePatches.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ExplorersCompassFixes {
    /** Its structure search runs in slices on the server thread, and makes land there at every likely spot. */
    public static final String SEARCH_OFF_THREAD = "explorerscompass_search_off_thread";

    private static volatile boolean logged;

    private ExplorersCompassFixes() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        DivinePatches.add(SEARCH_OFF_THREAD, "Explorer's Compass 1.4.0: its structure search runs on the server thread, a slice at the end of every "
                + "tick (all the tick's spare time, 10 ms at the least), and each likely spot's land is made there while the game waits. The "
                + "search now runs on a thread of our own, the same search step for step; what it writes into the compass is sent to the "
                + "server thread. It ends with the server, when another search starts, and when its compass is let go.");
    }

    /** Whether the fix is on (its switch, read at mod setup). */
    public static boolean searchOffThread() {
        return DivinePatches.on(SEARCH_OFF_THREAD);
    }

    /** Said once, the first time a search is handed over: the hook is in place (C-19). */
    public static void handedOver() {
        if (logged) return;
        logged = true;
        DivinePatches.LOG.info("divine_patches: Explorer's Compass searches on a thread of our own, off the server thread (explorerscompass_search_off_thread)");
    }
}
