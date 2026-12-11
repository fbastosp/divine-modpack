package divine.worldgen.mixin;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The two readings of a dimension's climate that say how wide its zones are, set once when the dimension is loaded and
 * before any of its land is made (ClimateScale: biome rates D-058, D-059).
 * <p>
 * Set in the reading the dimension already has, never in a new one built in its place: other mods keep things of their
 * own in that object (found on the large pack: one keeps the world's seed there, and a new object without it stopped
 * the first chunk from being made).
 */
@Mixin(Climate.Sampler.class)
public interface ClimateSamplerAccessor {
    @Accessor("temperature") @Mutable
    void divine$setTemperature(DensityFunction temperature);

    @Accessor("humidity") @Mutable
    void divine$setHumidity(DensityFunction humidity);
}
