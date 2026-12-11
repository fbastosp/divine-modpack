package divine.worldgen;

import com.mojang.serialization.MapCodec;
import divine.worldgen.mixin.ClimateSamplerAccessor;
import divine.worldgen.mixin.RandomStateAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * How wide a dimension's climate zones are (biome rates, D-058, D-059): the patch size of every map that goes by
 * climate (vanilla's, a datapack's list, and what biome libraries lay over them), where no library's setting reaches.
 * <p>
 * A climate map reads a spot's temperature and humidity from two of the dimension's noise functions. With a scale of 2
 * those two are read at half the distance from the origin, so every warm, cold, dry and wet zone is twice as wide. The
 * other four readings (how far inland, how eroded, how deep, how "weird") are left alone: they are the ground's shape,
 * which no biome rate changes, so oceans, mountains and rivers keep their size and only the biomes laid over them
 * change scale.
 * <p>
 * Set once, when the dimension is loaded and before any of its land is made (LevelEvent.Load), in the two places the
 * game reads climate from: the functions it fills new chunks' biomes with (the router) and the reading structures,
 * searches and the world spawn use (the sampler). The value is the world's own (BiomeValues): 1, the pack as it is,
 * unless the design said otherwise when the world was made; at 1 nothing is touched (D-032). Vanilla's own code; no
 * mod is named.
 */
final class ClimateScale {
    private ClimateScale() { }

    /** The two climate readings of a dimension stretched by its recorded scale. Server thread, as the level loads. */
    static void apply(ServerLevel level) {
        double scale = BiomeValues.climate(level.getServer(), level.dimension());
        if (scale == 1 || !(scale > 0)) return;
        RandomState state = level.getChunkSource().randomState();
        NoiseRouter r = state.router();
        if (r.temperature() instanceof Scaled || r.vegetation() instanceof Scaled) return; // done already for this level
        NoiseRouter router = new NoiseRouter(r.barrierNoise(), r.fluidLevelFloodednessNoise(), r.fluidLevelSpreadNoise(), r.lavaNoise(),
                new Scaled(r.temperature(), scale), new Scaled(r.vegetation(), scale), r.continents(), r.erosion(), r.depth(), r.ridges(),
                r.initialDensityWithoutJaggedness(), r.finalDensity(), r.veinToggle(), r.veinRidged(), r.veinGap());
        Climate.Sampler s = state.sampler();
        // the reading the dimension has is changed in place, never replaced: other mods keep things of their own in it
        ((ClimateSamplerAccessor) (Object) s).divine$setTemperature(new Scaled(s.temperature(), scale));
        ((ClimateSamplerAccessor) (Object) s).divine$setHumidity(new Scaled(s.humidity(), scale));
        ((RandomStateAccessor) (Object) state).divine$setRouter(router);
        DivineWorldgen.LOG.info("divine_worldgen: climate zones in {} are {} times as wide as the pack makes them (this world's biome values)", level.dimension().location(), scale);
    }

    /** A function read at x / scale, z / scale: the same shapes, {@code scale} times as wide. Read from any thread; it holds no state. */
    record Scaled(DensityFunction inner, double scale) implements DensityFunction {
        @Override
        public double compute(FunctionContext c) {
            return inner.compute(new SinglePointContext(Mth.floor(c.blockX() / scale), c.blockY(), Mth.floor(c.blockZ() / scale)));
        }

        @Override
        public void fillArray(double[] values, ContextProvider provider) { provider.fillAllDirectly(values, this); }

        /** The game wraps a dimension's functions for each chunk it makes (its caches): what is inside is wrapped, and stays scaled. */
        @Override
        public DensityFunction mapAll(Visitor visitor) { return visitor.apply(new Scaled(inner.mapAll(visitor), scale)); }

        @Override
        public double minValue() { return inner.minValue(); }

        @Override
        public double maxValue() { return inner.maxValue(); }

        /** Never written to a file: a dimension's settings are saved as the pack has them, and this is put on at load. */
        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() { return KeyDispatchDataCodec.of(MapCodec.unit(this)); }
    }
}
