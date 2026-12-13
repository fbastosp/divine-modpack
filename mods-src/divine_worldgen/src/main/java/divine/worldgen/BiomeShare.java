package divine.worldgen;

import com.google.gson.JsonObject;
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
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Biome shares (D-060): the one mechanism for how much of a dimension's land a mod's biomes, or a single biome, keep.
 * It acts on the answer to "which biome is here" and not through any biome library's own dials, so it holds for a map
 * made any way: the game's climate list, a datapack's, a library's regions, slices or cells, a mod's own map, and
 * mods we haven't met (the owner's principle of 2026-12-12).
 * <p>
 * <b>The rule.</b> A share is a number from 0 (never) to 1 (as the pack has it). The dimension is cut into large
 * cells with wavy edges, laid out from the world's seed (ShareCells). A biome with a share of 0.3 is let into 3 cells
 * of 10; a mod's share lets all its biomes into the same cells; "only" leaves every biome but vanilla's and the
 * listed ones at 0. Where the map answers a biome its cell doesn't let in, another takes its place:
 * <ol>
 * <li>on the game's climate map (vanilla's, a datapack's, a mod's biomes added to it, with a library's regions or
 * slices over it or not): the entry of the game's own climate list that fits the place's climate next best, among the
 * biomes the cell lets in. The ground's shape is part of that climate, so a river stays a river and a peak a peak;</li>
 * <li>on a map that draws biomes from weighted pools, where its library's folder says which ({@link Pools}): another
 * biome of the pool the refused one was drawn from, by the pool's own weights, the same one for the whole cell;</li>
 * <li>on any other map: the map asked again further and further out, and the first biome the cell lets in that is no
 * thin strip: the neighbours grow over the gap.</li>
 * </ol>
 * A biome can be made rarer or taken out, never commoner than the map makes it: it only grows where others shrink.
 * <p>
 * <b>Fixed with the world</b> (D-058): a dimension's shares are the world's own (BiomeValues), decided when the world
 * is made, so the same seed and shares give the same land for as long as the world lives.
 * <p>
 * <b>Where it sits.</b> It never puts a map of its own in the dimension's place (mods look for the game's map by its
 * type, and replace it when the server starts): it wraps only the question, where a new chunk's biomes are filled
 * (mixin/ChunkAccessMixin) and where the game asks the map directly, for a structure's biome, a search for a biome and
 * a place whose chunk isn't made yet (mixin/BiomeSourceMixin, StructureMixin, ServerLevelMixin), and in the measure
 * (BiomeMap). A structure the shares leave no biome to in a dimension is also left out of the game's searches for
 * structures there (mixin/ChunkGeneratorMixin): it can never start, and the game would try every spot out to its
 * limit, holding the server for minutes.
 * <p>
 * <b>Threads</b> (C-03, C-04): a dimension's shares are a snapshot made on the server thread as the level loads,
 * before any of its land is made, published in one write and never changed; world-generation threads only read it.
 * <b>Cost</b> (C-23): with no shares anywhere, one read of an empty list; in a dimension with shares, a biome with
 * none costs one lookup; a refused column is searched once per chunk (the chunk's own memory of its 16 columns, no
 * thread-local, nothing kept after the chunk).
 */
public final class BiomeShare {
    private BiomeShare() { }

    /** How far out, in quarts (4 blocks), a map with no list and no pools is asked again for a refused place. */
    private static final int[] RINGS = {2, 3, 4, 6, 8, 12, 16, 24, 32, 48, 64, 96, 128, 192, 256};
    private static final int[] DX = {1, 1, 0, -1, -1, -1, 0, 1}, DZ = {0, 1, 1, 1, 0, -1, -1, -1};

    // ------------------------------------------------------------------ what a library's folder can add
    /** The weighted pool a biome is drawn from on some map: its entries with their weights, and the biome it is a part of, if any (it is tried first). */
    public record Pool(Holder<Biome> parent, Holder<Biome>[] biomes, float[] weights) { }

    /** A map that draws its biomes from weighted pools, as its library's folder reads it. Asked from world-generation threads: it must answer from a snapshot. */
    @FunctionalInterface
    public interface Pools {
        /** The pool this biome is drawn from on this map; null when it isn't known. */
        Pool of(Holder<Biome> biome);
    }

