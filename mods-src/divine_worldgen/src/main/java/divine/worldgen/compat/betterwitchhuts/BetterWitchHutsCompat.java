package divine.worldgen.compat.betterwitchhuts;

import divine.worldgen.DivineWorldgen;
import divine.worldgen.VanillaStructures;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;

/**
 * YUNG's Better Witch Huts switches vanilla's witch huts off in code, in every dimension, to place its own instead. Where it is left out (a
 * copy that doesn't allow it, or the main overworld when its blacklist names it), vanilla's are placed as vanilla
 * places them (VanillaStructures). Everything divine_worldgen has for YUNG's Better Witch Huts is in this folder (D-050). Declared when
 * it is installed. Checked against 3.0.3 (1.20 Forge).
 */
@Mod.EventBusSubscriber(modid = DivineWorldgen.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BetterWitchHutsCompat {
    static final String MOD = "betterwitchhuts";

    private BetterWitchHutsCompat() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        if (ModList.get().isLoaded(MOD)) VanillaStructures.switchedOff(MOD, StructureType.SWAMP_HUT);
    }
}
