package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.worldgen.BiomeShare;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A structure starts only where its place has one of its biomes, and asks the dimension's map for that place's biome:
 * it gets the answer the land is made from, by the dimension's biome shares (BiomeShare, D-060). So a structure never
 * starts in a biome the shares took out of that place, and can start where they put one of its biomes. The same for
 * the searches that try a structure at a spot (/locate, maps). A wrap of the one call; another mod's chains (C-17).
 * A world-generation thread, or the server's for a search.
 */
@Mixin(Structure.class)
public abstract class StructureMixin {
    @WrapOperation(method = "isValidBiome",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/BiomeSource;getNoiseBiome(IIILnet/minecraft/world/level/biome/Climate$Sampler;)Lnet/minecraft/core/Holder;"))
    private static Holder<Biome> divine$shares(BiomeSource map, int x, int y, int z, Climate.Sampler sampler, Operation<Holder<Biome>> original) {
        return BiomeShare.adjust(map, original.call(map, x, y, z, sampler), x, y, z, sampler);
    }
}
