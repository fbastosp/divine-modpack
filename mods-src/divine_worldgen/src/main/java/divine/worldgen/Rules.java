package divine.worldgen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * The one question every hook asks: may this structure / feature / mob generate or spawn here (dimension) and
 * now (stage)? Which stage a thing belongs to is divine_stage's answer (Content, from the design file: D-040), the
 * same one divine_unlocks gets; what each dimension allows comes from config/divine_worldgen.json. Answers are cached
 * per (kind, dimension, id) and the cache is dropped whenever the rules or the open stages change. Called from world-generation worker
 * threads, so everything here is immutable snapshots plus concurrent maps.
 */
public final class Rules {
    public enum Kind { STRUCTURE, FEATURE, SPAWN }

    /**
     * "iceandfire" (the whole mod), "iceandfire:silver_ore" (exact), "cataclysm:ignis*" (glob), "#minecraft:village" (tag),
     * "*:*" (the catch-all: a glob naming every thing of its kind, whatever its mod; {@code all}).
     * {@code others}: what else the mod's things are called, for a mod whose file brings them under another name
     * (divine.stage.ModNames: a datapack offered as a mod); empty for nearly every mod.
     */
    record Matcher(String ns, Set<String> others, String exact, Pattern glob, String tag, boolean all) {
        /** "*:*", or the same with more stars ("*", "**:*"): a pattern that names every id */
        private static final Pattern EVERYTHING = Pattern.compile("\\*+(:\\*+)?");

        static Matcher parse(String s) {
            s = s.trim();
            if (s.startsWith("#")) return new Matcher(null, Set.of(), null, null, s.substring(1), false);
            if (s.contains("*")) return new Matcher(null, Set.of(), null, Pattern.compile(Pattern.quote(s).replace("*", "\\E.*\\Q")), null, EVERYTHING.matcher(s).matches());
            if (s.contains(":")) return new Matcher(null, Set.of(), s, null, null, false);
            return mod(s, divine.stage.ModNames.others(s));
        }

        /** The whole mod, with everything its file brings. */
        static Matcher mod(String id, Set<String> others) { return new Matcher(id, others, null, null, null, false); }

        boolean matches(ResourceLocation id, Supplier<Collection<String>> tags) {
            if (ns != null) return ns.equals(id.getNamespace()) || (!others.isEmpty() && others.contains(id.getNamespace()));
            if (exact != null) return exact.equals(id.toString());
            if (glob != null) return glob.matcher(id.toString()).matches();
            return tags.get().contains(tag);
        }

        /**
         * How precisely it names a thing, as divine_stage ranks "opens": an id 4, a pattern 3, a #tag 2, a whole mod 1; and
         * the catch-all 0, below everything, so that any exception written beside it wins, a #tag's or a whole mod's
         * included (the owner, 2026-12-20: "yes it should be the weakest rule", D-079).
         */
        int rank() { return all ? 0 : exact != null ? 4 : glob != null ? 3 : tag != null ? 2 : 1; }
    }

    record DimFilter(boolean whitelist, List<Matcher> match, Set<Kind> kinds) { }

    /**
     * filterSpawns (default): locked mobs are taken out of a biome's spawn list before the game picks one, so the
     * remaining mobs share the whole weight and the world stays as full as without the mod. false = the old way,
     * refusing after the pick (the picks are wasted; kept only so the two can be compared).
     */
    record Config(Map<String, DimFilter> dimensions, boolean filterSpawns) {
        /** nothing to check: no dimension filters here, and no rules on what belongs to a stage in divine_stage */
        boolean empty() { return dimensions.isEmpty() && !divine.stage.Content.hasRules(); }
    }

    private static volatile Config config = new Config(Map.of(), true);

    public static boolean filterSpawns() { return config.filterSpawns(); }
    private static volatile Set<String> unlocked = Set.of();
    /**
     * kind -> dimension (its ResourceKey, or NO_DIMENSION) -> id -> blocked; keyed by objects so a lookup allocates
     * nothing. Replaced, not cleared, when the rules or stages change (see clearCache).
     */
    private static volatile Map<Object, Map<ResourceLocation, Boolean>>[] cache = newCache();
    static final Object NO_DIMENSION = new Object();

