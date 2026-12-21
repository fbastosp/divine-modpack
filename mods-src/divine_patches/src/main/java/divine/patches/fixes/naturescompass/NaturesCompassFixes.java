package divine.patches.fixes.naturescompass;

import divine.patches.DivinePatches;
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

    private static volatile boolean logged;

    private NaturesCompassFixes() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        DivinePatches.add(SEARCH_OFF_THREAD, "Nature's Compass 1.12.0: its biome search runs on the server thread, a slice at the end of every tick "
                + "(all the tick's spare time, 10 ms at the least), asking the biome map at every 64 blocks out to its limit. The search now runs "
                + "on a thread of our own, the same search step for step (it reads the biome map as world generation does); what it writes "
                + "into the compass is sent to the server thread. It ends with the server, when another search starts, and when its compass "
                + "is let go.");
    }

    /** Whether the fix is on (its switch, read at mod setup). */
    public static boolean searchOffThread() {
        return DivinePatches.on(SEARCH_OFF_THREAD);
    }

    /** Said once, the first time a search is handed over: the hook is in place (C-19). */
    public static void handedOver() {
        if (logged) return;
        logged = true;
        DivinePatches.LOG.info("divine_patches: Nature's Compass searches on a thread of our own, off the server thread (naturescompass_search_off_thread)");
    }
}
