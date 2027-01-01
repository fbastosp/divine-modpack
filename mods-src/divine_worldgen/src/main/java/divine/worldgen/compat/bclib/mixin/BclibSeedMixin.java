package divine.worldgen.compat.bclib.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import divine.worldgen.compat.bclib.BclibCompat;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * BCLib turns the seed of every decoration, in every dimension, so each lands in another place than without it. Where all
 * its mods are left out, the seed is the game's own again (BclibCompat.decorationSeed). The priority puts this after
 * BCLib's own change of the same number (its ChunkGeneratorMixin, at the usual 1000). World generation threads.
 * Checked against BCLib 3.0.14.
 */
@Mixin(value = ChunkGenerator.class, priority = 1500)
public abstract class BclibSeedMixin {
    @ModifyArg(method = "applyBiomeDecoration", index = 0, require = 0, expect = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/WorldgenRandom;setFeatureSeed(JII)V"))
    private long divine$theGamesOwnSeed(long seed, @Local(ordinal = 0) long own) { return BclibCompat.decorationSeed(seed, own); }
}
