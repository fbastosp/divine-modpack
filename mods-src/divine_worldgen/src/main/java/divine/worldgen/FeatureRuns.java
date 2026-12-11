package divine.worldgen;

import divine.worldgen.mixin.PlacedFeatureInvoker;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * How many times a feature is placed while land is decorated (step 6, Rates.FeatureRate). Its own placement (count,
 * rarity, height, biome check: the steps the game runs to pick where it goes) runs as many times as its factor's whole
 * part above it, through the game's own method (so other mods' changes to that method still apply), and each place a
 * run picks is kept with the rest of the chance, before the feature is placed there. A factor of 0.5 keeps half the
 * places (an ore keeps its spread, with half the veins); 2 runs the placement twice (a building a mod places as a
 * feature, with its own one-in-a-hundred chance in its code, gets two chances). Nested features follow their parent.
 * <p>
 * Threads: world generation threads; the run about to start is the thread's own and is always taken back (a finally
 * around each run).
 */
public final class FeatureRuns {
    /** the run about to start on this thread: taken by its own list of places, so nested features never see it */
    private static final ThreadLocal<Run> PENDING = new ThreadLocal<>();

    private FeatureRuns() { }

    private static final class Run {
        final Rates.FeatureRate rate;
        final WorldGenLevel level;
        long state;

        Run(Rates.FeatureRate rate, WorldGenLevel level, long seed) { this.rate = rate; this.level = level; this.state = seed; }

        boolean keep(BlockPos p) {
            long t0 = System.nanoTime();
            double k = rate.keep(rate.byBiome() ? level.getBiome(p).value() : null);
            boolean out;
            if (k >= 1) out = true;
            else if (k <= 0) out = false;
            else {
                state += 0x9e3779b97f4a7c15L;
                out = (Rates.mix(state) >>> 11) * 0x1.0p-53 < k;
            }
            Rates.NANOS.add(System.nanoTime() - t0);
            return out;
        }
    }

    /** Called instead of the game's own top-level placement when the feature has a rate here. */
    public static boolean place(PlacedFeature feature, Rates.FeatureRate rate, WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos) {
        rate.called();
        boolean any = false;
        PlacementContext context = new PlacementContext(level, generator, Optional.of(feature));
        long seed = Rates.mix(level.getSeed() ^ rate.salt()) ^ pos.asLong();
        for (int r = 0; r < rate.runs(); r++) {
            PENDING.set(new Run(rate, level, Rates.mix(seed + r)));
            try {
                if (((PlacedFeatureInvoker) (Object) feature).divine$placeWithContext(context, random, pos)) {
                    any = true;
                    rate.placedSomething();
                }
            } finally {
                PENDING.remove();
            }
        }
        return any;
    }

    /**
     * What a placement hands each place it picked to: the game's own when no run is pending on this thread; when one is,
     * the same behind the run's chance (each place kept with the rest of the factor). The run is taken here, so the
     * nested features placed at those places never see it. World generation threads.
     */
    public static Consumer<? super BlockPos> keeping(Consumer<? super BlockPos> place) {
        Run run = PENDING.get();
        if (run == null) return place;
        PENDING.remove();
        return p -> {
            run.rate.picked();
            if (run.keep(p)) {
                run.rate.kept();
                place.accept(p);
            }
        };
    }
}
