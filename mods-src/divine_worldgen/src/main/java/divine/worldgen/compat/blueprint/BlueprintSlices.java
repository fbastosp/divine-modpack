package divine.worldgen.compat.blueprint;

/** Blueprint's biome map of a dimension, as the measure reads it (mixin/BlueprintSliceValuesMixin adds this to it). */
public interface BlueprintSlices {
    /** The slice Blueprint's weighted draw gives the cell this point is in, before the climate decides whether its biome fits there. */
    String divine$drawnSlice(int quartX, int quartZ);

    /** The dimension's own map, which Blueprint's is laid over. */
    net.minecraft.world.level.biome.BiomeSource divine$original();
}
