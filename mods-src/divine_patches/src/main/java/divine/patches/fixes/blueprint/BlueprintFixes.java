package divine.patches.fixes.blueprint;

import divine.patches.DivinePatches;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;

/**
 * Blueprint's fixes (docs/systems/patches.md): everything divine_patches knows about Blueprint (the library behind
 * Atmospheric, Environmental and the other Abnormals biome mods) is in this folder. Its hook is in mixin/ (config
 * divine/patches/fixes/blueprint/mixins.json); it does nothing when Blueprint isn't installed. Checked against
 * Blueprint 7.1.3. (What makes the overworld copies work with Blueprint is a feature of divine_worldgen, in its own
 * folder there: D-030, D-050.)
 */
@Mod.EventBusSubscriber(modid = DivinePatches.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BlueprintFixes {
    /** A dimension's biome slices in an order that changes every time the game starts. */
    public static final String SLICE_ORDER = "blueprint_slice_order";

    private BlueprintFixes() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        DivinePatches.add(SLICE_ORDER, "Blueprint 7.1.3: a dimension's biome slices are walked in an order that changes every time the game starts, "
                + "so the same world lays out its slices' biomes differently after a restart and new land can meet old land at a seam. "
                + "The slices are put in a fixed order (by id) as soon as the biome source is made.");
    }
}
