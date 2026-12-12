package divine.worldgen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Pair;
import divine.worldgen.mixin.MultiNoiseBiomeSourceInvoker;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * A TRIAL (2026-12-12, the owner's "one system, for mods we haven't met"): a biome's share of a dimension's land, set
 * on the answer to "which biome is here" and not through any library's own dials, so it holds for a map made any way
 * (the game's climate list, a datapack's, a library's regions, slices or cells, a mod's own map).
 * <p>
 * The rule, one for a biome and for a whole mod: the dimension is cut into large cells with wavy edges, laid out from
 * the world's seed; a biome with a share of 0.3 is allowed in 3 cells of 10 (a mod's share: all its biomes together,
 * in the same cells). Where the map answers a biome its cell doesn't allow, another is found:
 * <ol>
 * <li>where the dimension's map is the game's climate map (vanilla's, a datapack's, a mod's added to it, with a
 * library's regions over it or not): the biome of the game's own climate list that fits the place's climate next best
 * and that the cell allows. The ground's shape is part of that climate, so a river stays a river and a peak a peak;</li>
 * <li>on any other map (a mod's own): the map is asked again further and further out from the place, and the first
 * biome the cell allows that is no thin strip is used: the neighbours grow over the gap. (On a climate map this way
 * was tried first and put rivers and oceans on dry land.)</li>
 * </ol>
 * Nothing is random at play time: the same seed and shares give the same land.
 * <p>
 * It never puts a map of its own in the dimension's place (mods look for the game's map by its type, and replace it
 * when the server starts): it wraps only the question, where a chunk's biomes are filled (mixin/ChunkAccessMixin) and
 * in the measure (BiomeMap). Not yet covered, for a real build: structures' biome checks, /locate biome, the spawn
 * search; the shares fixed when a world is made (here: config/divine_worldgen_share.json, read at every start, a
 * test's file); the design file.
 * <p>
 * Read by world-generation threads: a dimension's shares are a snapshot, never changed once made (C-07); the path of a
 * biome with no share is one lookup (C-10).
 */
public final class BiomeShare {
    private BiomeShare() { }

    /** How far out, in quarts (4 blocks), the map is asked again for a refused place. */
    private static final int[] RINGS = {2, 3, 4, 6, 8, 12, 16, 24, 32, 48, 64, 96, 128, 192, 256};
    private static final int[] DX = {1, 1, 0, -1, -1, -1, 0, 1}, DZ = {0, 1, 1, 1, 0, -1, -1, -1};

    /** One biome's shares in a dimension, worked out once: its own, its mod's, and the numbers their cells' draws are salted with. */
    private record Share(float biome, float mod, long biomeSalt, long modSalt) { }

    private static final Share NONE = new Share(1, 1, 0, 0);

    /** What the layer did since the counters were reset (the measure resets them): only on the rare path. */
    public static final class Counts {
        final LongAdder refused = new LongAdder(), searched = new LongAdder(), asked = new LongAdder(), unfilled = new LongAdder(), chunks = new LongAdder(), byClimate = new LongAdder();
        /** Which biomes filled the refused places, and how they were found (0: the climate list, 1: further out): for the trial's report. */
        final Map<Holder<Biome>, LongAdder[]> fillers = new ConcurrentHashMap<>();

        void filled(Holder<Biome> c, int how) { fillers.computeIfAbsent(c, k -> new LongAdder[]{new LongAdder(), new LongAdder()})[how].increment(); }

        JsonObject json() {
            JsonObject o = new JsonObject();
            o.addProperty("refused", refused.sum());
            o.addProperty("searched", searched.sum());
            o.addProperty("askedAgain", asked.sum());
            o.addProperty("filledByClimate", byClimate.sum());
            o.addProperty("unfilled", unfilled.sum());
            o.addProperty("chunksFilled", chunks.sum());
            JsonObject f = new JsonObject();
            fillers.entrySet().stream().sorted((x, y) -> Long.compare(y.getValue()[0].sum() + y.getValue()[1].sum(), x.getValue()[0].sum() + x.getValue()[1].sum())).limit(12)
                    .forEach(e -> f.addProperty(e.getKey().unwrapKey().map(k -> k.location().toString()).orElse("?"), e.getValue()[0].sum() + " by climate, " + e.getValue()[1].sum() + " from further out"));
            o.add("fillers", f);
            return o;
        }

        void reset() { refused.reset(); searched.reset(); asked.reset(); unfilled.reset(); chunks.reset(); byClimate.reset(); fillers.clear(); }
    }

    /** The game's climate list of a dimension, laid flat: entry i fits a climate between lo[i][k] and hi[i][k] in each of the six readings. */
    private record ClimateList(long[][] lo, long[][] hi, long[] offset, Holder<Biome>[] biome) { }

    /** A dimension's shares: a snapshot. */
    public static final class Dim {
        final long seed;
        final int cell; // a cell's width in quarts
        final Map<String, Float> mods, biomes;
        final ClimateList list; // null: the dimension's map isn't the game's climate map
        final Map<Holder<Biome>, Share> known = new ConcurrentHashMap<>();
        final Counts counts = new Counts();
        private final double warp, wave;

        Dim(long seed, int cellBlocks, Map<String, Float> mods, Map<String, Float> biomes, ClimateList list) {
            this.seed = seed;
            this.cell = Math.max(16, cellBlocks / 4);
            this.mods = Map.copyOf(mods);
            this.biomes = Map.copyOf(biomes);
            this.list = list;
            this.warp = cell * 0.18;
            this.wave = 2 * Math.PI / (cell * 0.83);
        }

        private Share share(Holder<Biome> b) {
            Share s = known.get(b);
            if (s != null) return s;
            ResourceLocation id = b.unwrapKey().map(ResourceKey::location).orElse(null);
            if (id == null) s = NONE;
            else {
                float own = biomes.getOrDefault(id.toString(), 1F), mod = mods.getOrDefault(id.getNamespace(), 1F);
                s = own >= 1 && mod >= 1 ? NONE : new Share(own, mod, mix(id.toString().hashCode() * 0x9E3779B97F4A7C15L), mix(id.getNamespace().hashCode() * 0xC2B2AE3D27D4EB4FL));
            }
            known.put(b, s);
            return s;
        }

        /** The cell a place is in: the nearest of the cells' centres (one a square of the grid, moved about inside it), after the place is pushed along a wave so that no edge is straight. */
        private long cellAt(int qx, int qz) {
            double x = qx + warp * Math.sin(qz * wave + 1.3), z = qz + warp * Math.sin(qx * wave + 4.1);
            int gx = (int) Math.floor(x / cell), gz = (int) Math.floor(z / cell);
            double best = Double.MAX_VALUE;
            long id = 0;
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
                long h = mix(seed ^ mix((gx + i) * 0x9E3779B97F4A7C15L + (gz + j) * 0xC2B2AE3D27D4EB4FL));
                double cx = (gx + i + unit(h)) * cell, cz = (gz + j + unit(mix(h))) * cell;
                double d = (cx - x) * (cx - x) + (cz - z) * (cz - z);
                if (d < best) { best = d; id = h; }
            }
            return id;
        }

        private static boolean allows(Share s, long cellId) {
            return s == NONE || (s.biome >= 1 || unit(mix(cellId ^ s.biomeSalt)) < s.biome) && (s.mod >= 1 || unit(mix(cellId ^ s.modSalt)) < s.mod);
        }

        /** A thread's last answers for refused columns: a chunk asks the same column at every height, and gets the same answer without the search. */
        private static final class Columns {
            static final int SIZE = 256;
            final int[] x = new int[SIZE], z = new int[SIZE];
            final Object[] refused = new Object[SIZE], answer = new Object[SIZE];
        }

        private final ThreadLocal<Columns> columns = ThreadLocal.withInitial(Columns::new);

        /** The biome at a place, by this dimension's shares. */
        @SuppressWarnings("unchecked")
        public Holder<Biome> at(BiomeResolver map, int qx, int qy, int qz, Climate.Sampler sampler) {
            Holder<Biome> b = map.getNoiseBiome(qx, qy, qz, sampler);
            Share s = share(b);
            if (s == NONE) return b;
            long cellId = cellAt(qx, qz);
            if (allows(s, cellId)) return b;
            counts.refused.increment();
            Columns col = columns.get();
            int slot = (qx * 31 + qz) & (Columns.SIZE - 1);
            if (col.refused[slot] == b && col.x[slot] == qx && col.z[slot] == qz) return (Holder<Biome>) col.answer[slot];
            Holder<Biome> found = search(map, b, cellId, qx, qy, qz, sampler);
            col.x[slot] = qx; col.z[slot] = qz; col.refused[slot] = b; col.answer[slot] = found;
            return found;
        }

        /** Another biome for a place whose own is refused in its cell; the place's own if nothing else is within reach. */
        private Holder<Biome> search(BiomeResolver map, Holder<Biome> b, long cellId, int qx, int qy, int qz, Climate.Sampler sampler) {
            counts.searched.increment();
            if (list != null) {
                // the game's climate list: the entry that fits this place's climate best among the biomes the cell allows
                Climate.TargetPoint t = sampler.sample(qx, qy, qz);
                counts.asked.increment();
                long[] v = {t.temperature(), t.humidity(), t.continentalness(), t.erosion(), t.depth(), t.weirdness()};
                long best = Long.MAX_VALUE;
                Holder<Biome> pick = null;
                for (int i = 0; i < list.biome.length; i++) {
                    long[] lo = list.lo[i], hi = list.hi[i];
                    long f = list.offset[i] * list.offset[i];
                    for (int k = 0; k < 6 && f < best; k++) {
                        long d = v[k] > hi[k] ? v[k] - hi[k] : v[k] < lo[k] ? lo[k] - v[k] : 0;
                        f += d * d;
                    }
                    if (f >= best) continue;
                    Holder<Biome> c = list.biome[i];
                    if (c == b || c != pick && !allows(share(c), cellId)) continue;
                    best = f;
                    pick = c;
                }
                if (pick != null) { counts.byClimate.increment(); counts.filled(pick, 0); return pick; }
                counts.unfilled.increment();
                return b;
            }
            // a map of another kind: the same map further and further out from the place, four ways at each distance (along
            // the axes, then across them): the first biome the cell allows that is no thin strip (it must still be there 64
            // blocks further, or twice as far)
            Holder<Biome> last = b; // the answer refused last: not judged twice in a row
            int asked = 0;
            for (int r = 0; r < RINGS.length; r++) for (int d = r & 1; d < 8; d += 2) {
                int ring = RINGS[r];
                Holder<Biome> c = map.getNoiseBiome(qx + DX[d] * ring, qy, qz + DZ[d] * ring, sampler);
                asked++;
                if (c == b || c == last) continue;
                if (allows(share(c), cellId)) {
                    int further = ring + Math.max(16, ring);
                    asked++;
                    if (map.getNoiseBiome(qx + DX[d] * further, qy, qz + DZ[d] * further, sampler) == c) { counts.asked.add(asked); counts.filled(c, 1); return c; }
                } else last = c;
            }
            counts.asked.add(asked);
            counts.unfilled.increment();
            return b;
        }

        /** The same question, answered by this dimension's shares. */
        public BiomeResolver over(BiomeResolver map) { return (x, y, z, sampler) -> at(map, x, y, z, sampler); }
    }

    private static volatile JsonObject settings; // the test's file, read when the server is about to start
    private static final Map<ResourceKey<Level>, Object> DIMS = new ConcurrentHashMap<>();
    private static final Object OFF = new Object();

    static Path file() { return FMLPaths.CONFIGDIR.get().resolve("divine_worldgen_share.json"); }

    /** The server is about to start: the shares are read again; no file, no shares. */
    static String load() {
        DIMS.clear();
        settings = null;
        Path f = file();
        if (!Files.isRegularFile(f)) return "biome shares (trial): no " + f.getFileName() + ", off";
        try {
            settings = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            return "biome shares (trial): " + settings;
        } catch (Exception ex) {
            DivineWorldgen.LOG.error("divine_worldgen: {} can't be read; biome shares are off", f, ex);
            return "biome shares (trial): unreadable, off";
        }
    }

    /** A dimension's shares; null where it has none. First asked for when its land is first made or measured: after every mod has set the dimension's map up. */
    public static Dim of(ServerLevel level) {
        Object d = DIMS.get(level.dimension());
        if (d == null) d = DIMS.computeIfAbsent(level.dimension(), k -> make(level));
        return d == OFF ? null : (Dim) d;
    }

    private static Object make(ServerLevel level) {
        JsonObject all = settings;
        if (all == null || !all.has("dimensions")) return OFF;
        JsonObject d = all.getAsJsonObject("dimensions").getAsJsonObject(level.dimension().location().toString());
        if (d == null) return OFF;
        Map<String, Float> mods = floats(d.getAsJsonObject("mods")), biomes = floats(d.getAsJsonObject("biome"));
        if (mods.isEmpty() && biomes.isEmpty()) return OFF;
        int cell = d.has("cell") ? d.get("cell").getAsInt() : all.has("cell") ? all.get("cell").getAsInt() : 1024;
        ClimateList list = climateList(level);
        DivineWorldgen.LOG.info("divine_worldgen: biome shares (trial) apply in {}: cells of {} blocks, mods {}, biomes {}; a refused place is filled from {}", level.dimension().location(), cell, mods, biomes,
                list == null ? "its neighbours (the map isn't the game's climate map)" : "the game's climate list (" + list.biome.length + " entries)");
        return new Dim(level.getSeed(), cell, mods, biomes, list);
    }

    /** The game's climate list of a dimension whose map is the game's climate map, under whatever wraps it; null for a map of another kind. */
    @SuppressWarnings("unchecked")
    private static ClimateList climateList(ServerLevel level) {
        for (BiomeSource layer : BiomeMap.layers(level.getChunkSource().getGenerator().getBiomeSource())) {
            if (!(layer instanceof MultiNoiseBiomeSource)) continue;
            List<Pair<Climate.ParameterPoint, Holder<Biome>>> values = ((MultiNoiseBiomeSourceInvoker) layer).divine$parameters().values();
            int n = values.size();
            ClimateList l = new ClimateList(new long[n][], new long[n][], new long[n], (Holder<Biome>[]) new Holder[n]);
            for (int i = 0; i < n; i++) {
                Climate.ParameterPoint p = values.get(i).getFirst();
                Climate.Parameter[] six = {p.temperature(), p.humidity(), p.continentalness(), p.erosion(), p.depth(), p.weirdness()};
                l.lo[i] = new long[6];
                l.hi[i] = new long[6];
                for (int k = 0; k < 6; k++) { l.lo[i][k] = six[k].min(); l.hi[i][k] = six[k].max(); }
                l.offset[i] = p.offset();
                l.biome[i] = values.get(i).getSecond();
            }
            return n == 0 ? null : l;
        }
        return null;
    }

    private static Map<String, Float> floats(JsonObject o) {
        Map<String, Float> m = new HashMap<>();
        if (o != null) for (Map.Entry<String, JsonElement> e : o.entrySet()) m.put(e.getKey(), Math.max(0F, Math.min(1F, e.getValue().getAsFloat())));
        return m;
    }

    /** The question "which biome is here" of a dimension, answered by its shares; the same question where it has none. */
    public static BiomeResolver over(ServerLevel level, BiomeResolver map) {
        Dim d = of(level);
        return d == null ? map : d.over(map);
    }

    /** A chunk's biomes are about to be filled (mixin/ChunkAccessMixin). */
    public static BiomeResolver forChunk(ServerLevel level, BiomeResolver map) {
        Dim d = of(level);
        if (d == null) return map;
        d.counts.chunks.increment();
        return d.over(map);
    }

    static JsonObject counts(ServerLevel level) {
        Dim d = of(level);
        return d == null ? null : d.counts.json();
    }

    static void resetCounts(ServerLevel level) {
        Dim d = of(level);
        if (d != null) d.counts.reset();
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** 0 to 1, from a mixed number. */
    private static double unit(long h) { return (h >>> 11) * 0x1.0p-53; }
}
