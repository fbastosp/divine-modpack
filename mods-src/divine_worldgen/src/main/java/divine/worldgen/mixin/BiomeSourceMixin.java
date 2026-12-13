package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.worldgen.BiomeShare;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The game's searches over a dimension's biome map (/locate biome and what else looks for the nearest biome, the
 * biomes within reach of a place, the ring of strongholds): each asks the map for a place's biome, and gets the answer
 * the land is made from, by the dimension's biome shares (BiomeShare, D-060). So a biome the shares took out of a
 * place isn't found there. The map's own answer is wrapped where these three methods ask for it; the map isn't
 * touched, and another mod's wrap chains (C-17). Any thread that searches (the server's, a world-generation thread).
 */
@Mixin(BiomeSource.class)
public abstract class BiomeSourceMixin {
    @WrapOperation(method = {"getBiomesWithin", "findClosestBiome3d",
            "findBiomeHorizontal(IIIIILjava/util/function/Predicate;Lnet/minecraft/util/RandomSource;ZLnet/minecraft/world/level/biome/Climate$Sampler;)Lcom/mojang/datafixers/util/Pair;"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/BiomeSource;getNoiseBiome(IIILnet/minecraft/world/level/biome/Climate$Sampler;)Lnet/minecraft/core/Holder;"))
    private Holder<Biome> divine$shares(BiomeSource map, int x, int y, int z, Climate.Sampler sampler, Operation<Holder<Biome>> original) {
        return BiomeShare.adjust(map, original.call(map, x, y, z, sampler), x, y, z, sampler);
    }
}