    private static final List<Function<BiomeSource, Pools>> POOL_FINDERS = new CopyOnWriteArrayList<>();

    /** Called by a biome library's folder when its mod is installed: its map's pools, or null for a map that isn't its. This class names no mod (C-27). */
    public static void addPools(Function<BiomeSource, Pools> finder) { POOL_FINDERS.add(finder); }

    // ------------------------------------------------------------------ a dimension's snapshot
    /**
     * One biome's shares in a dimension, worked out once: its own, its mod's, what their cells' draws are salted with,
     * and what the draw of its replacement from a pool is salted with (its name, so that two refused biomes of one
     * cell don't both turn into the same one).
     */
    private record Share(float biome, float mod, long biomeSalt, long modSalt, long fillSalt) { }

    private static final Share NONE = new Share(1, 1, 0, 0, 0);

    /** A share for single biomes: an id, a pattern or a #tag, as everywhere in our settings (Rules.Matcher). */
    private record BiomeRule(String key, Rules.Matcher matcher, float share, long salt) { }

    /** What the layer did since the counters were last reset (the measure resets them). Counted on the rare path only: a refused place. */
    static final class Counts {
        final LongAdder chunks = new LongAdder(), refused = new LongAdder(), searched = new LongAdder(), byClimate = new LongAdder(), byPool = new LongAdder(),
                byNeighbours = new LongAdder(), unfilled = new LongAdder();

        JsonObject json() {
            JsonObject o = new JsonObject();
            o.addProperty("chunksFilled", chunks.sum());
            o.addProperty("refused", refused.sum());
            o.addProperty("searched", searched.sum());
            o.addProperty("filledByClimate", byClimate.sum());
            o.addProperty("filledByPool", byPool.sum());
            o.addProperty("filledByNeighbours", byNeighbours.sum());
            o.addProperty("unfilled", unfilled.sum());
            return o;
        }

        void reset() { chunks.reset(); refused.reset(); searched.reset(); byClimate.reset(); byPool.reset(); byNeighbours.reset(); unfilled.reset(); }
    }

    /**
     * The game's climate list of a dimension, laid flat: entry i fits a climate between lo[i][k] and hi[i][k] in each of
     * the six readings (temperature, humidity, how far inland, how eroded, depth, how "weird"). {@code deep}: an
     * underground entry (its depths start below the surface); {@code underground}: the biomes with only such entries
     * (cave biomes); {@code entriesOf}: each biome's entries. Never changed once made.
     */
    private static final class ClimateList {
        final long[][] lo, hi;
        final long[] offset;
        final Holder<Biome>[] biome;
        final boolean[] deep;
        final Map<Holder<Biome>, int[]> entriesOf;
        final Set<Holder<Biome>> underground;

        @SuppressWarnings("unchecked")
        ClimateList(List<Pair<Climate.ParameterPoint, Holder<Biome>>> values) {
            int n = values.size();
            lo = new long[n][];
            hi = new long[n][];
            offset = new long[n];
            biome = (Holder<Biome>[]) new Holder[n];
            deep = new boolean[n];
            Map<Holder<Biome>, List<Integer>> of = new java.util.LinkedHashMap<>();
            for (int i = 0; i < n; i++) {
                Climate.ParameterPoint p = values.get(i).getFirst();
                Climate.Parameter[] six = {p.temperature(), p.humidity(), p.continentalness(), p.erosion(), p.depth(), p.weirdness()};
                lo[i] = new long[6];
                hi[i] = new long[6];
                for (int k = 0; k < 6; k++) { lo[i][k] = six[k].min(); hi[i][k] = six[k].max(); }
                offset[i] = p.offset();
                biome[i] = values.get(i).getSecond();
                deep[i] = lo[i][4] > 0;
                of.computeIfAbsent(biome[i], k -> new ArrayList<>()).add(i);
            }
            Map<Holder<Biome>, int[]> entries = new java.util.HashMap<>();
            Set<Holder<Biome>> under = new java.util.HashSet<>();
            of.forEach((b, list) -> {
                int[] a = list.stream().mapToInt(Integer::intValue).toArray();
                entries.put(b, a);
                boolean all = true;
                for (int i : a) if (!deep[i]) { all = false; break; }
                if (all) under.add(b);
            });
            entriesOf = Map.copyOf(entries);
            underground = Set.copyOf(under);
        }

