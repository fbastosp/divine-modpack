package divine.worldgen;

/**
 * The arithmetic of biome shares (BiomeShare, D-060), with nothing of the game in it so that it can be tested by
 * itself (D-054): the cells a dimension is cut into, whether a cell lets a share in, and the draw of a replacement
 * from a weighted pool.
 * <p>
 * Everything is worked out from the world's seed and the place: nothing is drawn while the game runs, so the same seed
 * and shares give the same land on every start and on every thread. No state: called from world-generation threads.
 */
final class ShareCells {
    private ShareCells() { }

    /** A well-mixed number from any number (SplitMix64's finisher). */
    static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** 0 (included) to 1 (excluded), from a mixed number. */
    static double unit(long h) { return (h >>> 11) * 0x1.0p-53; }

    /** The number a name's draws are salted with: a mod's and a biome's cells are drawn apart, and each name's apart from the others'. */
    static long salt(String name) { return mix(name.hashCode() * 0x9E3779B97F4A7C15L + name.length()); }

    /** Whether a cell lets in what has this share: never at 0, always at 1, else in that fraction of the cells, the same ones for the same salt. */
    static boolean in(long cell, long salt, float share) {
        if (share >= 1) return true;
        if (!(share > 0)) return false;
        return unit(mix(cell ^ salt)) < share;
    }

    /**
     * One entry of a weighted pool, drawn among those allowed: the same entry for the same cell and salt. -1 when none
     * is allowed or none has a weight.
     */
    static int pick(float[] weights, boolean[] allowed, long cell, long salt) {
        double total = 0;
        for (int i = 0; i < weights.length; i++) if (allowed[i] && weights[i] > 0) total += weights[i];
        if (!(total > 0)) return -1;
        double at = unit(mix(cell ^ salt ^ 0x5DEECE66DL)) * total;
        int last = -1;
        for (int i = 0; i < weights.length; i++) {
            if (!allowed[i] || !(weights[i] > 0)) continue;
            last = i;
            at -= weights[i];
            if (at < 0) return i;
        }
        return last; // rounding left a hair over: the last allowed entry
    }

    /**
     * How much more a miss on the ground's shape counts than a miss on the climate, in a replacement's fit: 100 times
     * the distance (10,000 times its square), so that in practice the shape is settled first and the climate chooses
     * among the entries that fit it equally.
     */
    static final long SHAPE = 10_000;

    /**
     * How badly an entry of the game's climate list fits a place, for a replacement (lower is better): the squared
     * distance from the place's six readings to the entry's ranges, as the game counts it, but with the three readings
     * that are the ground's shape (how far inland, how eroded, how "weird": rivers, shores, oceans and peaks are told
     * by these) counting {@link #SHAPE} times the other three (temperature, humidity, depth). So where few biomes are
     * let in, dry land takes a land biome of another climate, and never a river or a shore because one exists at its
     * temperature: the game's plain distance made a jungle-only world one sixth river and a tenth stony shore (found
     * on the owner's first playtest design, 2026-12-13). Depth stays with the climate: counted as shape, everything
     * under a refused biome turned into a cave biome. Where the place's own entry is let in (the common case: a mod's
     * biome refused over vanilla's list), it fits exactly and both countings agree.
     * Stops early once it can't beat {@code best}, answering a number at least as large.
     */
    static long fit(long temperature, long humidity, long continentalness, long erosion, long depth, long weirdness, long[] lo, long[] hi, long offset, long best) {
        long f = offset * offset + SHAPE * (gap(continentalness, lo[2], hi[2]) + gap(erosion, lo[3], hi[3]));
        if (lo[4] > 0 && depth < lo[4]) f += ABOVE_ITS_DEPTHS;
        if (f >= best) return f;
        f += SHAPE * gap(weirdness, lo[5], hi[5]);
        if (f >= best) return f;
        return f + depthGap(depth, lo[4], hi[4]) + gap(temperature, lo[0], hi[0]) + gap(humidity, lo[1], hi[1]);
    }

    /**
     * What an underground entry (a cave biome: its depth range starts below the surface) is set back by at a place
     * above its depths: more than any miss on shape can come to, so it is taken there only when nothing else is let
     * in. A cave biome's ranges hold every shape of ground, so with the shape counted first it took the mountain tops
     * no let-in land biome is listed for (4.6% of a jungle-only world's surface was "lush caves").
     */
    static final long ABOVE_ITS_DEPTHS = 1L << 56;

    /** Depth 1 in the game's counting: where vanilla lists every surface biome a second time, so that it reaches down under itself. */
    static final long DEEP = 10_000;

    /**
     * An entry's miss on depth. A surface entry (its depth range ends at the surface) is counted as vanilla lists its
     * own: once at the surface and once at depth 1, so underground it is never further than half way. A list that
     * gives its surface biomes no second copy (a datapack that fills the underground with its own cave biomes) would
     * otherwise leave a refused cave biome nothing to turn into but the few cave biomes left, everywhere.
     */
    static long depthGap(long depth, long lo, long hi) {
        long g = gap(depth, lo, hi);
        if (hi <= 0 && depth > 0) { long d = depth - DEEP; g = Math.min(g, d * d); }
        return g;
    }

    private static long gap(long v, long lo, long hi) {
        long d = v > hi ? v - hi : v < lo ? lo - v : 0;
        return d * d;
    }

    /**
     * A dimension's cells: a square grid of the cell's width, one centre in each square (moved about inside it by the
     * seed); a place belongs to the nearest centre, after it is pushed along a wave so that no edge is a straight line.
     * Counted in quarts (4 blocks), as the game asks for biomes.
     */
    static final class Layout {
        final long seed;
        final int cell;
        private final double warp, wave;

        Layout(long seed, int cellBlocks) {
            this.seed = seed;
            this.cell = Math.max(16, cellBlocks / 4);
            this.warp = cell * 0.18;
            this.wave = 2 * Math.PI / (cell * 0.83);
        }

        /** The number of the cell a place is in. */
        long cellAt(int qx, int qz) {
            double x = qx + warp * Math.sin(qz * wave + 1.3), z = qz + warp * Math.sin(qx * wave + 4.1);
            int gx = (int) Math.floor(x / cell), gz = (int) Math.floor(z / cell);
            double best = Double.MAX_VALUE;
            long id = 0;
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
                long h = mix(seed ^ mix((gx + i) * 0x9E3779B97F4A7C15L + (gz + j) * 0xC2B2AE3D27D4EB4FL));
                double cx = (gx + i + unit(h)) * cell, cz = (gz + j + unit(mix(h))) * cell;
                double d = (cx - x) * (cx - x) + (cz - z) * (cz - z);
                if (d < best) { best = d; id = h; }
            }
            return id;
        }
    }
}
