package divine.worldgen;

import com.google.gson.GsonBuilder;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Biome values (D-058, D-059, D-060): how common each mod's biomes and single biomes are and how large the patches,
 * per dimension, fixed when a world is made and kept by that world.
 * <p>
 * Two things live here. <b>The design</b>: the "biomes" part of config/divine_worldgen.json (written by the generator
 * from the design file, D-041): per dimension, a share per mod and per biome, a list of the only mods and biomes the
 * dimension keeps, and patch sizes. <b>The world's record</b>: a file of ours in the world's folder
 * (data/divine_worldgen_biomes.json) holding, as they were when the world was made, each dimension's shares
 * ({@link Shares}, applied by BiomeShare to the answer of any map), every entry of every weighted draw a biome library
 * makes (a region, a slice, a biome) and every size. A new world's values come from the pack's own numbers and the
 * design; from then on the world's record answers, whatever the pack says later, so a new version of the pack never
 * redraws an existing world.
 * <p>
 * Since D-060 a share never goes through a library's draw: the libraries' weights are recorded as the pack has them
 * (so that a mod added later stays out of an existing world, and their order stays), and only the sizes follow the
 * design.
 * <p>
 * This class names no mod: the folder of each biome library (compat/MOD) asks it, while that library sets a dimension's
 * map up, what weight an entry has and what size its cells are ({@link Draw}). Rules for what the record doesn't hold:
 * <ul>
 * <li>a brand-new world: the pack's number, and the design's shares and sizes;</li>
 * <li>a world made before this record existed: the pack's number as it is (its map doesn't change);</li>
 * <li>a dimension the record has never seen (an overworld copy added later): as in a new world (it has no land yet);</li>
 * <li>an entry that turns up later in a dimension the record knows (a biome mod added to the pack): weight 0, so the
 * map made so far stays whole.</li>
 * </ul>
 * Read and written while the server sets its dimensions up (the server thread); everything synchronized, nothing here
 * is asked while land generates.
 */
public final class BiomeValues {
    /** The narrowest and widest a share's cells can be, in blocks, and what they are when the design says nothing. */
    static final int CELL_MIN = 64, CELL_MAX = 65536, CELL_DEFAULT = 1024;

    /**
     * A dimension's shares (D-060): the fraction of its land each mod's biomes ({@code mods}) and each biome
     * ({@code biomes}: an id, a pattern or a #tag) keep, between 0 (never) and 1; {@code only}: when not empty, the
     * mods and biomes the dimension keeps besides vanilla's (everything else is at 0); {@code cell}: the width in
     * blocks of the areas a share is in or out of.
     */
    public record Shares(int cell, Map<String, Double> mods, Map<String, Double> biomes, List<String> only) {
        static final Shares NONE = new Shares(CELL_DEFAULT, Map.of(), Map.of(), List.of());

        public boolean isEmpty() { return mods.isEmpty() && biomes.isEmpty() && only.isEmpty(); }

        JsonObject json() {
            JsonObject o = new JsonObject();
            if (isEmpty()) return o;
            o.addProperty("cell", cell);
            JsonObject m = new JsonObject(), b = new JsonObject();
            new java.util.TreeMap<>(mods).forEach(m::addProperty);
            new java.util.TreeMap<>(biomes).forEach(b::addProperty);
            com.google.gson.JsonArray a = new com.google.gson.JsonArray();
            only.forEach(a::add);
            o.add("mods", m); o.add("biome", b); o.add("only", a);
            return o;
        }

        /** Read from the settings or the record: what isn't a share (not a number, below 0, above 1) is left out or brought back, and said (C-12). */
        static Shares read(JsonObject o, String where, List<String> said) {
            if (o == null) return NONE;
            Map<String, Double> mods = shareMap(o.get("mods"), where + ".mods", said), biomes = shareMap(o.get("biome"), where + ".biome", said);
            List<String> only = new ArrayList<>();
            if (o.has("only") && o.get("only").isJsonArray()) for (JsonElement e : o.getAsJsonArray("only"))
                if (e.isJsonPrimitive() && !e.getAsString().isBlank()) only.add(e.getAsString().trim());
            int cell = CELL_DEFAULT;
            JsonElement c = o.has("share_cell") ? o.get("share_cell") : o.get("cell");
            if (c != null && c.isJsonPrimitive() && c.getAsJsonPrimitive().isNumber()) {
                cell = (int) Math.max(CELL_MIN, Math.min(CELL_MAX, c.getAsDouble()));
                if (cell != c.getAsDouble()) said.add(where + ": a share's cells are " + CELL_MIN + " to " + CELL_MAX + " blocks wide; " + c + " taken as " + cell);
            }
            Shares s = new Shares(cell, Map.copyOf(mods), Map.copyOf(biomes), List.copyOf(only));
            return s.isEmpty() ? NONE : s;
        }

