package divine.worldgen;

import com.google.common.base.Suppliers;
import com.google.common.collect.ImmutableSet;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Pair;
import divine.worldgen.mixin.BiomeSourceInvoker;
import divine.worldgen.mixin.MultiNoiseBiomeSourceInvoker;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.chunk.ChunkAccess;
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
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;

/**
 * Biome values in a dimension's climate lists (D-061 to D-063; the plan, docs/archive/2026-12-14-biome-lists-plan.md):
 * how common each biome is, set by handing whole entries of the lists from one biome to another, settling ties and
 * taking out a mod's deep copies, when a world is made, and kept by the world (D-058).
 * <p>
 * <b>When.</b> At server start, after every mod has added its entries to the lists (MCreator mods add theirs at
 * "about to start", at the usual priority: this runs at a lower one) and before any level, land or structure plan
 * exists. A dimension whose lists a library sets up later (TerraBlender builds a tree per region at the lowest
 * priority) is claimed by that library's folder ({@link #addLaterSetUp}), which calls {@link #edit} once it has built
 * them, with every list of the dimension and which list answers where.
 * <p>
 * <b>In a new world</b> (or a dimension the world's record has never seen), with the design's wishes for it
 * (BiomeValues.Wishes): if there is anything to do (a wish, or entries laid over the list by a mod), the dimension is
 * <b>measured</b>: its climate readings made exactly as the level will make them (the same noise settings, noises,
 * seed and climate scale), at the ground (depth 0: {@link #atGround}), at one place every 512 blocks over 256 km
 * (wide and sparse, nearer the world's true average than a dense square at the spawn); at each place, the list that
 * answers there and the entry that wins (the earlier on a tie, as the edit will settle it); and, where an entry laid
 * over a list ties, what the game's own search answers today (its luck: a mod's default land). ListEdit decides; the
 * edited lists are put into the game's own objects <b>in place</b> (their entries and their search tree, rule T-26);
 * the map's possible biomes are worked out again (so /locate answers at once for a biome that is gone, and a structure
 * with no biome left gets no placement: rule T-28); and the edit is written in the world's record. <b>In a world made
 * with it</b>, the record's edit is applied to the lists as the pack has them now: an entry the record doesn't know (a
 * mod added later) is taken out, so the lists are the ones the world was made with. Nothing happens while the game runs:
 * the game's own lookup, on a list of the same size.
 * <p>
 * <b>Threads</b> (C-03, C-04): the edit runs on the server thread before the levels exist, so no world-generation
 * thread reads a list while it changes; the measure spreads its rows over a few threads of its own that only read.
 * The checks that read a map run on a thread of their own (one at a time); {@code landties} makes chunks and runs on
 * the server thread. <b>Reaching into the game</b> (C-28): a list's two fields and a map's possible biomes are set by
 * reflection, found by their types; if they aren't found the list is left as the pack makes it and the log says so.
 * One dimension failing leaves the others (C-31). This class names no mod (C-27): a library's folder hands it the
 * lists, says which answers where, and which biome is its placeholder.
 */
public final class ListValues {
    private ListValues() { }

    /** A place far below every entry's depths: asked just before a place, it makes the game's search start afresh (its last answer can't hold that place). */
    private static final Climate.TargetPoint FAR = new Climate.TargetPoint(0, 0, 0, 0, 100_000L, 0);
    /** Vanilla's coasts, kept by "only" unless named out (D-064): its oceans, rivers and shores. */
    private static final List<TagKey<Biome>> COASTS = List.of(tag("minecraft:is_ocean"), tag("minecraft:is_deep_ocean"), tag("minecraft:is_river"), tag("minecraft:is_beach"));
    private static final ResourceLocation STONY_SHORE = new ResourceLocation("minecraft", "stony_shore");
    /** Tags that say what kind of place a biome is (a forest takes from forests first: D-062); a bit each. */
    private static final List<TagKey<Biome>> KINDS = List.of(tag("minecraft:is_forest"), tag("minecraft:is_taiga"), tag("minecraft:is_jungle"), tag("minecraft:is_savanna"),
            tag("minecraft:is_badlands"), tag("minecraft:is_mountain"), tag("minecraft:is_hill"), tag("forge:is_desert"), tag("forge:is_plains"), tag("forge:is_swamp"),
            tag("forge:is_mushroom"), tag("forge:is_peak"), tag("forge:is_slope"), tag("forge:is_wasteland"), tag("forge:is_sandy"), tag("forge:is_coniferous"),
            tag("c:forest"), tag("c:plains"), tag("c:desert"), tag("c:jungle"), tag("c:taiga"), tag("c:savanna"), tag("c:swamp"), tag("c:badlands"), tag("c:mountain"));
    private static final List<TagKey<Biome>> UNDERGROUND = List.of(tag("forge:is_cave"), tag("forge:is_underground"), tag("c:caves"), tag("c:underground"));

    private static TagKey<Biome> tag(String id) { return TagKey.create(Registries.BIOME, new ResourceLocation(id)); }

    // ------------------------------------------------------------------ what other code adds
    /** A library that sets a dimension's lists up later than this (its own trees per region) claims it, and calls {@link #edit} when done. */
    public interface LaterSetUp { boolean claims(MinecraftServer server, ResourceKey<LevelStem> key, LevelStem stem); }

    private static final List<LaterSetUp> LATER = new CopyOnWriteArrayList<>();

    public static void addLaterSetUp(LaterSetUp l) { LATER.add(l); }

    /** One list of a dimension: its name in the world's record ("main", or a library's region), and its entries in their order. */
    public record NamedList(String name, List<Pair<Climate.ParameterPoint, Holder<Biome>>> values) { }

    /** Which list answers at a place (quart x and z), for a map of several lists; the first list (the dimension's own) where it isn't known. */
    public interface Chooser { int list(int quartX, int quartZ); }

    /** Each list's entries as edited, in place of its own (null: unchanged); every biome the lists now hold; a few words for the log. */
    public record Outcome(List<List<Pair<Climate.ParameterPoint, Holder<Biome>>>> lists, Set<Holder<Biome>> biomes, String said) {
        public boolean changed() { for (var l : lists) if (l != null) return true; return false; }
    }

    // ------------------------------------------------------------------ this start's edits (begun again at every start: C-08)
    /** One dimension's edit in this start: its report, and the lists before and after, for the checks (C-26: dropped at the next start). */
    private static final class Edit {
        final String dim;
        final JsonObject report;
        final Table table;
        final Flat[] before, after;
        final Chooser chooser;
        final boolean[] pass;
        final Climate.ParameterList<Holder<Biome>> packMain;

        Edit(String dim, JsonObject report, Table table, Flat[] before, Flat[] after, Chooser chooser, boolean[] pass, Climate.ParameterList<Holder<Biome>> packMain) {
            this.dim = dim;
            this.report = report;
            this.table = table;
            this.before = before;
            this.after = after;
            this.chooser = chooser;
            this.pass = pass;
            this.packMain = packMain;
        }
    }

    private static final Map<String, Edit> EDITS = new ConcurrentHashMap<>();
    /** the list objects edited in this start: two dimensions may share one (a preset): it is edited once */
    private static final Set<Object> EDITED = Collections.newSetFromMap(new IdentityHashMap<>());
    private static volatile String running;

