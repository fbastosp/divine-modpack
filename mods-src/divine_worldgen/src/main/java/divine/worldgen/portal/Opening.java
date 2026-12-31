package divine.worldgen.portal;

import net.minecraft.BlockUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The opening of a copy's portal: the blocks inside a closed frame, whatever its shape, and how many of them are lit
 * (the owner, 2026-12-31: as free as the nether portal is with BetterNether, or more). Every frame the nether portal takes
 * is one: closed in its plane, the corners not needed. So is any other closed shape, up to 21 wide and 21 high, with room
 * for a person: two blocks, one above the other.
 * <p>
 * It is known by its corner, the first block of its lowest row, which always has the frame under it. {@link #find} is the
 * shape alone, asked of a plane of cells, so it is tested without a game (OpeningTest); {@link #at} asks it of a world. Any
 * thread that may read the level it is given.
 *
 * @param before how many blocks the opening reaches back from its corner, along its axis
 * @param rows   the blocks of each row from the lowest up, a bit each, counted from where the opening reaches back to
 */
public record Opening(BlockPos corner, Direction.Axis axis, int before, List<Integer> rows, int lit) {
    /** The smallest a portal of ours is built. */
    static final int MIN_WIDTH = 2, MIN_HEIGHT = 3;
    static final int MAX = 21;

    /** What one place of the frame's plane holds, for this portal. */
    enum Cell { FRAME, EMPTY, PORTAL, OTHER }

    /** The plane the frame stands in, counted from the place asked about: along the portal, and up. */
    @FunctionalInterface
    interface Plane { Cell at(int along, int up); }

    /** Where the opening lies in its plane, from the place asked about: its lower left limit, and its rows from there. */
    record Shape(int left, int bottom, List<Integer> rows, int lit) {
        static Shape rectangle(int left, int bottom, int width, int height, int lit) { return new Shape(left, bottom, Collections.nCopies(height, (1 << width) - 1), lit); }
    }

    /** A rectangle within the opening: from its lower left limit, this wide and high. */
    record Part(int left, int bottom, int width, int height) { }

    private static boolean inside(Cell c) { return c == Cell.EMPTY || c == Cell.PORTAL; }

    /**
     * The opening around the place (0, 0) of the plane, or null when it isn't one a portal can fill: walked block by block,
     * and every block beside it has to be the frame's. It ends as soon as it grows over 21 or meets anything else. Pure.
     */
    static Shape find(Plane plane) {
        if (!inside(plane.at(0, 0))) return null;
        final int side = 2 * MAX - 1, middle = MAX - 1;
        int[] todo = new int[side * side];
        long[] seen = new long[side];
        int waiting = 0, left = 0, right = 0, bottom = 0, top = 0, lit = 0;
        todo[waiting++] = middle * side + middle;
        seen[middle] |= 1L << middle;
        while (waiting > 0) {
            int p = todo[--waiting], along = p % side - middle, up = p / side - middle;
            left = Math.min(left, along); right = Math.max(right, along); bottom = Math.min(bottom, up); top = Math.max(top, up);
            if (right - left >= MAX || top - bottom >= MAX) return null;
            if (plane.at(along, up) == Cell.PORTAL) lit++;
            for (int way = 0; way < 4; way++) {
                int a = along + (way == 0 ? 1 : way == 1 ? -1 : 0), u = up + (way == 2 ? 1 : way == 3 ? -1 : 0);
                Cell c = plane.at(a, u);
                if (c == Cell.FRAME) continue;
                if (!inside(c) || Math.abs(a) >= MAX || Math.abs(u) >= MAX) return null;
                if ((seen[u + middle] >>> a + middle & 1) != 0) continue;
                seen[u + middle] |= 1L << a + middle;
                todo[waiting++] = (u + middle) * side + a + middle;
            }
        }
        List<Integer> out = new ArrayList<>();
        boolean room = false;
        for (int up = bottom; up <= top; up++) {
            out.add((int) (seen[up + middle] >>> left + middle));
            room |= up > bottom && (out.get(up - bottom) & out.get(up - bottom - 1)) != 0;
        }
        return room ? new Shape(left, bottom, List.copyOf(out), lit) : null;
    }

    /** The opening around this place, running along this axis, in a frame of this block; null when there is none. */
    public static Opening at(BlockGetter level, BlockPos pos, Direction.Axis axis, Block frame) {
        Direction along = along(axis);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        Shape s = find((a, up) -> cell(level.getBlockState(at.setWithOffset(pos, along.getStepX() * a, up, along.getStepZ() * a)), frame));
        if (s == null) return null;
        int before = Integer.numberOfTrailingZeros(s.rows.get(0));
        return new Opening(pos.relative(along, s.left + before).above(s.bottom), axis, before, s.rows, s.lit);
    }

    /** One of ours, of the smallest size and not lit yet, with its lowest corner here. */
    static Opening smallest(BlockPos corner, Direction.Axis axis) { return new Opening(corner, axis, 0, Collections.nCopies(MIN_HEIGHT, (1 << MIN_WIDTH) - 1), 0); }

    /** Fire counts as empty, as in vanilla: a click that came before the frame was closed leaves one. */
    private static Cell cell(BlockState state, Block frame) {
        if (state.is(frame)) return Cell.FRAME;
        if (state.getBlock() instanceof CopyPortalBlock) return Cell.PORTAL;
        return state.isAir() || state.is(BlockTags.FIRE) ? Cell.EMPTY : Cell.OTHER;
    }

    /** The way a portal's width is counted: from its lowest corner towards the east or the south, as the game does. */
    static Direction along(Direction.Axis axis) { return Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE); }

    /** Whether every block of the opening is lit. */
    public boolean whole() { return lit == rows.stream().mapToInt(Integer::bitCount).sum(); }

    /** Whether this place lies in the opening. */
    boolean contains(BlockPos pos) {
        int along = axis == Direction.Axis.X ? pos.getX() - corner.getX() : pos.getZ() - corner.getZ(), out = axis == Direction.Axis.X ? pos.getZ() - corner.getZ() : pos.getX() - corner.getX();
        int up = pos.getY() - corner.getY(), column = along + before;
        return out == 0 && up >= 0 && up < rows.size() && column >= 0 && column < MAX && (rows.get(up) >> column & 1) != 0;
    }

    /**
     * Where somebody stands who comes out of an opening: the largest rectangle in it that has the frame under some of its
     * lowest row and room for a person, as low as there is one. All of it when the opening is a rectangle. Pure.
     */
    static Part standing(List<Integer> rows) {
        for (int bottom = 0; bottom < rows.size() - 1; bottom++) {
            int floor = rows.get(bottom) & ~(bottom == 0 ? 0 : rows.get(bottom - 1));
            Part best = null;
            for (int left = 0; left < MAX; left++) for (int width = 1; left + width <= MAX; width++) {
                int want = (1 << width) - 1 << left, height = 0;
                if ((rows.get(bottom) & want) != want) break;
                if ((floor & want) == 0) continue;
                while (bottom + height < rows.size() && (rows.get(bottom + height) & want) == want) height++;
                if (height >= 2 && (best == null || width * height > best.width * best.height)) best = new Part(left, bottom, width, height);
            }
            if (best != null) return best;
        }
        throw new IllegalStateException("an opening without room for a person: " + rows); // find never gives one
    }

    /** As the game's own travelling code wants it: a rectangle, where people stand. */
    BlockUtil.FoundRectangle rectangle() {
        Part p = standing(rows);
        return new BlockUtil.FoundRectangle(corner.relative(along(axis), p.left - before).above(p.bottom), p.width, p.height);
    }

    /** Fills the opening with the portal, all at once: its blocks don't ask each other whether the frame still stands (18, as vanilla). Server thread. */
    public void light(Level level) {
        BlockState portal = CopyPortalBlock.state(axis);
        for (int up = 0; up < rows.size(); up++) for (int i = 0; i < MAX; i++)
            if ((rows.get(up) >> i & 1) != 0) level.setBlock(corner.relative(along(axis), i - before).above(up), portal, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }
}
