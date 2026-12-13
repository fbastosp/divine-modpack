package divine.worldgen;

import com.google.common.base.Suppliers;
import com.google.common.collect.ImmutableSet;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Pair;
import divine.worldgen.mixin.BiomeSourceInvoker;
import divine.worldgen.mixin.MultiNoiseBiomeSourceInvoker;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.DataOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.zip.GZIPOutputStream;

/**
 * A trial, not a feature: working in the biome lists themselves (the owner's idea of 2026-12-13,
 * docs/guides/biome-maps-explained.md, section 5.5), on the one kind of list every climate map has: a dimension's own
 * list of entries "these readings: this biome". Nothing happens without the test's file
 * {@code config/divine_worldgen_list_trial.json}; biome shares (BiomeShare) are untouched and still work beside it.
 * <p>
 * When the server is about to start, last of every mod (a mod that adds entries, as every MCreator mod with biomes
 * does, adds them at that moment) and before any dimension's land or structure plan is made, it:
 * <ol>
 * <li>reads the dimension's climate list as every mod left it;</li>
 * <li>measures how much of the surface each entry wins: the dimension's climate readings, made exactly as the level
 * will make them (the same noise settings and seed), at a point every few blocks over a wide square and at the ground
 * (depth 0: see {@link #atGround}), each point looked up in the whole list by the game's own distance, the earlier
 * entry winning a tie (no land is made);</li>
 * <li>decides which entries change biome and which yield a tie (ListEdit: never, times, land, ties);</li>
 * <li>unless the file says {@code "apply": false} (a dry run: the same report, the list untouched), puts the edited
 * entries into the game's list object in place (its entries and its search tree; rule T-26: other mods may hang
 * things on that object), and has the map work out its possible biomes again (rule T-28);</li>
 * <li>writes what it did, what it expects and places to look at, to {@code divine_worldgen/list-trial.json}.</li>
 * </ol>
 * The checks: {@code /divineworldgen biomes ties} (where entries tie on the map, and what the game's search answers
 * there asked in two orders), {@code biomes landties} (what the land made holds at those places), {@code biomes trial}
 * (the report, and the lookup timed on the list before and after in one start).
 * <p>
 * <b>Threads</b> (C-03): the edit runs on the server thread before the levels exist, so no world-generation thread
 * reads the list while it changes; the measure spreads its rows over a few threads of its own and only reads. The
 * checks that read a map run on a thread of their own (one at a time), like the measure of shares (BiomeMap);
 * {@code landties} makes chunks and runs on the server thread. <b>Reaching into the game</b> (C-28): the list's two
 * fields and the map's possible biomes are set by reflection, found by their types; if either is not found the list
 * is left as the pack makes it and the log says so. <b>Cost</b>: once per server start, in the report; nothing while
 * the game runs (the game's own lookup on a list of the same size).
 */
final class ListTrial {
    private ListTrial() { }

    static final String FILE = "divine_worldgen_list_trial.json";
    /** A place far below every entry's depths: asked just before a place, it makes the game's search start afresh (its last answer can't hold that place). */
    private static final Climate.TargetPoint FAR = new Climate.TargetPoint(0, 0, 0, 0, 100_000L, 0);

    /** This start's trial: its report, the list as it was before the edit (to time the lookup on both), the dimension. Begun again at every start (C-08). */
    private static volatile JsonObject report;
    private static volatile Climate.ParameterList<Holder<Biome>> before;
    private static volatile ResourceLocation trialDimension;
    private static volatile String running;

    // ------------------------------------------------------------------ the edit, when the server is about to start
    /** Last of every mod's handlers (registered at the lowest priority by DivineWorldgen). Server thread. */
    static void onAboutToStart(ServerAboutToStartEvent e) {
        report = null;
        before = null;
        trialDimension = null;
        Path file = FMLPaths.CONFIGDIR.get().resolve(FILE);
        if (!Files.exists(file)) return;
        try {
            JsonObject cfg = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            report = run(e.getServer(), cfg);
            write("list-trial.json", report);
        } catch (Exception ex) { // the trial fails alone: the lists stay as the pack makes them (C-31)
            DivineWorldgen.LOG.error("divine_worldgen: the list trial failed; every biome list is left as the pack makes it", ex);
        }
    }

    private static JsonObject run(MinecraftServer server, JsonObject cfg) throws Exception {
        long t0 = System.nanoTime();
        String dimId = str(cfg, "dimension", "minecraft:overworld");
        boolean apply = !cfg.has("apply") || cfg.get("apply").getAsBoolean();
        boolean earlierWins = !"keep".equals(str(cfg, "ties", "earlier"));
        LevelStem stem = server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).get(new ResourceLocation(dimId));
        if (stem == null) throw new IllegalArgumentException("the list trial names a dimension the server doesn't have: " + dimId);
        ChunkGenerator gen = stem.generator();
        MultiNoiseBiomeSource map = climateMap(gen.getBiomeSource());
        if (map == null) throw new IllegalStateException(dimId + ": its map isn't the game's climate map; the trial edits climate lists only");
        if (!(gen instanceof NoiseBasedChunkGenerator noise)) throw new IllegalStateException(dimId + ": not a noise generator, so its climate readings can't be made before the level");
        Climate.ParameterList<Holder<Biome>> list = ((MultiNoiseBiomeSourceInvoker) map).divine$parameters();
        List<Pair<Climate.ParameterPoint, Holder<Biome>>> values = List.copyOf(list.values());
        Flat flat = new Flat(values);

