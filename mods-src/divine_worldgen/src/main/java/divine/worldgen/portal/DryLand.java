package divine.worldgen.portal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Where a portal may come out when the place that matches is sea (D-092): the places around it, nearest first, whose
 * ground is dry and level, by the terrain's own formula. No land is made for it: a dimension's generator can say which
 * biome a place has and how high its ground will stand, for any mod's terrain. What the formula can't know (a tree, a
 * house, a lava pool) is looked at on the real land afterwards (Room), and the search then goes on from where it was.
 * <p>
 * The two questions cost very differently (about 5 microseconds for the biome, up to 20 milliseconds for the ground
 * under heavy terrain mods), so the ground is asked only where the biome is no ocean and no river. An ocean no tag
 * names is still found out, by its ground.
 * <p>
 * Threads: made on the server thread; {@link #next} runs on a worker thread, one call at a time, and reads only what the
 * generator answers from fixed data. {@link #stop} may come from any thread.
 */
final class DryLand {
    /** What the search asks of a dimension. */
    interface Terrain {
        /** Open water by its biome: an ocean or a river. */
        boolean water(int x, int z);

        /** The first free height over the ground, under any water; under a roof, the floor nearest to where the portal comes from, 0 or less when there is none. */
        int ground(int x, int z);

        /** Inside the world's border. */
        boolean within(int x, int z);
    }

    /** Beside the place that matches, every 16 blocks as far as this: a portal over land shouldn't move far for a slope. */
    private static final int NEAR = 48, NEAR_STEP = 16;
    private static final int STEP = 64;

    private final Terrain terrain;
    private final int sea, x, z;
    private final boolean alongX;
    private final int reach;
    /** made by the first call of next, on its thread: sorting them takes about 10 ms */
    private List<int[]> offsets;
    private int index;
    private volatile boolean stopped;

    DryLand(Terrain terrain, int sea, BlockPos from, boolean alongX, int reach) {
        this.terrain = terrain;
        this.sea = sea;
        this.x = from.getX();
        this.z = from.getZ();
        this.alongX = alongX;
        this.reach = reach;
    }

    /** The places looked at, from the middle outwards. */
    static List<int[]> offsets(int reach) {
        List<int[]> out = new ArrayList<>();
        for (int dx = -NEAR; dx <= NEAR; dx += NEAR_STEP) for (int dz = -NEAR; dz <= NEAR; dz += NEAR_STEP)
            if (dx * dx + dz * dz <= reach * reach) out.add(new int[] { dx, dz });
        int n = reach / STEP;
        for (int i = -n; i <= n; i++) for (int j = -n; j <= n; j++) {
            int dx = i * STEP, dz = j * STEP;
            if ((Math.abs(dx) > NEAR || Math.abs(dz) > NEAR) && (long) dx * dx + (long) dz * dz <= (long) reach * reach) out.add(new int[] { dx, dz });
        }
        out.sort(Comparator.comparingLong(o -> (long) o[0] * o[0] + (long) o[1] * o[1]));
        return out;
    }

    /** The next nearest dry and level place, at its ground's height, or null when there is none left within reach (or the search was stopped). */
    BlockPos next() {
        if (offsets == null) offsets = offsets(reach);
        while (index < offsets.size() && !stopped) {
            int[] o = offsets.get(index++);
            int px = x + o[0], pz = z + o[1];
            if (!terrain.within(px, pz) || terrain.water(px, pz)) continue;
            int ground = terrain.ground(px, pz);
            if (ground > sea && level(px, pz, ground)) return new BlockPos(px, ground, pz);
        }
        return null;
    }

    /** Whether the ground is within a block of this height under the frame's width and two blocks out on either side. */
    private boolean level(int px, int pz, int ground) {
        int[][] around = alongX ? new int[][] { { 3, 0 }, { 1, 2 }, { 1, -2 } } : new int[][] { { 0, 3 }, { 2, 1 }, { -2, 1 } };
        for (int[] a : around) if (Math.abs(terrain.ground(px + a[0], pz + a[1]) - ground) > 1) return false;
        return true;
    }

    void stop() { stopped = true; }

    /** What a column of land holds at a height, as the generator describes it. */
    interface Column {
        /** Solid ground: no air, no liquid. */
        boolean ground(int y);

        /** Neither ground nor liquid. */
        boolean free(int y);
    }

    /** Free blocks a floor needs above it: a portal's opening and the top of its frame. */
    private static final int HEADROOM = 4;

    /**
     * Under a roof (the Nether and its copies) the highest ground is the roof itself. The floor taken is the one nearest
     * to a height, with ground under it and room for a portal, over the sea (there, of lava) and under the roof: the
     * first free height, or Integer.MIN_VALUE when the column has none. Pure.
     */
    static int floor(Column column, int near, int sea, int roof) {
        int best = Integer.MIN_VALUE, free = 0;
        for (int y = roof - 1; y > sea; y--) { // downwards, counting the free blocks passed
            if (column.free(y)) free++; else free = 0;
            if (free >= HEADROOM && column.ground(y - 1) && (best == Integer.MIN_VALUE || Math.abs(y - near) < Math.abs(best - near))) best = y;
        }
        return best;
    }

    /** A dimension's terrain as its generator describes it. Server thread; what it gives may be asked on any thread. */
    static Terrain of(ServerLevel level, int near) {
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        RandomState random = level.getChunkSource().randomState();
        BiomeSource biomes = generator.getBiomeSource();
        Climate.Sampler sampler = random.sampler();
        int seaQuart = QuartPos.fromBlock(generator.getSeaLevel());
        boolean roofed = level.dimensionType().hasCeiling();
        int sea = generator.getSeaLevel(), bottom = level.getMinBuildHeight(), roof = bottom + level.getLogicalHeight();
        WorldBorder border = level.getWorldBorder();
        double west = border.getMinX() + 16, east = border.getMaxX() - 16, north = border.getMinZ() + 16, south = border.getMaxZ() - 16;
        return new Terrain() {
            @Override public boolean water(int x, int z) {
                Holder<Biome> b = biomes.getNoiseBiome(QuartPos.fromBlock(x), seaQuart, QuartPos.fromBlock(z), sampler);
                return b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_DEEP_OCEAN) || b.is(BiomeTags.IS_RIVER);
            }

            @Override public int ground(int x, int z) {
                if (!roofed) return generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
                NoiseColumn blocks = generator.getBaseColumn(x, z, level, random);
                return floor(new Column() {
                    @Override public boolean ground(int y) { return blocks.getBlock(y).isSolid(); }
                    @Override public boolean free(int y) { return blocks.getBlock(y).isAir(); }
                }, near, sea, roof);
            }

            @Override public boolean within(int x, int z) { return x > west && x < east && z > north && z < south; }
        };
    }
}
