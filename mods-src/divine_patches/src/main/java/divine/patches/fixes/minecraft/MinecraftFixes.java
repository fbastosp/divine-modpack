package divine.patches.fixes.minecraft;

import divine.patches.DivinePatches;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;

/**
 * Minecraft's own fixes (docs/systems/patches.md): flaws of the game itself that we'd want gone even if our progression
 * didn't exist (D-081). Its hooks are in mixin/ (config divine/patches/fixes/minecraft/mixins.json). They go into the
 * game's own code, which doesn't change within 1.20.1, so unlike the hooks into other mods they must apply (C-19,
 * D-053): a hook that no longer fits stops the start, where our boot test sees it. Checked against Minecraft 1.20.1 on
 * Forge 47.4.28.
 */
@Mod.EventBusSubscriber(modid = DivinePatches.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MinecraftFixes {
    /** A structure search reads the disk, and makes an empty region file, at every spot it checks (MC-179688). */
    public static final String SEARCH_EMPTY_REGION_FILES = "minecraft_search_empty_region_files";

    private MinecraftFixes() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        DivinePatches.add(SEARCH_EMPTY_REGION_FILES, "Minecraft 1.20.1 (bug MC-179688): a structure search (/locate, explorer and treasure maps, "
                + "dolphins, compass mods) reads the disk at every spot it checks in land it doesn't know, and makes an empty region file where "
                + "there is none, so a search through land never made takes minutes and leaves thousands of empty files. The search now skips "
                + "the disk where no region file holds any land: nothing was ever saved there, and land made in this session is already known "
                + "to the search.");
    }
}
