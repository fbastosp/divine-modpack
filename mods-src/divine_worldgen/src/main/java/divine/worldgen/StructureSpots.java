package divine.worldgen;

import com.google.gson.JsonObject;
import divine.worldgen.mixin.StructurePlacementInvoker;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * The game's own question "is this chunk a spot for this structure set?" (StructurePlacement.isStructureChunk,
 * StructurePlacementMixin), answered with our structure rules for any code but the game's own structure step (D-047).
 *
 * The game's own step decides as before, one structure at a time (ChunkGeneratorMixin: each takes its spot or gives it
 * up, and a spot one gives up goes to the rest of its set). Any other code that asks, a mod building structures from
 * its own code at the game's spots (Chaos Persists) or a search (ModernFix's faster /locate), is told "no" where every
 * structure of the set is locked by a stage or has given the spot up, by the same draw: it finds what the game placed,
 * and builds nothing where the game placed nothing. No mod is named: any code asking the game this question is covered.
 * <p>
 * Threads: world generation threads and the server thread (searches); the note that the game's own step is running is
 * the thread's own, and the counters are safe for several threads.
 */
public final class StructureSpots {
    private StructureSpots() { }

    // ------------------------------------------------------------------ who is asking
    /** Set while the game's own structure step runs on this thread (ChunkGenerator.createStructures). */
    private static final ThreadLocal<boolean[]> GAME_STEP = ThreadLocal.withInitial(() -> new boolean[1]);

    public static void gameStepStarts() { GAME_STEP.get()[0] = true; }

    public static void gameStepEnds() { GAME_STEP.get()[0] = false; }

    // ------------------------------------------------------------------ the answer
    /**
     * For code other than the game's own structure step: true when the set's every structure is locked here or has given
     * this spot up (then the answer becomes "not a spot"). Asked only where the set's own grid says "a spot".
     */
    public static boolean refusedForOthers(ChunkGeneratorStructureState state, StructurePlacement placement, int x, int z) {
        if (GAME_STEP.get()[0] || !(Rates.hasStructureRules() || Rules.active())) return false;
        long t0 = System.nanoTime();
        try {
            List<Holder<StructureSet>> sets = setsOf(placement);
            ResourceKey<Level> dim = sets.isEmpty() ? null : dimensionOf(state);
            if (dim == null) return false;
            ChunkPos pos = new ChunkPos(x, z);
            long seed = state.getLevelSeed();
            boolean refused = true;
            outer:
            for (Holder<StructureSet> set : sets)
                for (StructureSet.StructureSelectionEntry e : set.value().structures())
                    if (!refusedHere(dim, e.structure(), seed, pos)) { refused = false; break outer; }
            if (!benching) {
                String key = dim.location() + "|" + sets.get(0).unwrapKey().map(k -> k.location().toString()).orElse("?");
                LongAdder[] c = BY_SET.computeIfAbsent(key, k -> new LongAdder[]{new LongAdder(), new LongAdder()});
                c[0].increment();
                if (refused) c[1].increment();
            }
            return refused;
        } finally {
            if (!benching) OTHER_NANOS.add(System.nanoTime() - t0);
        }
    }

    /** The structure is locked here, or gives this spot up: the checks the game's own step makes (ChunkGeneratorMixin). */
    private static boolean refusedHere(ResourceKey<Level> dim, Holder<Structure> h, long seed, ChunkPos pos) {
        Optional<ResourceKey<Structure>> key = h.unwrapKey();
        if (key.isPresent() && Rules.active() && Rules.blocked(Rules.Kind.STRUCTURE, dim, key.get().location(),
                () -> h.tags().map(t -> t.location().toString()).toList(), false)) return true;
        Rates.StructureRate r = Rates.structure(dim, h.value());
        return r != null && !Rates.available(r, seed, pos);
    }

    // ------------------------------------------------------------------ which set, which dimension
    /** A set's placement -> the sets using it (from the registry, once per server). */
    private static volatile Map<StructurePlacement, List<Holder<StructureSet>>> byPlacement;
    /** A structure state -> its generator (recorded when ChunkGenerator.createState makes it): the dimension it serves. */
    private static final Map<ChunkGeneratorStructureState, ChunkGenerator> STATES = new WeakHashMap<>();

