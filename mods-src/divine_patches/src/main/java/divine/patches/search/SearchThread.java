package divine.patches.search;

import divine.patches.DivinePatches;
import divine.patches.fixes.minecraft.SearchesOffThread;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.WorldWorkerManager;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.BooleanSupplier;

/**
 * Threads of our own for the searches other mods run in slices on the server thread (D-083; docs/systems/patches.md).
 * A mod can search through Forge's world workers: its worker's doWork() is called over and over at the end of every
 * server tick, for what is left of the tick's 50 ms and for 10 ms at the least. A search then takes all the server's
 * spare time for as long as it runs, makes every tick longer when the game is already busy, and one step that needs
 * land made (a structure's start at a likely spot) holds the tick until that land exists. Explorer's Compass and
 * Nature's Compass search so.
 * <p>
 * Here such a worker runs on a thread of ours instead: the same loop the game runs for it (doWork() until hasWork()
 * says no), in one go, off the server thread. This class names no mod: a mod's folder (fixes/MOD) hands its worker
 * over where the mod would hand it to Forge (start), says when the mod itself stops it (cancel), and sends what the
 * worker writes into the game (the compass's item: found, not found, how far it has looked) back to the server thread
 * (onServerThread). What must hold for a worker run here: everything it reads is safe to read off the server thread
 * (the game's own structure check with minecraft_search_tables_lock, the biome source as world generation reads it),
 * and everything it writes goes through onServerThread; the folder that hands it over vouches for that.
 * <p>
 * A search ends when its worker has no more work, when the mod stops it, when what it searches for is no longer wanted
 * (its compass let go, its player gone from the server: asked once a second on the server thread), or when its server stops (looked
 * at before every step; a step waiting for land is ended by minecraft_search_stops_with_server). After any of the last
 * three nothing more is written. A search that throws is logged with its cause and told to the folder (failed), which
 * answers as the mod does when it finds nothing.
 * <p>
 * Two threads at most, daemon threads, made when the first search of a server asks and gone a minute after the last
 * (C-26): a structure search and a biome search can run side by side; up to 32 more wait their turn, and one beyond
 * that is left to the mod's own way. Nothing outlives the server
 * (C-08). Threads: start, cancel and the events on the server thread; the worker's loop on a search thread;
 * onServerThread from either.
 */
@Mod.EventBusSubscriber(modid = DivinePatches.MOD_ID)
public final class SearchThread {
    private static final int THREADS = 2;
    /** How many searches may wait for a thread; one more is left to the mod's own way (each compass searches one thing at a time, so only stopped ones pile up). */
    private static final int WAITING = 32;
    /** The searches handed over and not yet ended, by their worker. */
    private static final Map<WorldWorkerManager.IWorker, Run> RUNS = new ConcurrentHashMap<>();
    /** The search this thread is running, on a search thread. */
    private static final ThreadLocal<Run> CURRENT = new ThreadLocal<>();
    private static final AtomicInteger THREAD_NUMBER = new AtomicInteger();
    private static final Object POOL_LOCK = new Object();
    private static ExecutorService pool;
    private static MinecraftServer poolServer;
    // what the searches cost, said when the server stops (C-24)
    private static final LongAdder SEARCHES = new LongAdder();
    private static final LongAdder NANOS = new LongAdder();
    private static final AtomicLong LONGEST = new AtomicLong();

    private SearchThread() { }

    /** One search: its worker, and what ends it. */
    private static final class Run implements Runnable {
        final MinecraftServer server;
        final WorldWorkerManager.IWorker worker;
        final String what;
        final BooleanSupplier stillWanted;
        final Runnable failed;
        /** Set by the mod's own stop, by "no longer wanted" or by nothing: read before every step and before every write. */
        volatile boolean cancelled;
        /** The worker's loop is over; the search stays listed until the server thread has run what it handed over. */
        volatile boolean ended;

        Run(MinecraftServer server, WorldWorkerManager.IWorker worker, String what, BooleanSupplier stillWanted, Runnable failed) {
            this.server = server;
            this.worker = worker;
            this.what = what;
            this.stillWanted = stillWanted;
            this.failed = failed;
        }

        /** The worker's loop, as Forge's world workers run it for one worker, without the wait for the next tick. A search thread. */
        @Override
        public void run() {
            CURRENT.set(this);
            boolean listed = SearchesOffThread.started(server);
            long t0 = System.nanoTime();
            try {
                do {
                    if (cancelled || !server.isRunning()) return;
                    worker.doWork();
                } while (worker.hasWork());
            } catch (SearchesOffThread.Stopped stopped) {
                // its server is stopping: the search ends here, without an answer
            } catch (RuntimeException | LinkageError error) {
                DivinePatches.LOG.error("divine_patches: {} failed on its search thread; it answers as when nothing is found", what, error);
                handOver(failed);
            } finally {
                if (listed) SearchesOffThread.ended();
                CURRENT.remove();
                ended = true;
                unlistAfterItsWrites();
                long nanos = System.nanoTime() - t0;
                SEARCHES.increment();
                NANOS.add(nanos);
                LONGEST.accumulateAndGet(nanos, Math::max);
            }
        }