    @SuppressWarnings("unchecked")
    private static Map<Object, Map<ResourceLocation, Boolean>>[] newCache() {
        return new Map[]{new ConcurrentHashMap<>(), new ConcurrentHashMap<>(), new ConcurrentHashMap<>()};
    }

    // statistics, for the survey's overhead measurement
    static final LongAdder[] CHECKS = {new LongAdder(), new LongAdder(), new LongAdder()};
    static final LongAdder[] BLOCKED = {new LongAdder(), new LongAdder(), new LongAdder()};
    static final LongAdder NANOS = new LongAdder();

    private Rules() { }

    public static boolean active() { return !config.empty(); }

    /** True when this thing must not generate or spawn. {@code dim} may be null when unknown (then only stage locks apply). */
    public static boolean blocked(Kind kind, ResourceKey<Level> dim, ResourceLocation id, Supplier<Collection<String>> tags) {
        return blocked(kind, dim, id, tags, true);
    }

    /**
     * {@code countRefusal}: false when the answer only trims a list (spawn filtering), so the survey's "refused"
     * numbers mean real refusals: a structure, feature or picked mob turned away.
     */
    public static boolean blocked(Kind kind, ResourceKey<Level> dim, ResourceLocation id, Supplier<Collection<String>> tags, boolean countRefusal) {
        var c = cache; // read before the rules: if this is the new map, the new rules are visible too
        Config cfg = config;
        if (cfg.empty() || id == null) return false;
        long t0 = System.nanoTime();
        Object dimKey = dim == null ? NO_DIMENSION : dim;
        Map<ResourceLocation, Boolean> answers = c[kind.ordinal()].get(dimKey);
        if (answers == null) answers = c[kind.ordinal()].computeIfAbsent(dimKey, k -> new ConcurrentHashMap<>());
        Boolean b = answers.get(id);
        if (b == null) {
            b = compute(cfg, unlocked, kind, dim == null ? "" : dim.location().toString(), id, tags);
            answers.put(id, b);
        }
        NANOS.add(System.nanoTime() - t0);
        CHECKS[kind.ordinal()].increment();
        if (b && countRefusal) {
            BLOCKED[kind.ordinal()].increment();
            BLOCKED_IDS[kind.ordinal()].computeIfAbsent(id, k -> new LongAdder()).increment();
        }
        return b;
    }

    /** What was refused, by id, since the last reset (the survey reports it). */
    @SuppressWarnings("unchecked")
    static final Map<ResourceLocation, LongAdder>[] BLOCKED_IDS = new Map[]{new ConcurrentHashMap<>(), new ConcurrentHashMap<>(), new ConcurrentHashMap<>()};

    static void resetBlockedIds() { for (Map<ResourceLocation, LongAdder> m : BLOCKED_IDS) m.clear(); }

    /** True when a dimension's own filter (not the stage locks) keeps this whole mod's features out of it. */
    public static boolean dimensionExcludes(ResourceKey<Level> dim, String ns) {
        DimFilter f = config.dimensions().get(dim.location().toString());
        if (f == null || !f.kinds().contains(Kind.FEATURE)) return false;
        ResourceLocation probe = new ResourceLocation(ns, "divine_whole_mod_probe");
        boolean listed = false;
        for (Matcher m : f.match()) if (m.matches(probe, List::of)) { listed = true; break; }
        return f.whitelist() ? !listed && !"minecraft".equals(ns) : listed;
    }

    private static boolean compute(Config cfg, Set<String> open, Kind kind, String dim, ResourceLocation id, Supplier<Collection<String>> tags) {
        // the stage it belongs to, by divine_stage's rules (the most specific rule wins; "always" rules never lock);
        // a rule on a tag means this kind's tag here (a structure tag for a structure)
        if (divine.stage.Content.hasRules()) {
            String stage = divine.stage.Content.stageOf(id, tag -> tags.get().contains(tag));
            if (stage != null && !open.contains(stage)) return true;
        }
        DimFilter f = cfg.dimensions().get(dim);
        if (f != null && f.kinds().contains(kind)) {
            boolean listed = false;
            for (Matcher m : f.match()) if (m.matches(id, tags)) { listed = true; break; }
            if (f.whitelist()) return !listed && !"minecraft".equals(id.getNamespace()); // vanilla always belongs in a whitelisted world
            return listed;
        }
        return false;
    }

