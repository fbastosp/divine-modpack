package divine.tools.testkit;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraftforge.fml.loading.FMLPaths;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * How far dry land is from a place at sea, and what finding it costs, with no land made (/testkit landsearch NAME PLACES
 * REACH STEP WIDTH, in the dimension of whoever asks): the numbers behind where an overworld copy's portal comes out. Places are
 * picked at random over 60,000 blocks; those whose ground lies under the sea are searched from, in rings of STEP blocks,
 * as far as REACH, for ground level over WIDTH blocks (4: the frame of the smallest portal; 23: of the widest).
 * <p>
 * Dry land is judged by what the dimension's own generator answers: a place whose biome is no ocean and no river (one
 * cheap look at the biome map), and whose ground, from the terrain's own formula, stands above the sea and is level for a
 * portal's width (a dearer look, so asked second). Nothing is read from the world and no chunk is made, so any thread may
 * do it: the places are shared out over the worker threads, and each search is timed by its own thread's work.
 * <p>
 * Writes divine_testkit/land-NAME.json (every search: from where, to where, how far, the looks it took, its time).
 */
final class LandSearch {
    /** One search: from a place at sea to the nearest dry land found, or none within reach (distance -1). */
    record Found(int x, int z, int toX, int toZ, int ground, double distance, int biomeLooks, int groundLooks, double ms) { }

    private LandSearch() { }

    static String measure(ServerLevel level, String name, int places, int reach, int step, int width) {
        ChunkGenerator gen = level.getChunkSource().getGenerator();
        RandomState random = level.getChunkSource().randomState();
        int sea = gen.getSeaLevel();
        Random dice = new Random(20261228L);
        int[][] at = new int[places][];
        for (int i = 0; i < places; i++) at[i] = new int[] { dice.nextInt(60001) - 30000, dice.nextInt(60001) - 30000 };
        long t0 = System.nanoTime();
        List<Found> found = IntStream.range(0, places).parallel().mapToObj(i -> {
            if (gen.getBaseHeight(at[i][0], at[i][1], Heightmap.Types.OCEAN_FLOOR_WG, level, random) >= sea) return null; // dry, or a shore: nothing to look for
            return search(level, gen, random, sea, at[i][0], at[i][1], reach, step, width);
        }).filter(java.util.Objects::nonNull).toList();
        double wall = (System.nanoTime() - t0) / 1e6;
        List<Double> distances = new ArrayList<>(), times = new ArrayList<>();
        int none = 0;
        for (Found f : found) { times.add(f.ms); if (f.distance < 0) none++; else distances.add(f.distance); }
        Collections.sort(distances);
        Collections.sort(times);
        JsonObject out = new JsonObject();
        out.addProperty("dimension", level.dimension().location().toString());
        out.addProperty("places", places);
        out.addProperty("atSea", found.size());
        out.addProperty("reach", reach);
        out.addProperty("step", step);
        JsonArray list = new JsonArray();
        found.stream().sorted(Comparator.comparingDouble(Found::distance).reversed()).forEach(f -> list.add(String.format(Locale.ROOT,
                "from %d %d to %d %d (ground %d): %.0f blocks, %d biome looks, %d ground looks, %.1f ms", f.x, f.z, f.toX, f.toZ, f.ground, f.distance, f.biomeLooks, f.groundLooks, f.ms)));
        out.add("searches", list);
        try {
            Path dir = FMLPaths.GAMEDIR.get().resolve(DivineTestkit.NAME);
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("land-" + name + ".json"), new GsonBuilder().setPrettyPrinting().create().toJson(out), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            return "could not write the searches: " + ex;
        }
        return String.format(Locale.ROOT, "%s: %d of %d places at sea; dry land within %d blocks for %d, none for %d; distance: median %.0f, 9 in 10 within %.0f, 99 in 100 within %.0f, farthest %.0f; "
                        + "one search's work: median %.1f ms, 9 in 10 within %.1f, longest %.1f; all together %.1f s",
                level.dimension().location(), found.size(), places, reach, distances.size(), none, at(distances, 0.5), at(distances, 0.9), at(distances, 0.99), at(distances, 1),
                at(times, 0.5), at(times, 0.9), at(times, 1), wall / 1000);
    }

