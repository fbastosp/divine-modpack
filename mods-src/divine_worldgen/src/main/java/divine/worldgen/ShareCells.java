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
