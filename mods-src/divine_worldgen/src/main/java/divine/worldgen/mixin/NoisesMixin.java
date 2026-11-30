package divine.worldgen.mixin;

import divine.worldgen.Copies;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.Noises;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * A noise's random seed comes from its id. A copy's renamed noises (divine_worldgen:COPY/NS/PATH) are seeded by their
 * original id (NS:PATH), so a copy's terrain is exactly what its mods make from the copy's seed. The priority is
 * below the default so this runs first: mods that seed one noise like another by name (Tectonic seeds its
 * tectonic:parameter/* noises like vanilla's) still see the original names.
 */
@Mixin(value = Noises.class, priority = 500)
public abstract class NoisesMixin {
    @ModifyArg(method = "instantiate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/PositionalRandomFactory;fromHashOf(Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/util/RandomSource;"))
    private static ResourceLocation divine$seedByOriginalName(ResourceLocation name) {
        return Copies.originalId(name);
    }
}
