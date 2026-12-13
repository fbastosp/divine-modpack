package divine.worldgen;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Biome shares (D-060): the cells, what a cell lets in, and the draw of a replacement, as pure logic (D-054). */
class ShareCellsTest {
    @Test
    void aShareOfZeroIsNeverInAndOfOneAlways() {
        long salt = ShareCells.salt("mod terralith");
        for (long cell = 0; cell < 1000; cell++) {
            assertFalse(ShareCells.in(ShareCells.mix(cell), salt, 0F));
            assertTrue(ShareCells.in(ShareCells.mix(cell), salt, 1F));
        }
        assertFalse(ShareCells.in(5, salt, Float.NaN)); // what isn't a number lets nothing in
    }

    @Test
    void aShareIsInThatFractionOfTheCells() {
        long salt = ShareCells.salt("mod terralith");
        for (float share : new float[]{0.1F, 0.3F, 0.5F, 0.9F}) {
            int in = 0, n = 20000;
            for (long cell = 0; cell < n; cell++) if (ShareCells.in(ShareCells.mix(cell), salt, share)) in++;
            assertEquals(share, in / (double) n, 0.02, "share " + share);
        }
    }

    @Test
    void aLargerShareKeepsEveryCellASmallerOneHad() {
        long salt = ShareCells.salt("biome minecraft:desert");
        for (long cell = 0; cell < 5000; cell++) {
            long c = ShareCells.mix(cell);
            if (ShareCells.in(c, salt, 0.3F)) assertTrue(ShareCells.in(c, salt, 0.6F));
        }
    }

    @Test
    void twoNamesAreDrawnApart() {
        long a = ShareCells.salt("mod terralith"), b = ShareCells.salt("mod biomesoplenty");
        assertNotEquals(a, b);
        int both = 0, n = 20000;
        for (long cell = 0; cell < n; cell++) if (ShareCells.in(ShareCells.mix(cell), a, 0.5F) && ShareCells.in(ShareCells.mix(cell), b, 0.5F)) both++;
        assertEquals(0.25, both / (double) n, 0.02); // independent: a quarter of the cells let both in
    }

    @Test
    void aPlaceIsAlwaysInTheSameCellAndNeighboursMostlyShareIt() {
        ShareCells.Layout layout = new ShareCells.Layout(1234L, 1024);
        assertEquals(256, layout.cell); // counted in quarts
        int same = 0, n = 0;
        for (int x = -2000; x < 2000; x += 37) for (int z = -2000; z < 2000; z += 41) {
            long c = layout.cellAt(x, z);
            assertEquals(c, layout.cellAt(x, z));
            n++;
            if (c == layout.cellAt(x + 1, z)) same++;
        }
        assertTrue(same > n * 0.97, same + " of " + n + " places share their cell with the next quart"); // cells are wide: edges are rare
    }

    @Test
    void cellsAreAboutAsWideAsAsked() {
        ShareCells.Layout layout = new ShareCells.Layout(99L, 1024);
        Set<Long> cells = new HashSet<>();
        int span = 256 * 20; // 20 cells across, in quarts
        for (int x = 0; x < span; x += 8) for (int z = 0; z < span; z += 8) cells.add(layout.cellAt(x, z));
        assertTrue(cells.size() > 330 && cells.size() < 500, cells.size() + " cells in a square 20 cells across (about 400, and those cut by its edge)");
    }

    @Test
    void anotherSeedLaysTheCellsOutAnew() {
        ShareCells.Layout a = new ShareCells.Layout(1L, 1024), b = new ShareCells.Layout(2L, 1024);
        int differ = 0;
        for (int i = 0; i < 200; i++) if (a.cellAt(i * 300, i * 170) != b.cellAt(i * 300, i * 170)) differ++;
        assertEquals(200, differ);
    }

    @Test
    void aCellIsNeverNarrowerThan64Blocks() {
        assertEquals(16, new ShareCells.Layout(1L, 8).cell);
    }

