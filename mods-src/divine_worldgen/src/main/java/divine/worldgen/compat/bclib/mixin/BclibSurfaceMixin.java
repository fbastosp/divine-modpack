package divine.worldgen.compat.bclib.mixin;

import divine.worldgen.compat.bclib.BclibCompat;
import net.minecraft.resources.ResourceKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * BCLib lays its biomes' ground rules into each dimension that uses its generator: in the Nether, by its name, between the
 * rules for the bedrock below and above, elsewhere before everything. A copy of the Nether is treated as the Nether, so
 * its bedrock and ground come out as there (D-112). Changes only which dimension the method is told; another mod changing
 * the same chains (C-17). Server thread, while a world loads. Checked against BCLib 3.0.14.
 */
@Pseudo
@Mixin(targets = "org.betterx.worlds.together.surfaceRules.SurfaceRuleUtil", remap = false)
public abstract class BclibSurfaceMixin {
    @ModifyVariable(method = "injectSurfaceRules", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false, require = 0, expect = 1)
    private static ResourceKey<?> divine$copyAsItsOriginal(ResourceKey<?> dimension) { return BclibCompat.asOriginal(dimension); }
}
