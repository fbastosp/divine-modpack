package divine.worldgen;

import java.util.Map;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * The notes "this thread is now doing X", counted (C-06; the code audit's finding W-1). Many hooks open such a note
 * when a method starts and close it when the method ends; a note whose end never ran stays on its thread for the whole
 * session. Each such place counts its starts and its ends here, so a test can see whether an end was ever skipped
 * (the method threw, or another mod's hook left it in between): /divineworldgen pairs, read while nothing generates.
 * The per-thread stacks report their own depth too (ModScope, WorkingFor). docs/systems/worldgen.md, section 17.
 * <p>
 * Any thread: the counters are LongAdders, and a pair is made once, when its class loads. Names no mod: a folder in
 * compat/ makes its own pairs.
 */
public final class Pairs {
    /** One kind of note: how many times it was opened and closed, on all threads together. */
    public static final class Pair {
        final String name;
        final LongAdder started = new LongAdder(), ended = new LongAdder();

        Pair(String name) { this.name = name; }

        public void start() { started.increment(); }

        public void end() { ended.increment(); }
    }

    private static final Map<String, Pair> PAIRS = new ConcurrentHashMap<>();

    public static final Pair STRUCTURE = of("structure placed (tryGenerateStructure)");
    public static final Pair DECORATION = of("chunk decorated (applyBiomeDecoration)");
    public static final Pair STATE = of("structure state made (createState)");
    public static final Pair STATE_SPOTS = of("structure spots worked out (ensureStructuresGenerated)");
    public static final Pair GAME_STEP = of("structure step (createStructures)");
    public static final Pair FEATURE = of("feature placed (ConfiguredFeature.place)");
    public static final Pair CHUNK_MOBS = of("animals placed with new land (spawnMobsForChunkGeneration)");
    public static final Pair SPAWN_RULES = of("spawn rules asked (checkSpawnRules)");
    public static final Pair LEVEL_TICK = of("level tick (ServerLevel.tick)");
    public static final Pair COMMAND = of("command (performCommand)");
    public static final Pair TRIP = of("trip to another dimension (changeDimension)");
    public static final Pair HAND = of("item used (useItem, useItemOn)");

    private Pairs() { }

    /** The pair of this name, made on first use. */
    public static Pair of(String name) { return PAIRS.computeIfAbsent(name, Pair::new); }

    /**
     * For /divineworldgen pairs. {@code inCommand}: the answer is worked out inside a command, whose own start is
     * counted and whose end hasn't run yet, so one open command is left out of the judgement.
     */
    static String summary(boolean inCommand) {
        StringJoiner all = new StringJoiner(", "), off = new StringJoiner(", ");
        for (Pair p : new TreeMap<>(PAIRS).values()) {
            long started = p.started.sum(), ended = p.ended.sum();
            if (started == 0 && ended == 0) continue;
            all.add(p.name + " " + started + "/" + ended);
            long open = started - ended - (inCommand && p == COMMAND ? 1 : 0);
            if (open != 0) off.add(p.name + " " + (open > 0 ? "+" : "") + open);
        }
        return "paired hooks, starts/ends: " + (all.length() == 0 ? "none ran" : all) + "; unbalanced pairs: " + (off.length() == 0 ? "none" : off)
                + "; " + ModScope.framesSummary() + "; " + WorkingFor.stacksSummary();
    }
}
