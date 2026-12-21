package divine.patches.fixes.minecraft;

import divine.patches.DivinePatches;
import it.unimi.dsi.fastutil.longs.Long2BooleanFunction;
import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongPredicate;

/**
 * The game's tables of where structures stand, made safe for a structure search off the server thread
 * (minecraft_search_tables_lock; D-081, step 3; docs/systems/patches.md). Each level keeps them in its StructureCheck:
 * which chunks hold which structure starts (with how often a map search has pointed at each), and the remembered
 * predictions for chunks not made yet. They are plain hash maps, written by the server thread for every chunk that gets
 * its structure starts and read and written by every structure search. The game itself searches only on the server
 * thread; a mod that moves searches to a thread of its own (Async Locator; any background search) reads and writes them
 * at the same time, with nothing in between: a table can be corrupted, a search can die, or the server thread can
 * throw while it records a new chunk.
 * <p>
 * Here one lock per level guards every read and write of the tables, and nothing else (StructureCheckTablesMixin): the
 * slow parts of a search, the disk read and the prediction of a structure's spot (which runs the structure's own code
 * and other mods' hooks on it), run outside it (C-05). So the server thread waits at most for another thread's single
 * table operation, a few microseconds, never for a search. A lock around the whole check is what the 1.21 fork of Async
 * Locator did, and its servers froze until the watchdog stopped them: a search holding it waited on the server thread
 * for a chunk while the server thread waited on the lock. C-05 asks for no lock on a per-chunk path, and recording a new
 * chunk's starts is one: here a lock is the fix itself (the tables are the game's own maps, changed in place, which
 * no snapshot can replace without rewriting the class). With no search off the server thread nobody else takes it, and
 * a free lock costs tens of nanoseconds a chunk; it is held for one map operation at a time.
 * <p>
 * Counters (C-24): every time the lock is taken, the server thread or a search may find it held and wait; those waits
 * are counted and timed and said in the log when the server stops. With -Ddivine.patches.structureTablesWitness=true
 * (our test tools only), every table operation is also counted, and an operation that finds another thread inside the
 * level's tables at the same moment is counted as an overlap: with the lock on that can't happen (the count is taken
 * inside the lock), with it off it shows the race the lock removes (the test's negative control). The witness also makes
 * each visit 20 microseconds longer (enter), so the waits it counts are the witness's, not the lock's real cost.
 * Threads: the server thread, and any thread a search runs on.
 */
@Mod.EventBusSubscriber(modid = DivinePatches.MOD_ID)
public final class StructureTables {
    /** The test's witness (see above); off in a player's game, where these checks cost nothing. */
    static final boolean WITNESS = Boolean.getBoolean("divine.patches.structureTablesWitness");

    private static final LongAdder WAITS = new LongAdder();
    private static final LongAdder WAIT_NANOS = new LongAdder();
    private static final AtomicLong LONGEST_WAIT = new AtomicLong();
    private static final LongAdder OPERATIONS = new LongAdder();
    private static final LongAdder OVERLAPS = new LongAdder();
    /** The witness only: how deep this thread is in the tables now (0 outside), so a nested operation isn't counted as a second visitor. */
    private static final ThreadLocal<int[]> DEPTH = ThreadLocal.withInitial(() -> new int[1]);
    /** The witness only: how much longer each visit lasts. */
    private static final long WIDEN_NANOS = 20_000L;

    private StructureTables() { }

    /** Whether the fix is on (its switch, read at mod setup). */
    public static boolean on() {
        return DivinePatches.on(MinecraftFixes.SEARCH_TABLES_LOCK);
    }

    /** Takes a level's lock; a wait (another thread held it) is counted and timed. */
    public static void lock(ReentrantLock lock) {
        if (lock.tryLock()) return;
        long t0 = System.nanoTime();
        lock.lock();
        long waited = System.nanoTime() - t0;
        WAITS.increment();
        WAIT_NANOS.add(waited);
        LONGEST_WAIT.accumulateAndGet(waited, Math::max);
    }

    /**
     * The witness: a table operation begins on this thread (inside the lock when the fix is on). One nested in another on
     * the same thread (recording a chunk drops its predictions from each structure's map) is the same visit; another
     * thread inside the same level's tables at that moment is an overlap. Each visit then lasts a further 20 microseconds
     * (a busy wait), to widen the window two threads can meet in: on vanilla, one search and the server thread meet in a
     * table about once in a minute, too seldom for a short test to see the race the lock removes. Every exit in a finally.
     */
    public static void enter(AtomicInteger inside) {
        if (!WITNESS) return;
        OPERATIONS.increment();
        int[] depth = DEPTH.get();
        if (depth[0]++ > 0) return;
        if (inside.incrementAndGet() > 1) OVERLAPS.increment();
        long until = System.nanoTime() + WIDEN_NANOS;
        while (System.nanoTime() < until) Thread.onSpinWait();
    }

