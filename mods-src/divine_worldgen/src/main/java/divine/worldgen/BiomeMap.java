package divine.worldgen;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.DataOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.zip.GZIPOutputStream;

/**
 * The measure of a dimension's biome map (biome rates, D-059): asks the dimension's map for the biome at a point every
 * few blocks over a wide square, at a few heights, without loading or generating any land, and writes each biome's and
 * each mod's share of the points, how wide their patches are (the average run along the rows), and, where a biome
 * library's folder can tell, whose cell each point is in (the library's own draw, before the climate decides).
 * Result: divine_worldgen/biomes-NAME.json, and the first height's map point by point in biomes-NAME.grid (to compare
 * two maps exactly).
 * <p>
 * Test tooling kept in the mod's package, like Survey. It runs on a thread of its own: a dimension's map is read by
 * the game's world-generation threads all the time, so reading it from one more is what it is built for; nothing here
 * touches the world.
 */
public final class BiomeMap {
    /** A biome library's folder says whose cell a point of its map is in; null where the map isn't that library's. */
    public interface CellReader {
        String owner(ServerLevel level, BiomeSource source, int quartX, int quartY, int quartZ);
    }

    private record Reader(String library, CellReader reader) { }

    private static final List<Reader> READERS = new CopyOnWriteArrayList<>();
    private static volatile String running;

    private BiomeMap() { }

    /** A library that wraps a dimension's map in its own says what it wrapped (null: not its map), so each library's cells are read from its own map. */
    private static final List<java.util.function.Function<BiomeSource, BiomeSource>> UNWRAP = new CopyOnWriteArrayList<>();

    public static void addUnwrapper(java.util.function.Function<BiomeSource, BiomeSource> inner) { UNWRAP.add(inner); }

    /**
     * A dimension's map and the maps it wraps, outermost first. A library's folder looks for its own map here, never
     * only at the dimension's outermost one: another library may have wrapped it (found on the large pack).
     */
    public static List<BiomeSource> layers(BiomeSource source) {
        List<BiomeSource> out = new ArrayList<>();
        for (BiomeSource s = source; s != null && out.size() < 8; ) {
            out.add(s);
            BiomeSource next = null;
            for (var u : UNWRAP) { next = u.apply(s); if (next != null) break; }
            s = next;
        }
        return out;
    }

    /** Called by a library's folder when its mod is installed. */
    public static void addCellReader(String library, CellReader reader) { READERS.add(new Reader(library, reader)); }

    static String progress() { return running; }

    /** Counts and run lengths of one kind of label (a biome, a mod, a cell's owner) along the rows. */
    private static final class Tally {
        final Map<Object, long[]> byKey = new LinkedHashMap<>(); // points, runs
        Object last;
        long runs, points;

        void rowStart() { last = null; }

        void add(Object key) {
            long[] c = byKey.get(key);
            if (c == null) byKey.put(key, c = new long[2]);
            c[0]++;
            points++;
            if (key != last && !key.equals(last)) { c[1]++; runs++; last = key; }
        }

        JsonObject counts() { JsonObject o = new JsonObject(); sorted().forEach((k, c) -> o.addProperty(k, c[0])); return o; }

        /** the average length, in blocks, of an unbroken run of each label along a row */
        JsonObject runBlocks(int step) { JsonObject o = new JsonObject(); sorted().forEach((k, c) -> o.addProperty(k, round1(step * (double) c[0] / Math.max(1, c[1])))); return o; }

        double meanRun(int step) { return round1(step * (double) points / Math.max(1, runs)); }

        private Map<String, long[]> sorted() { Map<String, long[]> m = new TreeMap<>(); byKey.forEach((k, c) -> m.put(String.valueOf(k), c)); return m; }
    }

    private static double round1(double v) { return Math.round(v * 10) / 10.0; }