    // ------------------------------------------------------------------ state changes
    public static void setUnlocked(Set<String> stages) {
        unlocked = Set.copyOf(stages);
        clearCache();
        Copies.rulesChanged(); // what a locked mod removed from vanilla's biomes is back until its stage unlocks (D-030)
        Rates.setOpen(stages); // the values by stage (step 6); the spawn lists dropped above are worked out again with them
    }

    public static Set<String> unlocked() { return unlocked; }

    /**
     * Called after the rules or stages change. The maps are replaced rather than cleared: a generation thread still
     * finishing an answer under the old rules writes it into the discarded map, never into the new one.
     */
    /** goes up whenever the rules change, for what other classes remember about them */
    public static volatile int version;

    static void clearCache() {
        version++;
        cache = newCache();
        SpawnFilter.clear();
    }

    /** Loads the config file, creating a commented default when missing. Returns a one-line summary. */
    public static String load(Path file) {
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, DEFAULT, StandardCharsets.UTF_8);
            }
            JsonObject root;
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { root = JsonParser.parseReader(r).getAsJsonObject(); }
            String portals = Portals.load(root); // how far a copy's portal looks for dry land (D-092); first: a bad value there changes nothing else
            // what belongs to each stage moved to divine_stage (D-040): an old file's own list is no longer read
            boolean oldLocks = root.has("locks") && !root.getAsJsonArray("locks").isEmpty();
            if (oldLocks) DivineWorldgen.LOG.warn("divine_worldgen: {} still has \"locks\"; they are no longer read: what belongs to each stage is in divine_stage.json (D-040)", file.getFileName());
            Map<String, DimFilter> dims = new HashMap<>();
            if (root.has("dimensions")) for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("dimensions").entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                boolean white = o.has("mode") && o.get("mode").getAsString().equalsIgnoreCase("whitelist");
                dims.put(e.getKey(), new DimFilter(white, white ? withRequired(matchers(o.getAsJsonArray("match"))) : matchers(o.getAsJsonArray("match")), kinds(o)));
            }
            // each overworld copy is a whitelist of the mods allowed there (an explicit "dimensions" entry wins)
            List<Copies.Copy> copies = Copies.parse(root);
            for (Copies.Copy cp : copies)
                dims.putIfAbsent(cp.key().location().toString(), new DimFilter(true, withRequired(matchers(cp.allow())), EnumSet.allOf(Kind.class)));
            boolean filter = !root.has("spawnMode") || !root.get("spawnMode").getAsString().equalsIgnoreCase("check");
            config = new Config(Map.copyOf(dims), filter);
            clearCache();
            Copies.rulesChanged();
            String asOverworld = AsOverworld.load(copies); // the mobs that come by themselves, sleep, nether portals (D-094)
            String rates = Rates.load(root); // the values by stage (step 6), from the same file
            String biomes = BiomeValues.load(root); // biome rates (D-058): they apply when a world is made
            String reach = Reach.load(root); // how far searches look (D-083), from the same file
            return divine.stage.Content.rules().size() + " rule(s) on what belongs to a stage (divine_stage), " + dims.size() + " dimension filter(s) ("
                    + copies.size() + " for overworld copies), spawns " + (filter ? "filtered before the pick" : "checked after the pick")
                    + "; " + rates + "; " + biomes + "; " + reach + "; " + portals + "; " + asOverworld + (oldLocks ? "; the old \"locks\" in this file are no longer read" : "");
        } catch (Exception ex) {
            DivineWorldgen.LOG.error("divine_worldgen: could not read {}; keeping the previous rules", file, ex);
            return "error: " + ex.getMessage() + " (previous rules kept)";
        }
    }

    /**
     * Allowing a mod allows what it requires (D-029): a mod can't be installed without its libraries, and some
     * generate through them (Quark through Zeta). Whole-mod entries only.
     */
    private static List<Matcher> withRequired(List<Matcher> allow) {
        List<Matcher> out = new ArrayList<>(allow);
        try {
            Set<String> mods = new java.util.TreeSet<>();
            for (Matcher m : allow) if (m.ns() != null) mods.add(m.ns());
            for (String dep : DataStacks.withDependencies(mods))
                if (!mods.contains(dep) && !"forge".equals(dep)) out.add(Matcher.mod(dep, divine.stage.ModNames.others(dep)));
        } catch (RuntimeException ex) {
            DivineWorldgen.LOG.warn("divine_worldgen: could not work out what the allowed mods require", ex);
        }
        return List.copyOf(out);
    }

    private static List<Matcher> matchers(JsonArray arr) {
        List<Matcher> out = new ArrayList<>();
        if (arr != null) for (JsonElement e : arr) out.add(Matcher.parse(e.getAsString()));
        return List.copyOf(out);
    }

    private static List<Matcher> matchers(List<String> list) {
        return list.stream().map(Matcher::parse).toList();
    }

    private static Set<Kind> kinds(JsonObject o) {
        if (!o.has("kinds")) return EnumSet.allOf(Kind.class);
        EnumSet<Kind> k = EnumSet.noneOf(Kind.class);
        for (JsonElement e : o.getAsJsonArray("kinds")) k.add(Kind.valueOf(e.getAsString().toUpperCase()));
        return k;
    }

    static final String DEFAULT = """
            {
              "_help": [
                "Divine Worldgen. Locked content is skipped while land generates; land generated after its stage opens gets it.",
                "What belongs to each stage is divine_stage's (divine_stage.json, generated from the design file): not set here.",
                "dimensions: per dimension, mode whitelist (only these mods, plus vanilla) or blacklist (everything except these);",
                "  match: \\"iceandfire\\" = the whole mod, \\"iceandfire:silver_ore\\" = one id, \\"cataclysm:ignis*\\" = a glob, \\"#minecraft:village\\" = a tag;",
                "  kinds: any of structure, feature (ores, trees, plants, decorations), spawn (natural spawns). Default: all three.",
                "copies: plain vanilla overworlds, each its own dimension divine_worldgen:ID with its own seed; allow = the mods",
                "  that may generate there, e.g. {\\"id\\": \\"dragon_lands\\", \\"allow\\": [\\"iceandfire\\"]}; optional \\"seed\\": a number.",
                "  \\"portal\\": {\\"frame\\": \\"minecraft:dirt\\", \\"igniter\\": \\"minecraft:flint_and_steel\\", \\"color\\": \\"#C4A484\\"}: built like a",
                "  nether portal, in any dimension and any size it can have; each copy needs its own frame block; color is optional (light brown).",
                "  \\"as_overworld\\": {\\"phantoms\\": false}: what the overworld has beyond its land, all of it on in a copy unless set to false here:",
                "  sleep (skips the night), phantoms, patrols, cats (in villages), sieges (of zombies, on villages), wandering_trader, nether_portals (lighting one).",
                "portal_reach: a portal whose other side would be in the sea comes out on the nearest dry land, up to this many blocks away (6000).",
                "  Copies and portals are added or removed at restart; the allow lists and as_overworld reload with the rules.",
                "rates: how often mobs spawn, how many of their spots structures take, how many times features are placed,",
                "  from the world's start and from each stage on; written by the generator from the design file (step 6).",
                "biomes: per dimension, the share of its land each mod's biomes keep (mods: 0 to 1; 0 = none), the same for a biome, a pattern or a #tag (biome),",
                "  only (a whitelist: every other biome but vanilla's is left out), share_cell (how wide, in blocks, the areas a share is in or out of)",
                "  and how large the patches are (patch_size); read when a world is made and kept by that world (D-058, D-060); written by the generator.",
                "Reload in game: /divineworldgen reload (or /divine reload)"
              ],
              "dimensions": {},
              "copies": []
            }
            """;
}
