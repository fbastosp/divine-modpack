package divine.worldgen.mixin;

import divine.worldgen.BiomeShare;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Where a new chunk's biomes are filled in, whatever generator and map the dimension has: the question "which biome is
 * here" is answered by the dimension's biome shares (BiomeShare, D-060). Only the question is wrapped; the dimension's
 * map stays the object it is. A world-generation thread; a hook that changes its argument, so another mod's chains
 * (C-17).
 */
@Mixin(ChunkAccess.class)
public abstract class ChunkAccessMixin {
    @Shadow @Final protected LevelHeightAccessor levelHeightAccessor;

    @ModifyVariable(method = "fillBiomesFromNoise", at = @At("HEAD"), argsOnly = true)
    private BiomeResolver divine$shares(BiomeResolver resolver) {
        return levelHeightAccessor instanceof ServerLevel level ? BiomeShare.forChunk(level, resolver) : resolver;
    }
}
