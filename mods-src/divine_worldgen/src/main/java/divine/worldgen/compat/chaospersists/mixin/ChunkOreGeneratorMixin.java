package divine.worldgen.compat.chaospersists.mixin;

import divine.worldgen.compat.chaospersists.Generator;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Chaos Persists places the Nether's ores (lava foam, ruby) inside generateNether, vein by vein, through its ore
 * placer. While a pass of generateNether is under way and its ores have fewer runs in this chunk than the pass
 * (Generator), the vein is left out; anywhere else the placer works as the mod makes it.
 */
@Pseudo
@Mixin(targets = "com.astryxion.chaospersists.world.ore.ChunkOreGenerator", remap = false)
public abstract class ChunkOreGeneratorMixin {
    @Inject(method = "generateBlockOre(Lnet/minecraft/world/level/Level;Lnet/minecraft/util/RandomSource;IIILnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/world/level/block/Block;ILnet/minecraft/world/level/block/Block;)Z",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$netherVein(Level level, RandomSource random, int x, int y, int z, LevelChunk chunk, Block block, int size, Block replaces, CallbackInfoReturnable<Boolean> cir) {
        if (Generator.netherVeinOff()) cir.setReturnValue(false);
    }
}
