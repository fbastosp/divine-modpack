package divine.worldgen.compat.tectonic.mixin;

import divine.worldgen.compat.tectonic.TectonicCompat;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** The other half of Tectonic's snow line (frozen oceans' patches of warmer water), put back the same way (BiomeMixin). */
@Mixin(targets = "net/minecraft/world/level/biome/Biome$TemperatureModifier$2")
public abstract class FrozenTemperatureMixin {
    @ModifyVariable(method = "modifyTemperature(Lnet/minecraft/core/BlockPos;F)F", at = @At("HEAD"), ordinal = 0, argsOnly = true)
    public BlockPos divine$snowLineBack(BlockPos pos) {
        int shift = TectonicCompat.snowShift();
        return shift == 0 ? pos : pos.below(shift);
    }
}
