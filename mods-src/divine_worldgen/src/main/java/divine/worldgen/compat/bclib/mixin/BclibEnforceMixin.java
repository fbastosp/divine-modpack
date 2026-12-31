package divine.worldgen.compat.bclib.mixin;

import divine.worldgen.compat.bclib.BclibCompat;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * As a world loads, BCLib puts its own generator in the Nether whatever the world says. Where the normal Nether leaves out
 * every mod that map is for, it is left as it is (BclibCompat.mayTakeOver, D-112). Server thread. Checked against BCLib 3.0.14.
 */
@Pseudo
@Mixin(targets = "org.betterx.bclib.api.v2.generator.BCLChunkGenerator", remap = false)
public abstract class BclibEnforceMixin {
    @Inject(method = "enforceGeneratorInWorldGenSettings", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$leaveTheNether(RegistryAccess access, ResourceKey<?> stem, ResourceKey<?> type, ChunkGenerator loaded, Registry<?> dimensions, CallbackInfoReturnable<Registry<?>> cir) {
        if (!BclibCompat.mayTakeOver(stem)) cir.setReturnValue(dimensions);
    }
}
