package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.util.Pair;
import divine.worldgen.BiomeShare;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Predicate;

/**
 * The game's searches over a dimension's biome map (/locate biome and what else looks for the nearest biome, the
 * biomes within reach of a place, the ring of strongholds): each asks the map for a place's biome, and gets the answer
 * the land is made from, by the dimension's biome shares (BiomeShare, D-060). So a biome the shares took out of a
 * place isn't found there. The map's own answer is wrapped where these three methods ask for it; the map isn't
 * touched, and another mod's wrap chains (C-17). Any thread that searches (the server's, a world-generation thread).
 * <p>
 * A search for biomes the shares leave nowhere at all is answered "nothing" at once: the game would ask every place
 * out to its limit, each answer worked out through the shares, and hold the server for minutes (measured: more than
 * two, for one /locate biome). The whole method is wrapped, so another mod's wrap chains, and with no shares the
 * search is vanilla's, untouched (D-032).
 */
@Mixin(BiomeSource.class)
public abstract class BiomeSourceMixin {
    @WrapOperation(method = {"getBiomesWithin", "findClosestBiome3d",
            "findBiomeHorizontal(IIIIILjava/util/function/Predicate;Lnet/minecraft/util/RandomSource;ZLnet/minecraft/world/level/biome/Climate$Sampler;)Lcom/mojang/datafixers/util/Pair;"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/BiomeSource;getNoiseBiome(IIILnet/minecraft/world/level/biome/Climate$Sampler;)Lnet/minecraft/core/Holder;"))
    private Holder<Biome> divine$shares(BiomeSource map, int x, int y, int z, Climate.Sampler sampler, Operation<Holder<Biome>> original) {
        return BiomeShare.adjust(map, original.call(map, x, y, z, sampler), x, y, z, sampler);
    }

    @WrapMethod(method = "findClosestBiome3d")
    private Pair<BlockPos, Holder<Biome>> divine$nothingLeft3d(BlockPos pos, int radius, int horizontalStep, int verticalStep, Predicate<Holder<Biome>> wanted,
                                                              Climate.Sampler sampler, LevelReader level, Operation<Pair<BlockPos, Holder<Biome>>> original) {
        if (BiomeShare.any() && BiomeShare.nothingToFind(wanted, sampler)) return null;
        return original.call(pos, radius, horizontalStep, verticalStep, wanted, sampler, level);
    }

    @WrapMethod(method = "findBiomeHorizontal(IIIIILjava/util/function/Predicate;Lnet/minecraft/util/RandomSource;ZLnet/minecraft/world/level/biome/Climate$Sampler;)Lcom/mojang/datafixers/util/Pair;")
    private Pair<BlockPos, Holder<Biome>> divine$nothingLeft(int x, int y, int z, int radius, int step, Predicate<Holder<Biome>> wanted, RandomSource random, boolean findClosest,
                                                            Climate.Sampler sampler, Operation<Pair<BlockPos, Holder<Biome>>> original) {
        if (BiomeShare.any() && BiomeShare.nothingToFind(wanted, sampler)) return null;
        return original.call(x, y, z, radius, step, wanted, random, findClosest, sampler);
    }
}
