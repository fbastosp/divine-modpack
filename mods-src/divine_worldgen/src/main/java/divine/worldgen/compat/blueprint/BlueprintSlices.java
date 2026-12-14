package divine.worldgen.compat.blueprint;

/**
 * Blueprint's biome map of a dimension, as the measure and the biome values read it (mixin/BlueprintSliceValuesMixin
 * adds this to it).
 */
public interface BlueprintSlices {
    /** The slice Blueprint's weighted draw gives the cell this point is in, before the climate decides whether its biome fits there. */
    String divine$drawnSlice(int quartX, int quartZ);

    /** The dimension's own map, which Blueprint's is laid over. */
    net.minecraft.world.level.biome.BiomeSource divine$original();

    /** Its slices, in the order its draw goes through them: (id, slice). */
    com.mojang.datafixers.util.Pair<net.minecraft.resources.ResourceLocation, ?>[] divine$slices();

    /** Its slices with other weights, and their total (biome values decided when a world is made; before any land). */
    void divine$setSlices(com.mojang.datafixers.util.Pair<net.minecraft.resources.ResourceLocation, ?>[] slices, int total);

    /** The random number its draw uses for the cell a point is in. */
    long divine$random(int quartX, int quartZ);

    /** The biome a slice answers where its climate doesn't fit (the draw is then made again among the others). */
    net.minecraft.world.level.biome.Biome divine$marker();

    /** The biome registry its slices answer from. */
    net.minecraft.core.Registry<net.minecraft.world.level.biome.Biome> divine$biomes();
}