    /**
     * Starts a reading: a square of side 2 x half blocks around x, z, a point every step blocks. The answer comes at
     * once; {@code done} is told when the file is written.
     */
    static String start(ServerLevel level, String name, int x, int z, int half, int step, Consumer<String> done) {
        if (running != null) return "a reading is running already (" + running + ")";
        step = Math.max(4, step & ~3);
        int side = 2 * (half / step) + 1;
        if ((long) side * side > 4_000_000L) return "too many points (" + (long) side * side + "): at most 4 million; use a larger step";
        var source = level.getChunkSource().getGenerator().getBiomeSource();
        Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
        var type = level.dimensionType();
        int top = type.minY() + (type.hasCeiling() ? type.logicalHeight() / 2 : type.height() - 1);
        int low = type.minY() + (top - type.minY()) / 4;
        int[] heights = type.hasCeiling() ? new int[]{top, type.minY() + type.logicalHeight() - 8, low} : new int[]{top, low};
        String[] labels = type.hasCeiling() ? new String[]{"middle", "high", "low"} : new String[]{"surface", "low"};
        JsonObject values = BiomeValues.describe(level.getServer());
        final int st = step;
        running = name + ": 0%";
        Thread t = new Thread(() -> {
            try {
                done.accept(read(level, source, sampler, name, x, z, st, side, heights, labels, values));
            } catch (Throwable ex) {
                DivineWorldgen.LOG.error("divine_worldgen: the biome map reading {} failed", name, ex);
                done.accept("biome map " + name + " failed: " + ex);
            } finally {
                running = null;
            }
        }, "divine-biome-map");
        t.setDaemon(true);
        t.start();
        return "reading the biome map of " + level.dimension().location() + ": " + side + " x " + side + " points, one every " + step + " blocks, around " + x + ", " + z
                + ", at y " + java.util.Arrays.toString(heights) + " (no land is generated)";
    }

