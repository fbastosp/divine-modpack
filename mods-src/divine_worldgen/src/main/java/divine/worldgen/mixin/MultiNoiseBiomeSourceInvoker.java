package divine.worldgen.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** A climate map's list of "this climate: this biome" entries, for the measure of a dimension's biome map (BiomeMap) and the folders that read it. */
@Mixin(MultiNoiseBiomeSource.class)
public interface MultiNoiseBiomeSourceInvoker {
    @Invoker("parameters")
    Climate.ParameterList<Holder<Biome>> divine$parameters();
}
