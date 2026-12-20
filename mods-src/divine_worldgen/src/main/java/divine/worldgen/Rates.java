package divine.worldgen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.random.WeightedRandomList;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Values by stage for world generation (step 6, D-043): how often each mob is picked from the spawn lists, how many of
 * its spots a structure takes, how many times a feature is placed while land is decorated. Read from "rates" in
 * divine_worldgen.json, which the generator writes from the design file: rules from the world's start ("from_start")
 * and from each stage on ("by_stage").
 * <p>
 * A factor is always against the game's own value (2: twice what the pack has), never against what an earlier stage
 * set. Sections override each other (D-044, the owner's rule, 2026-12-06): a thing gets the factor of the last section
 * in force that names it, the sections in force being the start's and then each open stage's in the order the stages
 * opened (divine_stage keeps it, saved with the world), so the stage opened last wins; what no section in force names
 * keeps the game's own value. Within one section the rule naming a thing most precisely applies: an id, then a
 * pattern, then a #tag, then a whole mod, then the catch-all ("*:*"); between those, one limited to biomes or dimensions
 * before one that isn't; then the one written later. A rule limited to biomes or dimensions names the thing only there:
 * elsewhere an earlier section's rule still applies. The catch-all with no dimensions of its own reaches only the three
 * vanilla dimensions and the overworld copies, never another mod's dimension (D-079, Dimensions.reachedByCatchAll).
 * <ul>
 *   <li>Spawns: a mob's weight in the lists the game picks from, before the pick (D-033), in SpawnFilter; 0 takes it out.
 *       Biome lists get every rule; a structure's own list (a fortress's, a witch hut's) the rules without biomes.</li>
 *   <li>Structures: the share of its spots a structure takes, chosen evenly over its set's grid (available()). A spot it
 *       gives up goes to the rest of its set, as when its biome isn't there; the set's spots themselves (its spacing)
 *       never move, so searches keep finding what old land holds. Never more than 1: a structure is never more common
 *       than the pack places it.</li>
 *   <li>Features: how many times each feature of a biome's decorations is placed in a chunk (ores, plants, and the
 *       buildings mods place as features): its own placement is run as many times as the factor's whole part above
 *       it, and each place it picks is kept with the rest of the chance. Nested features follow their parent.</li>
 *   <li>Kinds: parts of a mod's own generator, outside the biomes' lists, that a folder for that mod names (D-049:
 *       "chaospersists:generator/crops"), written under features like any feature: how many times the part runs in a
 *       chunk (runs()), the whole part of the factor and one more in a share of the chunks chosen evenly.</li>
 * </ul>
 * Worked out when the rules load and when the stages or tags change (recompute); while land generates and mobs spawn,
 * only those tables are read (E-03). Called from world-generation threads: tables are replaced, never changed.
 */
public final class Rates {
    public enum Kind { SPAWNS, STRUCTURES, FEATURES }

    /** One rule: what it names, where it applies (empty: anywhere), its factor, its place in the section. */
    record Rule(String text, Rules.Matcher target, List<Rules.Matcher> biomes, Set<String> dimensions, double factor, int order) {
        int rank() { return target.rank(); }
        int place() { return (biomes.isEmpty() ? 0 : 2) + (dimensions.isEmpty() ? 0 : 1); }

        boolean before(Rule other) {
            if (rank() != other.rank()) return rank() > other.rank();
            if (place() != other.place()) return place() > other.place();
            return order > other.order;
        }
    }

    /** The rules of one section: from the world's start (stage null), or from a stage on. */
    record Section(String stage, List<Rule> spawns, List<Rule> structures, List<Rule> features) {
        List<Rule> of(Kind k) { return k == Kind.SPAWNS ? spawns : k == Kind.STRUCTURES ? structures : features; }
    }

    /**
     * The design's sections, the open stages in the order they opened, and the sections in force in the order they
     * override each other: the start's first, then each open stage's in the order it opened (the last one wins).
     */
    record State(List<Section> sections, List<String> order, List<Section> active, int spawnRules, int structureRules, int featureRules) {
        static final State EMPTY = new State(List.of(), List.of(), List.of(), 0, 0, 0);

        static State of(List<Section> sections, List<String> order, int spawnRules, int structureRules, int featureRules) {
            List<Section> active = new ArrayList<>();
            for (Section sec : sections) if (sec.stage() == null) active.add(sec);
            for (String stage : order)
                for (Section sec : sections) if (stage.equals(sec.stage())) active.add(sec);
            return new State(sections, List.copyOf(order), List.copyOf(active), spawnRules, structureRules, featureRules);
        }
    }

    private static volatile State state = State.EMPTY;

    /** Per dimension: the structures and features whose rate isn't 1 now. Replaced at every change. */
    private static volatile Map<ResourceKey<Level>, Tables> tables = new ConcurrentHashMap<>();
    private static final Object BUILD = new Object();

    // ------------------------------------------------------------------ what was measured, for /divineworldgen rates and the survey
    static volatile String lastChange = "never";
    /** test surveys only: a structure's spot given up is also asked whether it could have been there (a cheap check) */
    static volatile boolean recording;
    /** time spent deciding rates while land generated, since the counters were reset */
    public static final LongAdder NANOS = new LongAdder();
    /** "dimension|id" -> counters; kept across changes (the survey resets them) */
    private static final Map<String, LongAdder[]> COUNTERS = new ConcurrentHashMap<>();

    private Rates() { }

