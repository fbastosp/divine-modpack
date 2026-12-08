package divine.worldgen.compat.bettermineshafts;

import divine.worldgen.DivineWorldgen;
import divine.worldgen.VanillaStructures;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;

/**
 * YUNG's Better Mineshafts switches vanilla's mineshafts off in code, in every dimension, to place its own instead. Where it is left out (a
 * copy that doesn't allow it, or the main overworld when its blacklist names it), vanilla's are placed as vanilla
 * places them (VanillaStructures). Everything divine_worldgen has for YUNG's Better Mineshafts is in this folder (D-050). Declared when
 * it is installed. Checked against 4.0.4 (1.20 Forge).
 */
@Mod.EventBusSubscriber(modid = DivineWorldgen.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BetterMineshaftsCompat {
    static final String MOD = "bettermineshafts";

    private BetterMineshaftsCompat() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        if (ModList.get().isLoaded(MOD)) VanillaStructures.switchedOff(MOD, StructureType.MINESHAFT);
    }
}
