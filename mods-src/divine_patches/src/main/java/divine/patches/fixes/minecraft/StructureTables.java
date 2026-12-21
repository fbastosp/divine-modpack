package divine.patches.fixes.minecraft;

import divine.patches.DivinePatches;
import divine.patches.testing.TablesWitness;
import it.unimi.dsi.fastutil.longs.Long2BooleanFunction;
import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;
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
 * are counted and timed and said in the log when the server stops. In our tests a witness also counts every table
 * operation and the overlaps of two threads inside a level's tables (testing/TablesWitness, called inside the lock).
 * Threads: the server thread, and any thread a search runs on.
 */
@Mod.EventBusSubscriber(modid = DivinePatches.MOD_ID)
public final class StructureTables {
    private static final LongAdder WAITS = new LongAdder();
    private static final LongAdder WAIT_NANOS = new LongAdder();
    private static final AtomicLong LONGEST_WAIT = new AtomicLong();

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

    /** The server has stopped: what the counters hold goes to the log, and they start again at zero for the next world (C-08). */
    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        String counted = reportAndReset();
        if (counted != null) DivinePatches.LOG.info("divine_patches: {} (minecraft_search_tables_lock)", counted);
    }

    /** What the counters hold, with the witness's when it is on; null when nothing was counted. Empties them. */
    static String reportAndReset() {
        long waits = WAITS.sumThenReset();
        long nanos = WAIT_NANOS.sumThenReset();
        long longest = LONGEST_WAIT.getAndSet(0);
        String witness = TablesWitness.reportAndReset(on());
        if (waits == 0 && witness == null) return null;
        String s = String.format(Locale.ROOT, "%d wait(s) for the lock of the structure tables, %.3f ms in all, the longest %.3f ms",
                waits, nanos / 1e6, longest / 1e6);
        return witness == null ? s : s + "; " + witness;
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
            try { TablesWitness.enter(inside); try { return super.get(key); } finally { TablesWitness.exit(inside); } }
            finally { lock.unlock(); }
        }

        @Override
        public boolean containsKey(long key) {
            lock(lock);
            try { TablesWitness.enter(inside); try { return super.containsKey(key); } finally { TablesWitness.exit(inside); } }
            finally { lock.unlock(); }
        }

        @Override
        public boolean put(long key, boolean value) {
            lock(lock);
            try { TablesWitness.enter(inside); try { return super.put(key, value); } finally { TablesWitness.exit(inside); } }
            finally { lock.unlock(); }
        }

        @Override
        public boolean remove(long key) {
            lock(lock);
            try { TablesWitness.enter(inside); try { return super.remove(key); } finally { TablesWitness.exit(inside); } }
            finally { lock.unlock(); }
        }

        /** The remembered answer, or null; under the lock. */
        private Boolean remembered(long key) {
            lock(lock);
            try {
                TablesWitness.enter(inside);
                try { return super.containsKey(key) ? super.get(key) : null; } finally { TablesWitness.exit(inside); }
            } finally { lock.unlock(); }
        }

        /** Stores the answer unless another thread stored one first, and gives back the one kept; under the lock. */
        private boolean remember(long key, boolean value) {
            lock(lock);
            try {
                TablesWitness.enter(inside);
                try {
                    if (super.containsKey(key)) return super.get(key);
                    super.put(key, value);
                    return value;
                } finally { TablesWitness.exit(inside); }
            } finally { lock.unlock(); }
        }
    }

    /** A new structure's predictions map for a level (what the game makes with new Long2BooleanOpenHashMap()). */
    public static Long2BooleanOpenHashMap lockedChecks(ReentrantLock lock, AtomicInteger inside) {
        return new LockedChecks(lock, inside);
    }
}
