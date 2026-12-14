package divine.worldgen.compat.blueprint.mixin;

import com.mojang.datafixers.util.Pair;
import divine.worldgen.compat.blueprint.BlueprintCompat;
import divine.worldgen.compat.blueprint.BlueprintSlices;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;

/**
 * Blueprint's map of a dimension draws each cell among its slices by weight, and its cells are 2 to the power of the
 * "slice size" blocks wide; both come from the pack's data and settings at every start. When the map is built, the
 * weights and the size are answered from the world's record of its biome values (biome rates, D-058, D-059):
 * BlueprintCompat.values. It also lets the measure ask which slice a cell was drawn for. Server thread, while the
 * levels are made; the draw is read by world-generation threads afterwards, from fields set once here. Checked against
 * Blueprint 7.1.3 (ModdedBiomeSource's constructor and getSlice).
 */
@Pseudo
@Mixin(targets = "com.teamabnormals.blueprint.common.world.modification.ModdedBiomeSource", remap = false)
public abstract class BlueprintSliceValuesMixin implements BlueprintSlices {
    @Shadow(remap = false) @Final @Mutable private Pair<ResourceLocation, ?>[] slices;
    @Shadow(remap = false) @Final @Mutable private int totalWeight;
    @Shadow(remap = false) @Final @Mutable private int size;
    @Shadow(remap = false) @Final private BiomeSource originalSource;
    @Shadow(remap = false) @Final private Registry<Biome> biomes;
    @Shadow(remap = false) @Final private Biome originalSourceMarker;

    @Shadow(remap = false) private long getPositionalRandom(int x, int z) { throw new AssertionError(); }

    /** the weights of the slices, in their order, as the draw reads them */
    @Unique private int[] divine$weights;

    @Inject(method = "<init>", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$recordedValues(Registry<Biome> biomes, BiomeSource original, ArrayList<?> given, int givenSize, long seed, long dimensionSeedModifier, CallbackInfo ci) {
        BlueprintCompat.Values v = BlueprintCompat.values(dimensionSeedModifier, this.slices, this.size);
        if (v == null) return;
        this.slices = v.slices();
        this.totalWeight = v.total();
        this.size = v.size();
    }

    @Override
    public BiomeSource divine$original() { return this.originalSource; }

    @Override
    public Pair<ResourceLocation, ?>[] divine$slices() { return this.slices; }

    /** Server thread, as the dimension loads and before any of its land is made: the draw reads these afterwards. */
    @Override
    public void divine$setSlices(Pair<ResourceLocation, ?>[] slices, int total) {
        this.slices = slices;
        this.totalWeight = total;
        this.divine$weights = null;
    }

    @Override
    public long divine$random(int quartX, int quartZ) { return this.getPositionalRandom(quartX, quartZ); }

    @Override
    public Biome divine$marker() { return this.originalSourceMarker; }

    @Override
    public Registry<Biome> divine$biomes() { return this.biomes; }

    @Override
    public String divine$drawnSlice(int quartX, int quartZ) {
        int[] w = this.divine$weights;
        if (w == null) this.divine$weights = w = BlueprintCompat.weights(this.slices);
        if (this.totalWeight <= 0) return null;
        int r = (int) Math.floorMod(this.getPositionalRandom(quartX, quartZ), (long) this.totalWeight);
        for (int i = 0; i < w.length; i++) if ((r -= w[i]) < 0) return String.valueOf(this.slices[i].getFirst());
        return null;
    }
}