    // ================================================================== reading the settings
    /** Reads "rates" (null: none). Returns a summary for the log. Called by Rules.load with the rest of the file. */
    static String load(JsonObject root) {
        List<Section> sections = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        int[] counts = new int[3];
        JsonObject rates = root != null && root.has("rates") && root.get("rates").isJsonObject() ? root.getAsJsonObject("rates") : null;
        if (rates != null) {
            if (rates.has("from_start") && rates.get("from_start").isJsonObject())
                sections.add(section(null, rates.getAsJsonObject("from_start"), problems, counts));
            if (rates.has("by_stage") && rates.get("by_stage").isJsonObject())
                for (Map.Entry<String, JsonElement> e : rates.getAsJsonObject("by_stage").entrySet())
                    if (e.getValue().isJsonObject()) sections.add(section(e.getKey(), e.getValue().getAsJsonObject(), problems, counts));
        }
        state = State.of(List.copyOf(sections), state.order(), counts[0], counts[1], counts[2]);
        for (String p : problems) DivineWorldgen.LOG.warn("divine_worldgen: rates: {}", p);
        recompute("settings read");
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null && counts[0] + counts[1] + counts[2] > 0)
            try { for (String u : unmatched(server, false)) DivineWorldgen.LOG.warn("divine_worldgen: rates: {}", u); }
            catch (RuntimeException ex) { DivineWorldgen.LOG.warn("divine_worldgen: rates: could not check what the rules name", ex); }
        if (counts[0] + counts[1] + counts[2] == 0) return "no rates by stage";
        return "rates by stage: " + counts[0] + " spawn, " + counts[1] + " structure and " + counts[2] + " feature rule(s) in " + sections.size() + " section(s)"
                + (problems.isEmpty() ? "" : "; " + problems.size() + " rule(s) not read (in the log)");
    }

    private static Section section(String stage, JsonObject o, List<String> problems, int[] counts) {
        String where = stage == null ? "from the start" : stage;
        List<Rule> spawns = rules(o.getAsJsonArray("spawns"), where + ".spawns", true, problems);
        List<Rule> structures = rules(o.getAsJsonArray("structures"), where + ".structures", false, problems);
        List<Rule> features = rules(o.getAsJsonArray("features"), where + ".features", true, problems);
        counts[0] += spawns.size(); counts[1] += structures.size(); counts[2] += features.size();
        return new Section(stage, spawns, structures, features);
    }

    static List<Rule> rules(JsonArray arr, String where, boolean biomesAllowed, List<String> problems) {
        List<Rule> out = new ArrayList<>();
        if (arr == null) return out;
        int order = 0;
        for (JsonElement e : arr) {
            order++;
            if (!e.isJsonObject() || !e.getAsJsonObject().has("match") || !e.getAsJsonObject().has("factor")) { problems.add(where + ": a rule needs \"match\" and \"factor\": " + e); continue; }
            JsonObject r = e.getAsJsonObject();
            String match = r.get("match").getAsString();
            double factor = r.get("factor").getAsDouble();
            if (!(factor >= 0) || Double.isInfinite(factor)) { problems.add(where + "." + match + ": the factor must be 0 or more, got " + factor); continue; }
            List<Rules.Matcher> biomes = new ArrayList<>();
            if (r.has("biomes")) for (JsonElement b : asArray(r.get("biomes"))) biomes.add(Rules.Matcher.parse(b.getAsString()));
            if (!biomes.isEmpty() && !biomesAllowed) { problems.add(where + "." + match + ": structures take no biomes (a structure's spots don't follow biomes); the biomes are left out"); biomes.clear(); }
            Set<String> dims = new TreeSet<>();
            if (r.has("dimensions")) for (JsonElement d : asArray(r.get("dimensions"))) dims.add(d.getAsString());
            out.add(new Rule(match, Rules.Matcher.parse(match), List.copyOf(biomes), Set.copyOf(dims), Math.min(factor, 1e4), order));
        }
        return List.copyOf(out);
    }

    private static JsonArray asArray(JsonElement e) {
        if (e.isJsonArray()) return e.getAsJsonArray();
        JsonArray a = new JsonArray();
        a.add(e);
        return a;
    }

    public static boolean hasSpawnRules() { return state.spawnRules() > 0; }

    public static boolean hasStructureRules() { return state.structureRules() > 0; }

    public static boolean hasFeatureRules() { return state.featureRules() > 0; }

    // ================================================================== following the stages
    /** The open stages changed (or were read at world start). Their order is divine_stage's: the order they opened. */
    static void setOpen(Set<String> open) {
        List<String> order = new ArrayList<>();
        for (String stage : divine.stage.Stages.order()) if (open.contains(stage)) order.add(stage);
        for (String stage : new TreeSet<>(open)) if (!order.contains(stage)) order.add(stage);
        State s = state;
        state = State.of(s.sections(), order, s.spawnRules(), s.structureRules(), s.featureRules());
        recompute("stages " + (order.isEmpty() ? "(none open)" : String.join(", ", order)));
    }

    /**
     * Works out the structure and feature tables of every loaded dimension again (a dimension loading later works its
     * own out on first use). Spawn lists follow through SpawnFilter, whose lists Rules drops at the same change.
     */
    static void recompute(String why) {
        long t0 = System.nanoTime();
        if (why.startsWith("datapack")) candidates = null; // the tags may name other things now
        tables = new ConcurrentHashMap<>();
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        int dims = 0, structuresChanged = 0, featuresChanged = 0, kindsChanged = 0;
        State s = state;
        if (server != null && (s.structureRules() > 0 || s.featureRules() > 0)) {
            for (ServerLevel level : server.getAllLevels()) {
                Tables t = tablesFor(level.dimension());
                if (t == null) continue;
                dims++;
                structuresChanged += t.structures.size();
                featuresChanged += t.featuresChanged;
                kindsChanged += t.kinds.size();
            }
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        String kinds = kindsChanged == 0 ? "" : ", " + kindsChanged + " of mods' own generators' kinds";
        lastChange = why + ": " + structuresChanged + " structure and " + featuresChanged + " feature rate(s)" + kinds + " not 1 over " + dims + " dimension(s), worked out in " + ms + " ms";
        if (s.spawnRules() + s.structureRules() + s.featureRules() > 0)
            DivineWorldgen.LOG.info("divine_worldgen: rates followed the change in {} ms ({}): {} structure and {} feature rate(s){} not 1 over {} dimension(s); spawn lists are worked out again as they are next used",
                    ms, why, structuresChanged, featuresChanged, kinds, dims);
    }

    // ================================================================== the factor of one thing
    /** The factor of the last section in force that names the thing here (the stage opened last wins); 1 if none does. */
    static double effective(State s, Kind kind, String dim, Predicate<Rules.Matcher> names, Predicate<Rules.Matcher> inBiome) {
        double f = 1;
        for (Section sec : s.active()) {
            Rule best = null;
            for (Rule r : sec.of(kind)) {
                if (!reaches(r, dim)) continue;
                if (!r.biomes().isEmpty()) {
                    if (inBiome == null) continue;
                    boolean any = false;
                    for (Rules.Matcher b : r.biomes()) if (inBiome.test(b)) { any = true; break; }
                    if (!any) continue;
                }
                if (!names.test(r.target())) continue;
                if (best == null || r.before(best)) best = r;
            }
            if (best != null) f = best.factor(); // a later section overrides an earlier one
        }
        return f;
    }

    /**
     * Whether a rule applies in this dimension at all: one naming dimensions, only in those; the catch-all naming none,
     * only in the three vanilla dimensions and the overworld copies (D-079); any other rule, everywhere.
     */
    static boolean reaches(Rule r, String dim) {
        if (!r.dimensions().isEmpty()) return dim != null && r.dimensions().contains(dim);
        return !r.target().all() || Dimensions.reachedByCatchAll(dim);
    }

    /** Whether some rule of this kind could name this thing here in some biome (its biomes aside). */
    private static boolean namedWithBiomes(State s, Kind kind, String dim, Predicate<Rules.Matcher> names) {
        for (Section sec : s.active()) {
            for (Rule r : sec.of(kind))
                if (!r.biomes().isEmpty() && reaches(r, dim) && names.test(r.target())) return true;
        }
        return false;
    }

    private static Predicate<Rules.Matcher> biomeTest(Holder<Biome> biome) {
        ResourceLocation id = biome.unwrapKey().map(ResourceKey::location).orElse(null);
        if (id == null) return m -> false;
        Supplier<Collection<String>> tags = memo(() -> biome.tags().map(t -> t.location().toString()).toList());
        return m -> m.matches(id, tags);
    }

    private static <T> Supplier<T> memo(Supplier<T> s) {
        return new Supplier<>() {
            T v;
            public T get() { if (v == null) v = s.get(); return v; }
        };
    }

    private static String dimName(ResourceKey<Level> dim) { return dim == null ? null : dim.location().toString(); }

    // ================================================================== spawns
    /** A mob's weight factor in this dimension's list here: {@code biome} null for a structure's own list (rules without biomes only). */
    @SuppressWarnings("deprecation")
    static double spawnFactor(ResourceKey<Level> dim, Holder<Biome> biome, EntityType<?> type) {
        State s = state;
        if (s.spawnRules() == 0) return 1;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(type);
        if (id == null) return 1;
        var holder = type.builtInRegistryHolder();
        Supplier<Collection<String>> tags = memo(() -> holder.tags().map(t -> t.location().toString()).toList());
        return effective(s, Kind.SPAWNS, dimName(dim), m -> m.matches(id, tags), biome == null ? null : biomeTest(biome));
    }

    /**
     * The list with the rates applied: each mob's weight times its factor, counted in hundredths so that a factor below
     * 1 keeps its share (a weight of 1 at 0.5 stays half of the others), and a factor of 0 takes the mob out. The same
     * list object when no factor applies.
     */
    static List<SpawnerData> reweigh(List<SpawnerData> list, ResourceKey<Level> dim, Holder<Biome> biome) {
        if (state.spawnRules() == 0 || list.isEmpty()) return list;
        double[] f = new double[list.size()];
        boolean any = false;
        for (int i = 0; i < f.length; i++) { f[i] = spawnFactor(dim, biome, list.get(i).type); if (f[i] != 1) any = true; }
        if (!any) return list;
        List<SpawnerData> out = new ArrayList<>(list.size());
        for (int i = 0; i < f.length; i++) {
            SpawnerData d = list.get(i);
            if (f[i] <= 0) continue;
            int base = d.getWeight().asInt();
            // a weight of 0 is never picked and stays so (BetterNether lists vanilla's Nether mobs at 0 in its biomes);
            // any other weight keeps at least 1, so a small weight times a small factor isn't lost to rounding
            long w = base == 0 ? 0 : Math.max(1, Math.min(Math.round(base * 100.0 * f[i]), 10_000_000L));
            out.add(new SpawnerData(d.type, (int) w, d.minCount, d.maxCount));
        }
        return out;
    }

    // ================================================================== structures
    /** A structure's rate in one dimension: the share of its spots it takes (below 1), and what it did since the last reset. */
    public static final class StructureRate {
        final ResourceLocation id;
        final double factor;
        final long salt;
        /** the size in chunks of its set's grid cells (a random spread's spacing), or 0 when its placement has no grid */
        final int cell;
        /** its set's name, hashed: every structure of a set uses the same pattern, so the set as a whole stays even */
        final long setSalt;
        /** how many of every 4096 cells it keeps (the factor to the nearest 1/4096, at least 1 above 0) */
        final int cellsOf4096;
        /** tried at a spot, given up there, given up where it could have been (recording only), placed */
        final LongAdder[] counts;

        StructureRate(ResourceLocation id, double factor, LongAdder[] counts, int cell, long setSalt) {
            this.id = id;
            this.factor = factor;
            this.salt = fnv(id.toString());
            this.counts = counts;
            this.cell = cell;
            this.setSalt = setSalt;
            this.cellsOf4096 = factor <= 0 ? 0 : (int) Math.max(1, Math.min(4096, Math.round(factor * 4096)));
        }

        public void tried() { counts[0].increment(); }
        public void givenUp() { counts[1].increment(); }
        public void givenUpWhereValid() { counts[2].increment(); }
        public void placed() { counts[3].increment(); }
    }

    /** The structure's rate in this dimension now, or null when it takes all its spots (no rule, or a product of 1 or more). */
    public static StructureRate structure(ResourceKey<Level> dim, Structure structure) {
        if (dim == null || state.structureRules() == 0) return null;
        Tables t = tablesFor(dim);
        return t == null ? null : t.structures.get(structure);
    }

    /** Whether the structure's rate in this dimension is 0 now: it takes none of its spots (for searches, D-081). */
    public static boolean noneHere(ResourceKey<Level> dim, Structure structure) {
        StructureRate r = structure(dim, structure);
        return r != null && r.factor <= 0;
    }

    /**
     * Whether the structure takes this spot. Where its set spreads its spots over a grid (a random spread: vanilla's, and
     * mods' kinds built on it, YUNG's and Cataclysm's), the spots it keeps follow an even pattern over the grid's cells
     * (an ordered dither, 64 by 64 cells, shifted for each set and world): at 0.5 every other cell like a checkerboard,
     * so two kept spots are never side by side; at 0.25 one cell in four, never two in neighbouring cells; at 1/16 one
     * cell in 16 (4 apart); any other share as evenly, to the nearest 1/4096, and never fewer than one cell in 4096 for
     * a rate above 0 (only 0 means none). The pattern is nested: a spot kept at 0.25 stays kept at 0.5, so raising a
     * rate at a stage only adds spots. Each structure still sits where the game puts it inside its cell, so the land
     * doesn't show a grid. Placements without a grid (Structure Gel's) keep a fixed random draw from the world's seed,
     * the structure and the chunk.
     */
    public static boolean available(StructureRate r, long seed, ChunkPos pos) {
        if (r.factor >= 1) return true;
        if (r.factor <= 0) return false;
        if (r.cell > 0) {
            long shift = mix(seed ^ r.setSalt);
            int x = Math.floorDiv(pos.x, r.cell) + (int) (shift & 63), z = Math.floorDiv(pos.z, r.cell) + (int) ((shift >>> 6) & 63);
            return DITHER[x & 63][z & 63] < r.cellsOf4096;
        }
        return unit(seed, r.salt, pos.x, pos.z) < r.factor;
    }

    /**
     * The rate's decision where a structure is about to be placed: whether it takes this spot (always, when no rate below
     * 1 is in force for it here). Counts the try and the giving up for /divineworldgen rates and the test, and during a
     * test survey also asks whether the structure could have stood at a spot it gave up (the check the game's own search
     * makes; test only, never in play). The one place the decision is made, for every way a structure is placed: the
     * game's own (ChunkGeneratorMixin) and a vanilla structure restored where the mod that switches it off is left out
     * (ChunkGeneratorVanillaStructuresMixin), so a copy follows the rates like any dimension (D-079). World generation
     * threads: reads the dimension's finished tables, counts on LongAdders.
     */
    public static boolean takesSpot(ResourceKey<Level> dim, Structure structure, ChunkGenerator generator, RegistryAccess registryAccess,
                                    RandomState randomState, StructureTemplateManager templateManager, long seed, ChunkAccess chunk, ChunkPos chunkPos) {
        StructureRate rate = structure(dim, structure);
        if (rate == null) return true;
        long t0 = System.nanoTime();
        rate.tried();
        boolean takes = available(rate, seed, chunkPos);
        if (!takes) rate.givenUp();
        // the rate's own time; the test's question below is the test's, not the game's
        NANOS.add(System.nanoTime() - t0);
        if (!takes && recording) {
            HolderSet<Biome> biomes = CopyTags.structureBiomes(dim, structure);
            try {
                if (structure.findValidGenerationPoint(new Structure.GenerationContext(registryAccess, generator, generator.getBiomeSource(), randomState,
                        templateManager, seed, chunkPos, chunk, biomes::contains)).isPresent()) rate.givenUpWhereValid();
            } catch (RuntimeException ignored) { /* a structure whose check needs more than a context: not counted */ }
        }
        return takes;
    }

    /** A structure was placed here, by whichever way (see takesSpot): counted for /divineworldgen rates and the test. */
    public static void placedHere(ResourceKey<Level> dim, Structure structure) {
        if (!hasStructureRules()) return;
        StructureRate rate = structure(dim, structure);
        if (rate != null) rate.placed();
    }

    /**
     * A 64 by 64 ordered-dither matrix (Bayer): every number from 0 to 4095 once, so the cells under k are exactly k of
     * 4096, as evenly spread as k cells can be (the cells under 1024 are those with both coordinates even, under 2048 a
     * checkerboard).
     */
    static final int[][] DITHER = dither(64);

    private static int[][] dither(int n) {
        if (n == 1) return new int[][]{{0}};
        int[][] m = dither(n / 2), out = new int[n][n];
        int h = n / 2;
        for (int i = 0; i < h; i++)
            for (int j = 0; j < h; j++) {
                int v = 4 * m[i][j];
                out[i][j] = v;
                out[i][j + h] = v + 2;
                out[i + h][j] = v + 3;
                out[i + h][j + h] = v + 1;
            }
        return out;
    }

    public static boolean recording() { return recording; }

    // ================================================================== features
    /** A feature's rate in one dimension: how many times its placement runs, and the chance each place it picks is kept. */
    public static final class FeatureRate {
        final ResourceLocation id;
        final double flat;
        /** per biome, when a rule with biomes names it here; null otherwise */
        final Map<Biome, Double> byBiome;
        final int runs;
        final long salt;
        /** calls, places picked by its placement, places kept, places where it placed something */
        final LongAdder[] counts;

        FeatureRate(ResourceLocation id, double flat, Map<Biome, Double> byBiome, int runs, LongAdder[] counts) {
            this.id = id;
            this.flat = flat;
            this.byBiome = byBiome;
            this.runs = runs;
            this.salt = fnv(id.toString());
            this.counts = counts;
        }

        public int runs() { return runs; }

        /** the chance a place picked by one run of its placement is kept, at this biome */
        public double keep(Biome biome) {
            double f = byBiome == null ? flat : byBiome.getOrDefault(biome, flat);
            return f / runs;
        }

        public boolean byBiome() { return byBiome != null; }
        public long salt() { return salt; }
        public void called() { counts[0].increment(); }
        public void picked() { counts[1].increment(); }
        public void kept() { counts[2].increment(); }
        public void placedSomething() { counts[3].increment(); }
    }

    /** The feature's rate in this dimension now, or null when it is placed as the game places it. */
    public static FeatureRate feature(ResourceKey<Level> dim, PlacedFeature feature) {
        if (dim == null || state.featureRules() == 0) return null;
        Tables t = tablesFor(dim);
        if (t == null || t.featuresChanged == 0) return null;
        FeatureRate r = t.features.get(feature);
        if (r != null) return r;
        if (t.known.contains(feature)) return null;
        // a feature that isn't in the game's registry: a copy's own version (Shadows), or one a mod added without a name
        synchronized (t.unknown) {
            r = t.unknown.get(feature);
            if (r == null) {
                ResourceLocation id = Shadows.idOf(feature);
                r = id == null ? NO_FEATURE_RATE : featureRate(state, dim, feature, id, null, null);
                if (r == null) r = NO_FEATURE_RATE;
                t.unknown.put(feature, r);
            }
        }
        return r == NO_FEATURE_RATE ? null : r;
    }

    private static final FeatureRate NO_FEATURE_RATE = new FeatureRate(new ResourceLocation("divine_worldgen", "none"), 1, null, 1, new LongAdder[4]);

    // ================================================================== kinds: parts of a mod's own generator
    /**
     * The kinds the folders for other mods declared: a mod whose own generator places things outside the biomes' lists,
     * split into parts a design can name (D-049). Names no mod: each folder declares its own, when its mod is installed.
     */
    private static final Set<ResourceLocation> KINDS = ConcurrentHashMap.newKeySet();

    /** A folder declares a kind of its mod's generator (MOD:generator/KIND): it can then be named under features. */
    public static void addKind(ResourceLocation name) {
        if (KINDS.add(name)) candidates = null;
    }

    /** The kinds declared, for the dump. */
    static Set<String> kindNames() {
        Set<String> out = new TreeSet<>();
        for (ResourceLocation k : KINDS) out.add(k.toString());
        return out;
    }

    /** A kind's rate in one dimension: its factor (by biome where a rule names biomes), and what it did since the last reset. */
    public static final class KindRate {
        final ResourceLocation id;
        final double flat;
        /** per biome, when a rule with biomes names it here; null otherwise */
        final Map<Biome, Double> byBiome;
        final long salt;
        /** chunks asked, runs in all, chunks where it didn't run, chunks where it ran more than once */
        final LongAdder[] counts;

        KindRate(ResourceLocation id, double flat, Map<Biome, Double> byBiome, LongAdder[] counts) {
            this.id = id;
            this.flat = flat;
            this.byBiome = byBiome;
            this.salt = fnv(id.toString());
            this.counts = counts;
        }

        /** Whether a rule limited to biomes names it here: then runs() needs the chunk's biome. */
        public boolean byBiome() { return byBiome != null; }
    }

    /** The kind's rate in this dimension now, or null when its part runs as the mod makes it (once a chunk). */
    public static KindRate kind(ResourceKey<Level> dim, ResourceLocation name) {
        if (dim == null || state.featureRules() == 0) return null;
        Tables t = tablesFor(dim);
        return t == null ? null : t.kinds.get(name);
    }

    /**
     * How many times a kind's part runs in this chunk ("how many runs", D-049): the factor's whole part, and one more in
     * a share of the chunks (the rest of the factor), chosen by the same even pattern as structures' spots, here over
     * chunks (an ordered dither of 64 by 64, shifted for each kind and world): at 0.5 every other chunk like a
     * checkerboard, at 0.25 one in four, at 0.01 about one in a hundred, evenly, and never fewer than one chunk in 4096
     * above 0; 2 runs it twice in every chunk, 2.5 twice and a third time in every other chunk. {@code biome}: the
     * chunk's, for a rule limited to biomes (unused otherwise). Asked once per part and chunk: a lookup.
     */
    public static int runs(KindRate r, long seed, ChunkPos chunk, Holder<Biome> biome) {
        long t0 = System.nanoTime();
        double f = r.byBiome == null || biome == null ? r.flat : r.byBiome.getOrDefault(biome.value(), r.flat);
        int n = (int) Math.floor(f + 1e-9);
        double rest = f - n;
        if (rest > 1e-9) {
            int cells = (int) Math.max(1, Math.min(4096, Math.round(rest * 4096)));
            long shift = mix(seed ^ r.salt);
            int x = chunk.x + (int) (shift & 63), z = chunk.z + (int) ((shift >>> 6) & 63);
            if (DITHER[x & 63][z & 63] < cells) n++;
        }
        r.counts[0].increment();
        r.counts[1].add(n);
        if (n == 0) r.counts[2].increment();
        else if (n > 1) r.counts[3].increment();
        NANOS.add(System.nanoTime() - t0);
        return n;
    }

    /** For /divineworldgen rates: in this dimension, how many of the chunks each rated kind was asked about it ran in. */
    static String kindsRun(ResourceKey<Level> dim) {
        String d = dimName(dim);
        StringBuilder out = new StringBuilder();
        new TreeMap<>(COUNTERS).forEach((key, c) -> {
            String[] p = key.split("\\|", 3);
            if (!"kind".equals(p[0]) || !p[1].equals(d) || c[0].sum() == 0) return;
            long chunks = c[0].sum(), skipped = c[2].sum(), runs = c[1].sum();
            out.append(out.length() == 0 ? "" : ", ").append(p[2]).append(" ran in ").append(chunks - skipped).append(" of ").append(chunks).append(" chunks")
                    .append(runs > chunks - skipped ? " (" + runs + " runs)" : "");
        });
        return out.toString();
    }

    /** null when the kind runs as its mod makes it here */
    private static KindRate kindRate(State s, ResourceKey<Level> dim, ResourceLocation id, Registry<Biome> biomes) {
        String d = dimName(dim);
        Predicate<Rules.Matcher> names = m -> m.matches(id, List::of); // a kind has no tags
        double flat = effective(s, Kind.FEATURES, d, names, null);
        Map<Biome, Double> byBiome = null;
        if (namedWithBiomes(s, Kind.FEATURES, d, names) && biomes != null) {
            byBiome = new IdentityHashMap<>();
            for (Holder.Reference<Biome> b : biomes.holders().toList()) {
                double f = effective(s, Kind.FEATURES, d, names, biomeTest(b));
                if (f != flat) byBiome.put(b.value(), f);
            }
            if (byBiome.isEmpty()) byBiome = null;
        }
        if (byBiome == null && flat == 1) return null;
        return new KindRate(id, flat, byBiome == null ? null : Collections.unmodifiableMap(byBiome), counters(d, "kind", id));
    }

    // ================================================================== the tables
    private static final class Tables {
        final Map<Structure, StructureRate> structures;
        /** only the features whose rate isn't 1 here */
        final Map<PlacedFeature, FeatureRate> features;
        final int featuresChanged;
        final Map<PlacedFeature, FeatureRate> unknown = new IdentityHashMap<>();
        /** structures asked to be more common than the pack places them: capped at 1 (id -> the factor asked) */
        final Map<String, Double> capped;
        /** every placed feature of the game's registry (shared by every dimension's tables) */
        final Set<PlacedFeature> known;
        /** only the kinds of mods' own generators whose rate isn't 1 here */
        final Map<ResourceLocation, KindRate> kinds;

        Tables(Map<Structure, StructureRate> structures, Map<PlacedFeature, FeatureRate> features, int featuresChanged, Map<String, Double> capped, Set<PlacedFeature> known,
               Map<ResourceLocation, KindRate> kinds) {
            this.structures = structures;
            this.features = features;
            this.featuresChanged = featuresChanged;
            this.capped = capped;
            this.known = known;
            this.kinds = kinds;
        }
    }

    private static Tables tablesFor(ResourceKey<Level> dim) {
        Map<ResourceKey<Level>, Tables> all = tables;
        Tables t = all.get(dim);
        if (t != null) return t;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return null;
        synchronized (BUILD) {
            t = all.get(dim);
            if (t != null) return t;
            t = build(server, dim, state);
            all.put(dim, t);
            if (!t.capped.isEmpty())
                DivineWorldgen.LOG.warn("divine_worldgen: rates: in {}, {} asked to be more common than the pack places them; a structure takes at most all its spots (1)", dim.location(), t.capped);
            return t;
        }
    }

    private static Tables build(MinecraftServer server, ResourceKey<Level> dim, State s) {
        String d = dimName(dim);
        Candidates c = candidates(server, s);
        Map<Structure, StructureRate> structures = new IdentityHashMap<>();
        Map<String, Double> capped = new TreeMap<>();
        for (Candidate<Structure> h : c.structures) {
            double f = effective(s, Kind.STRUCTURES, d, h.names(), null);
            if (f > 1) { capped.put(h.id().toString(), f); f = 1; }
            if (f < 1) structures.put(h.value(), new StructureRate(h.id(), f, counters(d, "structure", h.id()), h.cell(), h.setSalt()));
        }
        Map<PlacedFeature, FeatureRate> features = new IdentityHashMap<>();
        Registry<Biome> biomes = server.registryAccess().registryOrThrow(Registries.BIOME);
        for (Candidate<PlacedFeature> h : c.features) {
            FeatureRate r = featureRate(s, dim, h.value(), h.id(), h.holder(), biomes);
            if (r != null) features.put(h.value(), r);
        }
        Map<ResourceLocation, KindRate> kinds = new java.util.HashMap<>();
        for (ResourceLocation k : c.kinds) {
            KindRate r = kindRate(s, dim, k, biomes);
            if (r != null) kinds.put(k, r);
        }
        return new Tables(structures, features, features.size(), capped, c.knownFeatures, Map.copyOf(kinds));
    }

    /**
     * a thing some rule of its kind names (the rest of the game's things stay at 1 and are never looked at again); for a
     * structure, also the grid of its set (cell size in chunks, 0 for none) and its set's name hashed
     */
    private record Candidate<T>(T value, ResourceLocation id, Holder<T> holder, Predicate<Rules.Matcher> names, int cell, long setSalt) { }

    /**
     * What any rule could name, worked out once per set of rules (not per stage change, nor per dimension): one pass over
     * the game's structures and placed features against every rule of their kind. A stage opening then works out the
     * rates of these few only (in the old instance's 15 dimensions, every feature looked at against every rule took 169
     * ms at a stage opening).
     */
    private static final class Candidates {
        final List<Candidate<Structure>> structures = new ArrayList<>();
        final List<Candidate<PlacedFeature>> features = new ArrayList<>();
        /** every placed feature of the game's registry: a feature not here is a copy's own version (Shadows) */
        final Set<PlacedFeature> knownFeatures = Collections.newSetFromMap(new IdentityHashMap<>());
        /** the kinds of mods' own generators some feature rule names */
        final List<ResourceLocation> kinds = new ArrayList<>();
    }

    /** the candidates and the rules they were worked out for, read and replaced together */
    private record CandidateSet(List<Section> rules, Candidates candidates) { }

    private static volatile CandidateSet candidates;

    private static Candidates candidates(MinecraftServer server, State s) {
        CandidateSet cs = candidates;
        if (cs != null && cs.rules() == s.sections()) return cs.candidates();
        synchronized (BUILD) {
            cs = candidates;
            if (cs != null && cs.rules() == s.sections()) return cs.candidates();
            Candidates c = new Candidates();
            List<Rules.Matcher> structureRules = new ArrayList<>(), featureRules = new ArrayList<>();
            for (Section sec : s.sections()) {
                for (Rule r : sec.structures()) structureRules.add(r.target());
                for (Rule r : sec.features()) featureRules.add(r.target());
            }
            if (!structureRules.isEmpty()) {
                Map<Structure, List<ResourceLocation>> sets = setsOf(server);
                Registry<StructureSet> setRegistry = server.registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
                for (Holder.Reference<Structure> h : server.registryAccess().registryOrThrow(Registries.STRUCTURE).holders().toList()) {
                    ResourceLocation id = h.key().location();
                    Supplier<Collection<String>> tags = memo(() -> h.tags().map(t -> t.location().toString()).toList());
                    List<ResourceLocation> inSets = sets.getOrDefault(h.value(), List.of());
                    Predicate<Rules.Matcher> names = m -> m.matches(id, tags) || (m.tag() == null && inSets.stream().anyMatch(set -> m.matches(set, List::of)));
                    if (!structureRules.stream().anyMatch(names)) continue;
                    // the grid of its set (the first, in the rare case of several): a random spread's cells, spacing chunks wide
                    int cell = 0;
                    long setSalt = 0;
                    if (!inSets.isEmpty()) {
                        StructureSet set = setRegistry.get(inSets.get(0));
                        setSalt = fnv(inSets.get(0).toString());
                        if (set != null && set.placement() instanceof net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement spread)
                            cell = Math.max(0, spread.spacing());
                    }
                    c.structures.add(new Candidate<>(h.value(), id, h, names, cell, setSalt));
                }
            }
            for (Holder.Reference<PlacedFeature> h : server.registryAccess().registryOrThrow(Registries.PLACED_FEATURE).holders().toList()) {
                c.knownFeatures.add(h.value());
                if (featureRules.isEmpty()) continue;
                ResourceLocation id = h.key().location();
                if (featureRules.stream().anyMatch(featureNames(h.value(), id, h))) c.features.add(new Candidate<>(h.value(), id, h, featureNames(h.value(), id, h), 0, 0));
            }
            for (ResourceLocation k : new TreeSet<>(KINDS))
                if (featureRules.stream().anyMatch(m -> m.matches(k, List::of))) c.kinds.add(k);
            candidates = new CandidateSet(s.sections(), c);
            return c;
        }
    }

    /** a placed feature is named by its own id or tags, or by its configured feature's id */
    private static Predicate<Rules.Matcher> featureNames(PlacedFeature feature, ResourceLocation id, Holder<PlacedFeature> holder) {
        ResourceLocation configured = feature.feature().unwrapKey().map(ResourceKey::location).orElse(null);
        Supplier<Collection<String>> tags = memo(() -> holder == null ? List.of() : holder.tags().map(t -> t.location().toString()).toList());
        return m -> m.matches(id, tags) || (configured != null && m.tag() == null && m.matches(configured, List::of));
    }

    /** null when the feature is placed as the game places it here */
    private static FeatureRate featureRate(State s, ResourceKey<Level> dim, PlacedFeature feature, ResourceLocation id, Holder<PlacedFeature> holder, Registry<Biome> biomes) {
        String d = dimName(dim);
        Predicate<Rules.Matcher> names = featureNames(feature, id, holder);
        double flat = effective(s, Kind.FEATURES, d, names, null);
        Map<Biome, Double> byBiome = null;
        double max = flat;
        if (namedWithBiomes(s, Kind.FEATURES, d, names)) {
            if (biomes == null) {
                MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                biomes = server == null ? null : server.registryAccess().registryOrThrow(Registries.BIOME);
            }
            if (biomes != null) {
                byBiome = new IdentityHashMap<>();
                for (Holder.Reference<Biome> b : biomes.holders().toList()) {
                    double f = effective(s, Kind.FEATURES, d, names, biomeTest(b));
                    if (f != flat) byBiome.put(b.value(), f);
                    max = Math.max(max, f);
                }
                if (byBiome.isEmpty()) byBiome = null;
            }
        }
        if (byBiome == null && flat == 1) return null;
        int runs = (int) Math.max(1, Math.ceil(max - 1e-9));
        return new FeatureRate(id, flat, byBiome == null ? null : Collections.unmodifiableMap(byBiome), runs, counters(d, "feature", id));
    }

    /** structure -> the ids of the sets that hold it */
    private static Map<Structure, List<ResourceLocation>> setsOf(MinecraftServer server) {
        Map<Structure, List<ResourceLocation>> out = new IdentityHashMap<>();
        Registry<StructureSet> sets = server.registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
        for (Holder.Reference<StructureSet> h : sets.holders().toList())
            for (StructureSet.StructureSelectionEntry e : h.value().structures())
                out.computeIfAbsent(e.structure().value(), k -> new ArrayList<>()).add(h.key().location());
        return out;
    }

    // ================================================================== counters, and what the commands and tests read
    private static LongAdder[] counters(String dim, String kind, ResourceLocation id) {
        return COUNTERS.computeIfAbsent(kind + "|" + dim + "|" + id, k -> new LongAdder[]{new LongAdder(), new LongAdder(), new LongAdder(), new LongAdder()});
    }

    static void resetCounters() {
        for (LongAdder[] a : COUNTERS.values()) for (LongAdder x : a) x.reset();
        NANOS.reset();
        StructureSpots.resetCounters(); // the spot question others ask (D-047)
    }

    /** What the rates did since the last reset, for the survey: by kind, then dimension, then id. */
    static JsonObject countersJson() {
        Map<String, Map<String, Map<String, long[]>>> by = new TreeMap<>();
        for (Map.Entry<String, LongAdder[]> e : COUNTERS.entrySet()) {
            long[] v = new long[4];
            boolean any = false;
            for (int i = 0; i < 4; i++) { v[i] = e.getValue()[i].sum(); if (v[i] != 0) any = true; }
            if (!any) continue;
            String[] p = e.getKey().split("\\|", 3);
            by.computeIfAbsent(p[0], k -> new TreeMap<>()).computeIfAbsent(p[1], k -> new TreeMap<>()).put(p[2], v);
        }
        JsonObject out = new JsonObject();
        String[][] names = {{"tried", "givenUp", "givenUpWhereValid", "placed"}, {"calls", "picked", "kept", "placedSomething"}, {"chunks", "runs", "skipped", "extra"}};
        by.forEach((kind, dims) -> {
            JsonObject k = new JsonObject();
            String[] n = "structure".equals(kind) ? names[0] : "kind".equals(kind) ? names[2] : names[1];
            dims.forEach((dim, ids) -> {
                JsonObject dd = new JsonObject();
                ids.forEach((id, v) -> {
                    JsonObject c = new JsonObject();
                    for (int i = 0; i < 4; i++) c.addProperty(n[i], v[i]);
                    dd.add(id, c);
                });
                k.add(dim, dd);
            });
            out.add(kind, k);
        });
        out.addProperty("decideMs", NANOS.sum() / 1e6);
        return out;
    }

    /** The rates in force now, for a dimension: the structures and features whose rate isn't 1 (for the command and the dump). */
    static JsonObject describe(ResourceKey<Level> dim) {
        JsonObject o = new JsonObject();
        Tables t = tablesFor(dim);
        JsonObject s = new JsonObject(), f = new JsonObject(), c = new JsonObject();
        if (t != null) {
            Map<String, Double> sorted = new TreeMap<>();
            t.structures.values().forEach(r -> sorted.put(r.id.toString(), r.factor));
            sorted.forEach(s::addProperty);
            Map<String, JsonObject> fs = new TreeMap<>();
            t.features.values().forEach(r -> {
                if (r == NO_FEATURE_RATE) return;
                JsonObject x = new JsonObject();
                x.addProperty("factor", r.flat);
                x.addProperty("runs", r.runs);
                if (r.byBiome != null) {
                    MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                    Registry<Biome> biomes = server == null ? null : server.registryAccess().registryOrThrow(Registries.BIOME);
                    JsonObject b = new JsonObject();
                    Map<String, Double> sb = new TreeMap<>();
                    if (biomes != null) r.byBiome.forEach((biome, v) -> { ResourceLocation k = biomes.getKey(biome); if (k != null) sb.put(k.toString(), v); });
                    sb.forEach(b::addProperty);
                    x.add("byBiome", b);
                }
                fs.put(r.id.toString(), x);
            });
            fs.forEach(f::add);
            t.capped.forEach(c::addProperty);
        }
        JsonObject k = new JsonObject();
        if (t != null) {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            Registry<Biome> biomes = server == null ? null : server.registryAccess().registryOrThrow(Registries.BIOME);
            Map<String, JsonObject> ks = new TreeMap<>();
            t.kinds.values().forEach(r -> {
                JsonObject x = new JsonObject();
                x.addProperty("factor", r.flat);
                if (r.byBiome != null && biomes != null) {
                    JsonObject b = new JsonObject();
                    Map<String, Double> sb = new TreeMap<>();
                    r.byBiome.forEach((biome, v) -> { ResourceLocation key = biomes.getKey(biome); if (key != null) sb.put(key.toString(), v); });
                    sb.forEach(b::addProperty);
                    x.add("byBiome", b);
                }
                ks.put(r.id.toString(), x);
            });
            ks.forEach(k::add);
        }
        o.add("structures", s);
        o.add("features", f);
        o.add("kinds", k);
        o.add("capped", c);
        return o;
    }

    /** A spawn list as "id weight, id weight" (for the dump), weights as the game picks with them. */
    static JsonObject weights(WeightedRandomList<SpawnerData> list) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (SpawnerData d : list.unwrap()) m.merge(String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(d.type)), d.getWeight().asInt(), Integer::sum);
        JsonObject o = new JsonObject();
        m.forEach(o::addProperty);
        return o;
    }

    static String summary() {
        State s = state;
        return s.spawnRules() + " spawn, " + s.structureRules() + " structure, " + s.featureRules() + " feature rule(s) in " + s.sections().size()
                + " section(s); open stages " + s.order() + " (in the order they opened: the last one wins); last change: " + lastChange;
    }

    /** Every #tag the rules name (targets and biomes), without the #. */
    static Set<String> tagNames() {
        Set<String> out = new TreeSet<>();
        for (Section sec : state.sections())
            for (Kind k : Kind.values())
                for (Rule r : sec.of(k)) {
                    if (r.target().tag() != null) out.add(r.target().tag());
                    for (Rules.Matcher b : r.biomes()) if (b.tag() != null) out.add(b.tag());
                }
        return out;
    }

    /**
     * The rules that name nothing the game has (a mod not installed, a misspelt id), and dimensions no world has: for the
     * log and the test, as loot by stage reports a table it can't find.
     */
    static List<String> unmatched(MinecraftServer server, boolean checkDimensions) {
        List<String> out = new ArrayList<>();
        var access = server.registryAccess();
        Set<String> dims = new TreeSet<>();
        for (ServerLevel l : server.getAllLevels()) dims.add(l.dimension().location().toString());
        if (!checkDimensions) dims = null;
        for (Section sec : state.sections()) {
            String where = sec.stage() == null ? "from the start" : sec.stage();
            for (Kind k : Kind.values())
                for (Rule r : sec.of(k)) {
                    boolean found = switch (k) {
                        case SPAWNS -> anyNamed(ForgeRegistries.ENTITY_TYPES.getEntries().stream().map(e -> e.getKey().location()).toList(), r.target(),
                                id -> ForgeRegistries.ENTITY_TYPES.getHolder(id).map(h -> h.tags().map(t -> t.location().toString()).toList()).orElse(List.of()));
                        case STRUCTURES -> anyNamed(access.registryOrThrow(Registries.STRUCTURE), r.target())
                                || (r.target().tag() == null && anyNamed(access.registryOrThrow(Registries.STRUCTURE_SET), r.target()));
                        case FEATURES -> anyNamed(access.registryOrThrow(Registries.PLACED_FEATURE), r.target())
                                || (r.target().tag() == null && anyNamed(access.registryOrThrow(Registries.CONFIGURED_FEATURE), r.target()))
                                || (r.target().tag() == null && anyNamed(List.copyOf(KINDS), r.target(), id -> List.of())); // a kind of a mod's own generator
                    };
                    if (!found) out.add(where + "." + k.name().toLowerCase() + ": " + r.text() + " names nothing the game has");
                    for (Rules.Matcher b : r.biomes())
                        if (!anyNamed(access.registryOrThrow(Registries.BIOME), b)) out.add(where + "." + k.name().toLowerCase() + ": " + r.text() + ": biome " + text(b) + " names no biome the game has");
                    if (dims != null) for (String d : r.dimensions()) if (!dims.contains(d)) out.add(where + "." + k.name().toLowerCase() + ": " + r.text() + ": no world " + d);
                }
        }
        return out;
    }

    /** A matcher as it was written: "mod", "mod:id", "mod:pat*", "#mod:tag". */
    static String text(Rules.Matcher m) {
        if (m.ns() != null) return m.ns();
        if (m.exact() != null) return m.exact();
        if (m.tag() != null) return "#" + m.tag();
        return m.glob().pattern().replace("\\Q", "").replace("\\E.*", "*").replace("\\E", "");
    }

    private static <T> boolean anyNamed(Registry<T> reg, Rules.Matcher m) {
        for (Holder.Reference<T> h : reg.holders().toList()) {
            ResourceLocation id = h.key().location();
            if (m.matches(id, memo(() -> h.tags().map(t -> t.location().toString()).toList()))) return true;
        }
        return false;
    }

    private static boolean anyNamed(List<ResourceLocation> ids, Rules.Matcher m, java.util.function.Function<ResourceLocation, List<String>> tagsOf) {
        for (ResourceLocation id : ids) if (m.matches(id, memo(() -> tagsOf.apply(id)))) return true;
        return false;
    }

    /** The sections' stages, for the dump (null: the world's start). */
    static List<String> sectionStages() {
        List<String> out = new ArrayList<>();
        for (Section sec : state.sections()) out.add(sec.stage() == null ? "(start)" : sec.stage());
        return out;
    }

    // ================================================================== the draws
    /** FNV-1a of a name: stable across runs and machines. */
    static long fnv(String s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < s.length(); i++) { h ^= s.charAt(i); h *= 0x100000001b3L; }
        return h;
    }

    static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    /** A number in [0, 1) fixed by these four. */
    static double unit(long seed, long salt, int x, int z) {
        long h = mix(seed ^ mix(salt ^ mix(((long) x << 32) ^ (z & 0xffffffffL))));
        return (h >>> 11) * 0x1.0p-53;
    }
}
