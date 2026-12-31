package divine.worldgen.portal;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The search for dry land, on made-up terrains (sea level 63: ground from 64 up is dry). */
class DryLandTest {
    private interface Ground { int at(int x, int z); }

    private static DryLand.Terrain terrain(Ground g, boolean waterSaidByItsBiome) {
        return new DryLand.Terrain() {
            @Override public boolean water(int x, int z) { return waterSaidByItsBiome && g.at(x, z) <= 63; }
            @Override public int ground(int x, int z) { return g.at(x, z); }
            @Override public boolean within(int x, int z) { return Math.abs(x) < 100000 && Math.abs(z) < 100000; }
        };
    }

    private static DryLand search(DryLand.Terrain t, int x, int z, int reach) { return new DryLand(t, 63, new BlockPos(x, 70, z), true, reach); }

    @Test void overDryLandItStays() {
        assertEquals(new BlockPos(100, 72, -300), search(terrain((x, z) -> 72, true), 100, -300, 6000).next());
    }

    @Test void overTheSeaTheNearestLandIsTaken() {
        // land from x 500 eastwards and from x -700 westwards
        Ground g = (x, z) -> x >= 500 || x <= -700 ? 70 : 40;
        for (boolean said : new boolean[] { true, false }) {
            BlockPos p = search(terrain(g, said), 0, 0, 6000).next();
            assertNotNull(p);
            assertEquals(512, p.getX());
            assertEquals(0, p.getZ());
        }
    }

    @Test void aSlopeIsNoPlaceForAPortal() {
        // rising a block every step along x: level only from x 200 on
        BlockPos p = search(terrain((x, z) -> x < 200 ? 64 + Math.floorMod(x, 97) : 90, true), 0, 0, 6000).next();
        assertNotNull(p);
        assertTrue(p.getX() >= 200, p.toString());
    }

    @Test void theNextOneIsFartherAndTheReachIsKept() {
        DryLand s = search(terrain((x, z) -> 70, true), 0, 0, 100);
        double before = -1;
        int n = 0;
        for (BlockPos p = s.next(); p != null; p = s.next(), n++) {
            double d = Math.hypot(p.getX(), p.getZ());
            assertTrue(d >= before && d <= 100, p.toString());
            before = d;
        }
        assertEquals(DryLand.offsets(100).size(), n);
        assertNull(search(terrain((x, z) -> 40, true), 0, 0, 6000).next());
    }

    @Test void stoppedItAnswersNothing() {
        DryLand s = search(terrain((x, z) -> 70, true), 0, 0, 6000);
        s.stop();
        assertNull(s.next());
    }

    /** A column written from the bottom up: # ground, . free, ~ liquid. */
    private static int floor(String column, int near, int sea) {
        return DryLand.floor(new DryLand.Column() {
            @Override public boolean ground(int y) { return column.charAt(y) == '#'; }
            @Override public boolean free(int y) { return column.charAt(y) == '.'; }
        }, near, sea, column.length());
    }

    @Test void underARoofTheNearestFloorInside() {
        //                0123456789012345678901234
        String nether = "##~~##....##.....###..###"; // lava at 2 and 3; floors at 6 and 12; a hole 2 high at 20; the roof
        assertEquals(6, floor(nether, 5, 3));
        assertEquals(12, floor(nether, 30, 3), "not the roof, nor the hole a portal doesn't fit in");
        assertEquals(12, floor(nether, 10, 3));
        assertEquals(12, floor(nether, 5, 8), "a floor under the sea's height is none");
    }

    @Test void aColumnWithNoFloorSaysSo() {
        assertEquals(Integer.MIN_VALUE, floor("##########", 5, 1));
        assertEquals(Integer.MIN_VALUE, floor("#~~~......##", 5, 3), "over open lava");
        assertEquals(Integer.MIN_VALUE, floor("####...###", 5, 1), "too low for a portal");
    }

    @Test void nobodyIsSentPastTheBorder() {
        DryLand.Terrain t = new DryLand.Terrain() {
            @Override public boolean water(int x, int z) { return false; }
            @Override public int ground(int x, int z) { return 70; }
            @Override public boolean within(int x, int z) { return x > 300; }
        };
        BlockPos p = search(t, 0, 0, 6000).next();
        assertNotNull(p);
        assertTrue(p.getX() > 300);
    }

    @Test void placesComeFromTheMiddleOutwardsAndOnlyOnce() {
        List<int[]> o = DryLand.offsets(6000);
        assertEquals(0, o.get(0)[0] + o.get(0)[1]);
        assertEquals(o.size(), o.stream().map(p -> p[0] + "," + p[1]).distinct().count());
    }
}
