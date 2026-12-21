package divine.patches.testing;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

/**
 * The test's witness of the game's structure tables (the minecraft_search_tables_lock fix, fixes/minecraft/StructureTables):
 * test-only code, in a package of its own (C-39). On only with -Ddivine.patches.structureTablesWitness=true, which our
 * test tools set (tools\background-search-test.ps1); off in a player's game, where each call returns at once.
 * <p>
 * Every table operation is counted, and an operation that finds another thread inside the same level's tables at that
 * moment is counted as an overlap: with the lock on that can't happen (the count is taken inside the lock), with it off
 * it shows the race the lock removes (the test's negative control). Each visit is also made 20 microseconds longer, to
 * widen the window two threads can meet in: on vanilla, one search and the server thread meet in a table about once in a
 * minute, too seldom for a short test to see the race. So the waits for the lock counted in a test are the witness's,
 * not the lock's real cost.
 * Threads: any thread that enters the tables (the server thread, a search's own); the counts are thread-safe.
 */
public final class TablesWitness {
    /** On for our test tools only. */
    public static final boolean ON = Boolean.getBoolean("divine.patches.structureTablesWitness");

    private static final LongAdder OPERATIONS = new LongAdder();
    private static final LongAdder OVERLAPS = new LongAdder();
    /** How deep this thread is in the tables now (0 outside), so a nested operation isn't counted as a second visitor. */
    private static final ThreadLocal<int[]> DEPTH = ThreadLocal.withInitial(() -> new int[1]);
    /** How much longer each visit lasts. */
    private static final long WIDEN_NANOS = 20_000L;

    private TablesWitness() { }

    /**
     * A table operation begins on this thread (inside the lock when the fix is on). One nested in another on the same
     * thread (recording a chunk drops its predictions from each structure's map) is the same visit; another thread inside
     * the same level's tables at that moment ({@code inside}, the level's count) is an overlap. Each exit in a finally.
     */
    public static void enter(AtomicInteger inside) {
        if (!ON) return;
        OPERATIONS.increment();
        int[] depth = DEPTH.get();
        if (depth[0]++ > 0) return;
        if (inside.incrementAndGet() > 1) OVERLAPS.increment();
        long until = System.nanoTime() + WIDEN_NANOS;
        while (System.nanoTime() < until) Thread.onSpinWait();
    }

    /** The table operation ends. */
    public static void exit(AtomicInteger inside) {
        if (!ON) return;
        if (--DEPTH.get()[0] == 0) inside.decrementAndGet();
    }

    /**
     * What the witness counted since the last call, for the log when the server stops ({@code lockOn}: whether the fix was
     * on); null when the witness is off or counted nothing. The counts start again at zero for the next world (C-08).
     */
    public static String reportAndReset(boolean lockOn) {
        long ops = OPERATIONS.sumThenReset();
        long overlaps = OVERLAPS.sumThenReset();
        if (!ON || ops == 0) return null;
        return String.format(Locale.ROOT, "witness: %d table operation(s), %d overlap(s) (%s)", ops, overlaps, lockOn ? "the lock on" : "the lock OFF");
    }
}
