package divine.worldgen.portal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Room for a portal, on made-up land (sea level 63). */
class RoomTest {
    private static final class Made implements Room.Land {
        final int ground;
        final Room.Holds floor;
        final Map<BlockPos, Room.Holds> put = new HashMap<>();

        Made(int ground, Room.Holds floor) { this.ground = ground; this.floor = floor; }

        Made put(int x, int y, int z, Room.Holds what) { put.put(new BlockPos(x, y, z), what); return this; }

        @Override public Room.Holds at(int x, int y, int z) {
            Room.Holds h = put.get(new BlockPos(x, y, z));
            return h != null ? h : y < ground ? floor : Room.Holds.FREE;
        }

        @Override public int surface(int x, int z) {
            int top = ground;
            for (Map.Entry<BlockPos, Room.Holds> e : put.entrySet())
                if (e.getKey().getX() == x && e.getKey().getZ() == z && e.getValue() != Room.Holds.FREE && e.getValue() != Room.Holds.LEAVES) top = Math.max(top, e.getKey().getY() + 1);
            return top;
        }
    }

    private static Room.Spot find(Room.Land land) { return Room.find(land, 0, 0, Direction.Axis.X, 63); }

    @Test void onOpenGroundRightThere() {
        assertEquals(new Room.Spot(new BlockPos(0, 70, 0), Direction.Axis.X, false), find(new Made(70, Room.Holds.GROUND)));
    }

    @Test void notInTheSeaNorOnItsBed() {
        assertNull(find(new Made(63, Room.Holds.OTHER)));   // open water
        assertNull(find(new Made(50, Room.Holds.GROUND)));  // dry, but far under the sea
    }

    @Test void aTreeIsStoodBeside() {
        Made land = new Made(70, Room.Holds.GROUND);
        for (int y = 70; y < 75; y++) land.put(1, y, 0, Room.Holds.SOLID);
        Room.Spot s = find(land);
        assertNotNull(s);
        assertEquals(70, s.corner().getY());
        // none of the frame's places is the trunk's
        for (int a = -1; a <= 2; a++) for (int o = -1; o <= 1; o++) assertTrue(s.corner().getX() + a != 1 || s.corner().getZ() + o != 0);
    }

    @Test void naturalGroundBeforeARoof() {
        // a stone roof over the middle, open ground from 8 blocks out
        Made land = new Made(70, Room.Holds.GROUND);
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) land.put(x, 75, z, Room.Holds.SOLID);
        Room.Spot s = find(land);
        assertNotNull(s);
        assertEquals(70, s.corner().getY());
        // nothing but the roof: the roof has to do
        Made roof = new Made(70, Room.Holds.GROUND);
        for (int x = -20; x <= 20; x++) for (int z = -20; z <= 20; z++) roof.put(x, 75, z, Room.Holds.SOLID);
        assertEquals(76, find(roof).corner().getY());
    }

    @Test void leavesGiveWayOnlyWhenThereIsNoGap() {
        Made wood = new Made(70, Room.Holds.GROUND);
        for (int x = -20; x <= 20; x++) for (int z = -20; z <= 20; z++) wood.put(x, 72, z, Room.Holds.LEAVES);
        assertEquals(new BlockPos(0, 70, 0), find(wood).corner());
        for (int x = 5; x <= 12; x++) for (int z = -3; z <= 3; z++) wood.put(x, 72, z, Room.Holds.FREE);
        assertTrue(find(wood).corner().getX() >= 6);
    }

    @Test void unevenGroundIsRefused() {
        Made land = new Made(70, Room.Holds.GROUND);
        for (int x = -20; x <= 20; x++) for (int z = -20; z <= 20; z++) if ((x + z & 1) == 0) land.put(x, 70, z, Room.Holds.GROUND);
        assertNull(find(land));
    }

    @Test void bothWaysRound() {
        // a strip 3 wide along z has room only for a portal that runs along z
        Made strip = new Made(60, Room.Holds.OTHER);
        for (int x = -1; x <= 1; x++) for (int z = -20; z <= 20; z++) for (int y = 60; y < 70; y++) strip.put(x, y, z, Room.Holds.GROUND);
        assertNull(Room.find(strip, 0, 0, Direction.Axis.X, 63));
        assertEquals(new BlockPos(0, 70, 0), Room.find(strip, 0, 0, Direction.Axis.Z, 63).corner());
    }
}
