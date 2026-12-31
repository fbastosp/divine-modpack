package divine.worldgen.portal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Room for the portal a trip comes out of, on land that is really there: the smallest one, as vanilla always builds
 * (D-092). A place is good when the frame's width and a step before and behind it stand on solid ground, with nothing in
 * the way, under the open sky and above the sea: what vanilla asks in the Nether, and the sky, since a copy's surface is
 * where a player means to arrive.
 * <p>
 * Natural ground is preferred to anything else that is solid, so nobody comes out on a roof or on a giant mushroom; and
 * where a wood leaves no gap, leaves give way. What a player built is never cut into: only free places and leaves are used.
 * <p>
 * {@link #find} is asked of any land that answers its questions, so it is tested without a game (RoomTest). Server thread.
 */
final class Room {
    /** How far around the place the land is looked at: with the frame's width it stays inside the 3 by 3 chunks that were asked for. */
    static final int REACH = 14;
    /** Under a roof, how far up and down a floor is looked for. */
    private static final int UNDER_A_ROOF = 64;
    /** Vanilla's height for a portal that finds no room: at least this, and 10 blocks under the top. */
    private static final int LOWEST_IN_THE_AIR = 70, UNDER_THE_TOP = 10;

    /** What a place holds: free (or a plant a block may replace), leaves, the ground the world is made of, another solid block, anything else. */
    enum Holds { FREE, LEAVES, GROUND, SOLID, OTHER }

    /** The land looked at. */
    interface Land {
        Holds at(int x, int y, int z);

        /** The first height with nothing over it but leaves. */
        int surface(int x, int z);
    }

    /** Where a portal fits: the lowest corner of its opening; `ledge`: it hangs over nothing and gets vanilla's ledge. */
    record Spot(BlockPos corner, Direction.Axis axis, boolean ledge) { }

    private static final List<int[]> AROUND = new ArrayList<>();
    static {
        for (int dx = -REACH; dx <= REACH; dx++) for (int dz = -REACH; dz <= REACH; dz++) AROUND.add(new int[] { dx, dz });
        AROUND.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
    }

    private Room() { }

    /** The best room around this place: on natural ground the nearest, then under leaves, then on anything solid; null when there is none. Pure. */
    static Spot find(Land land, int x, int z, Direction.Axis axis, int sea) {
        Spot best = null;
        int bestRank = Integer.MAX_VALUE;
        for (int[] o : AROUND) {
            int px = x + o[0], pz = z + o[1], y = land.surface(px, pz);
            if (y <= sea) continue;
            int rank = rank(land, px, y, pz, axis);
            if (rank < 0 || rank >= bestRank) continue;
            best = new Spot(new BlockPos(px, y, pz), axis, false);
            bestRank = rank;
            if (rank == 0) break;
        }
        return best;
    }

    /** 0: natural ground, free; 1: leaves in the way; 2 and 3: the same on other solid blocks; -1: no room. */
    private static int rank(Land land, int x, int y, int z, Direction.Axis axis) {
        boolean alongX = axis == Direction.Axis.X, leaves = false, built = false;
        for (int along = -1; along <= 2; along++) for (int out = -1; out <= 1; out++) {
            int px = x + (alongX ? along : out), pz = z + (alongX ? out : along);
            Holds under = land.at(px, y - 1, pz);
            if (under != Holds.GROUND && under != Holds.SOLID) return -1;
            built |= under == Holds.SOLID;
            for (int up = 0; up <= 3; up++) {
                Holds h = land.at(px, y + up, pz);
                if (h != Holds.FREE && h != Holds.LEAVES) return -1;
                leaves |= h == Holds.LEAVES;
            }
        }
        return (built ? 2 : 0) + (leaves ? 1 : 0);
    }

    /** Whether the room is still there. */
    static boolean still(ServerLevel level, Spot spot) {
        return spot.ledge || rank(of(level, spot.corner.getY()), spot.corner.getX(), spot.corner.getY(), spot.corner.getZ(), spot.axis) >= 0;
    }

    /**
     * Where vanilla puts a portal it finds no room for: at the place that matches, in the air at least at height 70, with
     * a ledge to step out on. Over a copy that is all sea, that is just over the water.
     */
    static Spot inTheAir(ServerLevel level, BlockPos wanted, Direction.Axis axis) {
        int top = Math.min(level.getMaxBuildHeight(), level.getMinBuildHeight() + level.getLogicalHeight()) - UNDER_THE_TOP;
        int lowest = Math.min(Math.max(level.getMinBuildHeight() + 1, LOWEST_IN_THE_AIR), top);
        return new Spot(wanted.atY(Mth.clamp(wanted.getY(), lowest, top)), axis, true);
    }

    /**
     * The land of a level, whose chunks must be there. Under a roof (the Nether and its copies) the surface is no place to arrive: it is the floor nearest to this height instead. Server thread.
     */
    static Land of(ServerLevel level, int nearTo) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean roof = level.dimensionType().hasCeiling();
        int bottom = level.getMinBuildHeight(), under = bottom + level.getLogicalHeight(); // never on top of the roof itself
        return new Land() {
            @Override public Holds at(int x, int y, int z) {
                BlockState s = level.getBlockState(at.set(x, y, z));
                if (!s.getFluidState().isEmpty()) return Holds.OTHER;
                if (s.canBeReplaced()) return Holds.FREE;
                if (s.is(BlockTags.LEAVES)) return Holds.LEAVES;
                // what caves are carved through is what the world is made of: vanilla's own lists, which mods add their ground to
                boolean ground = s.is(BlockTags.OVERWORLD_CARVER_REPLACEABLES) || s.is(BlockTags.NETHER_CARVER_REPLACEABLES);
                return !s.isSolid() ? Holds.OTHER : ground ? Holds.GROUND : Holds.SOLID;
            }

            @Override public int surface(int x, int z) {
                if (!roof) return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                for (int i = 0; i < 2 * UNDER_A_ROOF; i++) {
                    int y = nearTo + ((i & 1) == 0 ? i / 2 : -(i + 1) / 2);
                    if (y > bottom && y < under && at(x, y, z) == Holds.FREE && at(x, y - 1, z) != Holds.FREE) return y;
                }
                return level.getMinBuildHeight();
            }
        };
    }

    /** Builds the smallest portal at a spot, lit, and gives its opening. The caller says "by hand" (ModScope). Server thread. */
    static Opening build(ServerLevel level, Spot spot, Block frame) {
        Direction along = Opening.along(spot.axis), out = along.getClockWise();
        BlockPos corner = spot.corner;
        BlockState post = frame.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
        for (int o = -1; o <= 1; o++) for (int a = spot.ledge ? 0 : -1; a <= (spot.ledge ? 1 : 2); a++) {
            BlockPos column = corner.relative(along, a).relative(out, o);
            if (spot.ledge) level.setBlockAndUpdate(column.below(), post);
            for (int up = 0; up <= 3; up++) {
                BlockPos p = column.above(up);
                if (spot.ledge ? up < 3 : level.getBlockState(p).is(BlockTags.LEAVES)) level.setBlockAndUpdate(p, air);
            }
        }
        for (int a = -1; a <= 2; a++) for (int up = -1; up <= 3; up++)
            if (a == -1 || a == 2 || up == -1 || up == 3) level.setBlock(corner.relative(along, a).above(up), post, Block.UPDATE_ALL);
        Opening opening = new Opening(corner, spot.axis, Opening.MIN_WIDTH, Opening.MIN_HEIGHT, Opening.MIN_WIDTH * Opening.MIN_HEIGHT);
        opening.light(level);
        return opening;
    }
}
