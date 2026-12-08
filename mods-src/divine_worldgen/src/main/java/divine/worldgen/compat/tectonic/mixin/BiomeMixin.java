package divine.worldgen.compat.tectonic.mixin;

import divine.worldgen.compat.tectonic.TectonicCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The snow line where Tectonic is left out (TectonicCompat): Tectonic asks for the temperature 128 blocks lower than
 * the block, so there the question is moved back up by as much. The game remembers recent answers per block without
 * the dimension, so where the line is moved the answer is worked out afresh instead of remembered.
 */
@Mixin(Biome.class)
public abstract class BiomeMixin {
    @Shadow
    private float getHeightAdjustedTemperature(BlockPos pos) { throw new AssertionError(); }

    @Inject(method = "getTemperature", at = @At("HEAD"), cancellable = true)
    private void divine$noSharedMemory(BlockPos pos, CallbackInfoReturnable<Float> cir) {
        if (TectonicCompat.snowShift() != 0) cir.setReturnValue(this.getHeightAdjustedTemperature(pos));
    }

    @ModifyVariable(method = "getHeightAdjustedTemperature", at = @At("HEAD"), ordinal = 0, argsOnly = true)
    private BlockPos divine$snowLineBack(BlockPos pos) {
        int shift = TectonicCompat.snowShift();
        return shift == 0 ? pos : pos.above(shift);
    }
}