        /**
         * The search leaves the list only once the server thread has run what it handed over (the server thread runs
         * what it is handed in order, so this comes after the search's last write). Until then the mod's own stop
         * still finds it (cancel): a write still waiting when the mod stops the search, because the player began
         * another, is dropped. Run late it would act on the new search (the compass's "nothing found" starts its
         * list's next worker). A server no longer running writes nothing (handOver), so there it leaves at once.
         */
        private void unlistAfterItsWrites() {
            if (server.isRunning()) {
                try {
                    server.execute(() -> RUNS.remove(worker, this));
                    return;
                } catch (RuntimeException refused) {
                    // the server no longer takes tasks: below
                }
            }
            RUNS.remove(worker, this);
        }

        /**
         * Something the worker writes into the game, sent to the server thread. Nothing is written once the search was
         * stopped or its server stops; a server that has stopped runs what it is handed at once, on the thread that
         * hands it (MinecraftServer.scheduleExecutables), so the write looks again where it runs.
         */
        void handOver(Runnable write) {
            if (cancelled || !server.isRunning()) return;
            server.execute(() -> {
                if (cancelled || !server.isSameThread()) return;
                try {
                    write.run();
                } catch (RuntimeException | LinkageError error) {
                    DivinePatches.LOG.error("divine_patches: {} could not write its result into the game", what, error);
                }
            });
        }
    }

    /**
     * A mod's worker is handed over, where the mod would give it to Forge's world workers: it runs on a search thread.
     * False when it can't be taken (the server is stopping): the caller then leaves it to the mod's own way.
     *
     * @param what        the search, for the log ("Explorer's Compass")
     * @param stillWanted asked once a second on the server thread; false ends the search (its compass let go)
     * @param failed      run on the server thread when the search threw: the mod's own "nothing found"
     */
    public static boolean start(MinecraftServer server, WorldWorkerManager.IWorker worker, String what, BooleanSupplier stillWanted, Runnable failed) {
        if (!server.isRunning() || !server.isSameThread()) return false;
        Run run = new Run(server, worker, what, stillWanted, failed);
        RUNS.put(worker, run);
        try {
            pool(server).execute(run);
            return true;
        } catch (RejectedExecutionException full) {
            RUNS.remove(worker, run);
            return false;
        }
    }

    /** The mod stops a worker itself (another search begun, the player's own stop): its search ends before its next step, and writes nothing more. */
    public static void cancel(WorldWorkerManager.IWorker worker) {
        Run run = RUNS.get(worker);
        if (run != null) run.cancelled = true;
    }

    /**
     * Something a worker writes into the game: on a search thread it is sent to the server thread (and dropped once the
     * search was stopped); anywhere else (the mod searching its own way, on the server thread) it runs at once.
     */
    public static void onServerThread(Runnable write) {
        Run run = CURRENT.get();
        if (run == null) write.run();
        else run.handOver(write);
    }

    /**
     * Whether a search's player is still in the game, for a folder's "still wanted": false once they have left the
     * server. A player who died is still here (their items, a compass among them, come back with them or lie where
     * they fell, and the mod's own search goes on for them).
     */
    public static boolean stillHere(Player player) {
        return !(player instanceof ServerPlayer online) || !online.hasDisconnected();
    }

    /** Once a second: a search whose compass was let go, or whose player is gone, ends. The server thread. */
    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || RUNS.isEmpty() || e.getServer().getTickCount() % 20 != 0) return;
        for (Run run : RUNS.values()) {
            if (run.server != e.getServer() || run.cancelled || run.ended) continue;
            boolean wanted;
            try {
                wanted = run.stillWanted.getAsBoolean();
            } catch (RuntimeException | LinkageError error) {
                DivinePatches.LOG.error("divine_patches: {} could not say whether its search is still wanted; it goes on", run.what, error);
                continue;
            }
            if (!wanted) {
                run.cancelled = true;
                DivinePatches.LOG.info("divine_patches: {}: the search ends, what it searched for is no longer wanted (its compass let go, or its player gone)", run.what);
            }
        }
    }

    /** The server has stopped: its searches end at their next step, its threads go, the counters are said and start again (C-08). */
    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        RUNS.values().removeIf(run -> {
            if (run.server != e.getServer()) return false;
            run.cancelled = true;
            return true;
        });
        synchronized (POOL_LOCK) {
            if (pool != null && poolServer == e.getServer()) {
                pool.shutdown();
                pool = null;
                poolServer = null;
            }
        }
        long searches = SEARCHES.sumThenReset(), nanos = NANOS.sumThenReset(), longest = LONGEST.getAndSet(0);
        if (searches > 0) {
            DivinePatches.LOG.info(String.format(Locale.ROOT, "divine_patches: %d search(es) of other mods ran off the server thread, %.1f s in all, the longest %.1f s",
                    searches, nanos / 1e9, longest / 1e9));
        }
    }

    /** The server's search threads, made at its first search. The server thread. */
    private static ExecutorService pool(MinecraftServer server) {
        synchronized (POOL_LOCK) {
            if (pool == null || poolServer != server) {
                if (pool != null) pool.shutdown();
                ThreadPoolExecutor made = new ThreadPoolExecutor(THREADS, THREADS, 60, TimeUnit.SECONDS, new LinkedBlockingQueue<>(WAITING), task -> {
                    Thread thread = new Thread(task, "divine_patches-search-" + THREAD_NUMBER.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                });
                made.allowCoreThreadTimeOut(true);
                pool = made;
                poolServer = server;
            }
            return pool;
        }
    }
}
