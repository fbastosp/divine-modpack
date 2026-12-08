package divine.worldgen.compat.betterjungletemples;

import divine.worldgen.DivineWorldgen;
import divine.worldgen.VanillaStructures;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;

/**
 * YUNG's Better Jungle Temples switches vanilla's jungle temples off in code, in every dimension, to place its own instead. Where it is left out (a
 * copy that doesn't allow it, or the main overworld when its blacklist names it), vanilla's are placed as vanilla
 * places them (VanillaStructures). Everything divine_worldgen has for YUNG's Better Jungle Temples is in this folder (D-050). Declared when
 * it is installed. Checked against 2.0.5 (1.20 Forge).
 */
@Mod.EventBusSubscriber(modid = DivineWorldgen.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BetterJungleTemplesCompat {
    static final String MOD = "betterjungletemples";

    private BetterJungleTemplesCompat() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        if (ModList.get().isLoaded(MOD)) VanillaStructures.switchedOff(MOD, StructureType.JUNGLE_TEMPLE);
    }
}