    private static double at(List<Double> sorted, double share) {
        return sorted.isEmpty() ? -1 : sorted.get(Math.min(sorted.size() - 1, (int) Math.floor(share * sorted.size())));
    }

    /** The nearest dry land to a place, or the place itself when it is dry. Any thread. */
    static Found nearest(ServerLevel level, int x, int z, int reach, int step) {
        ChunkGenerator gen = level.getChunkSource().getGenerator();
        RandomState random = level.getChunkSource().randomState();
        int ground = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
        return ground > gen.getSeaLevel() ? new Found(x, z, x, z, ground, 0, 0, 1, 0) : search(level, gen, random, gen.getSeaLevel(), x, z, reach, step, 4);
    }

    /** From a place at sea, ring by ring outwards: the nearest dry and level place of the first ring that has one. Any thread. */
    private static Found search(ServerLevel level, ChunkGenerator gen, RandomState random, int sea, int x, int z, int reach, int step, int width) {
        ThreadMXBean clock = ManagementFactory.getThreadMXBean();
        long c0 = clock.getCurrentThreadCpuTime();
        BiomeSource biomes = gen.getBiomeSource();
        Climate.Sampler sampler = random.sampler();
        int biomeLooks = 0, groundLooks = 0;
        for (int r = step; r <= reach; r += step) {
            List<int[]> ring = new ArrayList<>();
            for (int d = -r; d <= r; d += step) {
                ring.add(new int[] { x + d, z - r });
                ring.add(new int[] { x + d, z + r });
                if (d != -r && d != r) { ring.add(new int[] { x - r, z + d }); ring.add(new int[] { x + r, z + d }); }
            }
            int[] best = null;
            double bestDistance = Double.MAX_VALUE;
            int bestGround = 0;
            for (int[] p : ring) {
                double distance = Math.hypot(p[0] - x, p[1] - z);
                if (distance >= bestDistance) continue;
                biomeLooks++;
                Holder<Biome> b = biomes.getNoiseBiome(QuartPos.fromBlock(p[0]), QuartPos.fromBlock(sea), QuartPos.fromBlock(p[1]), sampler);
                if (b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_DEEP_OCEAN) || b.is(BiomeTags.IS_RIVER)) continue;
                int ground = gen.getBaseHeight(p[0], p[1], Heightmap.Types.OCEAN_FLOOR_WG, level, random);
                groundLooks++;
                if (ground <= sea) continue;
                // level for the whole frame: every other block along its width, and two blocks out on either side of its middle
                boolean even = true;
                for (int w = 2; w < width + 2 && even; w += 2) {
                    int along = Math.min(w, width - 1);
                    groundLooks++;
                    even = Math.abs(gen.getBaseHeight(p[0] + along, p[1], Heightmap.Types.OCEAN_FLOOR_WG, level, random) - ground) <= 1;
                }
                for (int side = -2; side <= 2 && even; side += 4) {
                    groundLooks++;
                    even = Math.abs(gen.getBaseHeight(p[0] + width / 2, p[1] + side, Heightmap.Types.OCEAN_FLOOR_WG, level, random) - ground) <= 1;
                }
                if (!even) continue;
                best = p;
                bestDistance = distance;
                bestGround = ground;
            }
            if (best != null) return new Found(x, z, best[0], best[1], bestGround, bestDistance, biomeLooks, groundLooks, (clock.getCurrentThreadCpuTime() - c0) / 1e6);
        }
        return new Found(x, z, 0, 0, 0, -1, biomeLooks, groundLooks, (clock.getCurrentThreadCpuTime() - c0) / 1e6);
    }
}