        /**
         * The list's surface biomes in the order of their likeness to one of its biomes, the most alike first: for
         * each, how far each of the biome's entries is from the nearest of its own (ShareCells.between: the ground's
         * shape first, then the climate), on average. Worked out once a refused biome, on the thread that first meets
         * it (a few hundred thousand comparisons).
         */
        @SuppressWarnings("unchecked")
        Holder<Biome>[] mostAlike(Holder<Biome> b) {
            int[] mine = entriesOf.get(b);
            Map<Holder<Biome>, double[]> far = new java.util.HashMap<>(); // {the sum over my entries, this entry's nearest}
            for (int e : mine) {
                for (double[] v : far.values()) v[1] = Double.MAX_VALUE;
                for (int i = 0; i < biome.length; i++) {
                    if (deep[i] || biome[i] == b) continue;
                    double d = ShareCells.between(lo[e], hi[e], lo[i], hi[i]);
                    double[] v = far.get(biome[i]);
                    if (v == null) far.put(biome[i], v = new double[]{0, Double.MAX_VALUE});
                    if (d < v[1]) v[1] = d;
                }
                for (double[] v : far.values()) v[0] += v[1] == Double.MAX_VALUE ? 0 : v[1];
            }
            List<Holder<Biome>> order = new ArrayList<>(far.keySet());
            order.sort(java.util.Comparator.<Holder<Biome>>comparingDouble(c -> far.get(c)[0]).thenComparing(c -> c.unwrapKey().map(k -> k.location().toString()).orElse("")));
            return order.toArray(new Holder[0]);
        }
    }

    /** A dimension's shares: a snapshot (C-04). Its only moving parts are the answers remembered per biome and the counters. */
    static final class Dim {
        final ResourceKey<Level> dimension;
        final Climate.Sampler sampler; // the dimension's own climate reading: how a question with no level is known to be this dimension's
        final ShareCells.Layout layout;
        final BiomeValues.Shares values;
        private final Map<String, Float> mods;
        private final Map<String, Long> modSalts = new ConcurrentHashMap<>();
        private final BiomeRule[] rules;
        private final Rules.Matcher[] only;
        private final ClimateList list; // null: the dimension's map isn't the game's climate map
        private final Pools pools; // null: no library's folder reads this map's pools
        private final int topQuart; // the height a column is read at where one answer serves every height: the top of the world
        /** For each biome of the list refused so far, the list's other biomes by likeness: as many entries as biomes refused, gone with the snapshot (C-26). */
        private final Map<Holder<Biome>, Holder<Biome>[]> alike = new ConcurrentHashMap<>();
        /** Each biome's shares, worked out the first time it is met: as many entries as the dimension has biomes, gone with the snapshot (C-26). */
        private final Map<Holder<Biome>, Share> known = new ConcurrentHashMap<>();
        final Counts counts = new Counts();
        final JsonObject reach = new JsonObject();

        /** The biomes this dimension's map can answer, as every mod left it when the level was loaded. */
        private final Set<Holder<Biome>> possible;
        /** Whether a structure has no biome left here, worked out the first time it is asked: as many entries as structures searched for, gone with the snapshot (C-26). */
        private final Map<Holder<Structure>, Boolean> noBiomeLeft = new ConcurrentHashMap<>();

        /**
         * True when this dimension's map could give the structure one of its biomes and the shares leave none of them
         * (each at 0, by its own share, its mod's or "only"): it can never start here. A structure with no biome on
         * this map at all is not ours to judge (vanilla's own case).
         */
        boolean noBiomeLeft(Holder<Structure> structure) {
            Boolean b = noBiomeLeft.get(structure);
            if (b == null) {
                boolean any = false, left = false;
                for (Holder<Biome> biome : structure.value().biomes()) {
                    if (!possible.contains(biome)) continue;
                    any = true;
                    Share s = share(biome);
                    if (s == NONE || s.biome() > 0 && s.mod() > 0) { left = true; break; }
                }
                noBiomeLeft.put(structure, b = any && !left);
            }
            return b;
        }

