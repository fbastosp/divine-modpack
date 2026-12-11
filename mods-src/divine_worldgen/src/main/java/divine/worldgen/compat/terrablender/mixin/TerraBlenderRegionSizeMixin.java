package divine.worldgen.compat.terrablender.mixin;

import divine.worldgen.compat.terrablender.TerraBlenderCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * How large TerraBlender's region cells are: it doubles them 4 times and then "region size" times more (its settings
 * file: one number for every overworld-type dimension, one for the Nether). The second number is answered from the
 * world's record of its biome values for the dimension being set up (biome rates, D-058, D-059). An argument adjusted,
 * so another mod's hook here chains (D-052). Server thread, while the levels are made. Checked against TerraBlender
 * 3.0.1.10 (LayeredNoiseUtil.uniqueness: its second call of zoom).
 */
@Pseudo
@Mixin(targets = "terrablender.worldgen.noise.LayeredNoiseUtil", remap = false)
public abstract class TerraBlenderRegionSizeMixin {
    @ModifyArg(method = "uniqueness", remap = false, require = 0, expect = 1, index = 3,
            at = @At(value = "INVOKE", ordinal = 1, remap = false,
                    target = "Lterrablender/worldgen/noise/LayeredNoiseUtil;zoom(JLterrablender/worldgen/noise/AreaTransformer1;Lterrablender/worldgen/noise/AreaFactory;ILjava/util/function/LongFunction;)Lterrablender/worldgen/noise/AreaFactory;"))
    private static int divine$recordedSize(int pack) {
        return TerraBlenderCompat.regionSize(pack);
    }
}