    private static List<Holder<StructureSet>> setsOf(StructurePlacement p) {
        Map<StructurePlacement, List<Holder<StructureSet>>> m = byPlacement;
        if (m == null) {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server == null) return List.of();
            synchronized (StructureSpots.class) {
                m = byPlacement;
                if (m == null) {
                    m = new IdentityHashMap<>();
                    for (Holder.Reference<StructureSet> h : server.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).holders().toList())
                        m.computeIfAbsent(h.value().placement(), k -> new ArrayList<>()).add(h);
                    byPlacement = m;
                }
            }
        }
        List<Holder<StructureSet>> l = m.get(p);
        return l == null ? List.of() : l;
    }

    public static void stateMade(ChunkGeneratorStructureState state, ChunkGenerator generator) {
        synchronized (STATES) { STATES.put(state, generator); }
    }

    private static ResourceKey<Level> dimensionOf(ChunkGeneratorStructureState state) {
        ChunkGenerator g;
        synchronized (STATES) { g = STATES.get(state); }
        return g == null ? null : Dimensions.of(g);
    }

    /** A new server (world): its registries are its own. */
    static void newRun() {
        byPlacement = null;
        synchronized (STATES) { STATES.clear(); }
        resetCounters();
    }

    // ------------------------------------------------------------------ what it did, and what it costs
    private static volatile boolean benching;
    /** Test surveys only: every time the game's question is asked, by whom, and how often it was a spot. */
    private static final LongAdder ASKS = new LongAdder(), ASKS_BY_GAME = new LongAdder(), SPOTS = new LongAdder();
    private static final LongAdder OTHER_NANOS = new LongAdder();
    /** dimension|set -> {spots other code asked about, refused by our rules}: always counted (it is rare) */
    private static final Map<String, LongAdder[]> BY_SET = new ConcurrentHashMap<>();

    /** Whether every ask is counted now: in test surveys only, so play pays nothing for it. */
    public static boolean counting() { return Rates.recording && !benching; }

    public static void counted(boolean spot) {
        ASKS.increment();
        if (GAME_STEP.get()[0]) ASKS_BY_GAME.increment();
        if (spot) SPOTS.increment();
    }

    static void resetCounters() {
        ASKS.reset(); ASKS_BY_GAME.reset(); SPOTS.reset(); OTHER_NANOS.reset();
        BY_SET.clear();
    }

    /** For /divineworldgen rates: what other code asked since the world loaded (or the last survey); null when nothing did. */
    static String summary() {
        long asked = 0, refused = 0;
        for (LongAdder[] c : BY_SET.values()) { asked += c[0].sum(); refused += c[1].sum(); }
        return asked == 0 ? null : "structure spots other code asked the game about (a mod building its own structures, a search): "
                + (asked - refused) + " of " + asked + " kept";
    }

    /** For a survey: the counts, and the cost measured warmed up in this dimension. */
    static JsonObject json(ServerLevel level) {
        JsonObject o = new JsonObject();
        o.addProperty("asks", ASKS.sum());
        o.addProperty("asksByGame", ASKS_BY_GAME.sum());
        o.addProperty("spots", SPOTS.sum());
        long asked = 0, refused = 0;
        JsonObject bySet = new JsonObject();
        Map<String, long[]> sorted = new TreeMap<>();
        BY_SET.forEach((k, c) -> sorted.put(k, new long[]{c[0].sum(), c[1].sum()}));
        for (Map.Entry<String, long[]> e : sorted.entrySet()) {
            asked += e.getValue()[0]; refused += e.getValue()[1];
            JsonObject c = new JsonObject();
            c.addProperty("asked", e.getValue()[0]);
            c.addProperty("refused", e.getValue()[1]);
            bySet.add(e.getKey(), c);
        }
        o.addProperty("otherAsked", asked);
        o.addProperty("otherRefused", refused);
        o.addProperty("otherMs", OTHER_NANOS.sum() / 1e6);
        o.add("otherBySet", bySet);
        o.add("bench", bench(level));
        return o;
    }

    /**
     * Warmed up, on this dimension's grid-spread sets, in land far from anything generated: how long one answer takes
     * when the game's own step asks (our check steps aside), when other code asks (our check answers at the spots),
     * and the set's grid alone (what the game does before our check). The first minus the last is what our check
     * costs the game at most (it also holds the game's own frequency and exclusion checks).
     */
    static JsonObject bench(ServerLevel level) {
        JsonObject o = new JsonObject();
        ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
        List<StructurePlacement> ps = new ArrayList<>();
        for (Holder<StructureSet> h : state.possibleStructureSets())
            if (h.value().placement() instanceof RandomSpreadStructurePlacement p) ps.add(p);
        if (ps.isEmpty()) return o;
        final int side = 32, cx0 = 40_000, cz0 = -40_000;
        double[] ns = new double[3];
        long sink = 0;
        benching = true;
        try {
            for (int round = 0; round < 3; round++) { // the first round warms up
                for (int mode = 0; mode < 3; mode++) {
                    long n = 0, t0 = System.nanoTime();
                    if (mode == 0) gameStepStarts();
                    try {
                        for (StructurePlacement p : ps)
                            for (int i = 0; i < side; i++)
                                for (int j = 0; j < side; j++) {
                                    boolean b = mode == 2 ? ((StructurePlacementInvoker) p).divine$isPlacementChunk(state, cx0 + i, cz0 + j)
                                            : p.isStructureChunk(state, cx0 + i, cz0 + j);
                                    if (b) sink++;
                                    n++;
                                }
                    } finally {
                        if (mode == 0) gameStepEnds();
                    }
                    if (round > 0) ns[mode] += (System.nanoTime() - t0) / (double) n / 2;
                }
            }
        } finally {
            benching = false;
        }
        o.addProperty("sets", ps.size());
        o.addProperty("callsPerMeasure", (long) ps.size() * side * side);
        o.addProperty("nsPerAskByGame", ns[0]);
        o.addProperty("nsPerAskByOther", ns[1]);
        o.addProperty("nsGridAlone", ns[2]);
        o.addProperty("spotsSeen", sink);
        return o;
    }
}
