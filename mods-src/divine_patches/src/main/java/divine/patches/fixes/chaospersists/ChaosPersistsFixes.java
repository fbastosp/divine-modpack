package divine.patches.fixes.chaospersists;

import divine.patches.DivinePatches;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;

/**
 * Chaos Persists' fixes (docs/systems/patches.md): everything divine_patches knows about Chaos Persists is in this
 * folder. Its hook is in mixin/ (config divine/patches/fixes/chaospersists/mixins.json); it does nothing when Chaos
 * Persists isn't installed. Checked against Chaos Persists 0.9.2.
 */
@Mod.EventBusSubscriber(modid = DivinePatches.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ChaosPersistsFixes {
    /** A world stopping while Chaos Persists relights a chunk waits forever at "Saving world(s)" (D-046). */
    public static final String SAVING_WORLD = "chaospersists_saving_world_freeze";

    private ChaosPersistsFixes() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        DivinePatches.add(SAVING_WORLD, "Chaos Persists 0.9.2: a server or a single-player world that stops while it relights a chunk waits forever at "
                + "'Saving world(s)'. While stopping, that relight's last step (marking the chunk, sending it to players) is left out.");
    }
}