        Dim(ResourceKey<Level> dimension, Climate.Sampler sampler, long seed, BiomeValues.Shares values, ClimateList list, Pools pools, Set<Holder<Biome>> possible, int topQuart) {
            this.topQuart = topQuart;
            this.possible = Set.copyOf(possible);
            this.dimension = dimension;
            this.sampler = sampler;
            this.values = values;
            this.layout = new ShareCells.Layout(seed, values.cell());
            Map<String, Float> m = new TreeMap<>();
            values.mods().forEach((k, v) -> m.put(k, v.floatValue()));
            this.mods = Map.copyOf(m);
            List<BiomeRule> r = new ArrayList<>();
            new TreeMap<>(values.biomes()).forEach((k, v) -> r.add(new BiomeRule(k, Rules.Matcher.parse(k), v.floatValue(), ShareCells.salt("biome " + k))));
            this.rules = r.toArray(new BiomeRule[0]);
            this.only = values.only().stream().map(Rules.Matcher::parse).toArray(Rules.Matcher[]::new);
            this.list = list;
            this.pools = pools;
        }

        private Share share(Holder<Biome> b) {
            Share s = known.get(b);
            if (s == null) known.put(b, s = work(b));
            return s;
        }

        /** A biome's shares: its mod's; its own from the rule that names it most precisely (an id, then a pattern, then a #tag); and 0 when "only" is set and names neither it nor its mod (vanilla's always stay). */
        private Share work(Holder<Biome> b) {
            ResourceLocation id = b.unwrapKey().map(ResourceKey::location).orElse(null);
            if (id == null) return NONE;
            Supplier<Collection<String>> tags = () -> b.tags().map(t -> t.location().toString()).toList();
            float mod = mods.getOrDefault(id.getNamespace(), 1F), own = 1;
            long salt = 0;
            int rank = -1;
            for (BiomeRule r : rules) if (r.matcher().rank() > rank && r.matcher().matches(id, tags)) { rank = r.matcher().rank(); own = r.share(); salt = r.salt(); }
            if (!listed(id, tags)) own = 0;
            if (own >= 1 && mod >= 1) return NONE;
            return new Share(own, mod, salt, modSalts.computeIfAbsent(id.getNamespace(), ns -> ShareCells.salt("mod " + ns)), ShareCells.salt("fill " + id));
        }

        /** Whether "only" keeps this biome: always when it isn't set, and vanilla's always (as a dimension's whitelist does). */
        private boolean listed(ResourceLocation id, Supplier<Collection<String>> tags) {
            if (only.length == 0 || "minecraft".equals(id.getNamespace())) return true;
            for (Rules.Matcher m : only) if (m.matches(id, tags)) return true;
            return false;
        }

        private static boolean allows(Share s, long cell) {
            return s == NONE || ShareCells.in(cell, s.biomeSalt, s.biome) && ShareCells.in(cell, s.modSalt, s.mod);
        }

        /**
         * For a biome of the dimension's own climate list: the biome most like it that the cell lets in, the same one
         * wherever the refused biome is in the cell, so its whole patch turns into one biome and keeps its outline.
         * (Chosen place by place, one patch broke into several biomes along every change in the ground: the owner's
         * "tons of micro biomes".) Null for a biome the list doesn't hold: one laid over it (a library's region, a
         * slice), which {@link #underneath} answers.
         */
        private Holder<Biome> alike(Holder<Biome> from, Holder<Biome> refused, long cell) {
            if (!list.entriesOf.containsKey(from)) return null;
            Holder<Biome>[] order = alike.get(from);
            if (order == null) alike.put(from, order = list.mostAlike(from));
            // a biome with a share of its own is never given what another loses (it is being made rarer): only when nothing else is let in
            for (Holder<Biome> c : order) if (c != refused && share(c) == NONE) return c;
            for (Holder<Biome> c : order) if (c != refused && allows(share(c), cell)) return c;
            return null;
        }