    private static String read(ServerLevel level, BiomeSource source, Climate.Sampler sampler, String name, int x0, int z0, int step, int side,
                               int[] heights, String[] labels, JsonObject values) throws Exception {
        long t0 = System.nanoTime();
        JsonArray levels = new JsonArray();
        int halfPoints = side / 2;
        Map<Holder<Biome>, String> names = new IdentityHashMap<>();
        Map<Holder<Biome>, String> mods = new IdentityHashMap<>();
        List<String> palette = new ArrayList<>();
        Map<Holder<Biome>, Integer> paletteIds = new IdentityHashMap<>();
        List<BiomeSource> layers = layers(source);
        // the map as the land is made from it: with the dimension's biome shares over it, where it has any (BiomeShare, a trial)
        net.minecraft.world.level.biome.BiomeResolver asked = BiomeShare.over(level, source);
        BiomeShare.resetCounts(level);
        short[] grid = new short[side * side];
        for (int h = 0; h < heights.length; h++) {
            int qy = QuartPos.fromBlock(heights[h]);
            Tally biomes = new Tally(), byMod = new Tally();
            Tally[] cells = new Tally[h == 0 ? READERS.size() : 0];
            for (int i = 0; i < cells.length; i++) cells[i] = new Tally();
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            for (int row = 0; row < side; row++) {
                int qz = QuartPos.fromBlock(z0 + (row - halfPoints) * step);
                biomes.rowStart(); byMod.rowStart();
                for (Tally c : cells) c.rowStart();
                for (int col = 0; col < side; col++) {
                    int qx = QuartPos.fromBlock(x0 + (col - halfPoints) * step);
                    Holder<Biome> b = asked.getNoiseBiome(qx, qy, qz, sampler);
                    String id = names.get(b);
                    if (id == null) {
                        id = b.unwrapKey().map(k -> k.location().toString()).orElse("?");
                        names.put(b, id);
                        mods.put(b, id.contains(":") ? id.substring(0, id.indexOf(':')) : "?");
                    }
                    biomes.add(id);
                    byMod.add(mods.get(b));
                    sha.update(id.getBytes(StandardCharsets.UTF_8));
                    sha.update((byte) 0);
                    if (h == 0) {
                        Integer p = paletteIds.get(b);
                        if (p == null) { palette.add(id); paletteIds.put(b, p = palette.size() - 1); }
                        grid[row * side + col] = (short) (int) p;
                        for (int i = 0; i < cells.length; i++) {
                            String owner = null;
                            for (int k = 0; k < layers.size() && owner == null; k++) owner = READERS.get(i).reader().owner(level, layers.get(k), qx, qy, qz);
                            if (owner != null) cells[i].add(owner);
                        }
                    }
                }
                running = name + ": " + (100 * (h * side + row + 1) / (heights.length * side)) + "%";
            }
            JsonObject l = new JsonObject();
            l.addProperty("label", labels[h]);
            l.addProperty("y", heights[h]);
            l.addProperty("points", biomes.points);
            l.add("biomes", biomes.counts());
            l.add("mods", byMod.counts());
            l.add("biomeRunBlocks", biomes.runBlocks(step));
            l.add("modRunBlocks", byMod.runBlocks(step));
            l.addProperty("meanBiomeRunBlocks", biomes.meanRun(step));
            JsonObject cellCounts = new JsonObject(), cellRuns = new JsonObject();
            for (int i = 0; i < cells.length; i++) {
                if (cells[i].points == 0) continue;
                cellCounts.add(READERS.get(i).library(), cells[i].counts());
                cellRuns.addProperty(READERS.get(i).library(), cells[i].meanRun(step));
            }
            l.add("cells", cellCounts);
            l.add("meanCellRunBlocks", cellRuns);
            StringBuilder hex = new StringBuilder();
            for (byte by : sha.digest()) hex.append(String.format("%02x", by));
            l.addProperty("fingerprint", hex.toString());
            levels.add(l);
        }
        long nanos = System.nanoTime() - t0;
        long points = (long) side * side * heights.length;
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        o.addProperty("dimension", level.dimension().location().toString());
        o.addProperty("centre", x0 + "," + z0);
        o.addProperty("step", step);
        o.addProperty("side", side);
        o.addProperty("blocksAcross", (side - 1) * step);
        o.addProperty("points", points);
        o.addProperty("millis", nanos / 1_000_000);
        o.addProperty("microsPerPoint", round1(nanos / 1000.0 / points));
        o.addProperty("source", source.getClass().getName());
        o.add("levels", levels);
        o.add("values", values);
        JsonObject shares = BiomeShare.counts(level);
        if (shares != null) o.add("shares", shares);
        // what a new chunk's biomes cost: the questions a chunk asks (4 x 4 columns at every height) for 256 chunks spread
        // over the square, of the map as it is and, where the dimension has shares, with them (BiomeShare, a trial)
        JsonObject fill = new JsonObject();
        int minQ = QuartPos.fromBlock(level.getMinBuildHeight()), maxQ = QuartPos.fromBlock(level.getMaxBuildHeight());
        for (int pass = 0; pass < (shares == null ? 1 : 2); pass++) {
            net.minecraft.world.level.biome.BiomeResolver r = pass == 0 ? source : asked;
            BiomeShare.resetCounts(level);
            long f0 = System.nanoTime();
            for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) {
                int cx = QuartPos.fromBlock(x0 + (i * side / 16 - halfPoints) * step) & ~3, cz = QuartPos.fromBlock(z0 + (j * side / 16 - halfPoints) * step) & ~3;
                for (int y = minQ; y < maxQ; y += 4) for (int a = 0; a < 4; a++) for (int b = 0; b < 4; b++) for (int c = 0; c < 4; c++) r.getNoiseBiome(cx + a, y + b, cz + c, sampler);
            }
            fill.addProperty(pass == 0 ? "mapMicrosPerChunk" : "withSharesMicrosPerChunk", round1((System.nanoTime() - f0) / 1000.0 / 256));
            if (pass == 1) fill.add("shares", BiomeShare.counts(level));
        }
        o.add("chunkFill", fill);
        Path dir = FMLPaths.GAMEDIR.get().resolve(DivineWorldgen.MOD_ID);
        Files.createDirectories(dir);
        // the first height's map, point by point: the names, then a number per point
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(dir.resolve("biomes-" + name + ".grid"))))) {
            out.writeInt(side);
            out.writeInt(palette.size());
            for (String s : palette) out.writeUTF(s);
            for (short v : grid) out.writeShort(v);
        }
        Files.writeString(dir.resolve("biomes-" + name + ".json"), new GsonBuilder().setPrettyPrinting().create().toJson(o), StandardCharsets.UTF_8);
        JsonObject first = levels.get(0).getAsJsonObject();
        return "biome map " + name + " of " + level.dimension().location() + ": " + points + " points in " + nanos / 1_000_000 + " ms (" + round1(nanos / 1000.0 / points)
                + " microseconds each); at the " + first.get("label").getAsString() + ", by mod " + first.get("mods") + "; a biome runs " + first.get("meanBiomeRunBlocks") + " blocks on average";
    }
}