        private static Map<String, Double> shareMap(JsonElement el, String where, List<String> said) {
            Map<String, Double> out = new HashMap<>();
            if (el == null || !el.isJsonObject()) return out;
            for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
                if (!e.getValue().isJsonPrimitive() || !e.getValue().getAsJsonPrimitive().isNumber()) { said.add(where + "." + e.getKey() + " isn't a number: left out"); continue; }
                double v = e.getValue().getAsDouble();
                if (!(v >= 0)) { said.add(where + "." + e.getKey() + " is below 0: left out"); continue; }
                if (v > 1) { said.add(where + "." + e.getKey() + " is " + v + ": a share is 1 at most (a biome can be made rarer, not commoner); taken as 1"); v = 1; }
                out.put(e.getKey(), v);
            }
            return out;
        }
    }

    /** One dimension's part of the design. */
    record Design(Shares shares, Map<String, Double> patch) {
        static final Design NONE = new Design(Shares.NONE, Map.of());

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
                    else patch.put("", p.getAsDouble());
                }
                Design d = new Design(Shares.read(o, "biomes." + e.getKey(), said), Map.copyOf(patch));
                values += d.shares().mods().size() + d.shares().biomes().size() + d.shares().only().size() + d.patch().size();
                out.put(e.getKey(), d);
            }
        design = Map.copyOf(out);
        for (String s : said) DivineWorldgen.LOG.warn("divine_worldgen: {}", s); // a value that isn't one never stops the game (C-12)
        return values == 0 ? "no biome values" : values + " biome value(s) for " + out.size() + " dimension(s) (they apply when a world is made)";
    }

    private static Map<String, Double> numbers(JsonObject o) {
        Map<String, Double> out = new HashMap<>();
        if (o != null) for (Map.Entry<String, JsonElement> e : o.entrySet())
            if (e.getValue().isJsonPrimitive() && e.getValue().getAsJsonPrimitive().isNumber() && e.getValue().getAsDouble() >= 0) out.put(e.getKey(), e.getValue().getAsDouble());
        return out;
    }

    // ------------------------------------------------------------------ the world's record
    private static boolean ready(MinecraftServer server) {
        if (server == null) return false;
        if (loadedFor == server) return true;
        loadedFor = server;
        NOTES.clear();
        BEGUN.clear();
        // a biome library may set its dimensions up before this mod has read its settings for this start: the design is read here too
        try (Reader r = Files.newBufferedReader(DivineWorldgen.configFile(), StandardCharsets.UTF_8)) {
            load(JsonParser.parseReader(r).getAsJsonObject());
        } catch (Exception ex) { /* no settings file yet, or unreadable: Rules.load says so; the design stays as it was */ }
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
                : newWorld ? "a new world: the pack's numbers with the design's shares and sizes, recorded in the world" : "a world made before the record existed: the pack's own numbers, recorded now");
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
                w = scaled(pack, scale(), 1); // the pack's own: a share never goes through a library's draw (D-060)
            }
            e.addProperty("weight", w);
            entries.add(entry, e);
            changed = true;
            return w;
        }

        /** The same for a library that weighs with fractions (a chance): no scale is needed. */
        public synchronized double chance(String entry, String owner, double pack) {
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
                w = pack;
            }
            e.addProperty("weight", w);
            entries.add(entry, e);
            changed = true;
            return w;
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

    /**
     * A dimension's shares, as this world keeps them: decided the first time the dimension is loaded (a new world, or
     * a dimension the record has never seen: the design's; a world or a dimension recorded before: none, so its map
     * stays what it was), then answered from the record. Server thread, as the level loads.
     */
    public static synchronized Shares shares(MinecraftServer server, ResourceKey<Level> dimension) {
        if (!ready(server)) return Shares.NONE;
        String id = dimension.location().toString();
        JsonObject d = dim(id);
        if (!d.has("shares") || !d.get("shares").isJsonObject()) {
            d.add("shares", (rule(id) == 1 ? design.getOrDefault(id, Design.NONE).shares() : Shares.NONE).json());
            save();
        }
        List<String> said = new ArrayList<>();
        Shares s = Shares.read(d.getAsJsonObject("shares"), id + " in the world's record", said);
        said.forEach(BiomeValues::note);
        return s;
    }

    private static void note(String s) {
        NOTES.add(s);
        DivineWorldgen.LOG.warn("divine_worldgen: biome values: {}", s);
    }

    /** The design as read, the world's record, and what was noticed: for the command and the test tool. */
    public static synchronized JsonObject describe(MinecraftServer server) {
        JsonObject out = new JsonObject();
        JsonObject des = new JsonObject();
        design.forEach((dim, d) -> {
            JsonObject o = new JsonObject();
            JsonObject patch = new JsonObject();
            d.patch().forEach((k, v) -> patch.addProperty(k.isEmpty() ? "all" : k, v));
            o.add("shares", d.shares().json());
            o.add("patch_size", patch);
            des.add(dim, o);
        });
        out.add("design", des);
        if (ready(server)) {
            out.addProperty("world", fileExisted ? "recorded before this start" : newWorld ? "new" : "existed before the record");
            out.add("record", record.deepCopy());
            com.google.gson.JsonArray notes = new com.google.gson.JsonArray();
            NOTES.forEach(notes::add);
            out.add("notes", notes);
        }
        return out;
    }

    /** A line for the command. */
    public static synchronized String summary(MinecraftServer server) {
        if (!ready(server)) return "no world";
        int draws = 0, entries = 0;
        for (Map.Entry<String, JsonElement> d : record.getAsJsonObject("dimensions").entrySet())
            for (Map.Entry<String, JsonElement> l : d.getValue().getAsJsonObject().entrySet())
                if (l.getValue().isJsonObject() && l.getValue().getAsJsonObject().has("entries")) { draws++; entries += l.getValue().getAsJsonObject().getAsJsonObject("entries").size(); }
        return "this world " + (fileExisted ? "keeps the values it was made with" : newWorld ? "is new: the pack's numbers, with the design's shares and sizes" : "existed before the record: the pack's own values")
                + "; " + draws + " draw(s) with " + entries + " entries recorded in " + file.getFileName() + (NOTES.isEmpty() ? "" : "; " + NOTES.size() + " note(s): " + NOTES);
    }
}
