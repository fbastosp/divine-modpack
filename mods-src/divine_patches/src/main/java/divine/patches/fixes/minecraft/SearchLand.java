package divine.patches.fixes.minecraft;

import com.mojang.datafixers.util.Either;
import divine.patches.DivinePatches;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;

/**
 * The land a structure search off the server thread asks for, made without the server thread waiting for it
 * (minecraft_search_land_without_waiting; D-083; docs/systems/patches.md). At a spot where a structure may start, a
 * search asks for that chunk as far as its structure starts. Off the server thread the game hands the whole request to
 * the server thread, and the server thread then waits there until the chunk exists: the starts themselves are worked
 * out by the game's worker threads, but for that long (a jigsaw structure's whole layout: 0.4 s in a 2.6 s search on
 * vanilla, far more with a pack's structures) no tick runs. A search moved off the server thread to stop it freezing
 * the game froze it all the same, one likely spot at a time.
 * <p>
 * Here the server thread only does what must be done there, the game's own short step (the chunk's ticket and the
 * scheduling of its making: ServerChunkCache.getChunkFuture, which the game has for exactly this), and the search
 * waits for the result on its own thread. Only for threads that are running a structure search (SearchesOffThread):
 * any other thread asking for a chunk gets the game's own way, unchanged.
 * <p>
 * The search waits in short stretches, so it ends with its server (minecraft_search_stops_with_server) and doesn't wait
 * for ever on land that never comes: after LIMIT it asks the game's own way, once more, and the log says so (C-28).
 * Counted (C-24): how many chunks searches asked for this way, how long they waited in all and at the longest, said
 * when the server stops. Threads: ask on a search's own thread; the event on the server thread.
 */
@Mod.EventBusSubscriber(modid = DivinePatches.MOD_ID)
public final class SearchLand {
    /** How long a search waits for one chunk before it asks the game's own way (the server thread waits). */
    private static final long LIMIT_NANOS = TimeUnit.SECONDS.toNanos(120);
    private static final long STRETCH_MILLIS = 250;

    private static final LongAdder CHUNKS = new LongAdder();
    private static final LongAdder WAIT_NANOS = new LongAdder();
    private static final AtomicLong LONGEST = new AtomicLong();
    private static volatile boolean logged, loggedLimit;

    private SearchLand() { }

    /** Whether the fix is on (its switch, read at mod setup). */
    public static boolean on() {
        return DivinePatches.on(MinecraftFixes.SEARCH_LAND_WITHOUT_WAITING);
    }

    /**
     * A search's request for a chunk, already scheduled by the server thread's short step (land): the search waits here,
     * on its own thread, and the answer is given back as the game's own call gives it (a future the caller joins).
     *
     * @param load    as in the game's call: a chunk that can't be had is an error, not "none"
     * @param gameWay the game's own request (the server thread waits), asked after LIMIT
     */
    public static CompletableFuture<ChunkAccess> ask(MinecraftServer server, CompletableFuture<Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure>> land,
                                                     boolean load, Supplier<CompletableFuture<ChunkAccess>> gameWay) {
        if (!logged) {
            logged = true;
            DivinePatches.LOG.info("divine_patches: land a structure search off the server thread asks for is made without the server thread waiting for it (minecraft_search_land_without_waiting)");
        }
        long t0 = System.nanoTime();
        try {
            while (true) {
                try {
                    Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure> made = land.get(STRETCH_MILLIS, TimeUnit.MILLISECONDS);
                    if (made.left().isPresent()) return CompletableFuture.completedFuture(made.left().get());
                    // as the game's own call: with load, a chunk that isn't there is an error; without, it is "none"
                    return load ? CompletableFuture.failedFuture(new IllegalStateException("Chunk not there when requested: " + made.right().orElse(null)))
                            : CompletableFuture.completedFuture(null);
                } catch (TimeoutException waiting) {
                    if (!server.isRunning() && SearchesOffThread.on()) throw new SearchesOffThread.Stopped();
                    if (System.nanoTime() - t0 > LIMIT_NANOS) {
                        if (!loggedLimit) {
                            loggedLimit = true;
                            DivinePatches.LOG.warn("divine_patches: a structure search waited {} s for one chunk; it asks the game's own way from here (minecraft_search_land_without_waiting)",
                                    TimeUnit.NANOSECONDS.toSeconds(LIMIT_NANOS));
                        }
                        return gameWay.get();
                    }
                } catch (ExecutionException failed) {
                    return CompletableFuture.failedFuture(failed.getCause() == null ? failed : failed.getCause());
                } catch (InterruptedException interrupted) {
                    // its own thread pool is being shut down. With the stop fix on the search ends here; with it off the
                    // game's own way is asked, which doesn't answer an interrupt either (the game unchanged, as that switch says)
                    Thread.currentThread().interrupt();
                    if (SearchesOffThread.on()) throw new SearchesOffThread.Stopped();
                    return gameWay.get();
                }
            }
        } finally {
            long waited = System.nanoTime() - t0;
            CHUNKS.increment();
            WAIT_NANOS.add(waited);
            LONGEST.accumulateAndGet(waited, Math::max);
        }
    }

    /** The server has stopped: what the counters hold goes to the log, and they start again at zero for the next world (C-08). */
    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        long chunks = CHUNKS.sumThenReset(), nanos = WAIT_NANOS.sumThenReset(), longest = LONGEST.getAndSet(0);
        if (chunks > 0) {
            DivinePatches.LOG.info(String.format(Locale.ROOT, "divine_patches: searches off the server thread asked for %d chunk(s) without the server thread waiting; "
                    + "they waited %.1f s in all on their own threads, %.0f ms at the longest (minecraft_search_land_without_waiting)", chunks, nanos / 1e9, longest / 1e6));
        }
    }
}
