package divine.worldgen;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Biome values (D-058, D-061 to D-063): how common each biome is and how large the patches, per dimension (an overworld
 * copy by its id), fixed when a world is made and kept by that world.
 * <p>
 * Two things live here. <b>The design</b>: the "biomes" part of config/divine_worldgen.json (written by the generator
 * from the design file, D-041): per dimension, the wishes ({@link Wishes}: never, times, land, only, heirs) and patch
 * sizes. <b>The world's record</b>: a file of ours in the world's folder (data/divine_worldgen_biomes.json) holding, as
 * they were when the world was made, each dimension's lists as edited (ListValues: every entry the lists had, and each
 * entry handed to another biome, made to yield, or taken out), every entry of every weighted draw a biome library makes
 * (a region, a slice, a biome), and every size. A new world's values come from the pack and the design; from then on the
 * world's record answers, whatever the pack says later, so a new version of the pack never redraws an existing world.
 * <p>
 * This class names no mod: the folder of each biome library (compat/MOD) asks it, while that library sets a dimension's
 * map up, what weight an entry has and what size its cells are ({@link Draw}); ListValues asks it how a dimension's
 * lists are edited in this start ({@link ListPlan}). Rules for what the record doesn't hold:
 * <ul>
 * <li>a brand-new world: the pack's numbers, and the design's wishes and sizes;</li>
 * <li>a world made before this record existed: the pack's numbers as they are (its map doesn't change);</li>
 * <li>a dimension the record has never seen (an overworld copy added later): as in a new world (it has no land yet);</li>
 * <li>an entry that turns up later in a dimension the record knows (a biome mod added to the pack): weight 0 in a
 * library's draw, and in a list it is taken out, so the map made so far stays whole;</li>
 * <li>a dimension the record knows with no list edit in it (a world made before list values, with or without shares):
 * its lists as the pack makes them (shares are gone, D-062: such a world's map changes for land not yet made).</li>
 * </ul>
 * Read and written while the server sets its dimensions up (the server thread); everything synchronized, nothing here
 * is asked while land generates.
 */
public final class BiomeValues {
    /** The measure's default spread (ListValues): one place every 512 blocks over 256 km, at the ground. */
    static final int MEASURE_STEP = 512, MEASURE_HALF = 128_000;

    /**
     * A dimension's wishes, as the design writes them (names: an id, a pattern with *, a #tag, or a whole mod):
     * {@code never} (no land at all), {@code times} (a factor on what the pack gives: 2 twice as much, 0.5 half),
     * {@code land} (a share of the ground, in percent: an id only), {@code only} (keep these, and vanilla's oceans,
     * rivers and shores unless named out; every other biome's entries go to the most alike kept one), {@code heirs}
     * (taste: where a biome's land goes, or who gives land to it first).
     */
    public record Wishes(List<String> never, Map<String, Double> times, Map<String, Double> land, List<String> only, Map<String, String> heirs) {
        static final Wishes NONE = new Wishes(List.of(), Map.of(), Map.of(), List.of(), Map.of());

        public boolean isEmpty() { return never.isEmpty() && times.isEmpty() && land.isEmpty() && only.isEmpty(); }

        JsonObject json() {
            JsonObject o = new JsonObject();
            if (!never.isEmpty()) { JsonArray a = new JsonArray(); never.forEach(a::add); o.add("never", a); }
            if (!times.isEmpty()) { JsonObject t = new JsonObject(); times.forEach(t::addProperty); o.add("times", t); }
            if (!land.isEmpty()) { JsonObject t = new JsonObject(); land.forEach(t::addProperty); o.add("land", t); }
            if (!only.isEmpty()) { JsonArray a = new JsonArray(); only.forEach(a::add); o.add("only", a); }
            if (!heirs.isEmpty()) { JsonObject t = new JsonObject(); heirs.forEach(t::addProperty); o.add("heirs", t); }
            return o;
        }

        /** Read from the settings or the record: what isn't a wish is left out and said (C-12); shares' old words are refused with what replaced them. */
        static Wishes read(JsonObject o, String where, List<String> said) {
            if (o == null) return NONE;
            for (String old : List.of("mods", "biome", "share_cell"))
                if (o.has(old)) said.add(where + "." + old + ": a word of shares, which are deleted (D-062): write never, times or land instead; left out");
            List<String> never = names(o.get("never"), where + ".never", said), only = names(o.get("only"), where + ".only", said);
            Map<String, Double> times = new LinkedHashMap<>(), land = new LinkedHashMap<>();
            if (o.get("times") instanceof JsonObject t) for (Map.Entry<String, JsonElement> e : t.entrySet()) {
                Double v = number(e.getValue());
                if (v == null || !(v > 0)) { said.add(where + ".times." + e.getKey() + " isn't a factor above 0 (\"never\" takes a biome out): left out"); continue; }
                times.put(e.getKey(), v);
            }
            if (o.get("land") instanceof JsonObject t) for (Map.Entry<String, JsonElement> e : t.entrySet()) {
                Double v = number(e.getValue());
                if (v == null || !(v > 0) || v > 100) { said.add(where + ".land." + e.getKey() + " isn't a share of the ground in percent, above 0 and at most 100: left out"); continue; }
                if (!e.getKey().contains(":") || e.getKey().contains("*") || e.getKey().startsWith("#")) { said.add(where + ".land." + e.getKey() + ": a share of the ground names one biome by its id: left out"); continue; }
                land.put(e.getKey(), v);
            }
            Map<String, String> heirs = new LinkedHashMap<>();
            if (o.get("heirs") instanceof JsonObject t) for (Map.Entry<String, JsonElement> e : t.entrySet())
                if (e.getValue().isJsonPrimitive() && e.getValue().getAsString().contains(":")) heirs.put(e.getKey(), e.getValue().getAsString());
                else said.add(where + ".heirs." + e.getKey() + " doesn't name a biome by its id: left out");
            // in the design's order, which decides who goes first where wishes ask the same land: Map.copyOf draws its order
            // afresh in every process, and two worlds made the same way came out different (the owner's example, 2026-12-15)
            Wishes w = new Wishes(List.copyOf(never), Collections.unmodifiableMap(times), Collections.unmodifiableMap(land), List.copyOf(only), Collections.unmodifiableMap(heirs));
            return w.isEmpty() && heirs.isEmpty() ? NONE : w;
        }

        private static List<String> names(JsonElement el, String where, List<String> said) {
            List<String> out = new ArrayList<>();
            if (el == null) return out;
            if (!el.isJsonArray()) { said.add(where + " isn't a list: left out"); return out; }
            for (JsonElement e : el.getAsJsonArray()) if (e.isJsonPrimitive() && !e.getAsString().isBlank()) out.add(e.getAsString().trim());
            return out;
        }

        private static Double number(JsonElement e) {
            return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsDouble() : null;
        }
    }

    /** One dimension's part of the design: its wishes, its patch sizes, and the measure's spread (a test may set it). */
    record Design(Wishes wishes, Map<String, Double> patch, int measureStep, int measureHalf) {
        static final Design NONE = new Design(Wishes.NONE, Map.of(), MEASURE_STEP, MEASURE_HALF);

        /** A kind's patch size: its own ("cells_land"), else its family's ("cells"), else the dimension's one number. */
        double patch(String kind) {
            Double f = patch.get(kind);
            if (f == null && kind.indexOf('_') > 0) f = patch.get(kind.substring(0, kind.indexOf('_')));
            return f != null ? f : patch.getOrDefault("", 1.0);
        }
    }

    /** A whole weight times the scale and a factor, rounded; never so large that a draw's total could overflow. */
    static int scaled(int pack, int scale, double factor) {
        return (int) Math.min(Integer.MAX_VALUE / 4096, Math.round((double) pack * scale * factor));
    }

    /** A size counted in doublings, moved by as many doublings as a patch size comes to (2: one more; 0.5: one fewer; 3: two more), within limits. */
    static int doubled(int pack, double patch, int min, int max) {
        int steps = patch > 0 ? (int) Math.round(Math.log(patch) / Math.log(2)) : 0;
        return Math.max(min, Math.min(max, pack + steps));
    }

    private static final String FILE = "divine_worldgen_biomes.json";

    private static volatile Map<String, Design> design = Map.of();
    /**
     * Biome values are parked (D-066, 2026-12-18): off unless the settings say "biome_values": "on". Off, nothing of them
     * runs: no list is measured or edited (mods that lay entries over a list keep their luck at ties, D-063 included), no
     * library's weights, chances or sizes are touched, the climate isn't scaled, no record is read or written: every
     * biome map as the pack makes it. A world made while they were on keeps its record file, unread while they are off.
     */
    private static volatile boolean on;
    /** the server the settings were last read for (a library may ask before this mod's own handlers run) */
    private static Object settingsFor;
    /** "biome_lists": "off" in the settings: every list as the pack makes it, in a world made now (a test's yardstick: the world without the edit) */
    private static volatile boolean listsOff;

    // the world's record, read when the first library asks (they ask before our own "about to start" handler may run)
    private static MinecraftServer loadedFor;
    private static JsonObject record;
    private static Path file;
    /** how values not in the record are decided, for this world */
    private static boolean fileExisted, newWorld;
    /** the record couldn't be read: nothing is written over it, and this run follows the pack's own numbers */
    private static boolean broken;
    /** the dimensions the record held when it was read */
    private static Set<String> knownDims = Set.of();
    private static final List<String> NOTES = new ArrayList<>();
    /** the draws (dimension, library) first recorded during this start: a library may come back to one (it sets a map up in steps) */
    private static final Set<String> BEGUN = new HashSet<>();

    private BiomeValues() { }

    // ------------------------------------------------------------------ the design
    /** Reads the "biomes" part of divine_worldgen.json. Returns a few words for the log. */
    static String load(JsonObject root) {
        Map<String, Design> out = new HashMap<>();
        List<String> said = new ArrayList<>();
        int values = 0;
        if (root.has("biomes") && root.get("biomes").isJsonObject())
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("biomes").entrySet()) {
                if (!e.getValue().isJsonObject()) continue;
                JsonObject o = e.getValue().getAsJsonObject();
                Map<String, Double> patch = new HashMap<>();
                if (o.has("patch_size")) {
                    JsonElement p = o.get("patch_size");
                    if (p.isJsonObject()) patch.putAll(numbers(p.getAsJsonObject()));
                    else if (p.isJsonPrimitive() && p.getAsJsonPrimitive().isNumber()) patch.put("", p.getAsDouble());
                }
                int step = MEASURE_STEP, half = MEASURE_HALF;
                if (o.get("measure") instanceof JsonObject m) { // a test's knob: how the list measure spreads its places
                    if (m.has("step")) step = Math.max(16, Math.min(4096, m.get("step").getAsInt()));
                    if (m.has("half")) half = Math.max(1024, Math.min(1_000_000, m.get("half").getAsInt()));
                    if ((long) (2 * (half / step) + 1) * (2 * (half / step) + 1) > 4_000_000L) { said.add("biomes." + e.getKey() + ".measure: too many places; the default spread is used"); step = MEASURE_STEP; half = MEASURE_HALF; }
                }
                Design d = new Design(Wishes.read(o, "biomes." + e.getKey(), said), Map.copyOf(patch), step, half);
                Wishes w = d.wishes();
                values += w.never().size() + w.times().size() + w.land().size() + w.only().size() + w.heirs().size() + d.patch().size();
                out.put(e.getKey(), d);
            }
        design = Map.copyOf(out);
        on = switchOn(root, said);
        listsOff = root.has("biome_lists") && root.get("biome_lists").isJsonPrimitive() && "off".equals(root.get("biome_lists").getAsString());
        if (listsOff && on) said.add("biome_lists is off: a world made now keeps every list as the pack makes it (a test's yardstick)");
        for (String s : said) DivineWorldgen.LOG.warn("divine_worldgen: {}", s); // a value that isn't one never stops the game (C-12)
        if (!on) return "biome values off" + (values == 0 ? "" : " (" + values + " value(s) in the settings, not used: \"biome_values\" isn't \"on\")");
        return values == 0 ? "biome values on, none set" : values + " biome value(s) for " + out.size() + " dimension(s) (they apply when a world is made)";
    }

    /** Whether the settings turn biome values on: "biome_values": "on". Absent or "off": off; anything else is off, and said. */
    static boolean switchOn(JsonObject root, List<String> said) {
        JsonElement s = root.get("biome_values");
        if (s == null) return false;
        if (s.isJsonPrimitive() && "on".equals(s.getAsString())) return true;
        if (!(s.isJsonPrimitive() && "off".equals(s.getAsString()))) said.add("biome_values is " + s + ": \"on\" or \"off\" only; biome values stay off");
        return false;
    }

    /**
     * Whether biome values are on in this start (D-066). The settings are read here for each new server, since a biome
     * library may set its dimensions up before this mod's own handlers have read them. Any thread (synchronized; the
     * switch itself is volatile): the server's while it starts and its levels load, and BCLib's rebuild on whichever
     * thread rebuilds.
     */
    public static synchronized boolean isOn(MinecraftServer server) {
        if (server != null && settingsFor != server) {
            settingsFor = server;
            try (Reader r = Files.newBufferedReader(DivineWorldgen.configFile(), StandardCharsets.UTF_8)) {
                load(JsonParser.parseReader(r).getAsJsonObject());
            } catch (Exception ex) { /* no settings file yet, or unreadable: Rules.load says so; the design stays as it was */ }
            if (!on) DivineWorldgen.LOG.info("divine_worldgen: biome values are off (\"biome_values\" isn't \"on\" in the settings): every biome map as the pack makes it, no record kept");
        }
        return on;
    }

    /**
     * When the server stops (C-08): the server, its world's record and this start's switch are let go, so nothing of the
     * world is held in memory, or answers, until the next server reads its own (in single player one game opens many worlds).
     * The server's thread, once it has stopped.
     */
    public static synchronized void forget() {
        settingsFor = null;
        loadedFor = null;
        on = false;
        record = null;
        file = null;
        knownDims = Set.of();
        NOTES.clear();
        BEGUN.clear();
    }

    private static Map<String, Double> numbers(JsonObject o) {
        Map<String, Double> out = new HashMap<>();
        if (o != null) for (Map.Entry<String, JsonElement> e : o.entrySet())
            if (e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isNumber() && e.getValue().getAsDouble() >= 0) out.put(e.getKey(), e.getValue().getAsDouble());
        return out;
    }

    // ------------------------------------------------------------------ the world's record
    private static boolean ready(MinecraftServer server) {
        if (server == null || !isOn(server)) return false; // off: no record is read or written (isOn also reads the settings for this start)
        if (loadedFor == server) return true;
        loadedFor = server;
        NOTES.clear();
        BEGUN.clear();
        file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(FILE);
        record = null;
        broken = false;
        fileExisted = Files.exists(file);
        if (fileExisted) {
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                record = JsonParser.parseReader(r).getAsJsonObject();
            } catch (Exception ex) {
                DivineWorldgen.LOG.error("divine_worldgen: could not read the world's biome values ({}); this world's maps follow the pack's own numbers until it is fixed or removed", file, ex);
                broken = true;
            }
        }
        if (record == null) {
            // a world with no land yet takes the design; one made before this record existed keeps the pack's numbers
            newWorld = !broken && !fileExisted && Files.notExists(file.getParent().getParent().resolve("region")) && !server.getWorldData().overworldData().isInitialized();
            record = new JsonObject();
            record.addProperty("_about", "divine_worldgen: the biome values this world was made with (D-058). The world's maps follow this file, not the pack's settings; changing it redraws land not yet generated.");
            record.addProperty("made", newWorld ? "with the world" : "for a world that existed already: the pack's own numbers as they were");
        }
        if (!record.has("dimensions")) record.add("dimensions", new JsonObject());
        knownDims = new HashSet<>(record.getAsJsonObject("dimensions").keySet());
        // every dimension the server has is known from now on, whether a library draws its map or not
        for (ResourceKey<?> k : server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).registryKeySet()) dim(k.location().toString());
        save();
        DivineWorldgen.LOG.info("divine_worldgen: biome values: {}", fileExisted ? "this world keeps the ones it was made with (" + knownDims.size() + " dimension(s) in its record)"
                : newWorld ? "a new world: the pack's numbers with the design's values, recorded in the world" : "a world made before the record existed: the pack's own numbers, recorded now");
        return true;
    }

    private static JsonObject dim(String dim) {
        JsonObject dims = record.getAsJsonObject("dimensions");
        if (!dims.has(dim)) dims.add(dim, new JsonObject());
        return dims.getAsJsonObject(dim);
    }

    /** How a value the record doesn't hold is decided in this dimension: 1 the design applies, 0 the pack's number as it is, -1 it came late. */
    private static int rule(String dim) {
        if (broken) return 0;
        if (!fileExisted) return newWorld ? 1 : 0;
        return knownDims.contains(dim) ? -1 : 1;
    }

    private static void save() {
        if (broken) return;
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(record), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            DivineWorldgen.LOG.error("divine_worldgen: could not write the world's biome values to {}", file, ex);
        }
    }

    /** The design for a dimension, for what is decided now (a new world or a dimension the record has never seen). */
    static Design designFor(String dim) { return design.getOrDefault(dim, Design.NONE); }

    // ------------------------------------------------------------------ a dimension's lists (ListValues)
    /**
     * How a dimension's climate lists are edited in this start (D-058): {@code DECIDE} (a new world, or a dimension the
     * record has never seen: measured and decided now from the design, then recorded), {@code APPLY} (the record's edit
     * applied to the lists as the pack has them), {@code NONE} (a world made before list values: its lists as the pack
     * makes them). Server thread, before any level exists.
     */
    public static synchronized ListPlan lists(MinecraftServer server, String dim) {
        if (!ready(server)) return new ListPlan(dim, ListPlan.Mode.NONE, Design.NONE, null, server != null && !on ? "biome values are off" : "no world");
        JsonObject d = dim(dim);
        int rule = rule(dim);
        if (rule == 1 && listsOff) return new ListPlan(dim, ListPlan.Mode.NONE, Design.NONE, null, "biome_lists is off in the settings: its lists as the pack makes them (a test's yardstick)");
        if (rule == 1) return new ListPlan(dim, ListPlan.Mode.DECIDE, designFor(dim), null, "decided now, from the design");
        if (rule == 0) return new ListPlan(dim, ListPlan.Mode.NONE, Design.NONE, null, broken ? "the world's record can't be read" : "a world made before its biome values were recorded: its lists as the pack makes them");
        if (d.get("lists") instanceof JsonObject l) return new ListPlan(dim, ListPlan.Mode.APPLY, Design.NONE, l, "the edit this world was made with");
        String why = "a dimension recorded before list values: its lists as the pack makes them";
        if (d.has("shares")) why += " (its biome shares are deleted, D-062: its map changes for land not yet made)";
        return new ListPlan(dim, ListPlan.Mode.NONE, Design.NONE, null, why);
    }

    /** One dimension's list edit in this start: what to do, and where its record goes. */
    public static final class ListPlan {
        public enum Mode { DECIDE, APPLY, NONE }

        public final String dimension;
        public final Mode mode;
        public final Design design;
        private final JsonObject recorded;
        public final String why;

        private ListPlan(String dimension, Mode mode, Design design, JsonObject recorded, String why) {
            this.dimension = dimension;
            this.mode = mode;
            this.design = design;
            this.recorded = recorded;
            this.why = why;
        }

        /** The record of one list (by its name: "main", or a library's region), or null when the world doesn't hold it. */
        public ListEdit.Recorded list(String name) {
            if (recorded == null || !(recorded.get("lists") instanceof JsonObject lists) || !(lists.get(name) instanceof JsonArray a)) return null;
            StringBuilder sb = new StringBuilder();
            for (JsonElement line : a) sb.append(line.getAsString()).append('\n');
            return ListEdit.Recorded.read(sb.toString());
        }

        /** What the world recorded about its edit, for the reports (the wishes, what each came to). */
        public JsonObject summary() { return recorded == null || !(recorded.get("plan") instanceof JsonObject p) ? null : p.deepCopy(); }

        /** A decided edit goes into the world's record: each list's record, and a summary for the reports. */
        public void save(Map<String, ListEdit.Recorded> lists, JsonObject plan) {
            synchronized (BiomeValues.class) {
                JsonObject o = new JsonObject();
                o.add("wishes", design.wishes().json());
                JsonObject l = new JsonObject();
                lists.forEach((name, rec) -> {
                    JsonArray a = new JsonArray();
                    for (String line : rec.write().split("\n")) if (!line.isEmpty()) a.add(line);
                    l.add(name, a);
                });
                o.add("lists", l);
                o.add("plan", plan);
                dim(dimension).add("lists", o);
                BiomeValues.save();
            }
        }
    }

    // ------------------------------------------------------------------ a library's draws
    /**
     * One weighted draw of one biome library in one dimension (a library's regions, slices or biomes), while that
     * library sets the dimension's map up. Null when there is no server to ask about (the library then keeps its own).
     */
    public static synchronized Draw draw(MinecraftServer server, ResourceKey<Level> dimension, String library) {
        if (dimension == null || !ready(server)) return null;
        return new Draw(dimension.location().toString(), library);
    }

    public static final class Draw {
        private final String dim, library;
        private final JsonObject section;
        private final Design design;
        private final int rule;
        private final boolean fresh;
        private boolean changed;

        private Draw(String dim, String library) {
            this.dim = dim;
            this.library = library;
            JsonObject d = dim(dim);
            boolean first = !d.has(library);
            if (first) { d.add(library, new JsonObject()); BEGUN.add(dim + "|" + library); }
            this.fresh = BEGUN.contains(dim + "|" + library);
            this.section = d.getAsJsonObject(library);
            this.rule = rule(dim);
            this.design = rule == 1 ? BiomeValues.design.getOrDefault(dim, Design.NONE) : Design.NONE;
            if (first) {
                section.addProperty("scale", 1); // whole weights as the pack has them (a world made before D-060 may hold 100, and factors: it keeps them)
                section.add("entries", new JsonObject());
                section.add("sizes", new JsonObject());
                changed = true;
            }
        }

        private int scale() { return section.has("scale") ? section.get("scale").getAsInt() : 1; }

        /** The design's wishes for this dimension when it is decided now (a new world, a new dimension); none otherwise. */
        public Wishes wishes() { return design.wishes(); }

        /**
         * The whole-number weight of an entry in this draw: the pack's, as this world first saw it. {@code owner}: the mod it belongs to, or null for the
         * library's "everything else" entry (vanilla's own map), which never counts as having come late.
         */
        public synchronized int weight(String entry, String owner, int pack) {
            JsonObject entries = section.getAsJsonObject("entries");
            if (entries.has(entry)) return entries.getAsJsonObject(entry).get("weight").getAsInt();
            JsonObject e = new JsonObject();
            e.addProperty("pack", pack);
            int w;
            if (rule == -1 && owner != null) { // it came after this dimension was recorded: kept out, so the map made so far stays whole
                w = 0;
                e.addProperty("late", true);
                note(entry + " in " + dim + " (" + library + ") isn't in this world's record: weight 0 here");
            } else {
                w = scaled(pack, scale(), 1);
            }
            e.addProperty("weight", w);
            entries.add(entry, e);
            changed = true;
            return w;
        }

        /**
         * The same for a library that weighs with fractions (a chance): the pack's, times {@code factor} when the
         * dimension is decided now (a biome's number from the design, worked out by the library's folder; 1 otherwise).
         */
        public synchronized double chance(String entry, String owner, double pack, double factor) {
            JsonObject entries = section.getAsJsonObject("entries");
            if (entries.has(entry)) return entries.getAsJsonObject(entry).get("weight").getAsDouble();
            JsonObject e = new JsonObject();
            e.addProperty("pack", pack);
            double w;
            if (rule == -1) {
                w = 0;
                e.addProperty("late", true);
                note(entry + " in " + dim + " (" + library + ") isn't in this world's record: chance 0 here");
            } else {
                w = rule == 1 ? pack * factor : pack;
                if (rule == 1 && factor != 1) e.addProperty("factor", factor);
            }
            e.addProperty("weight", w);
            entries.add(entry, e);
            changed = true;
            return w;
        }

        public synchronized double chance(String entry, String owner, double pack) { return chance(entry, owner, pack, 1); }

        /**
         * A whole-number weight decided after the library first saw this draw, in a dimension decided now (a design's
         * number for a library that has to be measured first: Blueprint's slices): written over the pack's, with its
         * factor. Nothing changes in a world that keeps its record.
         */
        public synchronized void decided(String entry, int weight) {
            if (rule != 1) return;
            JsonObject entries = section.getAsJsonObject("entries");
            if (!(entries.get(entry) instanceof JsonObject e)) return;
            double pack = e.get("pack").getAsDouble();
            e.addProperty("weight", weight);
            if (pack > 0) e.addProperty("factor", weight / pack);
            changed = true;
        }

        /**
         * A size counted in doublings (a library's "region size", "slice size"): the pack's, moved by as many
         * doublings as the design's patch size for this kind comes to (2 is one more, 0.5 one fewer), within the
         * library's limits.
         */
        public synchronized int doublings(String kind, int pack, int min, int max) {
            JsonObject sizes = section.getAsJsonObject("sizes");
            if (sizes.has(kind)) return sizes.getAsJsonObject(kind).get("size").getAsInt();
            double f = design.patch(kind);
            int size = doubled(pack, f, min, max);
            JsonObject s = new JsonObject();
            s.addProperty("pack", pack);
            if (f != 1) s.addProperty("factor", f);
            s.addProperty("size", size);
            sizes.add(kind, s);
            changed = true;
            return size;
        }

        /** A size that is a plain number (a library's cell width in blocks): the pack's times the design's patch size. */
        public synchronized int width(String kind, int pack, int min, int max) {
            JsonObject sizes = section.getAsJsonObject("sizes");
            if (sizes.has(kind)) return sizes.getAsJsonObject(kind).get("size").getAsInt();
            double f = design.patch(kind);
            int size = (int) Math.max(min, Math.min(max, Math.round(pack * f)));
            JsonObject s = new JsonObject();
            s.addProperty("pack", pack);
            if (f != 1) s.addProperty("factor", f);
            s.addProperty("size", size);
            sizes.add(kind, s);
            changed = true;
            return size;
        }

        /** The entries of this draw in the order the record first saw them: a library's own order can follow the mods installed. */
        public synchronized List<String> order() { return new ArrayList<>(section.getAsJsonObject("entries").keySet()); }

        /** True when the world's record already held this draw: its values come from the record, not from the pack. */
        public boolean recorded() { return !fresh; }

        /** The library is done with this dimension: what was decided is written to the world. */
        public void done() {
            synchronized (BiomeValues.class) {
                if (changed) save();
                changed = false;
            }
        }
    }

    /**
     * How much wider this dimension's climate zones are than the pack makes them (1: as they are), for maps laid out by
     * climate: decided when the dimension is first loaded, kept by the world.
     */
    public static synchronized double climate(MinecraftServer server, ResourceKey<Level> dimension) {
        if (!ready(server)) return 1;
        String id = dimension.location().toString();
        JsonObject d = dim(id);
        if (d.has("climate")) return d.get("climate").getAsDouble();
        double f = rule(id) == 1 ? design.getOrDefault(id, Design.NONE).patch("climate") : 1;
        if (!(f > 0)) f = 1;
        d.addProperty("climate", f);
        save();
        return f;
    }

    static void note(String s) {
        synchronized (BiomeValues.class) { NOTES.add(s); }
        DivineWorldgen.LOG.warn("divine_worldgen: biome values: {}", s);
    }

    /** The design as read, the world's record (each list's lines left out: they are long), and what was noticed: for the command and the test tool. */
    public static synchronized JsonObject describe(MinecraftServer server) {
        JsonObject out = new JsonObject();
        out.addProperty("on", isOn(server));
        JsonObject des = new JsonObject();
        design.forEach((dim, d) -> {
            JsonObject o = new JsonObject();
            JsonObject patch = new JsonObject();
            d.patch().forEach((k, v) -> patch.addProperty(k.isEmpty() ? "all" : k, v));
            o.add("wishes", d.wishes().json());
            o.add("patch_size", patch);
            des.add(dim, o);
        });
        out.add("design", des);
        if (ready(server)) {
            out.addProperty("world", fileExisted ? "recorded before this start" : newWorld ? "new" : "existed before the record");
            JsonObject rec = record.deepCopy();
            for (Map.Entry<String, JsonElement> d : rec.getAsJsonObject("dimensions").entrySet())
                if (d.getValue() instanceof JsonObject o && o.get("lists") instanceof JsonObject l && l.get("lists") instanceof JsonObject each) {
                    JsonObject sizes = new JsonObject();
                    each.entrySet().forEach(x -> sizes.addProperty(x.getKey(), x.getValue().getAsJsonArray().size() - 1 + " change(s)"));
                    l.add("lists", sizes);
                }
            out.add("record", rec);
            JsonArray notes = new JsonArray();
            NOTES.forEach(notes::add);
            out.add("notes", notes);
        }
        return out;
    }

    /** A line for the command. */
    public static synchronized String summary(MinecraftServer server) {
        if (!ready(server)) return server != null && !on ? "biome values are off (\"biome_values\" isn't \"on\" in the settings): every biome map as the pack makes it, no record kept" : "no world";
        int draws = 0, entries = 0, lists = 0;
        for (Map.Entry<String, JsonElement> d : record.getAsJsonObject("dimensions").entrySet())
            for (Map.Entry<String, JsonElement> l : d.getValue().getAsJsonObject().entrySet()) {
                if (l.getKey().equals("lists")) { lists++; continue; }
                if (l.getValue().isJsonObject() && l.getValue().getAsJsonObject().has("entries")) { draws++; entries += l.getValue().getAsJsonObject().getAsJsonObject("entries").size(); }
            }
        return "this world " + (fileExisted ? "keeps the values it was made with" : newWorld ? "is new: the pack's numbers, with the design's values" : "existed before the record: the pack's own values")
                + "; " + lists + " dimension(s) with their lists recorded, " + draws + " library draw(s) with " + entries + " entries, in " + file.getFileName() + (NOTES.isEmpty() ? "" : "; " + NOTES.size() + " note(s): " + NOTES);
    }
}
