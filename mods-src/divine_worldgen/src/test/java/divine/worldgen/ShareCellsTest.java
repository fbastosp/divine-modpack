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
}
