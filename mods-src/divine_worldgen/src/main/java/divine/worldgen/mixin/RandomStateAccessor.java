package divine.worldgen.mixin;

import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * A dimension's noise functions (the climate reading built from them: ClimateSamplerAccessor), set once when the dimension is loaded and
 * before any of its land is made (ClimateScale: wider or narrower climate zones, biome rates D-058, D-059).
 */
@Mixin(RandomState.class)
public interface RandomStateAccessor {
    @Accessor("router") @Mutable
    void divine$setRouter(NoiseRouter router);
}