        /**
         * For a biome laid over the dimension's climate list (or when nothing alike is let in): what the list itself
         * has at this place, among the biomes the cell lets in: the entry that fits the ground's shape here, then the
         * climate (ShareCells.fit). Where the list's own entry for the place is let in, that is the answer: the land
         * the game would have made without the biome laid over it. Underground entries are left out (the column's
         * answer is one for every height), and the place is read at the column's top.
         */
        private Holder<Biome> underneath(Holder<Biome> from, Holder<Biome> refused, long cell, int qx, int qz, Climate.Sampler sampler, boolean unsharedOnly) {
            Climate.TargetPoint t = sampler.sample(qx, topQuart, qz);
            long v0 = t.temperature(), v1 = t.humidity(), v2 = t.continentalness(), v3 = t.erosion(), v5 = t.weirdness();
            long best = Long.MAX_VALUE;
            Holder<Biome> pick = null;
            for (int i = 0; i < list.biome.length; i++) {
                if (list.deep[i]) continue;
                long f = ShareCells.fit(v0, v1, v2, v3, v5, list.lo[i], list.hi[i], list.offset[i], best);
                if (f >= best) continue;
                Holder<Biome> c = list.biome[i];
                if (c == refused || c == from || c != pick && (unsharedOnly ? share(c) != NONE : !allows(share(c), cell))) continue;
                best = f;
                pick = c;
            }
            return pick;
        }

        /** The biome a place gets, given what the map answered there; no memory (a single question: a structure's biome, a search). */
        Holder<Biome> adjust(BiomeResolver map, Holder<Biome> b, int qx, int qy, int qz, Climate.Sampler sampler) {
            Share s = share(b);
            if (s == NONE) return b;
            long cell = layout.cellAt(qx, qz);
            if (allows(s, cell)) return b;
            counts.refused.increment();
            return fill(map, b, cell, qx, qy, qz, sampler);
        }

        /**
         * Another biome for a place whose own is refused in its cell; the place's own if nothing else is let in. The
         * answer never depends on the height asked at: a chunk asks each column at every height and remembers one
         * answer for it (on 2026-12-13 an answer worked out deep in a column was used again at its surface, and cave
         * biomes covered the ground).
         */
        Holder<Biome> fill(BiomeResolver map, Holder<Biome> b, long cell, int qx, int qy, int qz, Climate.Sampler sampler) {
            counts.searched.increment();
            if (list != null) {
                Holder<Biome> from = b;
                if (list.underground.contains(b)) {
                    // a cave biome of the list: the biome the column has at its top reaches down, as vanilla's surface biomes do
                    Holder<Biome> top = map.getNoiseBiome(qx, topQuart, qz, sampler);
                    if (top != b && !list.underground.contains(top)) {
                        if (allows(share(top), cell)) { counts.byClimate.increment(); return top; }
                        from = top;
                    }
                }
                Holder<Biome> pick = alike(from, b, cell);
                if (pick == null) pick = underneath(from, b, cell, qx, qz, sampler, true); // first among the biomes with no share: one being made rarer isn't given what another loses
                if (pick == null) pick = underneath(from, b, cell, qx, qz, sampler, false);
                if (pick != null) { counts.byClimate.increment(); return pick; }
                counts.unfilled.increment();
                return b;
            }
            if (pools != null) {
                Pool p = pools.of(b);
                if (p != null) {
                    if (p.parent() != null && p.parent() != b && allows(share(p.parent()), cell)) { counts.byPool.increment(); return p.parent(); }
                    Holder<Biome>[] in = p.biomes();
                    boolean[] ok = new boolean[in.length]; // the rare path: a refused column, once a chunk
                    // first among the pool's biomes with no share (one being made rarer isn't given what another loses), then among those the cell lets in
                    for (int i = 0; i < in.length; i++) ok[i] = in[i] != b && share(in[i]) == NONE;
                    int i = ShareCells.pick(p.weights(), ok, cell, share(b).fillSalt());
                    if (i < 0) {
                        for (int k = 0; k < in.length; k++) ok[k] = in[k] != b && allows(share(in[k]), cell);
                        i = ShareCells.pick(p.weights(), ok, cell, share(b).fillSalt());
                    }
                    if (i >= 0) { counts.byPool.increment(); return in[i]; }
                }
            }
            // a map of another kind: the same map further and further out from the place, four ways at each distance (along
            // the axes, then across them): the first biome the cell lets in that is no thin strip (it must still be there
            // 64 blocks further, or twice as far)
            Holder<Biome> last = b; // the answer refused last: not judged twice in a row
            for (int r = 0; r < RINGS.length; r++) for (int d = r & 1; d < 8; d += 2) {
                int ring = RINGS[r];
                Holder<Biome> c = map.getNoiseBiome(qx + DX[d] * ring, qy, qz + DZ[d] * ring, sampler);
                if (c == b || c == last) continue;
                if (allows(share(c), cell)) {
                    int further = ring + Math.max(16, ring);
                    if (map.getNoiseBiome(qx + DX[d] * further, qy, qz + DZ[d] * further, sampler) == c) { counts.byNeighbours.increment(); return c; }
                } else last = c;
            }
            counts.unfilled.increment();
            return b;
        }
    }

