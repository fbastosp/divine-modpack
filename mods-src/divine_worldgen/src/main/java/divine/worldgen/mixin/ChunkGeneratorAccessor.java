package divine.worldgen.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A chunk generator reads each biome's features and carvers through one function, and orders all features once from
 * it. An overworld copy replaces both, so its decorations come from pristine vanilla plus its allowed mods (Copies).
 */
@Mixin(ChunkGenerator.class)
public interface ChunkGeneratorAccessor {
    @Mutable
    @Accessor("generationSettingsGetter")
    void divine$setGenerationSettingsGetter(Function<Holder<Biome>, BiomeGenerationSettings> getter);

    @Mutable
    @Accessor("featuresPerStep")
    void divine$setFeaturesPerStep(Supplier<List<FeatureSorter.StepFeatureData>> featuresPerStep);
}
