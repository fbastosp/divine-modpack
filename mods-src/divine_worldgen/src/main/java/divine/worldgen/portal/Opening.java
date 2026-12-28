package divine.worldgen.portal;

import net.minecraft.BlockUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The opening of a copy's portal inside its frame: its lowest corner, which way it runs, how wide and high it is, and how
 * many of its blocks are lit. The rules are the nether portal's (vanilla's PortalShape, which only knows obsidian and its
 * own block): 2 to 21 wide, 3 to 21 high, the frame closed on all four sides, its corners not needed.
 * <p>
 * {@link #find} is the shape alone, asked of a plane of cells, so it is tested without a game (OpeningTest); {@link #at}
 * asks it of a world. Any thread that may read the level it is given.
 */
public record Opening(BlockPos corner, Direction.Axis axis, int width, int height, int lit) {
    static final int MIN_WIDTH = 2, MIN_HEIGHT = 3, MAX = 21;

    /** What one place of the frame's plane holds, for this portal. */
    enum Cell { FRAME, EMPTY, PORTAL, OTHER }

    /** The plane the frame stands in, counted from the place asked about: along the portal, and up. */
    @FunctionalInterface
    interface Plane { Cell at(int along, int up); }

    /** Where the opening lies in its plane, from the place asked about. */
    record Shape(int left, int bottom, int width, int height, int lit) { }

    private static boolean inside(Cell c) { return c == Cell.EMPTY || c == Cell.PORTAL; }

    /** The opening around the place (0, 0) of the plane, or null when it isn't one a portal can fill. Pure. */
    static Shape find(Plane plane) {
        if (!inside(plane.at(0, 0))) return null;
        int bottom = 0;
        while (inside(plane.at(0, bottom - 1))) if (--bottom <= -MAX) return null;
        int left = 0;
        while (inside(plane.at(left - 1, bottom)) && plane.at(left - 1, bottom - 1) == Cell.FRAME) if (--left <= -MAX) return null;
        if (plane.at(left - 1, bottom) != Cell.FRAME) return null;
        int width = 0;
        while (width <= MAX && inside(plane.at(left + width, bottom)) && plane.at(left + width, bottom - 1) == Cell.FRAME) width++;
        if (width < MIN_WIDTH || width > MAX || plane.at(left + width, bottom) != Cell.FRAME) return null;
        int height = 0, lit = 0;
        while (height <= MAX) {
            int row = row(plane, left, bottom + height, width);
            if (row < 0) break;
            lit += row;
            height++;
        }
        if (height < MIN_HEIGHT || height > MAX) return null;
        for (int i = 0; i < width; i++) if (plane.at(left + i, bottom + height) != Cell.FRAME) return null;
        return new Shape(left, bottom, width, height, lit);
    }

    /** How many cells of a row are lit, or -1 when the row isn't one of the opening's (a side missing, something in it). */
    private static int row(Plane plane, int left, int up, int width) {
        if (plane.at(left - 1, up) != Cell.FRAME || plane.at(left + width, up) != Cell.FRAME) return -1;
        int lit = 0;
        for (int i = 0; i < width; i++) {
            Cell c = plane.at(left + i, up);
            if (!inside(c)) return -1;
            if (c == Cell.PORTAL) lit++;
        }
        return lit;
    }

    /** The opening around this place, running along this axis, in a frame of this block; null when there is none. */
    public static Opening at(BlockGetter level, BlockPos pos, Direction.Axis axis, Block frame) {
        Direction along = along(axis);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        Shape s = find((a, up) -> cell(level.getBlockState(at.setWithOffset(pos, along.getStepX() * a, up, along.getStepZ() * a)), frame));
        return s == null ? null : new Opening(pos.relative(along, s.left).above(s.bottom), axis, s.width, s.height, s.lit);
    }

    /** Fire counts as empty, as in vanilla: a click that came before the frame was closed leaves one. */
    private static Cell cell(BlockState state, Block frame) {
        if (state.is(frame)) return Cell.FRAME;
        if (state.getBlock() instanceof CopyPortalBlock) return Cell.PORTAL;
        return state.isAir() || state.is(BlockTags.FIRE) ? Cell.EMPTY : Cell.OTHER;
    }

    /** The way a portal's width is counted: from its lowest corner towards the east or the south, as the game does. */
    static Direction along(Direction.Axis axis) { return Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE); }

    /** Whether every block of the opening is lit. */
    public boolean whole() { return lit == width * height; }

    /** Whether this place lies in the opening. */
    boolean contains(BlockPos pos) {
        BlockPos far = corner.relative(along(axis), width - 1).above(height - 1);
        return pos.getX() >= corner.getX() && pos.getX() <= far.getX() && pos.getY() >= corner.getY() && pos.getY() <= far.getY()
                && pos.getZ() >= corner.getZ() && pos.getZ() <= far.getZ();
    }

    /** As the game's own portal code wants it. */
    BlockUtil.FoundRectangle rectangle() { return new BlockUtil.FoundRectangle(corner, width, height); }

    /** Fills the opening with the portal, all at once: its blocks don't ask each other whether the frame still stands (18, as vanilla). Server thread. */
    public void light(Level level) {
        BlockState portal = CopyPortalBlock.state(axis);
        BlockPos.betweenClosed(corner, corner.relative(along(axis), width - 1).above(height - 1))
                .forEach(p -> level.setBlock(p, portal, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
    }
}