    @Test
    void aReplacementIsDrawnAmongTheAllowedByWeight() {
        float[] weights = {1, 3, 0, 6};
        boolean[] allowed = {true, true, true, false};
        int[] hits = new int[4];
        long salt = ShareCells.salt("fill a:b");
        for (long cell = 0; cell < 20000; cell++) {
            int i = ShareCells.pick(weights, allowed, ShareCells.mix(cell), salt);
            assertEquals(i, ShareCells.pick(weights, allowed, ShareCells.mix(cell), salt)); // the same cell, the same answer
            hits[i]++;
        }
        assertEquals(0, hits[2]); // no weight: never drawn
        assertEquals(0, hits[3]); // not allowed: never drawn
        assertEquals(0.25, hits[0] / 20000.0, 0.02);
        assertEquals(0.75, hits[1] / 20000.0, 0.02);
    }

    @Test
    void noReplacementWhereNothingIsAllowed() {
        assertEquals(-1, ShareCells.pick(new float[]{1, 2}, new boolean[]{false, false}, 7, 9));
        assertEquals(-1, ShareCells.pick(new float[]{0, 0}, new boolean[]{true, true}, 7, 9));
        assertEquals(-1, ShareCells.pick(new float[0], new boolean[0], 7, 9));
    }

    /** A climate entry: {temperature, humidity, continentalness, erosion, depth, weirdness} ranges. */
    private static long[][] entry(long t0, long t1, long h0, long h1, long c0, long c1, long e0, long e1, long d0, long d1, long w0, long w1) {
        return new long[][]{{t0, h0, c0, e0, d0, w0}, {t1, h1, c1, e1, d1, w1}};
    }

    @Test
    void aReplacementKeepsTheGroundsShapeBeforeItsClimate() {
        // a cold, dry place well inland, on a slope: the readings of a snowy plain
        long t = -6000, h = -2000, c = 3000, e = 1000, d = 0, w = 4000;
        long[][] jungle = entry(5500, 10000, 1000, 10000, -1900, 10000, -10000, 10000, 0, 0, -10000, 10000); // hot and wet, any inland ground
        long[][] river = entry(-10000, 10000, -10000, 10000, -1900, 10000, -10000, 10000, 0, 0, -500, 500);   // any climate, a valley ("weird" near 0)
        long[][] shore = entry(-10000, 10000, -10000, 10000, -1900, -1100, -10000, -2225, 0, 0, -10000, 10000); // any climate, the coast, steep
        long fj = ShareCells.fit(t, h, c, e, d, w, jungle[0], jungle[1], 0, Long.MAX_VALUE);
        long fr = ShareCells.fit(t, h, c, e, d, w, river[0], river[1], 0, Long.MAX_VALUE);
        long fs = ShareCells.fit(t, h, c, e, d, w, shore[0], shore[1], 0, Long.MAX_VALUE);
        assertTrue(fj < fr, "dry land takes the jungle (" + fj + ") before a river (" + fr + ")");
        assertTrue(fj < fs, "and before a shore (" + fs + ")");
        // in the valley itself the river fits, and wins
        assertTrue(ShareCells.fit(t, h, c, e, d, 0, river[0], river[1], 0, Long.MAX_VALUE) < ShareCells.fit(t, h, c, e, d, 0, jungle[0], jungle[1], 0, Long.MAX_VALUE));
    }

    @Test
    void anEntryThatHoldsThePlaceFitsExactlyAndAnOffsetCounts() {
        long[][] any = entry(-10000, 10000, -10000, 10000, -10000, 10000, -10000, 10000, 0, 0, -10000, 10000);
        assertEquals(0, ShareCells.fit(1, 2, 3, 4, 0, 6, any[0], any[1], 0, Long.MAX_VALUE));
        assertEquals(100, ShareCells.fit(1, 2, 3, 4, 0, 6, any[0], any[1], 10, Long.MAX_VALUE));
        assertEquals(9, ShareCells.fit(1, 2, 3, 4, 3, 6, any[0], any[1], 0, Long.MAX_VALUE)); // three off in depth: counted as the climate is
        assertEquals(9, ShareCells.fit(10003, 2, 3, 4, 0, 6, any[0], any[1], 0, Long.MAX_VALUE)); // three off in temperature
        assertEquals(ShareCells.SHAPE * 9, ShareCells.fit(1, 2, 3, 4, 0, 10003, any[0], any[1], 0, Long.MAX_VALUE)); // three off in "weird": the shape's weight
        assertEquals(ShareCells.SHAPE * 9, ShareCells.fit(1, 2, 10003, 4, 0, 6, any[0], any[1], 0, Long.MAX_VALUE)); // and in how far inland
    }