    /**
     * The question "which biome is here" answered by a dimension's shares, for one chunk's filling (or one reading of
     * the measure): it remembers the cell and the answer of the 16 columns a chunk has, so a column asked at every
     * height is worked out once. Used by one thread at a time (a chunk's biomes are filled by one task); garbage once
     * the chunk is filled.
     */
    private static final class Asked implements BiomeResolver {
        private final Dim d;
        private final BiomeResolver map;
        private int[] x, z;
        private long[] cell;
        private Object[] refused, answer;

        Asked(Dim d, BiomeResolver map) { this.d = d; this.map = map; }

        @Override
        @SuppressWarnings("unchecked")
        public Holder<Biome> getNoiseBiome(int qx, int qy, int qz, Climate.Sampler sampler) {
            Holder<Biome> b = map.getNoiseBiome(qx, qy, qz, sampler);
            Share s = d.share(b);
            if (s == NONE) return b;
            if (x == null) { // the first biome with a share in this chunk
                x = new int[16]; z = new int[16]; cell = new long[16]; refused = new Object[16]; answer = new Object[16];
                Arrays.fill(x, Integer.MIN_VALUE);
            }
            int slot = (qx & 3) << 2 | qz & 3;
            if (x[slot] != qx || z[slot] != qz) { x[slot] = qx; z[slot] = qz; cell[slot] = d.layout.cellAt(qx, qz); refused[slot] = null; }
            if (Dim.allows(s, cell[slot])) return b;
            d.counts.refused.increment();
            if (d.list != null && refused[slot] == b) return (Holder<Biome>) answer[slot]; // one answer a column, only where it can't depend on the height (a climate list)
            Holder<Biome> found = d.fill(map, b, cell[slot], qx, qy, qz, sampler);
            refused[slot] = b;
            answer[slot] = found;
            return found;
        }
    }

    // ------------------------------------------------------------------ the dimensions with shares
    /** Published in one write, read by world-generation threads (C-04). Empty unless a loaded dimension has shares. */
    private static volatile Dim[] dims = new Dim[0];

    /**
     * A level is loaded, none of its land made yet, every mod's map in place (they are set up before the levels are
     * made): its shares are read from the world's record and its snapshot made. Server thread.
     */
    static void prepare(ServerLevel level) {
        Dim d = null;
        try {
            d = make(level);
        } catch (RuntimeException ex) { // this dimension's shares fail alone: its map stays as the pack makes it (C-31)
            DivineWorldgen.LOG.error("divine_worldgen: could not set up the biome shares of {}; its map is left as the pack makes it", level.dimension().location(), ex);
        }
        publish(level.dimension(), d);
    }

    /** A dimension's snapshot from the world's record and its map as every mod left it; null when it has no shares. */
    private static Dim make(ServerLevel level) {
        BiomeValues.Shares values = BiomeValues.shares(level.getServer(), level.dimension());
        if (values.isEmpty()) return null;
        BiomeSource source = level.getChunkSource().getGenerator().getBiomeSource();
        List<BiomeSource> layers = BiomeMap.layers(source);
        ClimateList list = climateList(layers);
        Pools pools = null;
        if (list == null) for (BiomeSource layer : layers) {
            for (Function<BiomeSource, Pools> f : POOL_FINDERS) { pools = f.apply(layer); if (pools != null) break; }
            if (pools != null) break;
        }
        Dim d = new Dim(level.dimension(), level.getChunkSource().randomState().sampler(), level.getSeed(), values, list, pools, source.possibleBiomes(), net.minecraft.core.QuartPos.fromBlock(level.getMaxBuildHeight()) - 1);
        reach(d, source);
        DivineWorldgen.LOG.info("divine_worldgen: biome shares in {} (this world's): cells of {} blocks, mods {}, biomes {}, only {}; a refused place is filled from {}",
                level.dimension().location(), values.cell(), new TreeMap<>(values.mods()), new TreeMap<>(values.biomes()), values.only(),
                list != null ? "the game's climate list (" + list.biome.length + " entries)" : pools != null ? "the pool its biome was drawn from, then its neighbours" : "its neighbours (a map with no list and no pools)");
        return d;
    }

