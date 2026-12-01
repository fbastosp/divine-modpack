package divine.worldgen.mixin;

import divine.worldgen.ModScope;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every block put into the live world passes here: a left-out mod's block can't appear on its own (ModScope). */
@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin {
    @Inject(method = "setBlockState", at = @At("HEAD"), cancellable = true)
    private void divine$keepOut(BlockPos pos, BlockState state, boolean moved, CallbackInfoReturnable<BlockState> cir) {
        LevelChunk self = (LevelChunk) (Object) this;
        if (!self.getLevel().isClientSide() && !ModScope.mayPlace(self, pos, state)) cir.setReturnValue(null);
    }
}