    @Test
    void aFitThatCannotBeatTheBestStopsEarlyWithoutClaimingToBeBetter() {
        long[][] far = entry(0, 0, 0, 0, 9000, 9000, 0, 0, 0, 0, 0, 0);
        assertTrue(ShareCells.fit(0, 0, 0, 0, 0, 0, far[0], far[1], 0, 5) >= 5);
    }

    @Test
    void underGroundALandBiomeIsTakenBeforeACaveBiomeOfTheWrongClimate() {
        // deep under a dry place: a cave biome that wants wet ground fits the depth exactly, a land biome the climate
        long t = 3000, h = -3000, c = 3000, e = 1000, d = 5000, w = 4000;
        long[][] jungle = entry(2000, 5500, -3500, 10000, -1900, 10000, -10000, 10000, 0, 0, -10000, 10000);
        long[][] lush = entry(-10000, 10000, 7000, 10000, -10000, 10000, -10000, 10000, 2000, 9000, -10000, 10000);
        assertTrue(ShareCells.fit(t, h, c, e, d, w, jungle[0], jungle[1], 0, Long.MAX_VALUE) < ShareCells.fit(t, h, c, e, d, w, lush[0], lush[1], 0, Long.MAX_VALUE));
    }

    @Test
    void aSurfaceBiomeReachesDownAsVanillasDo() {
        assertEquals(0, ShareCells.depthGap(0, -50, 0)); // at the surface: no miss
        assertEquals(3000L * 3000, ShareCells.depthGap(3000, -50, 0)); // just under it: the distance to the surface
        assertEquals(2000L * 2000, ShareCells.depthGap(8000, -50, 0)); // deep: the distance to its second copy at depth 1
        assertEquals(1000L * 1000, ShareCells.depthGap(11000, -50, 0));
        assertEquals(0, ShareCells.depthGap(5000, 2000, 9000)); // a cave entry holds its own range
        assertEquals(1000L * 1000, ShareCells.depthGap(1000, 2000, 9000)); // and is not given a second copy
        assertEquals(500L * 500, ShareCells.depthGap(-500, 0, 0)); // above the surface: as the game counts it
    }

    @Test
    void aCaveBiomeNeverTakesAPlaceAboveItsDepthsWhileALandBiomeIsLetIn() {
        // a mountain top: no jungle entry is listed for ground this little eroded; the cave entry holds every shape
        long t = 3000, h = 8000, c = 5000, e = -8000, w = 7000;
        long[][] jungle = entry(2000, 5500, 1000, 10000, -1900, 10000, -2225, 10000, 0, 0, -10000, 10000);
        long[][] lush = entry(-10000, 10000, 7000, 10000, -10000, 10000, -10000, 10000, 2000, 9000, -10000, 10000);
        long onTop = 0, inside = 5000;
        assertTrue(ShareCells.fit(t, h, c, e, onTop, w, jungle[0], jungle[1], 0, Long.MAX_VALUE) < ShareCells.fit(t, h, c, e, onTop, w, lush[0], lush[1], 0, Long.MAX_VALUE));
        assertTrue(ShareCells.fit(t, h, c, e, onTop, w, lush[0], lush[1], 0, Long.MAX_VALUE) >= ShareCells.ABOVE_ITS_DEPTHS);
        // inside the mountain, where its climate fits, the cave biome is the better answer
        assertTrue(ShareCells.fit(t, h, c, e, inside, w, lush[0], lush[1], 0, Long.MAX_VALUE) < ShareCells.fit(t, h, c, e, inside, w, jungle[0], jungle[1], 0, Long.MAX_VALUE));
        assertTrue(ShareCells.SHAPE * 4 * 20000L * 20000L < ShareCells.ABOVE_ITS_DEPTHS); // no miss on shape comes near it
    }
}