    /** The witness: the table operation ends. */
    public static void exit(AtomicInteger inside) {
        if (!WITNESS) return;
        if (--DEPTH.get()[0] == 0) inside.decrementAndGet();
    }

    /** The server has stopped: what the counters hold goes to the log, and they start again at zero for the next world (C-08). */
    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        String counted = reportAndReset();
        if (counted != null) DivinePatches.LOG.info("divine_patches: {} (minecraft_search_tables_lock)", counted);
    }

    /** What the counters hold; null when nothing was counted. Empties them. */
    static String reportAndReset() {
        long waits = WAITS.sumThenReset(), nanos = WAIT_NANOS.sumThenReset(), longest = LONGEST_WAIT.getAndSet(0);
        long ops = OPERATIONS.sumThenReset(), overlaps = OVERLAPS.sumThenReset();
        if (waits == 0 && ops == 0) return null;
        String s = String.format(java.util.Locale.ROOT, "%d wait(s) for the lock of the structure tables, %.3f ms in all, the longest %.3f ms",
                waits, nanos / 1e6, longest / 1e6);
        if (WITNESS) s += String.format(java.util.Locale.ROOT, "; witness: %d table operation(s), %d overlap(s) (%s)", ops, overlaps,
                on() ? "the lock on" : "the lock OFF");
        return s;
    }

    /**
     * A structure's remembered predictions (the inner maps of StructureCheck.featureChecks), under its level's lock. The
     * game asks computeIfAbsent(chunk, prediction) per spot a search checks and removes a chunk's entry once the chunk
     * has its real structure starts. Here the prediction runs outside the lock: the remembered answer is looked up under
     * it, the prediction made without it (it can take a millisecond, and runs the structure's own code and other mods'
     * hooks on it), and the answer stored under it again, unless another thread stored one first (the prediction is the
     * same for the same chunk, from the world's seed). Every other read and write the game makes of these maps
     * (remove, and what computeIfAbsent does inside) takes the lock.
     */
    static final class LockedChecks extends Long2BooleanOpenHashMap {
        private final ReentrantLock lock;
        private final AtomicInteger inside;

        LockedChecks(ReentrantLock lock, AtomicInteger inside) {
            this.lock = lock;
            this.inside = inside;
        }

        @Override
        public boolean computeIfAbsent(long key, Long2BooleanFunction predict) {
            Boolean known = remembered(key);
            if (known != null) return known;
            return remember(key, predict.get(key));   // the prediction, outside the lock
        }

        @Override
        public boolean computeIfAbsent(long key, LongPredicate predict) {
            Boolean known = remembered(key);
            if (known != null) return known;
            return remember(key, predict.test(key));  // the prediction, outside the lock
        }

        @Override
        public boolean get(long key) {
            lock(lock);
            try { enter(inside); try { return super.get(key); } finally { exit(inside); } }
            finally { lock.unlock(); }
        }

        @Override
        public boolean containsKey(long key) {
            lock(lock);
            try { enter(inside); try { return super.containsKey(key); } finally { exit(inside); } }
            finally { lock.unlock(); }
        }

        @Override
        public boolean put(long key, boolean value) {
            lock(lock);
            try { enter(inside); try { return super.put(key, value); } finally { exit(inside); } }
            finally { lock.unlock(); }
        }

        @Override
        public boolean remove(long key) {
            lock(lock);
            try { enter(inside); try { return super.remove(key); } finally { exit(inside); } }
            finally { lock.unlock(); }
        }

        /** The remembered answer, or null; under the lock. */
        private Boolean remembered(long key) {
            lock(lock);
            try {
                enter(inside);
                try { return super.containsKey(key) ? super.get(key) : null; } finally { exit(inside); }
            } finally { lock.unlock(); }
        }

        /** Stores the answer unless another thread stored one first, and gives back the one kept; under the lock. */
        private boolean remember(long key, boolean value) {
            lock(lock);
            try {
                enter(inside);
                try {
                    if (super.containsKey(key)) return super.get(key);
                    super.put(key, value);
                    return value;
                } finally { exit(inside); }
            } finally { lock.unlock(); }
        }
    }

    /** A new structure's predictions map for a level (what the game makes with new Long2BooleanOpenHashMap()). */
    public static Long2BooleanOpenHashMap lockedChecks(ReentrantLock lock, AtomicInteger inside) {
        return new LockedChecks(lock, inside);
    }
}