    /**
     * A dimension's snapshot takes the place of the one it had (or leaves, when null), in one write: a world-generation
     * thread sees the old list or the new, never a dimension with its shares missing in between (C-04).
     */
    private static synchronized void publish(ResourceKey<Level> dimension, Dim d) {
        List<Dim> next = new ArrayList<>();
        for (Dim old : dims) if (old.dimension != dimension) next.add(old);
        if (d != null) next.add(d);
        if (next.isEmpty() && dims.length == 0) return;
        dims = next.toArray(new Dim[0]);
    }

    /** A level is unloaded (the server stops, a world is left): nothing of it stays (C-08). */
    static void forget(ServerLevel level) { publish(level.dimension(), null); }

    /** The server is about to start: nothing carried over from a world played before in this game session. */
    static synchronized void newRun() { dims = new Dim[0]; }

    /** The data was reloaded: a share on a #tag may name other biomes now. Server thread. */
    static void reloaded(Iterable<ServerLevel> levels) {
        if (dims.length == 0) return;
        for (ServerLevel l : levels) if (of(l) != null) prepare(l);
    }

    /** How many biomes of the dimension each value meets, for the log, the measure and the test: a value that meets nothing does nothing, and says so (C-12). */
    private static void reach(Dim d, BiomeSource source) {
        Map<String, Integer> mods = new TreeMap<>(), rules = new TreeMap<>();
        d.mods.keySet().forEach(k -> mods.put(k, 0));
        for (BiomeRule r : d.rules) rules.put(r.key(), 0);
        int kept = 0;
        Map<String, List<String>> named = new TreeMap<>(); // which biomes a #tag or a pattern names here (a tag's members are known only in the game)
        List<String> left = new ArrayList<>();
        for (Holder<Biome> b : source.possibleBiomes()) {
            ResourceLocation id = b.unwrapKey().map(ResourceKey::location).orElse(null);
            if (id == null) continue;
            Supplier<Collection<String>> tags = () -> b.tags().map(t -> t.location().toString()).toList();
            mods.computeIfPresent(id.getNamespace(), (k, n) -> n + 1);
            for (BiomeRule r : d.rules) if (r.matcher().matches(id, tags)) {
                rules.merge(r.key(), 1, Integer::sum);
                if (r.matcher().rank() < 4) named.computeIfAbsent(r.key(), k -> new ArrayList<>()).add(id.toString());
            }
            if (d.listed(id, tags)) kept++; else left.add(id.toString());
        }
        JsonObject m = new JsonObject(), r = new JsonObject(), names = new JsonObject();
        mods.forEach(m::addProperty);
        rules.forEach(r::addProperty);
        named.forEach((k, ids) -> { com.google.gson.JsonArray a = new com.google.gson.JsonArray(); ids.stream().sorted().forEach(a::add); names.add(k, a); });
        d.reach.add("mods", m);
        d.reach.add("biome", r);
        d.reach.add("named", names);
        if (d.only.length > 0) {
            com.google.gson.JsonArray a = new com.google.gson.JsonArray();
            left.stream().sorted().forEach(a::add);
            d.reach.addProperty("onlyKeeps", kept);
            d.reach.addProperty("onlyLeavesOut", left.size());
            d.reach.add("leftOut", a);
        }
        List<String> none = new ArrayList<>();
        mods.forEach((k, n) -> { if (n == 0) none.add("mod " + k); });
        rules.forEach((k, n) -> { if (n == 0) none.add("biome " + k); });
        if (!none.isEmpty()) DivineWorldgen.LOG.warn("divine_worldgen: biome shares in {}: these name no biome this dimension can have, so they do nothing: {}", d.dimension.location(), none);
    }