        JsonObject out = new JsonObject();
        out.addProperty("dimension", dimId);
        out.addProperty("apply", apply);
        out.addProperty("ties", earlierWins ? "earlier entry wins" : "as the game has them");
        out.addProperty("entries", flat.n);
        out.addProperty("biomes", flat.biomes.size());
        JsonArray shared = new JsonArray(); // an edit in place reaches every dimension holding the same list object
        for (Map.Entry<ResourceKey<LevelStem>, LevelStem> s : server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).entrySet()) {
            MultiNoiseBiomeSource m = s.getValue() == stem ? null : climateMap(s.getValue().generator().getBiomeSource());
            if (m != null && ((MultiNoiseBiomeSourceInvoker) m).divine$parameters() == list) shared.add(s.getKey().location().toString());
        }
        out.add("listSharedWith", shared);

        // the readings as the level will make them: the same noise settings, noises and seed (ChunkMap's constructor)
        ResourceKey<Level> dimKey = ResourceKey.create(Registries.DIMENSION, new ResourceLocation(dimId));
        long seed = Copies.seedFor(dimKey, server.getWorldData().worldGenOptions().seed());
        Climate.Sampler sampler = RandomState.create(noise.generatorSettings().value(), server.registryAccess().lookupOrThrow(Registries.NOISE), seed).sampler();
        DimensionType type = stem.type().value();
        int qTop = QuartPos.fromBlock(type.minY() + type.height() - 1);
        JsonObject mc = cfg.has("measure") ? cfg.getAsJsonObject("measure") : new JsonObject();
        int cx = num(mc, "x", 0), cz = num(mc, "z", 0), half = num(mc, "half", 24000), step = Math.max(4, num(mc, "step", 96) & ~3);
        long m0 = System.nanoTime();
        Measure m = measure(sampler, flat, cx, cz, half, step, qTop);
        long measureNanos = System.nanoTime() - m0;
        JsonObject mo = new JsonObject();
        mo.addProperty("centre", cx + "," + cz);
        mo.addProperty("blocksAcross", 2 * (half / step) * step);
        mo.addProperty("step", step);
        mo.addProperty("points", m.points);
        mo.addProperty("y", type.minY() + type.height() - 1);
        mo.addProperty("threads", m.threads);
        mo.addProperty("millis", measureNanos / 1_000_000);
        out.add("measure", mo);

        // ties on the measured surface: which biomes tie, and which side each rule gives
        JsonObject ties = new JsonObject();
        ties.addProperty("points", m.tiePoints);
        ties.addProperty("share", round(m.tiePoints / (double) m.points, 5));
        JsonObject pairs = new JsonObject();
        m.tiePairs.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0])).limit(40)
                .forEach(en -> pairs.addProperty(flat.name((int) (en.getKey() >> 32)) + " (earlier) | " + flat.name((int) (long) en.getKey()), en.getValue()[0]));
        ties.add("byPair", pairs);
        out.add("tiesMeasured", ties);

        // the land each entry wins, the earlier winning a tie
        double[] land = new double[flat.n];
        for (int i = 0; i < flat.n; i++) land[i] = m.wins[i] / (double) m.points;
        ListEdit.Wishes wishes = new ListEdit.Wishes(ids(cfg, "never", flat, out), factors(cfg, "times", flat, out), factors(cfg, "land", flat, out), earlierWins);
        long d0 = System.nanoTime();
        ListEdit.Result r = ListEdit.decide(flat.entries, land, wishes, flat.names());
        long decideNanos = System.nanoTime() - d0;
        out.addProperty("yielded", r.yielded);
        out.add("wishes", wishesJson(flat, wishes, r, land));
        out.add("places", places(flat, m, r, wishes, cx, cz, step));
        out.add("landBefore", biomeLand(flat, land, null));
        out.add("landAfter", biomeLand(flat, land, r.biome));
        JsonArray notes = new JsonArray();
        r.notes.forEach(notes::add);
        out.add("notes", notes);

        long a0 = System.nanoTime();
        String applied = "not applied (a dry run)";
        if (apply) {
            List<Pair<Climate.ParameterPoint, Holder<Biome>>> edited = new ArrayList<>(flat.n);
            for (int i = 0; i < flat.n; i++) {
                Climate.ParameterPoint p = values.get(i).getFirst();
                if (r.offset[i] != p.offset())
                    p = new Climate.ParameterPoint(p.temperature(), p.humidity(), p.continentalness(), p.erosion(), p.depth(), p.weirdness(), r.offset[i]);
                edited.add(Pair.of(p, flat.biomes.get(r.biome[i])));
            }
            Climate.ParameterList<Holder<Biome>> fresh = new Climate.ParameterList<>(List.copyOf(edited));
            replaceInPlace(list, fresh);
            before = new Climate.ParameterList<>(values);
            trialDimension = new ResourceLocation(dimId);
            applied = "applied: " + r.moves.size() + " entries handed over, " + r.yielded + " yield ties; " + resetPossibleBiomes(map, gen.getBiomeSource());
        }
        out.addProperty("applied", applied);
        JsonObject time = new JsonObject();
        time.addProperty("measureMillis", measureNanos / 1_000_000);
        time.addProperty("decideMillis", round(decideNanos / 1e6, 1));
        time.addProperty("applyMillis", round((System.nanoTime() - a0) / 1e6, 1));
        time.addProperty("totalMillis", (System.nanoTime() - t0) / 1_000_000);
        out.add("cost", time);
        DivineWorldgen.LOG.info("divine_worldgen: list trial in {}: {} entries, {} biomes; measured {} points in {} ms on {} threads; ties at {} of them; {}; wishes {}; {} ms in all",
                dimId, flat.n, flat.biomes.size(), m.points, measureNanos / 1_000_000, m.threads, m.tiePoints, applied, out.get("wishes"), time.get("totalMillis"));
        return out;
    }

    /** The first map that is the game's climate map, under whatever wraps it. */
    private static MultiNoiseBiomeSource climateMap(BiomeSource source) {
        for (BiomeSource s : BiomeMap.layers(source)) if (s instanceof MultiNoiseBiomeSource m) return m;
        return null;
    }

    /**
     * The edited entries go into the game's own list object: its entries and its search tree are set from a list
     * built the game's way (T-26: mods may hang fields of their own on this object, so it is changed, never replaced).
     * The fields are found by their types; the game's code reads them on every lookup.
     */
    private static void replaceInPlace(Climate.ParameterList<Holder<Biome>> target, Climate.ParameterList<Holder<Biome>> fresh) throws ReflectiveOperationException {
        Field values = null, index = null;
        for (Field f : Climate.ParameterList.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            if (f.getType() == List.class) values = f;
            else if (f.getType().getName().equals(Climate.class.getName() + "$RTree")) index = f;
        }
        if (values == null || index == null) throw new NoSuchFieldException("Climate.ParameterList: its entries or its search tree (this game version lays it out otherwise)");
        values.setAccessible(true);
        index.setAccessible(true);
        Object v = values.get(fresh), t = index.get(fresh);
        index.set(target, t);
        values.set(target, v);
    }

    /** The map works out its possible biomes again, from the edited list, the first time they are asked (a biome taken out must not stay listed). */
    private static String resetPossibleBiomes(MultiNoiseBiomeSource map, BiomeSource outer) {
        StringBuilder said = new StringBuilder();
        for (BiomeSource s : outer == map ? List.<BiomeSource>of(map) : List.of(map, outer)) {
            try {
                Field memo = null;
                for (Field f : BiomeSource.class.getDeclaredFields()) if (!Modifier.isStatic(f.getModifiers()) && f.getType() == Supplier.class) memo = f;
                if (memo == null) throw new NoSuchFieldException("BiomeSource: its possible biomes");
                memo.setAccessible(true);
                BiomeSourceInvoker inv = (BiomeSourceInvoker) s;
                memo.set(s, Suppliers.memoize(() -> inv.divine$collectPossibleBiomes().distinct().collect(ImmutableSet.toImmutableSet())));
                said.append(said.length() == 0 ? "" : "; ").append("possible biomes worked out again");
            } catch (ReflectiveOperationException | RuntimeException ex) {
                DivineWorldgen.LOG.warn("divine_worldgen: list trial: could not have {} work out its possible biomes again; a biome taken out may still be searched for", s.getClass().getName(), ex);
                said.append(said.length() == 0 ? "" : "; ").append("possible biomes NOT worked out again: ").append(ex);
            }
        }
        return said.toString();
    }

    // ------------------------------------------------------------------ the measure
    /** A climate list laid flat for the game's distance, entry by entry: every entry looked at, the earlier winning a tie (the game's own reference lookup). */
    static final class Flat {
        final int n;
        final long[] lo, hi;
        final long[] off;
        final int[] biome;
        final ListEdit.Entry[] entries;
        final List<Holder<Biome>> biomes = new ArrayList<>();
        final Map<Holder<Biome>, Integer> index = new IdentityHashMap<>();

        Flat(List<Pair<Climate.ParameterPoint, Holder<Biome>>> values) {
            n = values.size();
            lo = new long[n * 6];
            hi = new long[n * 6];
            off = new long[n];
            biome = new int[n];
            entries = new ListEdit.Entry[n];
            for (int i = 0; i < n; i++) {
                Climate.ParameterPoint p = values.get(i).getFirst();
                Climate.Parameter[] six = {p.temperature(), p.humidity(), p.continentalness(), p.erosion(), p.depth(), p.weirdness()};
                long[] l = new long[6], h = new long[6];
                for (int k = 0; k < 6; k++) { l[k] = six[k].min(); h[k] = six[k].max(); lo[i * 6 + k] = l[k]; hi[i * 6 + k] = h[k]; }
                off[i] = p.offset();
                Holder<Biome> b = values.get(i).getSecond();
                Integer bi = index.get(b);
                if (bi == null) { bi = biomes.size(); biomes.add(b); index.put(b, bi); }
                biome[i] = bi;
                entries[i] = new ListEdit.Entry(l, h, off[i], bi);
            }
        }

        String name(int b) { return b < 0 || b >= biomes.size() ? "?" : biomes.get(b).unwrapKey().map(k -> k.location().toString()).orElse("?"); }

        Map<Integer, String> names() { Map<Integer, String> m = new HashMap<>(); for (int b = 0; b < biomes.size(); b++) m.put(b, name(b)); return m; }

        int indexOf(String id) { for (int b = 0; b < biomes.size(); b++) if (name(b).equals(id)) return b; return -1; }

        /**
         * The best entry for a place's readings by the game's distance (the earlier on a tie); {@code tied} gets the
         * distinct biomes of every entry exactly as good, the best's first, and their count in {@code tied[0]} is
         * returned through {@code count}.
         */
        int best(long[] v, int[] tied, int[] count) {
            long best = Long.MAX_VALUE;
            int at = -1, c = 0;
            for (int i = 0; i < n; i++) {
                int b6 = i * 6;
                long f = off[i] * off[i], g;
                g = gap(v[0], lo[b6], hi[b6]); f += g * g;
                g = gap(v[1], lo[b6 + 1], hi[b6 + 1]); f += g * g;
                g = gap(v[2], lo[b6 + 2], hi[b6 + 2]); f += g * g;
                if (f > best) continue;
                g = gap(v[3], lo[b6 + 3], hi[b6 + 3]); f += g * g;
                g = gap(v[4], lo[b6 + 4], hi[b6 + 4]); f += g * g;
                g = gap(v[5], lo[b6 + 5], hi[b6 + 5]); f += g * g;
                if (f < best) { best = f; at = i; c = 1; tied[0] = biome[i]; }
                else if (f == best) {
                    boolean seen = false;
                    for (int k = 0; k < c; k++) if (tied[k] == biome[i]) { seen = true; break; }
                    if (!seen && c < tied.length) tied[c++] = biome[i];
                }
            }
            count[0] = c;
            return at;
        }

        private static long gap(long v, long lo, long hi) { return v > hi ? v - hi : v < lo ? lo - v : 0; }
    }

    private static long[] readings(Climate.TargetPoint t) { return new long[]{t.temperature(), t.humidity(), t.continentalness(), t.erosion(), t.depth(), t.weirdness()}; }

    /**
     * A place's readings at the ground: depth 0, where the game's terrain puts the surface. Read from the sky
     * (depth about -1.5) an entry that reaches a hair above 0 is strictly nearer than one listed at 0 (Terralith lists
     * its surface biomes at -0.005 to 0, vanilla and mods at 0), so ties that are real in the land don't show there.
     */
    private static Climate.TargetPoint atGround(Climate.TargetPoint t) {
        return new Climate.TargetPoint(t.temperature(), t.humidity(), t.continentalness(), t.erosion(), 0, t.weirdness());
    }

    /** The measure: per point of the grid (row by row), the winning entry; how many points each entry wins; the ties. */
    private record Measure(int side, int points, int[] winner, boolean[] tie, long[] wins, long tiePoints, Map<Long, long[]> tiePairs, int threads) { }

    private static Measure measure(Climate.Sampler sampler, Flat flat, int x0, int z0, int half, int step, int qTop) throws Exception {
        int side = 2 * (half / step) + 1, halfPoints = side / 2;
        int[] winner = new int[side * side];
        boolean[] tie = new boolean[side * side];
        int threads = Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() - 1));
        ExecutorService pool = Executors.newFixedThreadPool(threads, r -> { Thread t = new Thread(r, "divine-list-trial"); t.setDaemon(true); return t; });
        List<Future<Map<Long, long[]>>> parts = new ArrayList<>();
        try {
            for (int w = 0; w < threads; w++) {
                final int first = w;
                parts.add(pool.submit(() -> {
                    Map<Long, long[]> pairs = new HashMap<>();
                    int[] tied = new int[4], count = new int[1];
                    for (int row = first; row < side; row += threads) {
                        int qz = QuartPos.fromBlock(z0 + (row - halfPoints) * step);
                        for (int col = 0; col < side; col++) {
                            int qx = QuartPos.fromBlock(x0 + (col - halfPoints) * step);
                            int at = flat.best(readings(atGround(sampler.sample(qx, qTop, qz))), tied, count);
                            winner[row * side + col] = at;
                            if (count[0] > 1) {
                                tie[row * side + col] = true;
                                for (int k = 1; k < count[0]; k++) pairs.computeIfAbsent((long) tied[0] << 32 | tied[k] & 0xFFFFFFFFL, key -> new long[1])[0]++;
                            }
                        }
                    }
                    return pairs;
                }));
            }
            Map<Long, long[]> pairs = new HashMap<>();
            for (Future<Map<Long, long[]>> f : parts) f.get().forEach((k, v) -> pairs.computeIfAbsent(k, key -> new long[1])[0] += v[0]);
            long[] wins = new long[flat.n];
            long ties = 0;
            for (int p = 0; p < winner.length; p++) { wins[winner[p]]++; if (tie[p]) ties++; }
            return new Measure(side, side * side, winner, tie, wins, ties, pairs, threads);
        } finally {
            pool.shutdownNow();
        }
    }

    // ------------------------------------------------------------------ the report
    private static JsonObject wishesJson(Flat flat, ListEdit.Wishes w, ListEdit.Result r, double[] land) {
        JsonObject o = new JsonObject();
        for (int b : w.never()) {
            JsonObject n = new JsonObject();
            double had = 0;
            for (int i = 0; i < flat.n; i++) if (flat.biome[i] == b) had += land[i];
            n.addProperty("before", round(had, 5));
            Map<String, Double> to = new TreeMap<>();
            int entries = 0;
            for (ListEdit.Move mv : r.moves) if ("never".equals(mv.wish()) && mv.from() == b) { entries++; to.merge(flat.name(mv.to()), mv.land(), Double::sum); }
            n.addProperty("entriesHandedOver", entries);
            JsonObject t = new JsonObject();
            to.forEach((k, v) -> t.addProperty(k, round(v, 5)));
            n.add("landWentTo", t);
            o.add("never " + flat.name(b), n);
        }
        r.targets.forEach((b, v) -> {
            JsonObject t = new JsonObject();
            String kind = w.times().containsKey(b) ? "times " + w.times().get(b) : "land " + w.land().get(b);
            t.addProperty("before", round(v[0], 5));
            t.addProperty("asked", round(v[1], 5));
            t.addProperty("expected", round(v[2], 5));
            Map<String, Double> from = new TreeMap<>();
            int entries = 0;
            double largest = 0;
            for (ListEdit.Move mv : r.moves) if (mv.to() == b && !"never".equals(mv.wish())) {
                entries++;
                from.merge(flat.name(mv.from()), mv.land(), Double::sum);
                largest = Math.max(largest, mv.land());
            }
            t.addProperty("entriesHandedOver", entries);
            t.addProperty("largestEntry", round(largest, 5));
            JsonObject f = new JsonObject();
            from.forEach((k, x) -> f.addProperty(k, round(x, 5)));
            t.add("takenFrom", f);
            o.add(kind.substring(0, kind.indexOf(' ')) + " " + flat.name(b) + " " + kind.substring(kind.indexOf(' ') + 1), t);
        });
        return o;
    }

    /** Each biome's land, before (by its own entries) or after the edit (by the edited entries), largest first. */
    private static JsonObject biomeLand(Flat flat, double[] land, int[] edited) {
        Map<String, Double> by = new HashMap<>();
        for (int i = 0; i < flat.n; i++) by.merge(flat.name(edited == null ? flat.biome[i] : edited[i]), land[i], Double::sum);
        JsonObject o = new JsonObject();
        by.entrySet().stream().filter(en -> en.getValue() > 0).sorted((a, b) -> Double.compare(b.getValue(), a.getValue())).forEach(en -> o.addProperty(en.getKey(), round(en.getValue(), 5)));
        return o;
    }

    /**
     * Places to look at, for each wish: points of the measure inside a patch the edit changed (the point and its four
     * neighbours changed the same way), the one nearest the middle first, then others at least 1,500 blocks from those
     * chosen; and the same for ties.
     */
    private static JsonObject places(Flat flat, Measure m, ListEdit.Result r, ListEdit.Wishes w, int x0, int z0, int step) {
        JsonObject o = new JsonObject();
        int side = m.side(), half = side / 2;
        Map<String, java.util.function.IntPredicate> kinds = new LinkedHashMap<>();
        for (int b : w.never()) kinds.put("never " + flat.name(b), p -> flat.biome[m.winner()[p]] == b);
        for (int b : r.targets.keySet()) kinds.put("gained " + flat.name(b), p -> r.biome[m.winner()[p]] == b && flat.biome[m.winner()[p]] != b);
        kinds.put("tie", p -> m.tie()[p]);
        kinds.forEach((label, is) -> {
            List<int[]> chosen = new ArrayList<>(); // {row, col}
            List<int[]> inside = new ArrayList<>();
            for (int row = 1; row < side - 1; row++) for (int col = 1; col < side - 1; col++) {
                int p = row * side + col;
                if (is.test(p) && is.test(p - 1) && is.test(p + 1) && is.test(p - side) && is.test(p + side)) inside.add(new int[]{row, col});
            }
            inside.sort((a, b) -> Long.compare(sq(a[0] - half) + sq(a[1] - half), sq(b[0] - half) + sq(b[1] - half)));
            for (int[] c : inside) {
                boolean far = true;
                for (int[] k : chosen) if ((sq(c[0] - k[0]) + sq(c[1] - k[1])) * (long) step * step < 1500L * 1500L) { far = false; break; }
                if (far) chosen.add(c);
                if (chosen.size() == 3) break;
            }
            JsonArray a = new JsonArray();
            for (int[] c : chosen) {
                int p = c[0] * side + c[1], e = m.winner()[p];
                JsonObject pl = new JsonObject();
                pl.addProperty("x", x0 + (c[1] - half) * step);
                pl.addProperty("z", z0 + (c[0] - half) * step);
                pl.addProperty("before", flat.name(flat.biome[e]));
                pl.addProperty("after", flat.name(r.biome[e]));
                a.add(pl);
            }
            JsonObject k = new JsonObject();
            k.addProperty("pointsInside", inside.size());
            k.add("places", a);
            o.add(label, k);
        });
        return o;
    }

    private static long sq(long v) { return v * v; }

    // ------------------------------------------------------------------ the checks
    /**
     * {@code /divineworldgen biomes ties}: where entries of the dimension's list tie at the surface, and what the
     * game's own search answers there, asked in the order of a scan (each place right after its neighbour) and asked
     * afresh (right after a place no entry near it holds). On a thread of its own; writes
     * divine_worldgen/ties-NAME.json and two maps (.grid) of the answers, the scan's and the fresh ones.
     */
    static String ties(ServerLevel level, String name, int x0, int z0, int half, int step, Consumer<String> done) {
        if (running != null) return "a check is running already (" + running + ")";
        MultiNoiseBiomeSource map = climateMap(level.getChunkSource().getGenerator().getBiomeSource());
        if (map == null) return "this dimension's map isn't a climate list";
        Climate.ParameterList<Holder<Biome>> list = ((MultiNoiseBiomeSourceInvoker) map).divine$parameters();
        Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
        int qTop = QuartPos.fromBlock(level.getMaxBuildHeight() - 1), st = Math.max(4, step & ~3);
        running = "ties " + name;
        Thread t = new Thread(() -> {
            try {
                done.accept(scanTies(level, list, sampler, name, x0, z0, half, st, qTop));
            } catch (Throwable ex) {
                DivineWorldgen.LOG.error("divine_worldgen: the ties check {} failed", name, ex);
                done.accept("ties " + name + " failed: " + ex);
            } finally {
                running = null;
            }
        }, "divine-biome-ties");
        t.setDaemon(true);
        t.start();
        return "checking ties on the map of " + level.dimension().location() + " around " + x0 + ", " + z0 + " (" + (2 * half) + " blocks across, a point every " + st + ")";
    }

    private static String scanTies(ServerLevel level, Climate.ParameterList<Holder<Biome>> list, Climate.Sampler sampler, String name, int x0, int z0, int half, int step, int qTop) throws Exception {
        long t0 = System.nanoTime();
        Flat flat = new Flat(list.values());
        int side = 2 * (half / step) + 1, halfPoints = side / 2, n = side * side;
        short[] path = new short[n], fresh = new short[n];
        Map<Holder<Biome>, Integer> pal = new IdentityHashMap<>();
        List<String> palette = new ArrayList<>();
        int[] tied = new int[4], count = new int[1];
        long ties = 0, pathOff = 0, freshOff = 0, pathNotEarlier = 0, nonTieOff = 0;
        Map<String, long[]> byPair = new TreeMap<>(); // {points, scan gives the earlier, afresh gives the earlier}
        List<long[]> differ = new ArrayList<>();
        int[][] tiedAt = new int[n][];
        // first the scan, each place right after its neighbour (the game's search keeps its last answer on a tie)
        for (int row = 0; row < side; row++) {
            int qz = QuartPos.fromBlock(z0 + (row - halfPoints) * step);
            for (int col = 0; col < side; col++) {
                int qx = QuartPos.fromBlock(x0 + (col - halfPoints) * step), p = row * side + col;
                Climate.TargetPoint t = atGround(sampler.sample(qx, qTop, qz));
                Holder<Biome> a = list.findValue(t);
                path[p] = (short) palette(pal, palette, a);
                int best = flat.best(readings(t), tied, count);
                if (count[0] > 1) tiedAt[p] = java.util.Arrays.copyOf(tied, count[0]);
                else if (flat.index.getOrDefault(a, -1) != flat.biome[best]) nonTieOff++;
            }
        }
        // then each tie afresh: right after a place far below every entry, so the search starts again from its tree's order
        for (int row = 0; row < side; row++) {
            int qz = QuartPos.fromBlock(z0 + (row - halfPoints) * step);
            for (int col = 0; col < side; col++) {
                int p = row * side + col;
                fresh[p] = path[p];
                if (tiedAt[p] == null) continue;
                int qx = QuartPos.fromBlock(x0 + (col - halfPoints) * step);
                list.findValue(FAR);
                Holder<Biome> f = list.findValue(atGround(sampler.sample(qx, qTop, qz)));
                fresh[p] = (short) palette(pal, palette, f);
                ties++;
                int earlier = tiedAt[p][0];
                boolean pathEarlier = palette.get(path[p]).equals(flat.name(earlier)), freshEarlier = flat.index.getOrDefault(f, -1) == earlier;
                if (path[p] != fresh[p]) { pathOff++; if (differ.size() < 12) differ.add(new long[]{x0 + (col - halfPoints) * step, z0 + (row - halfPoints) * step, p}); }
                if (!pathEarlier) pathNotEarlier++;
                if (!freshEarlier) freshOff++;
                StringBuilder key = new StringBuilder(flat.name(earlier)).append(" (earlier)");
                for (int k = 1; k < tiedAt[p].length; k++) key.append(" | ").append(flat.name(tiedAt[p][k]));
                long[] c = byPair.computeIfAbsent(key.toString(), k -> new long[3]);
                c[0]++;
                if (pathEarlier) c[1]++;
                if (freshEarlier) c[2]++;
            }
        }
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        o.addProperty("dimension", level.dimension().location().toString());
        o.addProperty("centre", x0 + "," + z0);
        o.addProperty("step", step);
        o.addProperty("points", n);
        o.addProperty("entries", flat.n);
        o.addProperty("tiePoints", ties);
        o.addProperty("tieShare", round(ties / (double) n, 5));
        o.addProperty("scanDiffersFromAfresh", pathOff);
        o.addProperty("scanNotTheEarlierEntry", pathNotEarlier);
        o.addProperty("afreshNotTheEarlierEntry", freshOff);
        o.addProperty("noTieButTheSearchDisagrees", nonTieOff);
        JsonObject pairs = new JsonObject();
        byPair.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0])).limit(40).forEach(en -> {
            JsonObject c = new JsonObject();
            c.addProperty("points", en.getValue()[0]);
            c.addProperty("scanGivesTheEarlier", en.getValue()[1]);
            c.addProperty("afreshGivesTheEarlier", en.getValue()[2]);
            pairs.add(en.getKey(), c);
        });
        o.add("byPair", pairs);
        JsonArray ex = new JsonArray();
        for (long[] d : differ) ex.add(d[0] + " " + d[1] + ": the scan answers " + palette.get(path[(int) d[2]]) + ", afresh " + palette.get(fresh[(int) d[2]]));
        o.add("examples", ex);
        o.addProperty("millis", (System.nanoTime() - t0) / 1_000_000);
        write("ties-" + name + ".json", o);
        writeGrid("ties-" + name + "-scan.grid", side, palette, path);
        writeGrid("ties-" + name + "-afresh.grid", side, palette, fresh);
        return "ties " + name + " of " + level.dimension().location() + ": " + ties + " of " + n + " points tie (" + round(100.0 * ties / n, 2) + "%); the scan and a fresh search differ at "
                + pathOff + "; the scan gives a later entry at " + pathNotEarlier + ", a fresh search at " + freshOff;
    }

    /**
     * {@code /divineworldgen biomes landties}: makes a square of real chunks and, at each column's surface, compares the
     * biome the land holds with the entries that tie there: which one the land got (the earlier, another, the one a
     * fresh search answers). Server thread (it makes the chunks). Writes divine_worldgen/landties-NAME.json.
     */
    static String landTies(ServerLevel level, String name, int blockX, int blockZ, int radius) throws Exception {
        MultiNoiseBiomeSource map = climateMap(level.getChunkSource().getGenerator().getBiomeSource());
        if (map == null) return "this dimension's map isn't a climate list";
        Climate.ParameterList<Holder<Biome>> list = ((MultiNoiseBiomeSourceInvoker) map).divine$parameters();
        Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
        Flat flat = new Flat(list.values());
        long t0 = System.nanoTime();
        int[] tied = new int[4], count = new int[1];
        long columns = 0, tieColumns = 0, landEarlier = 0, landAfresh = 0, landNotTied = 0, landIsBestNoTie = 0;
        long depthBelow = 0, depthAt = 0, depthAbove = 0; // the depth reading at the ground's quart: below -0.005, from -0.005 to 0, above 0
        double depthSum = 0;
        Map<String, long[]> byPair = new TreeMap<>(); // {columns, the land holds the earlier, the land holds what a fresh search answers}
        Map<String, Long> landAtTies = new TreeMap<>(), surface = new TreeMap<>();
        JsonArray examples = new JsonArray();
        int cx0 = blockX >> 4, cz0 = blockZ >> 4;
        for (int cx = cx0 - radius; cx <= cx0 + radius; cx++) for (int cz = cz0 - radius; cz <= cz0 + radius; cz++) {
            ChunkAccess chunk = level.getChunk(cx, cz);
            for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) {
                int x = (cx << 4) + (i << 2) + 2, z = (cz << 4) + (j << 2) + 2;
                int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15);
                int qx = QuartPos.fromBlock(x), qy = QuartPos.fromBlock(y), qz = QuartPos.fromBlock(z);
                Holder<Biome> has = chunk.getNoiseBiome(qx, qy, qz);
                Climate.TargetPoint t = sampler.sample(qx, qy, qz);
                int best = flat.best(readings(t), tied, count);
                int hasIdx = flat.index.getOrDefault(has, -1);
                columns++;
                surface.merge(flat.name(hasIdx), 1L, Long::sum);
                depthSum += t.depth() / 10_000.0;
                if (t.depth() < -50) depthBelow++; else if (t.depth() <= 0) depthAt++; else depthAbove++;
                if (count[0] < 2) { if (hasIdx == flat.biome[best]) landIsBestNoTie++; continue; }
                tieColumns++;
                list.findValue(FAR);
                Holder<Biome> f = list.findValue(t);
                boolean inTie = false;
                for (int k = 0; k < count[0]; k++) if (tied[k] == hasIdx) inTie = true;
                if (!inTie) landNotTied++;
                if (hasIdx == tied[0]) landEarlier++;
                if (has == f) landAfresh++;
                StringBuilder key = new StringBuilder(flat.name(tied[0])).append(" (earlier)");
                for (int k = 1; k < count[0]; k++) key.append(" | ").append(flat.name(tied[k]));
                long[] c = byPair.computeIfAbsent(key.toString(), k -> new long[3]);
                c[0]++;
                if (hasIdx == tied[0]) c[1]++;
                if (has == f) c[2]++;
                landAtTies.merge(flat.name(hasIdx), 1L, Long::sum);
                if (examples.size() < 10 && hasIdx != tied[0]) examples.add(x + " " + y + " " + z + ": the land holds " + flat.name(hasIdx) + "; tied there: " + key);
            }
        }
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        o.addProperty("dimension", level.dimension().location().toString());
        o.addProperty("centre", blockX + "," + blockZ);
        o.addProperty("chunks", (2L * radius + 1) * (2L * radius + 1));
        o.addProperty("columns", columns);
        o.addProperty("columnsWithoutATieWhereTheLandHoldsTheBest", landIsBestNoTie);
        JsonObject depth = new JsonObject(); // the depth reading at the ground's quart: where entries listed at 0 and at -0.005 to 0 tie (0 and more)
        depth.addProperty("below -0.005 (above the terrain's own surface)", depthBelow);
        depth.addProperty("-0.005 to 0", depthAt);
        depth.addProperty("above 0 (inside the terrain)", depthAbove);
        depth.addProperty("mean", round(depthSum / Math.max(1, columns), 4));
        o.add("groundDepth", depth);
        JsonObject held0 = new JsonObject();
        surface.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).forEach(en -> held0.addProperty(en.getKey(), en.getValue()));
        o.add("surface", held0);
        o.addProperty("tieColumns", tieColumns);
        o.addProperty("landHoldsTheEarlier", landEarlier);
        o.addProperty("landHoldsWhatAFreshSearchAnswers", landAfresh);
        o.addProperty("landHoldsNoneOfTheTied", landNotTied);
        JsonObject pairs = new JsonObject();
        byPair.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0])).limit(30).forEach(en -> {
            JsonObject c = new JsonObject();
            c.addProperty("columns", en.getValue()[0]);
            c.addProperty("landHoldsTheEarlier", en.getValue()[1]);
            c.addProperty("landHoldsAfresh", en.getValue()[2]);
            pairs.add(en.getKey(), c);
        });
        o.add("byPair", pairs);
        JsonObject held = new JsonObject();
        landAtTies.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).forEach(en -> held.addProperty(en.getKey(), en.getValue()));
        o.add("landAtTies", held);
        o.add("examples", examples);
        o.addProperty("millis", (System.nanoTime() - t0) / 1_000_000);
        write("landties-" + name + ".json", o);
        return "land ties " + name + " of " + level.dimension().location() + ": " + columns + " surface columns, " + tieColumns + " at a tie; there the land holds the earlier entry's biome in "
                + landEarlier + ", what a fresh search answers in " + landAfresh + ", none of the tied in " + landNotTied;
    }

    /**
     * {@code /divineworldgen biomes trial NAME}: this start's report, and the cost of the edit while the game runs: the
     * questions of 256 chunks (spread over 16 km, every height, as a chunk asks them), their readings made once, then
     * looked up on the list as it was and on the list edited, alternately, in this one start (the readings are the same
     * land, so only the lookup differs: rule T-29). On a thread of its own; writes divine_worldgen/trial-NAME.json.
     */
    static String trial(ServerLevel level, String name, Consumer<String> done) {
        JsonObject r = report;
        if (r == null) return "no list trial in this start (no " + FILE + ", or it failed: see the log)";
        if (running != null) return "a check is running already (" + running + ")";
        Climate.ParameterList<Holder<Biome>> was = before;
        boolean here = was != null && level.dimension().location().equals(trialDimension);
        MultiNoiseBiomeSource map = climateMap(level.getChunkSource().getGenerator().getBiomeSource());
        Climate.ParameterList<Holder<Biome>> now = map == null ? null : ((MultiNoiseBiomeSourceInvoker) map).divine$parameters();
        Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
        int minQ = QuartPos.fromBlock(level.getMinBuildHeight()), maxQ = QuartPos.fromBlock(level.getMaxBuildHeight());
        running = "trial " + name;
        Thread t = new Thread(() -> {
            try {
                JsonObject o = r.deepCopy();
                if (here && now != null) {
                    List<Climate.TargetPoint> asked = new ArrayList<>(256 * (maxQ - minQ) * 16);
                    long s0 = System.nanoTime();
                    for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) {
                        int qx0 = QuartPos.fromBlock(-8000 + i * 1000) & ~3, qz0 = QuartPos.fromBlock(-8000 + j * 1000) & ~3;
                        for (int sy = minQ; sy < maxQ; sy += 4) for (int a = 0; a < 4; a++) for (int b = 0; b < 4 && sy + b < maxQ; b++) for (int c = 0; c < 4; c++)
                            asked.add(sampler.sample(qx0 + a, sy + b, qz0 + c));
                    }
                    long sampleNanos = System.nanoTime() - s0;
                    long[] took = new long[6];
                    for (int pass = 0; pass < 6; pass++) {
                        Climate.ParameterList<Holder<Biome>> l = pass % 2 == 0 ? was : now;
                        long p0 = System.nanoTime();
                        for (Climate.TargetPoint p : asked) l.findValue(p);
                        took[pass] = System.nanoTime() - p0;
                    }
                    JsonObject cost = o.getAsJsonObject("cost");
                    cost.addProperty("questionsPerChunk", asked.size() / 256);
                    cost.addProperty("readingsMicrosPerChunk", round(sampleNanos / 1000.0 / 256, 1));
                    cost.addProperty("lookupBeforeMicrosPerChunk", round(Math.min(took[2], took[4]) / 1000.0 / 256, 1));
                    cost.addProperty("lookupAfterMicrosPerChunk", round(Math.min(took[3], took[5]) / 1000.0 / 256, 1));
                }
                write("trial-" + name + ".json", o);
                done.accept("list trial " + name + ": " + o.get("applied").getAsString() + "; cost " + o.get("cost"));
            } catch (Throwable ex) {
                DivineWorldgen.LOG.error("divine_worldgen: the trial report {} failed", name, ex);
                done.accept("trial " + name + " failed: " + ex);
            } finally {
                running = null;
            }
        }, "divine-list-trial-check");
        t.setDaemon(true);
        t.start();
        return "list trial in this start: " + r.get("applied").getAsString() + "; writing trial-" + name + ".json";
    }

    // ------------------------------------------------------------------ small things
    private static int palette(Map<Holder<Biome>, Integer> pal, List<String> names, Holder<Biome> b) {
        Integer i = pal.get(b);
        if (i == null) { i = names.size(); names.add(b.unwrapKey().map(k -> k.location().toString()).orElse("?")); pal.put(b, i); }
        return i;
    }

    /** The same format as the measure's maps (BiomeMap): the side, the names, then a number per point, row by row. */
    private static void writeGrid(String file, int side, List<String> palette, short[] grid) throws Exception {
        Path dir = FMLPaths.GAMEDIR.get().resolve(DivineWorldgen.MOD_ID);
        Files.createDirectories(dir);
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(dir.resolve(file))))) {
            out.writeInt(side);
            out.writeInt(palette.size());
            for (String s : palette) out.writeUTF(s);
            for (short v : grid) out.writeShort(v);
        }
    }

    private static void write(String file, JsonObject o) throws Exception {
        Path dir = FMLPaths.GAMEDIR.get().resolve(DivineWorldgen.MOD_ID);
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(file), new GsonBuilder().setPrettyPrinting().create().toJson(o), StandardCharsets.UTF_8);
    }

    private static String str(JsonObject o, String key, String def) { return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : def; }

    private static int num(JsonObject o, String key, int def) { return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsInt() : def; }

    private static double round(double v, int places) { double f = Math.pow(10, places); return Math.round(v * f) / f; }

    /** Biome ids of the file's list {@code key}, as the list's indices; one the list doesn't hold is said in the report (C-12). */
    private static Set<Integer> ids(JsonObject cfg, String key, Flat flat, JsonObject out) {
        Set<Integer> s = new java.util.TreeSet<>();
        if (cfg.has(key) && cfg.get(key).isJsonArray()) for (JsonElement e : cfg.getAsJsonArray(key)) {
            int b = flat.indexOf(e.getAsString());
            if (b < 0) note(out, key + " " + e.getAsString() + ": not in this list; nothing done");
            else s.add(b);
        }
        return s;
    }

    /** Biome ids with numbers ({@code times}: a factor; {@code land}: a share of the surface), in the file's order. */
    private static Map<Integer, Double> factors(JsonObject cfg, String key, Flat flat, JsonObject out) {
        Map<Integer, Double> m = new LinkedHashMap<>();
        if (cfg.has(key) && cfg.get(key).isJsonObject()) for (Map.Entry<String, JsonElement> e : cfg.getAsJsonObject(key).entrySet()) {
            int b = flat.indexOf(e.getKey());
            if (b < 0 || !e.getValue().isJsonPrimitive()) { note(out, key + " " + e.getKey() + ": not in this list, or not a number; nothing done"); continue; }
            m.put(b, e.getValue().getAsDouble());
        }
        return m;
    }

    private static void note(JsonObject out, String s) {
        if (!out.has("fileNotes")) out.add("fileNotes", new JsonArray());
        out.getAsJsonArray("fileNotes").add(s);
        DivineWorldgen.LOG.warn("divine_worldgen: list trial: {}", s);
    }
}
