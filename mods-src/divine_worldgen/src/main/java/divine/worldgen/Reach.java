package divine.worldgen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * The reach: how far a search looks for a structure or a biome (D-083; docs/systems/worldgen.md, section 15). Every
 * finder has a limit of its own (the game's maps and /locate walk 100 or 50 rings of a structure's grid, a compass mod
 * its own radius), so an encounter the progression requires can be out of reach by plain bad luck. The design file
 * says, for a structure or a biome (an id, a pattern, a #tag or a whole mod; the most precise rule wins), a distance in
 * blocks or "unlimited"; what it doesn't name keeps each finder's own limit.
 * <p>
 * Only searches off the server thread follow it (a map's search on a search mod's thread, a compass's on ours): a long
 * search on the server thread would freeze the game, so there every finder keeps its own limit. And every search whose
 * reach the design sets ends after a time (10 minutes unless the design says otherwise), answering "not found", logged:
 * without it a structure that can exist but stands nowhere near would be searched for across the whole world.
 * <p>
 * This class holds the design's values and answers three questions: the reach of a structure, of a biome, and, for the
 * game's own search (ChunkGeneratorMixin), how many rings a search may walk and whether its time is up (a search's own
 * note on its thread, opened and closed by one wrapper: C-06). The compass mods' own searches ask from their folders
 * (compat/explorerscompass, compat/naturescompass). Settings: "reach" in divine_worldgen.json, read with the rest
 * (Rules.load); a snapshot replaced whole (C-04). Threads: any (searches run on several).
 */
public final class Reach {
    /** No value in the design: the finder's own limit. */
    public static final int OWN = 0;
    /** No limit: the search ends when it finds, or at the safety stop. */
    public static final int UNLIMITED = Integer.MAX_VALUE;
    private static final long DEFAULT_STOP_SECONDS = 600;

    /** One rule: what it names, and its reach in blocks (UNLIMITED: no limit). */
    record Rule(String text, Rules.Matcher target, int blocks, int order) {
        boolean before(Rule other) {
            return target.rank() != other.target.rank() ? target.rank() > other.target.rank() : order > other.order;
        }
    }

    /** The design's values, as read. */
    record State(List<Rule> structures, List<Rule> biomes, long stopNanos) {
        static final State EMPTY = new State(List.of(), List.of(), TimeUnit.SECONDS.toNanos(DEFAULT_STOP_SECONDS));
    }

    private static volatile State state = State.EMPTY;

    private Reach() { }

    // ------------------------------------------------------------------ the settings

    /** Reads "reach" (none: every finder keeps its own limits). Returns a summary for the log. Called by Rules.load. */
    static String load(JsonObject root) {
        List<String> problems = new ArrayList<>();
        JsonObject reach = root != null && root.has("reach") && root.get("reach").isJsonObject() ? root.getAsJsonObject("reach") : null;
        if (reach == null) {
            state = State.EMPTY;
            return "no reach set for searches";
        }
        List<Rule> structures = rules(reach.get("structures"), "reach.structures", problems);
        List<Rule> biomes = rules(reach.get("biomes"), "reach.biomes", problems);
        long seconds = DEFAULT_STOP_SECONDS;
        if (reach.has("stop_after_seconds")) {
            try {
                seconds = reach.get("stop_after_seconds").getAsLong();
                if (seconds < 1) { problems.add("reach.stop_after_seconds must be 1 or more, got " + seconds + "; " + DEFAULT_STOP_SECONDS + " is used"); seconds = DEFAULT_STOP_SECONDS; }
            } catch (RuntimeException ex) {
                problems.add("reach.stop_after_seconds is not a number; " + DEFAULT_STOP_SECONDS + " is used");
            }
        }
        state = new State(structures, biomes, TimeUnit.SECONDS.toNanos(seconds));
        for (String p : problems) DivineWorldgen.LOG.warn("divine_worldgen: {}", p);
        return "reach of searches set for " + structures.size() + " structure rule(s) and " + biomes.size() + " biome rule(s), a search whose reach is set ends after " + seconds + " s"
                + (problems.isEmpty() ? "" : "; " + problems.size() + " value(s) not read (in the log)");
    }

    static List<Rule> rules(JsonElement e, String where, List<String> problems) {
        List<Rule> out = new ArrayList<>();
        if (e == null || !e.isJsonArray()) return List.of();
        JsonArray arr = e.getAsJsonArray();
        int order = 0;
        for (JsonElement r : arr) {
            order++;
            try {
                JsonObject o = r.getAsJsonObject();
                String match = o.get("match").getAsString();
                JsonElement v = o.get("blocks");
                int blocks = v.getAsJsonPrimitive().isString() ? ("unlimited".equalsIgnoreCase(v.getAsString()) ? UNLIMITED : Integer.parseInt(v.getAsString())) : v.getAsInt();
                if (blocks < 0) blocks = UNLIMITED; // -1: no limit, as the generator writes it
                if (blocks == 0) { problems.add(where + "." + match + ": a reach is a distance in blocks above 0, or \"unlimited\"; left out"); continue; }
                out.add(new Rule(match, Rules.Matcher.parse(match), blocks, order));
            } catch (RuntimeException ex) {
                problems.add(where + ": a rule needs \"match\" and \"blocks\" (a number, or \"unlimited\"): " + r);
            }
        }
        return List.copyOf(out);
    }

    // ------------------------------------------------------------------ the three answers

    /** Whether the design sets any reach at all (the cheap question before any other). */
    public static boolean any() {
        State s = state;
        return !s.structures.isEmpty() || !s.biomes.isEmpty();
    }

    /** A structure's reach: OWN, a distance in blocks, or UNLIMITED. */
    public static int ofStructure(Holder<Structure> structure) {
        return of(state.structures, structure);
    }

    /** A biome's reach: OWN, a distance in blocks, or UNLIMITED. */
    public static int ofBiome(Holder<Biome> biome) {
        return of(state.biomes, biome);
    }

    /** How long a search whose reach is set may run, in nanoseconds. */
    public static long stopNanos() {
        return state.stopNanos;
    }

    private static <T> int of(List<Rule> rules, Holder<T> thing) {
        if (rules.isEmpty()) return OWN;
        ResourceLocation id = thing.unwrapKey().map(ResourceKey::location).orElse(null);
        if (id == null) return OWN;
        return pick(rules, id, () -> thing.tags().map(t -> t.location().toString()).toList());
    }

    /** The reach the rules give a thing: the most precise rule that names it (the later of two as precise), or OWN. */
    static int pick(List<Rule> rules, ResourceLocation id, java.util.function.Supplier<java.util.Collection<String>> tags) {
        Rule best = null;
        for (Rule r : rules) {
            if ((best == null || r.before(best)) && r.target.matches(id, tags)) best = r;
        }
        return best == null ? OWN : best.blocks;
    }

    /** The rings of a grid that cover a distance: each ring is one spacing of the grid (in chunks) farther out. */
    static long rings(int blocks, int spacingChunks) {
        long ring = 16L * Math.max(1, spacingChunks);
        return (blocks + ring - 1) / ring;
    }

    // ------------------------------------------------------------------ the game's own search

    /** A search of the game's whose reach the design sets: how many rings it may walk, and when its time is up. */
    public static final class Search {
        private final int rings;
        private final long started = System.nanoTime(), stopNanos;
        private final String what;

        private Search(int rings, long stopNanos, String what) {
            this.rings = rings;
            this.stopNanos = stopNanos;
            this.what = what;
        }

        /** The rings of a grid this search may walk, in place of the caller's own number. */
        public int rings() { return rings; }
    }

    /** Thrown at a search's next spot once its time is up; the wrapper around the search answers "not found" (null). */
    public static final class TimeUp extends RuntimeException {
        TimeUp() { super("a search whose reach the design sets ran out of time (divine_worldgen, Reach)", null, false, false); }
    }

    /** The search this thread is in, if the design sets its reach. */
    private static final ThreadLocal<Search> CURRENT = new ThreadLocal<>();

    /**
     * The game's search begins (ChunkGenerator.findNearestMapStructure): its own note when it runs off the server thread
     * and the design sets a reach for something it searches for (what can't exist right now aside, Searches); null
     * otherwise: the caller's own limit stands. The caller must end() what begin() gives, in a finally (C-06).
     * <p>
     * A grid is walked ring by ring around the start, each ring one spacing of the grid farther: a distance becomes the
     * rings that cover it, by each grid's own spacing (a placement of a kind we can't read the spacing of counts as the
     * finest grid, a chunk, so it is never searched less far than asked). Structures searched together share the
     * farthest reach among them; one with no reach set counts for the caller's own rings.
     */
    public static Search begin(ServerLevel level, HolderSet<Structure> structures, BlockPos from, int ownRings) {
        if (structures == null || !any() || level.getServer().isSameThread() || CURRENT.get() != null) return null;
        ResourceKey<Level> dim = level.dimension();
        var placements = level.getChunkSource().getGeneratorState();
        boolean set = false;
        long rings = 0;
        for (Holder<Structure> h : structures) {
            if (Searches.leaveOut(dim, h)) continue;
            int reach = ofStructure(h);
            if (reach == OWN) { rings = Math.max(rings, ownRings); continue; }
            set = true;
            if (reach == UNLIMITED) { rings = Integer.MAX_VALUE; continue; }
            for (StructurePlacement p : placements.getPlacementsForStructure(h)) {
                if (p instanceof ConcentricRingsStructurePlacement) continue; // every one of its spots is looked at, whatever the number
                rings = Math.max(rings, rings(reach, p instanceof RandomSpreadStructurePlacement grid ? grid.spacing() : 1));
            }
        }
        if (!set) return null;
        Search search = new Search((int) Math.min(rings, Integer.MAX_VALUE - 1), state.stopNanos,
                structures.unwrapKey().map(k -> "#" + k.location()).orElseGet(() -> structures.stream().map(h -> h.unwrapKey().map(k -> k.location().toString()).orElse("?")).limit(3).toList().toString())
                        + " from " + from.getX() + " " + from.getZ() + " in " + dim.location());
        CURRENT.set(search);
        return search;
    }

    /** The search ends, however it ends. */
    public static void end(Search search) {
        if (CURRENT.get() == search) CURRENT.remove();
    }

    /** At each spot a search checks (StructureCheck.checkStart): a search whose reach is set stops here once its time is up. */
    public static void checkTime() {
        Search s = CURRENT.get();
        if (s != null && System.nanoTime() - s.started > s.stopNanos) throw new TimeUp();
    }

    /** Said when a search's time was up: it answered "not found". */
    public static void timeWasUp(Search s) {
        DivineWorldgen.LOG.info(String.format(Locale.ROOT, "divine_worldgen: the search for %s ended after %.0f s without finding it (the safety stop of a search whose reach the design sets): \"not found\"",
                s.what, (System.nanoTime() - s.started) / 1e9));
    }

    /** For a compass mod's own search (its folder): whether a search begun at this time (System.nanoTime) has run out of time. */
    public static boolean timeUp(long startedNanos) {
        return System.nanoTime() - startedNanos > state.stopNanos;
    }
}