    /** The game's climate list of a dimension whose map is the game's climate map, under whatever wraps it; null for a map of another kind. */
    @SuppressWarnings("unchecked")
    private static ClimateList climateList(List<BiomeSource> layers) {
        for (BiomeSource layer : layers) {
            if (!(layer instanceof MultiNoiseBiomeSource)) continue;
            List<Pair<Climate.ParameterPoint, Holder<Biome>>> values = ((MultiNoiseBiomeSourceInvoker) layer).divine$parameters().values();
            return values.isEmpty() ? null : new ClimateList(values);
        }
        return null;
    }

    // ------------------------------------------------------------------ the questions
    /**
     * True when the shares of a dimension leave a structure none of its biomes there, so that it can never start. The
     * game's searches (/locate, explorer maps, eyes of ender) try every spot out to their limit for such a structure,
     * each try a costly one, and hold the server for minutes: it is left out of them instead, as a structure locked by
     * a stage is (mixin/ChunkGeneratorMixin). False with no shares: vanilla's searches stay vanilla's (D-032).
     */
    public static boolean noBiomeLeft(ResourceKey<Level> dimension, Holder<Structure> structure) {
        if (dimension == null) return false;
        for (Dim d : dims) if (d.dimension == dimension) return d.noBiomeLeft(structure);
        return false;
    }

    /**
     * True when a search over a dimension's map for the biomes {@code wanted} can find nothing because of its shares:
     * the map could answer some of them, and every one of those is at 0 (its own share, its mod's, or "only"). The
     * game's searches for a biome (/locate biome, a mod's compass) would ask every place out to their limit, each
     * answer worked out through the shares, and hold the server for minutes: they are told "nothing" at once instead
     * (mixin/BiomeSourceMixin). False with no shares, and for a biome the map can't answer at all: vanilla's own search.
     */
    public static boolean nothingToFind(java.util.function.Predicate<Holder<Biome>> wanted, Climate.Sampler sampler) {
        Dim[] all = dims;
        for (Dim d : all) if (d.sampler == sampler) {
            boolean any = false;
            for (Holder<Biome> b : d.possible) {
                if (!wanted.test(b)) continue;
                any = true;
                Share s = d.share(b);
                if (s == NONE || s.biome() > 0 && s.mod() > 0) return false;
            }
            return any;
        }
        return false;
    }

    /** Whether any loaded dimension has shares: one read, for the hooks that do nothing otherwise. */
    public static boolean any() { return dims.length != 0; }

    private static Dim of(ServerLevel level) {
        ResourceKey<Level> key = level.dimension();
        for (Dim d : dims) if (d.dimension == key) return d;
        return null;
    }

    /** A chunk's biomes are about to be filled (mixin/ChunkAccessMixin). The same question where the dimension has no shares. */
    public static BiomeResolver forChunk(ServerLevel level, BiomeResolver map) {
        if (dims.length == 0) return map;
        Dim d = of(level);
        if (d == null) return map;
        d.counts.chunks.increment();
        return new Asked(d, map);
    }

    /** The map as the land is made from it, for the measure. */
    static BiomeResolver over(ServerLevel level, BiomeResolver map) {
        Dim d = of(level);
        return d == null ? map : new Asked(d, map);
    }

    /**
     * The game asked a map directly (a structure's biome, a search for a biome, a place whose chunk isn't made): the
     * answer by the shares of the dimension this climate reading belongs to. With no level at hand, the dimension is
     * known by its climate reading, which every such question carries.
     */
    public static Holder<Biome> adjust(BiomeResolver map, Holder<Biome> answer, int qx, int qy, int qz, Climate.Sampler sampler) {
        Dim[] all = dims;
        for (Dim d : all) if (d.sampler == sampler) return d.adjust(map, answer, qx, qy, qz, sampler);
        return answer;
    }

    /** A dimension's shares, what each value meets and what the layer did since the last reset; null where it has none. For the command and the measure. */
    static JsonObject describe(ServerLevel level) {
        Dim d = of(level);
        if (d == null) return null;
        JsonObject o = new JsonObject();
        o.add("values", d.values.json());
        o.add("reach", d.reach);
        o.addProperty("filledFrom", d.list != null ? "climate" : d.pools != null ? "pools" : "neighbours");
        o.add("counts", d.counts.json());
        return o;
    }

    static void resetCounts(ServerLevel level) {
        Dim d = of(level);
        if (d != null) d.counts.reset();
    }
}
