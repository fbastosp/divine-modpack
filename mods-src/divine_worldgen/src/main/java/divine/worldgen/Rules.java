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
 * now (stage)? Rules come from config/divine_worldgen.json. Answers are cached per (kind, dimension, id) and the
 * cache is dropped whenever the rules or the unlocked stages change. Called from world-generation worker
 * threads, so everything here is immutable snapshots plus concurrent maps.
 */
public final class Rules {
    public enum Kind { STRUCTURE, FEATURE, SPAWN }

    /** "iceandfire" (the whole mod), "iceandfire:silver_ore" (exact), "cataclysm:ignis*" (glob), "#minecraft:village" (tag). */
    record Matcher(String ns, String exact, Pattern glob, String tag) {
        static Matcher parse(String s) {
            s = s.trim();
            if (s.startsWith("#")) return new Matcher(null, null, null, s.substring(1));
            if (s.contains("*")) return new Matcher(null, null, Pattern.compile(Pattern.quote(s).replace("*", "\\E.*\\Q")), null);
            if (s.contains(":")) return new Matcher(null, s, null, null);
            return new Matcher(s, null, null, null);
        }

        boolean matches(ResourceLocation id, Supplier<Collection<String>> tags) {
            if (ns != null) return ns.equals(id.getNamespace());
            if (exact != null) return exact.equals(id.toString());
            if (glob != null) return glob.matcher(id.toString()).matches();
            return tags.get().contains(tag);
        }
    }

    record Lock(String stage, List<Matcher> match, Set<Kind> kinds) { }

    record DimFilter(boolean whitelist, List<Matcher> match, Set<Kind> kinds) { }

    record Config(List<Lock> locks, Map<String, DimFilter> dimensions) {
        boolean empty() { return locks.isEmpty() && dimensions.isEmpty(); }
    }

    private static volatile Config config = new Config(List.of(), Map.of());
    private static volatile Set<String> unlocked = Set.of();
    @SuppressWarnings("unchecked")
    private static final Map<String, Map<ResourceLocation, Boolean>>[] CACHE = new Map[]{new ConcurrentHashMap<>(), new ConcurrentHashMap<>(), new ConcurrentHashMap<>()};

    // statistics, for the survey's overhead measurement
    static final LongAdder[] CHECKS = {new LongAdder(), new LongAdder(), new LongAdder()};
    static final LongAdder[] BLOCKED = {new LongAdder(), new LongAdder(), new LongAdder()};
    static final LongAdder NANOS = new LongAdder();

    private Rules() { }

    public static boolean active() { return !config.empty(); }

    /** True when this thing must not generate or spawn. {@code dim} may be null when unknown (then only stage locks apply). */
    public static boolean blocked(Kind kind, ResourceKey<Level> dim, ResourceLocation id, Supplier<Collection<String>> tags) {
        Config cfg = config;
        if (cfg.empty() || id == null) return false;
        long t0 = System.nanoTime();
        String dimKey = dim == null ? "" : dim.location().toString();
        Map<ResourceLocation, Boolean> cache = CACHE[kind.ordinal()].computeIfAbsent(dimKey, k -> new ConcurrentHashMap<>());
        Boolean b = cache.get(id);
        if (b == null) {
            b = compute(cfg, unlocked, kind, dimKey, id, tags);
            cache.put(id, b);
        }
        NANOS.add(System.nanoTime() - t0);
        CHECKS[kind.ordinal()].increment();
        if (b) {
            BLOCKED[kind.ordinal()].increment();
            BLOCKED_IDS[kind.ordinal()].computeIfAbsent(id, k -> new LongAdder()).increment();
        }
        return b;
    }

    /** What was refused, by id, since the last reset (the survey reports it). */
    @SuppressWarnings("unchecked")
    static final Map<ResourceLocation, LongAdder>[] BLOCKED_IDS = new Map[]{new ConcurrentHashMap<>(), new ConcurrentHashMap<>(), new ConcurrentHashMap<>()};

    static void resetBlockedIds() { for (Map<ResourceLocation, LongAdder> m : BLOCKED_IDS) m.clear(); }

    private static boolean compute(Config cfg, Set<String> open, Kind kind, String dim, ResourceLocation id, Supplier<Collection<String>> tags) {
        for (Lock l : cfg.locks()) {
            if (!l.kinds().contains(kind) || open.contains(l.stage())) continue;
            for (Matcher m : l.match()) if (m.matches(id, tags)) return true;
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
    }

    public static Set<String> unlocked() { return unlocked; }

    static void clearCache() { for (Map<String, Map<ResourceLocation, Boolean>> m : CACHE) m.clear(); }

    /** Loads the config file, creating a commented default when missing. Returns a one-line summary. */
    public static String load(Path file) {
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, DEFAULT, StandardCharsets.UTF_8);
            }
            JsonObject root;
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { root = JsonParser.parseReader(r).getAsJsonObject(); }
            List<Lock> locks = new ArrayList<>();
            if (root.has("locks")) for (JsonElement e : root.getAsJsonArray("locks")) {
                JsonObject o = e.getAsJsonObject();
                locks.add(new Lock(o.get("stage").getAsString(), matchers(o.getAsJsonArray("match")), kinds(o)));
            }
            Map<String, DimFilter> dims = new HashMap<>();
            if (root.has("dimensions")) for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("dimensions").entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                boolean white = o.has("mode") && o.get("mode").getAsString().equalsIgnoreCase("whitelist");
                dims.put(e.getKey(), new DimFilter(white, matchers(o.getAsJsonArray("match")), kinds(o)));
            }
            config = new Config(List.copyOf(locks), Map.copyOf(dims));
            clearCache();
            return locks.size() + " lock(s), " + dims.size() + " dimension filter(s)";
        } catch (Exception ex) {
            DivineWorldgen.LOG.error("divine_worldgen: could not read {}; keeping the previous rules", file, ex);
            return "error: " + ex.getMessage() + " (previous rules kept)";
        }
    }

    private static List<Matcher> matchers(JsonArray arr) {
        List<Matcher> out = new ArrayList<>();
        if (arr != null) for (JsonElement e : arr) out.add(Matcher.parse(e.getAsString()));
        return List.copyOf(out);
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
                "Divine Worldgen. Locked content is skipped while land generates; land generated after the unlock gets it.",
                "match: \\"iceandfire\\" = the whole mod, \\"iceandfire:silver_ore\\" = one id, \\"cataclysm:ignis*\\" = a glob, \\"#minecraft:village\\" = a tag.",
                "kinds: any of structure, feature (ores, trees, plants, decorations), spawn (natural spawns). Default: all three.",
                "dimensions: per dimension, mode whitelist (only these mods, plus vanilla) or blacklist (everything except these).",
                "Reload in game: /divineworldgen reload"
              ],
              "locks": [],
              "dimensions": {}
            }
            """;
}