    /** Server thread, at "about to start", after every mod's usual handlers (DivineWorldgen registers it at a low priority). */
    static void onAboutToStart(ServerAboutToStartEvent e) {
        EDITS.clear();
        synchronized (EDITED) { EDITED.clear(); }
        MinecraftServer server = e.getServer();
        if (!BiomeValues.isOn(server)) return; // biome values off (D-066): every list as the pack makes it, nothing measured
        for (Map.Entry<ResourceKey<LevelStem>, LevelStem> s : server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).entrySet()) {
            try {
                boolean later = false;
                for (LaterSetUp l : LATER) if (l.claims(server, s.getKey(), s.getValue())) later = true;
                if (later) continue; // a library sets this dimension's lists up later, and calls edit() then
                editOwnList(server, s.getKey(), s.getValue());
            } catch (Exception ex) { // one dimension failing leaves the others, and its lists stay as the pack makes them (C-31)
                DivineWorldgen.LOG.error("divine_worldgen: biome values: the lists of {} could not be edited; they stay as the pack makes them", s.getKey().location(), ex);
            }
        }
    }

    /**
     * A dimension whose map is one climate list (vanilla's, a datapack's, with entries mods laid over it); also called
     * by a library's folder for a dimension it claimed and then didn't set up after all. Server thread, before any level.
     */
    public static void editOwnList(MinecraftServer server, ResourceKey<LevelStem> key, LevelStem stem) throws ReflectiveOperationException {
        BiomeSource outer = stem.generator().getBiomeSource();
        MultiNoiseBiomeSource map = climateMap(outer);
        if (map == null || !(stem.generator() instanceof NoiseBasedChunkGenerator)) return; // not a climate list, or no readings before the level
        Climate.ParameterList<Holder<Biome>> list = ((MultiNoiseBiomeSourceInvoker) map).divine$parameters();
        if (!claim(list, key)) return;
        Outcome o = edit(server, key, stem, List.of(new NamedList("main", List.copyOf(list.values()))), (x, z) -> 0, h -> false);
        if (o.lists().get(0) == null) return;
        replaceInPlace(list, o.lists().get(0));
        String said = keepPossible(map, o.biomes());
        if (outer != map) said += "; " + recomputePossible(outer);
        DivineWorldgen.LOG.info("divine_worldgen: biome values in {}: {}; {}", key.location(), o.said(), said);
    }

    /** A list object is edited once in a start: a second dimension holding the same object (a shared preset) gets the first one's edit. */
    public static boolean claim(Object list, ResourceKey<LevelStem> key) {
        synchronized (EDITED) {
            if (EDITED.add(list)) return true;
        }
        DivineWorldgen.LOG.info("divine_worldgen: biome values: {} holds the same list as a dimension edited before it; it has that one's edit", key.location());
        return false;
    }

    // ------------------------------------------------------------------ the edit
    /**
     * A dimension's lists, edited as this world wants them: decided now and recorded (a new world, a new dimension),
     * the record's edit applied (a world made with it), or nothing (a world made before list values). Server thread,
     * before any level exists. {@code passThrough}: a library's placeholder biome ("the dimension's own list answers
     * here"); such an entry never moves, and a place whose list answers it is answered by the first list.
     */
    public static Outcome edit(MinecraftServer server, ResourceKey<LevelStem> key, LevelStem stem, List<NamedList> lists, Chooser chooser, Predicate<Holder<Biome>> passThrough) {
        long t0 = System.nanoTime();
        String dimId = key.location().toString();
        BiomeValues.ListPlan plan = BiomeValues.lists(server, dimId);
        Registry<Biome> registry = server.registryAccess().registryOrThrow(Registries.BIOME);
        Table table = new Table();
        int nl = lists.size();
        Flat[] flats = new Flat[nl];
        for (int k = 0; k < nl; k++) flats[k] = new Flat(lists.get(k).values(), table);
        boolean[] pass = table.pass(passThrough);
        List<List<Pair<Climate.ParameterPoint, Holder<Biome>>>> out = new ArrayList<>(Collections.nCopies(nl, null));
        JsonObject rep = new JsonObject();
        rep.addProperty("dimension", dimId);
        JsonArray ls = new JsonArray();
        for (int k = 0; k < nl; k++) { JsonObject o = new JsonObject(); o.addProperty("name", lists.get(k).name()); o.addProperty("entries", flats[k].n); ls.add(o); }
        rep.add("lists", ls);
        rep.addProperty("biomes", table.size());
        Climate.ParameterList<Holder<Biome>> packMain = new Climate.ParameterList<>(lists.get(0).values());
        JsonArray notes = new JsonArray();
        rep.add("notes", notes);
        String said;
        switch (plan.mode) {
            case NONE -> {
                rep.addProperty("mode", "none: " + plan.why);
                EDITS.put(dimId, new Edit(dimId, rep, table, flats, flats, chooser, pass, packMain));
                DivineWorldgen.LOG.info("divine_worldgen: biome values in {}: {}", dimId, plan.why);
                return new Outcome(out, Set.of(), plan.why);
            }
            case APPLY -> {
                rep.addProperty("mode", "applied from the world's record");
                JsonObject summary = plan.summary();
                if (summary != null) rep.add("recorded", summary);
                Flat[] after = flats.clone();
                int changed = 0;
                for (int k = 0; k < nl; k++) {
                    ListEdit.Recorded rec = plan.list(lists.get(k).name());
                    if (rec == null) { notes.add(lists.get(k).name() + ": a list this world's record doesn't hold (added later): as the pack makes it"); continue; }
                    ListEdit.Applied a = ListEdit.apply(flats[k].entries, flats[k].names, rec);
                    if (a.unknown * 2 > flats[k].n) { // the list was replaced or comes back edited: applying would leave most of it nowhere
                        notes.add(lists.get(k).name() + ": " + a.unknown + " of its " + flats[k].n + " entries are unknown to the world's record (the list was replaced); left as the pack makes it");
                        continue;
                    }
                    List<Pair<Climate.ParameterPoint, Holder<Biome>>> v = new ArrayList<>(flats[k].n);
                    for (int i = 0; i < flats[k].n; i++) {
                        if (a.removed[i]) continue;
                        Holder<Biome> b = flats[k].values.get(i).getSecond();
                        if (!a.biome[i].equals(flats[k].names[i])) {
                            var h = registry.getHolder(ResourceKey.create(Registries.BIOME, new ResourceLocation(a.biome[i])));
                            if (h.isPresent()) b = h.get(); else notes.add(lists.get(k).name() + ": the record hands an entry to " + a.biome[i] + ", which the pack no longer has; it keeps " + flats[k].names[i]);
                        }
                        v.add(Pair.of(withOffset(flats[k].values.get(i).getFirst(), a.offset[i]), b));
                    }
                    out.set(k, List.copyOf(v));
                    after[k] = new Flat(out.get(k), table);
                    changed += a.changed;
                    if (a.unknown > 0) notes.add(lists.get(k).name() + ": " + a.unknown + " entries the world's record doesn't know (a mod added later): taken out, so the lists are the ones the world was made with and the map made so far stays whole");
                    if (a.missing > 0) notes.add(lists.get(k).name() + ": " + a.missing + " entries the world's record knows are gone (a mod removed): skipped");
                }
                rep.addProperty("changed", changed);
                said = "the world's edit applied (" + changed + " entries)";
                EDITS.put(dimId, new Edit(dimId, rep, table, flats, after, chooser, pass, packMain));
                for (var n : notes) DivineWorldgen.LOG.warn("divine_worldgen: biome values in {}: {}", dimId, n.getAsString());
            }
            default -> { // DECIDE
                rep.addProperty("mode", "decided now, from the design");
                BiomeValues.Design design = plan.design;
                Set<Integer> present = new TreeSet<>();
                for (Flat f : flats) for (int b : f.biome) present.add(b);
                ListEdit.Facts facts = table.facts(pass);
                JsonObject named = new JsonObject();
                ListEdit.Wishes wishes = resolve(design.wishes(), table, present, notes, named);
                rep.add("named", named);
                JsonArray all = new JsonArray();
                for (int b : present) all.add(table.name(b));
                rep.add("listBiomes", all);
                if (wishes.kept != null) { JsonArray k = new JsonArray(); for (int b : wishes.kept) k.add(table.name(b)); rep.add("kept", k); }
                ListEdit.Entry[][] entries = new ListEdit.Entry[nl][];
                for (int k = 0; k < nl; k++) entries[k] = flats[k].entries;
                Set<Integer> laid = ListEdit.laidOver(entries, facts);
                rep.add("noKindTag", table.noKindTag(present, pass));
                if (wishes.isEmpty() && laid.isEmpty()) {
                    // nothing to do: the lists stay as the pack makes them; the record still knows every entry, so a mod added later is told apart
                    Map<String, ListEdit.Recorded> recs = new LinkedHashMap<>();
                    for (int k = 0; k < nl; k++) recs.put(lists.get(k).name(), unchanged(flats[k]));
                    rep.addProperty("result", "nothing to do: no wish, and no entry laid over a list");
                    rep.addProperty("millis", (System.nanoTime() - t0) / 1_000_000);
                    plan.save(recs, rep);
                    EDITS.put(dimId, new Edit(dimId, rep, table, flats, flats, chooser, pass, packMain));
                    return new Outcome(out, Set.of(), "nothing to do");
                }
                if (!(stem.generator() instanceof NoiseBasedChunkGenerator noise)) { notes.add("not a noise generator: its readings can't be made before the level; left as the pack makes it"); return new Outcome(out, Set.of(), "not measured"); }
                // the measure
                ResourceKey<Level> levelKey = ResourceKey.create(Registries.DIMENSION, key.location());
                long seed = Copies.seedFor(levelKey, server.getWorldData().worldGenOptions().seed());
                Climate.Sampler sampler = RandomState.create(noise.generatorSettings().value(), server.registryAccess().lookupOrThrow(Registries.NOISE), seed).sampler();
                double scale = BiomeValues.climate(server, levelKey);
                if (scale != 1 && scale > 0) sampler = new Climate.Sampler(new ClimateScale.Scaled(sampler.temperature(), scale), new ClimateScale.Scaled(sampler.humidity(), scale),
                        sampler.continentalness(), sampler.erosion(), sampler.depth(), sampler.weirdness(), sampler.spawnTarget());
                DimensionType type = stem.type().value();
                int qTop = QuartPos.fromBlock(type.minY() + type.height() - 1);
                List<Climate.ParameterList<Holder<Biome>>> games = new ArrayList<>();
                for (NamedList l : lists) games.add(laid.isEmpty() ? null : new Climate.ParameterList<>(l.values()));
                long m0 = System.nanoTime();
                Measured m;
                try {
                    m = measure(sampler, flats, chooser, pass, laid, table, games, design.measureStep(), design.measureHalf(), qTop);
                } catch (Exception ex) {
                    throw new IllegalStateException("the measure failed", ex);
                }
                long measureNanos = System.nanoTime() - m0;
                double[][] land = new double[nl][];
                for (int k = 0; k < nl; k++) { land[k] = new double[flats[k].n]; for (int i = 0; i < flats[k].n; i++) land[k][i] = m.wins[k][i] / (double) m.points; }
                double[] pack = new double[table.size()];
                for (int b = 0; b < pack.length; b++) pack[b] = m.today[b] / (double) m.points;
                long d0 = System.nanoTime();
                ListEdit.Result r = ListEdit.decide(new ListEdit.Lists(entries, land, pack), facts, wishes, laid);
                long decideNanos = System.nanoTime() - d0;
                Flat[] after = flats.clone();
                Map<String, ListEdit.Recorded> recs = new LinkedHashMap<>();
                Set<Holder<Biome>> biomes = new LinkedHashSet<>();
                for (int k = 0; k < nl; k++) {
                    boolean same = true;
                    for (int i = 0; i < flats[k].n && same; i++) same = !r.removed[k][i] && r.biome[k][i] == flats[k].biome[i] && r.offset[k][i] == flats[k].off[i];
                    long[] keys = ListEdit.keys(flats[k].entries, flats[k].names);
                    recs.put(lists.get(k).name(), ListEdit.record(flats[k].entries, keys, flats[k].names, r.biome[k], r.offset[k], r.removed[k], table::name));
                    List<Pair<Climate.ParameterPoint, Holder<Biome>>> v = new ArrayList<>(flats[k].n);
                    for (int i = 0; i < flats[k].n; i++) {
                        if (r.removed[k][i]) continue;
                        v.add(Pair.of(withOffset(flats[k].values.get(i).getFirst(), r.offset[k][i]), table.holder(r.biome[k][i])));
                    }
                    for (var p : v) biomes.add(p.getSecond());
                    if (same) continue;
                    out.set(k, List.copyOf(v));
                    after[k] = new Flat(out.get(k), table);
                }
                report(rep, table, facts, r, m, pack, laid, wishes, design, measureNanos, decideNanos);
                r.notes.forEach(notes::add);
                rep.addProperty("millis", (System.nanoTime() - t0) / 1_000_000);
                plan.save(recs, rep);
                EDITS.put(dimId, new Edit(dimId, rep, table, flats, after, chooser, pass, packMain));
                said = r.moves.size() + " entries handed over, " + r.yielded + " made to yield their ties, " + r.deepCopies + " deep copies and " + r.takenOut + " cave entries taken out; measured "
                        + m.points + " places in " + measureNanos / 1_000_000 + " ms";
                for (var n : notes) DivineWorldgen.LOG.info("divine_worldgen: biome values in {}: {}", dimId, n.getAsString());
                return new Outcome(out, biomes, said);
            }
        }
        Set<Holder<Biome>> biomes = new LinkedHashSet<>();
        for (int k = 0; k < nl; k++) for (var p : out.get(k) != null ? out.get(k) : lists.get(k).values()) biomes.add(p.getSecond());
        return new Outcome(out, biomes, said);
    }

    private static Climate.ParameterPoint withOffset(Climate.ParameterPoint p, long offset) {
        return offset == p.offset() ? p : new Climate.ParameterPoint(p.temperature(), p.humidity(), p.continentalness(), p.erosion(), p.depth(), p.weirdness(), offset);
    }

    private static ListEdit.Recorded unchanged(Flat f) {
        long[] keys = ListEdit.keys(f.entries, f.names);
        boolean[] none = new boolean[f.n];
        return ListEdit.record(f.entries, keys, f.names, f.biome, f.off, none, b -> f.table.name(b));
    }

    // ------------------------------------------------------------------ the design's names, as this dimension's biomes
    /**
     * The wishes by biome index, for the biomes this dimension's lists hold: an id, a pattern (*), a #tag or a whole mod;
     * where several of {@code times} name a biome, the most precise wins (an id, a pattern, a tag, a mod). A name that
     * names nothing here is said, not an error (one design serves several packs).
     */
    private static ListEdit.Wishes resolve(BiomeValues.Wishes in, Table t, Set<Integer> present, JsonArray notes, JsonObject named) {
        ListEdit.Wishes w = new ListEdit.Wishes();
        for (String n : in.never()) {
            int found = 0;
            JsonArray a = new JsonArray();
            for (int b : present) if (matches(n, t.holder(b), t.name(b))) { w.never.add(b); found++; a.add(t.name(b)); }
            named.add("never " + n, a);
            if (found == 0) notes.add("never " + n + ": names no biome of this dimension");
        }
        Map<Integer, Integer> precision = new HashMap<>();
        for (Map.Entry<String, Double> e : in.times().entrySet()) {
            int found = 0, p = precision(e.getKey());
            JsonArray a = new JsonArray();
            for (int b : present) if (matches(e.getKey(), t.holder(b), t.name(b))) {
                found++;
                a.add(t.name(b));
                if (precision.getOrDefault(b, -1) < p) { w.times.put(b, e.getValue()); precision.put(b, p); }
            }
            named.add("times " + e.getKey(), a);
            if (found == 0) notes.add("times " + e.getKey() + ": names no biome of this dimension");
        }
        for (Map.Entry<String, Double> e : in.land().entrySet()) {
            int b = t.indexOf(e.getKey());
            JsonArray a = new JsonArray();
            named.add("land " + e.getKey(), a);
            if (b < 0 || !present.contains(b)) { notes.add("land " + e.getKey() + ": not a biome of this dimension's lists; nothing done"); continue; }
            a.add(t.name(b));
            w.land.put(b, e.getValue() / 100.0);
        }
        if (!in.only().isEmpty()) {
            Set<Integer> kept = new TreeSet<>();
            JsonArray coasts = new JsonArray();
            Map<String, JsonArray> byName = new LinkedHashMap<>();
            for (String n : in.only()) byName.put(n, new JsonArray());
            for (int b : present) {
                Holder<Biome> h = t.holder(b);
                boolean listed = false;
                for (String n : in.only()) if (matches(n, h, t.name(b))) { listed = true; byName.get(n).add(t.name(b)); }
                if (listed || coast(h)) kept.add(b);
                if (coast(h)) coasts.add(t.name(b));
            }
            byName.forEach((n, a) -> named.add("only " + n, a)); // what each name keeps, for the checks
            named.add("coasts kept by only", coasts);
            kept.removeAll(w.never);
            w.kept = kept;
            int listedCount = 0;
            for (int b : kept) if (!coast(t.holder(b))) listedCount++;
            if (listedCount == 0) notes.add("only " + in.only() + ": names no biome of this dimension but vanilla's coasts");
        }
        for (Map.Entry<String, String> e : in.heirs().entrySet()) {
            int a = t.indexOf(e.getKey()), b = t.indexOf(e.getValue());
            if (a < 0 || b < 0 || !present.contains(a) || !present.contains(b)) { notes.add("heirs " + e.getKey() + " -> " + e.getValue() + ": both must be biomes of this dimension; left out"); continue; }
            w.heirs.put(a, b);
        }
        return w;
    }

    private static boolean coast(Holder<Biome> h) {
        if (h.unwrapKey().map(k -> !"minecraft".equals(k.location().getNamespace())).orElse(true)) return false;
        if (h.is(STONY_SHORE)) return true;
        for (TagKey<Biome> c : COASTS) if (h.is(c)) return true;
        return false;
    }

    private static int precision(String n) { return n.startsWith("#") ? 1 : !n.contains(":") ? 0 : n.contains("*") ? 2 : 3; }

    /** Whether a design's name (an id, a pattern with *, a #tag, or a whole mod) names this biome. */
    public static boolean matches(String name, Holder<Biome> h, String id) {
        if (name.startsWith("#")) { ResourceLocation rl = ResourceLocation.tryParse(name.substring(1)); return rl != null && h.is(TagKey.create(Registries.BIOME, rl)); }
        if (!name.contains(":")) return id.startsWith(name + ":");
        if (name.contains("*")) return Pattern.matches(("\\Q" + name + "\\E").replace("*", "\\E.*\\Q"), id);
        return name.equals(id);
    }

    // ------------------------------------------------------------------ the biomes of an edit
    /** The biomes of one dimension's lists, by index, and what the edit knows of each (its own climate, its kind). */
    static final class Table {
        final List<Holder<Biome>> holders = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        final Map<String, Integer> index = new HashMap<>();

        int of(Holder<Biome> h) {
            String n = h.unwrapKey().map(k -> k.location().toString()).orElse("?" + System.identityHashCode(h.value()));
            Integer i = index.get(n);
            if (i == null) { i = holders.size(); holders.add(h); names.add(n); index.put(n, i); }
            return i;
        }

        int size() { return holders.size(); }

        /** A biome's index without adding it: safe from the measure's threads, which only read. -1 if it isn't one of the lists'. */
        int find(Holder<Biome> h) { return h.unwrapKey().map(k -> index.getOrDefault(k.location().toString(), -1)).orElse(-1); }

        String name(int b) { return b >= 0 && b < names.size() ? names.get(b) : "?"; }

        Holder<Biome> holder(int b) { return holders.get(b); }

        int indexOf(String id) { return index.getOrDefault(id, -1); }

        boolean[] pass(Predicate<Holder<Biome>> passThrough) {
            boolean[] p = new boolean[size()];
            for (int b = 0; b < p.length; b++) p[b] = passThrough.test(holders.get(b));
            return p;
        }

        ListEdit.Facts facts(boolean[] pass) {
            ListEdit.Facts f = new ListEdit.Facts(size());
            for (int b = 0; b < size(); b++) {
                Holder<Biome> h = holders.get(b);
                f.fixed[b] = pass[b];
                f.names[b] = names.get(b);
                try {
                    Biome.ClimateSettings c = h.value().getModifiedClimateSettings();
                    f.band[b] = ListEdit.band(c.temperature());
                    f.wet[b] = c.hasPrecipitation() ? 1 : 0;
                } catch (RuntimeException ex) { f.band[b] = -1; f.wet[b] = -1; }
                long kinds = 0;
                for (int k = 0; k < KINDS.size(); k++) if (h.is(KINDS.get(k))) kinds |= 1L << k;
                f.kinds[b] = kinds;
                f.cls[b] = classOf(h);
            }
            return f;
        }

        /** What a biome is (ListEdit.classOf): water, a shore or a cave by its tags (vanilla's stony shore, which carries no shore tag, by its id), land otherwise. */
        static int classOf(Holder<Biome> h) {
            boolean underground = false;
            for (TagKey<Biome> u : UNDERGROUND) if (h.is(u)) underground = true;
            return ListEdit.classOf(underground, h.is(COASTS.get(0)) || h.is(COASTS.get(1)), h.is(COASTS.get(2)), h.is(COASTS.get(3)) || h.is(STONY_SHORE));
        }

        /** Whether a biome's tags say what it is: a kind, water, a shore or a cave. */
        static boolean tagged(Holder<Biome> h) {
            for (TagKey<Biome> k : KINDS) if (h.is(k)) return true;
            for (TagKey<Biome> u : UNDERGROUND) if (h.is(u)) return true;
            for (TagKey<Biome> c : COASTS) if (h.is(c)) return true;
            return h.is(STONY_SHORE);
        }

        /**
         * The dimension's biomes that carry no tag saying what they are: taken for land, their climate and their entries'
         * readings alone pick who takes their land (for the owner to name in heirs, if it picks badly).
         */
        JsonArray noKindTag(Set<Integer> present, boolean[] pass) {
            JsonArray a = new JsonArray();
            for (int b : present) if (!pass[b] && !tagged(holders.get(b))) a.add(name(b));
            return a;
        }
    }

    // ------------------------------------------------------------------ a list laid flat
    /**
     * A climate list laid flat for the game's distance: every entry's ranges and offset, its biome by the edit's
     * index; with a grid over temperature and humidity so that a place looks only at the entries that can hold it.
     * The best entry is the game's own reference lookup's (findValueBruteForce): the nearest, the earlier on a tie.
     */
    static final class Flat {
        private static final int G = 24;
        final List<Pair<Climate.ParameterPoint, Holder<Biome>>> values;
        final Table table;
        final int n;
        final long[] lo, hi, off;
        final int[] biome;
        final String[] names;
        final ListEdit.Entry[] entries;
        private final long tMin, tMax, hMin, hMax;
        private final int[][] cells;

        Flat(List<Pair<Climate.ParameterPoint, Holder<Biome>>> values, Table table) {
            this.values = values;
            this.table = table;
            n = values.size();
            lo = new long[n * 6];
            hi = new long[n * 6];
            off = new long[n];
            biome = new int[n];
            names = new String[n];
            entries = new ListEdit.Entry[n];
            long t0 = Long.MAX_VALUE, t1 = Long.MIN_VALUE, h0 = Long.MAX_VALUE, h1 = Long.MIN_VALUE;
            for (int i = 0; i < n; i++) {
                Climate.ParameterPoint p = values.get(i).getFirst();
                Climate.Parameter[] six = {p.temperature(), p.humidity(), p.continentalness(), p.erosion(), p.depth(), p.weirdness()};
                long[] l = new long[6], h = new long[6];
                for (int k = 0; k < 6; k++) { l[k] = six[k].min(); h[k] = six[k].max(); lo[i * 6 + k] = l[k]; hi[i * 6 + k] = h[k]; }
                off[i] = p.offset();
                biome[i] = table.of(values.get(i).getSecond());
                names[i] = table.name(biome[i]);
                entries[i] = new ListEdit.Entry(l, h, off[i], biome[i]);
                t0 = Math.min(t0, Math.max(-30_000, l[0])); t1 = Math.max(t1, Math.min(30_000, h[0]));
                h0 = Math.min(h0, Math.max(-30_000, l[1])); h1 = Math.max(h1, Math.min(30_000, h[1]));
            }
            if (n == 0) { t0 = h0 = -1; t1 = h1 = 1; }
            tMin = t0; tMax = Math.max(t1, t0 + 1); hMin = h0; hMax = Math.max(h1, h0 + 1);
            List<List<Integer>> c = new ArrayList<>(G * G);
            for (int i = 0; i < G * G; i++) c.add(new ArrayList<>());
            for (int i = 0; i < n; i++) {
                int ta = cell(lo[i * 6], tMin, tMax), tb = cell(hi[i * 6], tMin, tMax), ha = cell(lo[i * 6 + 1], hMin, hMax), hb = cell(hi[i * 6 + 1], hMin, hMax);
                for (int x = ta; x <= tb; x++) for (int y = ha; y <= hb; y++) c.get(x * G + y).add(i);
            }
            cells = new int[G * G][];
            for (int i = 0; i < G * G; i++) cells[i] = c.get(i).stream().mapToInt(Integer::intValue).toArray();
        }

        private static int cell(long v, long min, long max) { return (int) Math.max(0, Math.min(G - 1, (v - min) * G / (max - min + 1))); }

        /**
         * The best entry for a place's readings (the earlier on a tie); {@code tied} gets the distinct biomes of every
         * entry exactly as good, the best's first, and their count goes into {@code count[0]}. A place held by an entry
         * with no offset is answered from its cell alone (every entry that can hold it is listed there); any other is
         * answered by looking at every entry.
         */
        int best(long[] v, int[] tied, int[] count) {
            int[] here = cells[cell(v[0], tMin, tMax) * G + cell(v[1], hMin, hMax)];
            int at = scan(here, v, tied, count, true);
            if (at >= 0 && distance(at, v) == 0) return at;
            return scan(null, v, tied, count, false);
        }

        /** Every entry listed (or all of them), in the list's order: the earlier keeps a tie (a cell lists its entries in that order too). */
        private int scan(int[] which, long[] v, int[] tied, int[] count, boolean unused) {
            long best = Long.MAX_VALUE;
            int at = -1, c = 0, m = which == null ? n : which.length;
            for (int x = 0; x < m; x++) {
                int i = which == null ? x : which[x];
                int b6 = i * 6;
                long f = off[i] * off[i], g;
                g = gap(v[0], lo[b6], hi[b6]); f += g * g;
                g = gap(v[1], lo[b6 + 1], hi[b6 + 1]); f += g * g;
                g = gap(v[2], lo[b6 + 2], hi[b6 + 2]); f += g * g;
                if (f > best) continue;
                g = gap(v[3], lo[b6 + 3], hi[b6 + 3]); f += g * g;
                g = gap(v[4], lo[b6 + 4], hi[b6 + 4]); f += g * g;
                g = gap(v[5], lo[b6 + 5], hi[b6 + 5]); f += g * g;
                if (f < best) {
                    c = 1;
                    tied[0] = biome[i];
                    best = f;
                    at = i;
                } else if (f == best) {
                    boolean seen = false;
                    for (int k = 0; k < c; k++) if (tied[k] == biome[i]) { seen = true; break; }
                    if (!seen && c < tied.length) tied[c++] = biome[i];
                }
            }
            count[0] = c;
            return at;
        }

        private long distance(int i, long[] v) {
            long f = off[i] * off[i];
            for (int k = 0; k < 6; k++) { long g = gap(v[k], lo[i * 6 + k], hi[i * 6 + k]); f += g * g; }
            return f;
        }

        private static long gap(long v, long lo, long hi) { return v > hi ? v - hi : v < lo ? lo - v : 0; }
    }

    private static long[] readings(Climate.TargetPoint t) { return new long[]{t.temperature(), t.humidity(), t.continentalness(), t.erosion(), t.depth(), t.weirdness()}; }

    /**
     * A place's readings at the ground: depth 0, where the game's terrain puts the surface. Read from the sky (depth
     * about -1.5) an entry that reaches a hair above 0 is strictly nearer than one listed at 0 (Terralith lists its
     * surface biomes at -0.005 to 0, vanilla and mods at 0), so ties that are real in the land don't show there (T-32).
     */
    private static Climate.TargetPoint atGround(Climate.TargetPoint t) {
        return new Climate.TargetPoint(t.temperature(), t.humidity(), t.continentalness(), t.erosion(), 0, t.weirdness());
    }

    // ------------------------------------------------------------------ the measure
    /** How many places each entry of each list wins; each biome's land as the game's own search gives it today; the ties. */
    private record Measured(long points, int side, int threads, long[][] wins, long[] today, long tiePoints, long luckPoints, Map<String, long[]> tiePairs) { }

    private static Measured measure(Climate.Sampler sampler, Flat[] flats, Chooser chooser, boolean[] pass, Set<Integer> laid, Table table,
                                    List<Climate.ParameterList<Holder<Biome>>> games, int step, int half, int qTop) throws Exception {
        int side = 2 * (half / step) + 1, halfPoints = side / 2, nl = flats.length, nb = table.size();
        int threads = Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() - 1));
        boolean[] laidB = new boolean[nb];
        for (int b : laid) laidB[b] = true;
        ExecutorService pool = Executors.newFixedThreadPool(threads, r -> { Thread t = new Thread(r, "divine-biome-measure"); t.setDaemon(true); return t; });
        record Part(long[][] wins, long[] today, long ties, long luck, Map<String, long[]> pairs) { }
        List<Future<Part>> parts = new ArrayList<>();
        try {
            for (int w = 0; w < threads; w++) {
                final int first = w;
                parts.add(pool.submit(() -> {
                    long[][] wins = new long[nl][];
                    for (int k = 0; k < nl; k++) wins[k] = new long[flats[k].n];
                    long[] today = new long[nb];
                    long ties = 0, luck = 0;
                    Map<String, long[]> pairs = new HashMap<>();
                    int[] tied = new int[6], count = new int[1];
                    for (int row = first; row < side; row += threads) {
                        int qz = QuartPos.fromBlock((row - halfPoints) * step);
                        for (int col = 0; col < side; col++) {
                            int qx = QuartPos.fromBlock((col - halfPoints) * step);
                            Climate.TargetPoint t = atGround(sampler.sample(qx, qTop, qz));
                            long[] v = readings(t);
                            int k = chooser.list(qx, qz);
                            if (k < 0 || k >= nl) k = 0;
                            int at = flats[k].best(v, tied, count);
                            if (at >= 0 && pass[flats[k].biome[at]] && k != 0) { k = 0; at = flats[0].best(v, tied, count); }
                            if (at < 0) continue;
                            wins[k][at]++;
                            int b = flats[k].biome[at];
                            if (count[0] > 1) {
                                ties++;
                                boolean laidTie = false;
                                StringBuilder key = new StringBuilder(table.name(tied[0]));
                                for (int x = 0; x < count[0]; x++) { if (laidB[tied[x]]) laidTie = true; if (x > 0) key.append(" | ").append(table.name(tied[x])); }
                                pairs.computeIfAbsent(key.toString(), x -> new long[1])[0]++;
                                if (laidTie && games.get(k) != null) { // the game's own search, asked afresh: who wins this tie today, by luck
                                    games.get(k).findValue(FAR);
                                    int g = table.find(games.get(k).findValue(t));
                                    if (g >= 0) b = g;
                                    luck++;
                                }
                            }
                            if (b >= 0 && b < nb) today[b]++;
                        }
                    }
                    return new Part(wins, today, ties, luck, pairs);
                }));
            }
            long[][] wins = new long[nl][];
            for (int k = 0; k < nl; k++) wins[k] = new long[flats[k].n];
            long[] today = new long[nb];
            long ties = 0, luck = 0;
            Map<String, long[]> pairs = new TreeMap<>();
            for (Future<Part> f : parts) {
                Part p = f.get();
                for (int k = 0; k < nl; k++) for (int i = 0; i < flats[k].n; i++) wins[k][i] += p.wins()[k][i];
                for (int b = 0; b < nb; b++) today[b] += p.today()[b];
                ties += p.ties();
                luck += p.luck();
                p.pairs().forEach((key, c) -> pairs.computeIfAbsent(key, x -> new long[1])[0] += c[0]);
            }
            return new Measured((long) side * side, side, threads, wins, today, ties, luck, pairs);
        } finally {
            pool.shutdownNow();
        }
    }

    // ------------------------------------------------------------------ the report
    private static final String[] CLASS_NAMES = {"land", "ocean", "river", "shore", "cave"};

    private static String className(ListEdit.Facts f, int b) { return b < f.n && f.cls[b] >= 0 && f.cls[b] < CLASS_NAMES.length ? CLASS_NAMES[f.cls[b]] : "unknown"; }

    private static void report(JsonObject rep, Table t, ListEdit.Facts facts, ListEdit.Result r, Measured m, double[] pack, Set<Integer> laid, ListEdit.Wishes w, BiomeValues.Design design, long measureNanos, long decideNanos) {
        // entries handed between land, water, shores and caves (none unless nothing on its own side could take them: the notes say so)
        JsonObject across = new JsonObject();
        for (ListEdit.Move mv : r.moves) {
            String a = className(facts, mv.from()), b = className(facts, mv.to());
            if (a.equals(b)) continue;
            String key = t.name(mv.from()) + " (" + a + ") to " + t.name(mv.to()) + " (" + b + ")";
            across.addProperty(key, round((across.has(key) ? across.get(key).getAsDouble() : 0) + mv.land(), 6));
        }
        rep.add("acrossClasses", across);
        JsonObject mo = new JsonObject();
        mo.addProperty("points", m.points());
        mo.addProperty("step", design.measureStep());
        mo.addProperty("blocksAcross", (long) (m.side() - 1) * design.measureStep());
        mo.addProperty("threads", m.threads());
        mo.addProperty("millis", measureNanos / 1_000_000);
        rep.add("measure", mo);
        JsonArray lo = new JsonArray();
        for (int b : laid) lo.add(t.name(b));
        rep.add("laidOver", lo);
        rep.addProperty("deepCopiesRemoved", r.deepCopies);
        rep.addProperty("caveEntriesTakenOut", r.takenOut);
        rep.addProperty("yielded", r.yielded);
        JsonObject ties = new JsonObject();
        ties.addProperty("points", m.tiePoints());
        ties.addProperty("share", round(m.tiePoints() / (double) m.points(), 5));
        ties.addProperty("askedTheGameAfresh", m.luckPoints());
        JsonObject pairs = new JsonObject();
        m.tiePairs().entrySet().stream().sorted((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0])).limit(25).forEach(e -> pairs.addProperty(e.getKey(), e.getValue()[0]));
        ties.add("byBiomes", pairs);
        rep.add("tiesBefore", ties);
        JsonObject wishes = new JsonObject();
        for (ListEdit.Target tg : r.targets.values()) {
            JsonObject o = new JsonObject();
            String label = tg.wish() + " " + t.name(tg.biome()) + (tg.wish().equals("times") ? " " + trim(w.times.getOrDefault(tg.biome(), 0.0))
                    : tg.wish().equals("land") ? " " + trim(100 * w.land.getOrDefault(tg.biome(), 0.0)) + "%" : "");
            o.addProperty("before", round(tg.before(), 6));
            o.addProperty("asked", round(tg.asked(), 6));
            o.addProperty("expected", round(tg.expected(), 6));
            o.addProperty("entriesHandedOver", tg.entries());
            o.addProperty("largestEntry", round(tg.largest(), 6));
            o.addProperty("smallestStepLeft", round(tg.stepLeft(), 6)); // -1: no whole entry left that it could take or hand away
            o.addProperty("landLeftToTake", round(tg.available(), 6));  // all it could still have taken (each giver keeping half) or handed away
            Map<String, Double> other = new TreeMap<>();
            for (ListEdit.Move mv : r.moves) {
                if (!mv.wish().equals(tg.wish()) && !(tg.wish().equals("never") && mv.wish().equals("never"))) continue;
                if (mv.to() == tg.biome()) other.merge("from " + t.name(mv.from()), mv.land(), Double::sum);
                else if (mv.from() == tg.biome()) other.merge("to " + t.name(mv.to()), mv.land(), Double::sum);
            }
            JsonObject x = new JsonObject();
            other.entrySet().stream().sorted((a, b) -> Double.compare(b.getValue(), a.getValue())).forEach(e -> x.addProperty(e.getKey(), round(e.getValue(), 6)));
            o.add("handed", x);
            wishes.add(label, o);
        }
        rep.add("wishes", wishes);
        rep.add("landBefore", top(t, pack, 40));
        rep.add("landAfter", top(t, r.landAfter, 40));
        JsonObject cost = new JsonObject();
        cost.addProperty("measureMillis", measureNanos / 1_000_000);
        cost.addProperty("decideMillis", round(decideNanos / 1e6, 1));
        rep.add("cost", cost);
    }

    private static JsonObject top(Table t, double[] land, int max) {
        JsonObject o = new JsonObject();
        List<Integer> order = new ArrayList<>();
        for (int b = 0; b < land.length && b < t.size(); b++) if (land[b] > 0) order.add(b);
        order.sort((a, b) -> Double.compare(land[b], land[a]));
        for (int i = 0; i < order.size() && i < max; i++) o.addProperty(t.name(order.get(i)), round(land[order.get(i)], 6));
        return o;
    }

    private static String trim(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(round(v, 4)); }

    private static double round(double v, int places) { double f = Math.pow(10, places); return Math.round(v * f) / f; }

    // ------------------------------------------------------------------ putting it into the game
    /** The first map that is the game's climate map, under whatever wraps it. */
    public static MultiNoiseBiomeSource climateMap(BiomeSource source) {
        for (BiomeSource s : BiomeMap.layers(source)) if (s instanceof MultiNoiseBiomeSource m) return m;
        return null;
    }

    /**
     * Edited entries go into the game's own list object: its entries and its search tree are set from a list built the
     * game's way (T-26: mods may hang fields of their own on this object, so it is changed, never replaced). The
     * fields are found by their types; the game reads them on every lookup. Returns the new search tree.
     */
    public static Object replaceInPlace(Climate.ParameterList<Holder<Biome>> target, List<Pair<Climate.ParameterPoint, Holder<Biome>>> values) throws ReflectiveOperationException {
        Field[] f = listFields();
        Climate.ParameterList<Holder<Biome>> fresh = new Climate.ParameterList<>(values);
        Object v = f[0].get(fresh), t = f[1].get(fresh);
        f[1].set(target, t);
        f[0].set(target, v);
        return t;
    }

    /** The game's search tree for a list of entries, as the game builds it (for a library's own trees). */
    public static Object treeOf(List<Pair<Climate.ParameterPoint, Holder<Biome>>> values) throws ReflectiveOperationException {
        return listFields()[1].get(new Climate.ParameterList<>(values));
    }

    private static Field[] listFields() throws NoSuchFieldException {
        Field values = null, index = null;
        for (Field f : Climate.ParameterList.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            if (f.getType() == List.class) values = f;
            else if (f.getType().getName().equals(Climate.class.getName() + "$RTree")) index = f;
        }
        if (values == null || index == null) throw new NoSuchFieldException("Climate.ParameterList: its entries or its search tree (this game version lays it out otherwise)");
        values.setAccessible(true);
        index.setAccessible(true);
        return new Field[]{values, index};
    }

    /**
     * The map's possible biomes after the edit: those it had, in their order, that some list still holds (a biome taken
     * out of every list goes, so /locate answers at once and a structure that only it holds gets no placement, T-28).
     */
    public static String keepPossible(BiomeSource map, Set<Holder<Biome>> stillThere) {
        try {
            Field memo = possibleField();
            Set<String> names = new java.util.HashSet<>();
            for (Holder<Biome> h : stillThere) h.unwrapKey().ifPresent(k -> names.add(k.location().toString()));
            Set<Holder<Biome>> had = map.possibleBiomes();
            List<Holder<Biome>> kept = new ArrayList<>();
            for (Holder<Biome> h : had) if (h.unwrapKey().map(k -> names.contains(k.location().toString())).orElse(true)) kept.add(h);
            ImmutableSet<Holder<Biome>> set = ImmutableSet.copyOf(kept);
            memo.set(map, (Supplier<Set<Holder<Biome>>>) () -> set);
            return "its possible biomes " + had.size() + " to " + set.size();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            DivineWorldgen.LOG.warn("divine_worldgen: biome values: could not set {}'s possible biomes; a biome taken out may still be searched for", map.getClass().getName(), ex);
            return "possible biomes NOT worked out again: " + ex;
        }
    }

    /** A map that wraps the edited one works its possible biomes out again from what it wraps, the first time they are asked. */
    public static String recomputePossible(BiomeSource outer) {
        try {
            Field memo = possibleField();
            BiomeSourceInvoker inv = (BiomeSourceInvoker) outer;
            memo.set(outer, Suppliers.memoize(() -> inv.divine$collectPossibleBiomes().distinct().collect(ImmutableSet.toImmutableSet())));
            return "the map around it works its possible biomes out again";
        } catch (ReflectiveOperationException | RuntimeException ex) {
            DivineWorldgen.LOG.warn("divine_worldgen: biome values: could not have {} work out its possible biomes again", outer.getClass().getName(), ex);
            return "the map around it NOT worked out again: " + ex;
        }
    }

    private static Field possibleField() throws NoSuchFieldException {
        for (Field f : BiomeSource.class.getDeclaredFields())
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == Supplier.class) { f.setAccessible(true); return f; }
        throw new NoSuchFieldException("BiomeSource: its possible biomes");
    }

    // ------------------------------------------------------------------ the checks
    /**
     * {@code /divineworldgen biomes plan NAME}: what the edit did in this dimension in this start (decided now, or
     * applied from the world's record): every wish with what the pack gave, what was asked and what the edited lists
     * give; the places where the land changes (a point every 64 blocks over 16 km around 0 0, the lists as the pack
     * makes them against the lists as edited, each place inside a patch that changed whole); and the game's lookup
     * timed on the dimension's own list as the pack made it and as edited, with the same readings, in this one start
     * (rule T-29). On a thread of its own; writes divine_worldgen/plan-NAME.json.
     */
    static String plan(ServerLevel level, String name, Consumer<String> done) {
        if (running != null) return "a check is running already (" + running + ")";
        Edit e = EDITS.get(level.dimension().location().toString());
        if (e == null) return "no biome values edit in " + level.dimension().location() + " in this start (its map isn't a climate list)";
        Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
        MultiNoiseBiomeSource map = climateMap(level.getChunkSource().getGenerator().getBiomeSource());
        Climate.ParameterList<Holder<Biome>> now = map == null ? null : ((MultiNoiseBiomeSourceInvoker) map).divine$parameters();
        int minQ = QuartPos.fromBlock(level.getMinBuildHeight()), maxQ = QuartPos.fromBlock(level.getMaxBuildHeight());
        running = "plan " + name;
        Thread t = new Thread(() -> {
            try {
                JsonObject o = e.report.deepCopy();
                o.add("places", places(e, sampler, 8000, 64, QuartPos.fromBlock(level.getMaxBuildHeight() - 1)));
                if (now != null) {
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
                        Climate.ParameterList<Holder<Biome>> l = pass % 2 == 0 ? e.packMain : now;
                        long p0 = System.nanoTime();
                        for (Climate.TargetPoint p : asked) l.findValue(p);
                        took[pass] = System.nanoTime() - p0;
                    }
                    JsonObject cost = o.has("cost") ? o.getAsJsonObject("cost") : new JsonObject();
                    cost.addProperty("questionsPerChunk", asked.size() / 256);
                    cost.addProperty("readingsMicrosPerChunk", round(sampleNanos / 1000.0 / 256, 1));
                    cost.addProperty("lookupPackListMicrosPerChunk", round(Math.min(took[2], took[4]) / 1000.0 / 256, 1));
                    cost.addProperty("lookupEditedListMicrosPerChunk", round(Math.min(took[3], took[5]) / 1000.0 / 256, 1));
                    cost.addProperty("lookupNote", "the dimension's own list, the game's lookup (findValue); a library's region trees are looked up the same way");
                    o.add("cost", cost);
                }
                write("plan-" + name + ".json", o);
                done.accept("biome values plan " + name + " of " + level.dimension().location() + ": " + o.get("mode").getAsString() + (o.has("wishes") ? "; wishes " + o.getAsJsonObject("wishes").keySet() : ""));
            } catch (Throwable ex) {
                DivineWorldgen.LOG.error("divine_worldgen: the biome values plan {} failed", name, ex);
                done.accept("plan " + name + " failed: " + ex);
            } finally {
                running = null;
            }
        }, "divine-biome-plan");
        t.setDaemon(true);
        t.start();
        return "biome values in " + level.dimension().location() + ": " + e.report.get("mode").getAsString() + "; writing plan-" + name + ".json";
    }

    /**
     * Places to look at: for each biome the edit took land from or gave land to, points inside a patch that changed
     * whole (the point and its four neighbours changed the same way), the one nearest the middle first, then others at
     * least 1,500 blocks from those chosen; and places where the lists as the pack made them tie.
     */
    private static JsonObject places(Edit e, Climate.Sampler sampler, int half, int step, int qTop) {
        int side = 2 * (half / step) + 1, hp = side / 2, n = side * side;
        int[] before = new int[n], after = new int[n];
        boolean[] tie = new boolean[n];
        int[] tied = new int[6], count = new int[1];
        for (int row = 0; row < side; row++) {
            int qz = QuartPos.fromBlock((row - hp) * step);
            for (int col = 0; col < side; col++) {
                int qx = QuartPos.fromBlock((col - hp) * step), p = row * side + col;
                long[] v = readings(atGround(sampler.sample(qx, qTop, qz)));
                int k = e.chooser.list(qx, qz);
                if (k < 0 || k >= e.before.length) k = 0;
                before[p] = biomeAt(e.before, k, v, e.pass, tied, count);
                tie[p] = count[0] > 1;
                after[p] = biomeAt(e.after, k, v, e.pass, tied, count);
            }
        }
        Map<String, java.util.function.IntPredicate> kinds = new LinkedHashMap<>();
        Set<Integer> gone = new TreeSet<>(), gained = new TreeSet<>();
        for (int p = 0; p < n; p++) if (before[p] != after[p]) { gone.add(before[p]); gained.add(after[p]); }
        for (int b : gained) kinds.put("gained " + e.table.name(b), p -> after[p] == b && before[p] != b);
        for (int b : gone) kinds.put("lost " + e.table.name(b), p -> before[p] == b && after[p] != b);
        kinds.put("tie", p -> tie[p]);
        JsonObject o = new JsonObject();
        o.addProperty("blocksAcross", 2 * half);
        o.addProperty("step", step);
        long changed = 0;
        for (int p = 0; p < n; p++) if (before[p] != after[p]) changed++;
        o.addProperty("pointsChanged", changed);
        o.addProperty("points", n);
        JsonObject all = new JsonObject();
        kinds.forEach((label, is) -> {
            List<int[]> chosen = new ArrayList<>(), inside = new ArrayList<>();
            for (int row = 1; row < side - 1; row++) for (int col = 1; col < side - 1; col++) {
                int p = row * side + col;
                if (is.test(p) && is.test(p - 1) && is.test(p + 1) && is.test(p - side) && is.test(p + side)) inside.add(new int[]{row, col});
            }
            inside.sort((a, b) -> Long.compare(sq(a[0] - hp) + sq(a[1] - hp), sq(b[0] - hp) + sq(b[1] - hp)));
            for (int[] c : inside) {
                boolean far = true;
                for (int[] k : chosen) if ((sq(c[0] - k[0]) + sq(c[1] - k[1])) * (long) step * step < 1500L * 1500L) { far = false; break; }
                if (far) chosen.add(c);
                if (chosen.size() == 3) break;
            }
            JsonArray a = new JsonArray();
            for (int[] c : chosen) {
                int p = c[0] * side + c[1];
                JsonObject pl = new JsonObject();
                pl.addProperty("x", (c[1] - hp) * step);
                pl.addProperty("z", (c[0] - hp) * step);
                pl.addProperty("before", e.table.name(before[p]));
                pl.addProperty("after", e.table.name(after[p]));
                a.add(pl);
            }
            JsonObject k = new JsonObject();
            k.addProperty("pointsInside", inside.size());
            k.add("places", a);
            all.add(label, k);
        });
        o.add("byKind", all);
        return o;
    }

    private static int biomeAt(Flat[] flats, int k, long[] v, boolean[] pass, int[] tied, int[] count) {
        int at = flats[k].best(v, tied, count);
        if (at >= 0 && k != 0 && pass[flats[k].biome[at]]) { at = flats[0].best(v, tied, count); k = 0; }
        return at < 0 ? -1 : flats[k].biome[at];
    }

    private static long sq(long v) { return v * v; }

    /**
     * {@code /divineworldgen biomes ties}: where entries of the dimension's own list tie at the ground, and what the
     * game's own search answers there, asked in the order of a scan (each place right after its neighbour) and asked
     * afresh (right after a place no entry near it holds). On a thread of its own; writes divine_worldgen/ties-NAME.json
     * and two maps (.grid) of the answers, the scan's and the fresh ones.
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
        Table table = new Table();
        Flat flat = new Flat(list.values(), table);
        int side = 2 * (half / step) + 1, halfPoints = side / 2, n = side * side;
        short[] path = new short[n], fresh = new short[n];
        Map<String, Integer> pal = new HashMap<>();
        List<String> palette = new ArrayList<>();
        int[] tied = new int[6], count = new int[1];
        long ties = 0, pathOff = 0, freshOff = 0, pathNotEarlier = 0, nonTieOff = 0;
        Map<String, long[]> byPair = new TreeMap<>(); // {points, scan gives the earlier, afresh gives the earlier}
        List<long[]> differ = new ArrayList<>();
        int[][] tiedAt = new int[n][];
        for (int row = 0; row < side; row++) {
            int qz = QuartPos.fromBlock(z0 + (row - halfPoints) * step);
            for (int col = 0; col < side; col++) {
                int qx = QuartPos.fromBlock(x0 + (col - halfPoints) * step), p = row * side + col;
                Climate.TargetPoint t = atGround(sampler.sample(qx, qTop, qz));
                Holder<Biome> a = list.findValue(t);
                String an = table.name(table.of(a));
                path[p] = (short) palette(pal, palette, an);
                int best = flat.best(readings(t), tied, count);
                if (count[0] > 1) tiedAt[p] = Arrays.copyOf(tied, count[0]);
                else if (best >= 0 && !an.equals(table.name(flat.biome[best]))) nonTieOff++;
            }
        }
        for (int row = 0; row < side; row++) {
            int qz = QuartPos.fromBlock(z0 + (row - halfPoints) * step);
            for (int col = 0; col < side; col++) {
                int p = row * side + col;
                fresh[p] = path[p];
                if (tiedAt[p] == null) continue;
                int qx = QuartPos.fromBlock(x0 + (col - halfPoints) * step);
                list.findValue(FAR);
                String f = table.name(table.of(list.findValue(atGround(sampler.sample(qx, qTop, qz)))));
                fresh[p] = (short) palette(pal, palette, f);
                ties++;
                String earlier = table.name(tiedAt[p][0]);
                boolean pathEarlier = palette.get(path[p]).equals(earlier), freshEarlier = f.equals(earlier);
                if (path[p] != fresh[p]) { pathOff++; if (differ.size() < 12) differ.add(new long[]{x0 + (col - halfPoints) * step, z0 + (row - halfPoints) * step, p}); }
                if (!pathEarlier) pathNotEarlier++;
                if (!freshEarlier) freshOff++;
                StringBuilder key = new StringBuilder(earlier).append(" (earlier)");
                for (int k = 1; k < tiedAt[p].length; k++) key.append(" | ").append(table.name(tiedAt[p][k]));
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
     * biome the land holds with the entries of the dimension's own list there: where nothing ties, whether the land
     * holds the best entry's biome; where entries tie, which one it got. Server thread (it makes the chunks). Writes
     * divine_worldgen/landties-NAME.json.
     */
    static String landTies(ServerLevel level, String name, int blockX, int blockZ, int radius) throws Exception {
        MultiNoiseBiomeSource map = climateMap(level.getChunkSource().getGenerator().getBiomeSource());
        if (map == null) return "this dimension's map isn't a climate list";
        Climate.ParameterList<Holder<Biome>> list = ((MultiNoiseBiomeSourceInvoker) map).divine$parameters();
        Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
        Edit e = EDITS.get(level.dimension().location().toString());
        Table table = new Table();
        Flat flat = new Flat(list.values(), table);
        long t0 = System.nanoTime();
        int[] tied = new int[6], count = new int[1];
        long columns = 0, tieColumns = 0, landEarlier = 0, landAfresh = 0, landNotTied = 0, landIsBestNoTie = 0, noTie = 0;
        long depthBelow = 0, depthAt = 0, depthAbove = 0;
        double depthSum = 0;
        Map<String, long[]> byPair = new TreeMap<>();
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
                // a dimension of several lists (a library's regions): the list that answers here, as the edit saw it
                Flat f = flat;
                int k = e == null ? 0 : e.chooser.list(qx, qz);
                if (e != null && k > 0 && k < e.after.length) f = e.after[k];
                int best = f.best(readings(t), tied, count);
                if (e != null && k > 0 && best >= 0 && e.pass[f.biome[best]]) { f = flat; best = f.best(readings(t), tied, count); }
                String hasName = has.unwrapKey().map(kk -> kk.location().toString()).orElse("?");
                columns++;
                surface.merge(hasName, 1L, Long::sum);
                depthSum += t.depth() / 10_000.0;
                if (t.depth() < -50) depthBelow++; else if (t.depth() <= 0) depthAt++; else depthAbove++;
                if (count[0] < 2) { noTie++; if (best >= 0 && hasName.equals(f.table.name(f.biome[best]))) landIsBestNoTie++; else if (examples.size() < 10) examples.add(x + " " + y + " " + z + ": the land holds " + hasName + ", the list's best entry is " + (best < 0 ? "none" : f.table.name(f.biome[best]))); continue; }
                tieColumns++;
                String fresh = "?";
                if (f == flat) { list.findValue(FAR); fresh = table.name(table.of(list.findValue(t))); }
                boolean inTie = false;
                for (int x2 = 0; x2 < count[0]; x2++) if (f.table.name(tied[x2]).equals(hasName)) inTie = true;
                if (!inTie) landNotTied++;
                if (hasName.equals(f.table.name(tied[0]))) landEarlier++;
                if (hasName.equals(fresh)) landAfresh++;
                StringBuilder key = new StringBuilder(f.table.name(tied[0])).append(" (earlier)");
                for (int x2 = 1; x2 < count[0]; x2++) key.append(" | ").append(f.table.name(tied[x2]));
                long[] c = byPair.computeIfAbsent(key.toString(), kk -> new long[3]);
                c[0]++;
                if (hasName.equals(f.table.name(tied[0]))) c[1]++;
                if (hasName.equals(fresh)) c[2]++;
                landAtTies.merge(hasName, 1L, Long::sum);
            }
        }
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        o.addProperty("dimension", level.dimension().location().toString());
        o.addProperty("centre", blockX + "," + blockZ);
        o.addProperty("chunks", (2L * radius + 1) * (2L * radius + 1));
        o.addProperty("columns", columns);
        o.addProperty("columnsWithoutATie", noTie);
        o.addProperty("columnsWithoutATieWhereTheLandHoldsTheBest", landIsBestNoTie);
        JsonObject depth = new JsonObject();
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
        return "land ties " + name + " of " + level.dimension().location() + ": " + columns + " surface columns, " + tieColumns + " at a tie; where nothing ties the land holds the best entry in "
                + landIsBestNoTie + " of " + noTie + "; at ties, the earlier entry's biome in " + landEarlier + ", none of the tied in " + landNotTied;
    }

    // ------------------------------------------------------------------ small things
    private static int palette(Map<String, Integer> pal, List<String> names, String b) {
        Integer i = pal.get(b);
        if (i == null) { i = names.size(); names.add(b); pal.put(b, i); }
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
}
