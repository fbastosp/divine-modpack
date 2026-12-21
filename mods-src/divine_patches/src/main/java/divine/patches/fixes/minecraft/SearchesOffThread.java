package divine.patches.fixes.minecraft;

import divine.patches.DivinePatches;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * The structure searches running off the server thread, and their end when the server stops
 * (minecraft_search_stops_with_server; D-081, step 3; docs/systems/patches.md). The game only ever searches on the server
 * thread, so its search never asks whether the server is still there. A mod that moves searches to a thread of its own
 * (Async Locator; our own search thread, divine.patches.search.SearchThread) gets the game's search as it is: at every
 * spot that could hold the structure it asks the server thread for that chunk and waits; once the server thread is
 * stopping, nothing answers. A search running when the server stopped kept the process alive for good (Async Locator,
 * 2026-12-20: "All dimensions are saved", then nothing, killed after 90 s); in single player its thread would be left
 * behind holding the old world.
 * <p>
 * Every search off the server thread is listed here while it runs, whatever the switch says: other fixes ask whether
 * the thread they are on is such a search (isSearch: the land a search asks for, ServerChunkCacheSearchLandMixin). With
 * the switch on: at each spot it checks (ChunkGeneratorSearchStopMixin), a search off the server thread throws Stopped
 * once its server is stopping; when the server begins to stop, the server thread works its own queue of chunk requests
 * (what it would have done in its next tick) until every such search of that server has ended, at most 10 seconds, so a
 * search waiting for a chunk gets it, goes on to its next spot and stops there. A stopped search gives no answer: the
 * mod that ran it keeps whatever it waits with (Async Locator's map in a chest stays as it was, saved, and is searched
 * again after the restart, asynclocator_stand_ins). The server thread's own searches are never touched.
 * Threads: started/ended/isSearch/checkStopping on the searching thread; the events on the server thread.
 */
@Mod.EventBusSubscriber(modid = DivinePatches.MOD_ID)
public final class SearchesOffThread {
    /** The searches running off the server thread right now: the thread, and the server it searches for. */
    private static final Map<Thread, MinecraftServer> RUNNING = new ConcurrentHashMap<>();
    /** How long the server thread works its queue for them when it begins to stop. */
    private static final long WAIT_NANOS = TimeUnit.SECONDS.toNanos(10);

    private SearchesOffThread() { }

    /** Thrown inside a search off the server thread, at its next spot, once its server is stopping: the search ends without an answer. */
    public static final class Stopped extends RuntimeException {
        public Stopped() {
            super("the server is stopping: a structure search off the server thread stops here (minecraft_search_stops_with_server)", null, false, false);
        }
    }

    /** Whether the fix is on (its switch, read at mod setup). */
    public static boolean on() {
        return DivinePatches.on(MinecraftFixes.SEARCH_STOPS_WITH_SERVER);
    }

    /**
     * A search begins on this thread; true when it runs off the server thread and wasn't listed yet (then ended() must
     * follow, in a finally). A search inside a search on the same thread stays the outer one's.
     */
    public static boolean started(MinecraftServer server) {
        if (server.isSameThread()) return false;
        return RUNNING.putIfAbsent(Thread.currentThread(), server) == null;
    }

    /** The search on this thread has ended, however it ended. */
    public static void ended() {
        RUNNING.remove(Thread.currentThread());
    }

    /** Whether this thread is running a search off the server thread right now; the server it searches for, or null. */
    public static MinecraftServer isSearch() {
        return RUNNING.get(Thread.currentThread());
    }

    /** At each spot a search checks: off the server thread, once its server is stopping, the search stops here. */
    public static void checkStopping(MinecraftServer server) {
        if (!server.isRunning() && !server.isSameThread() && on()) throw new Stopped();
    }

    /**
     * The same, asked where the game checks a spot for any caller (StructureCheck.checkStart), which knows no server:
     * a thread listed here as a search stops once the server it searches for is stopping.
     */
    public static void checkStoppingHere() {
        MinecraftServer server = RUNNING.get(Thread.currentThread());
        if (server != null && !server.isRunning() && on()) throw new Stopped();
    }

    /**
     * The server begins to stop (its levels are still open): until no search of this server runs off its thread (at most
     * 10 s), the server thread works its levels' queues of chunk requests, as each tick does, so a search waiting for a
     * chunk is answered and reaches its next spot, where it stops.
     */
    @SubscribeEvent
    public static void stopping(ServerStoppingEvent e) {
        if (!on()) return;
        MinecraftServer server = e.getServer();
        int searches = count(server);
        if (searches == 0) return;
        long start = System.nanoTime();
        while (count(server) > 0 && System.nanoTime() - start < WAIT_NANOS) {
            boolean ran = false;
            for (ServerLevel level : server.getAllLevels()) ran |= level.getChunkSource().pollTask();
            if (!ran) LockSupport.parkNanos(1_000_000L);
        }
        long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        int left = count(server);
        if (left == 0) {
            DivinePatches.LOG.info("divine_patches: {} structure search(es) off the server thread stopped with the server in {} ms (minecraft_search_stops_with_server)", searches, ms);
        } else {
            DivinePatches.LOG.warn("divine_patches: {} structure search(es) off the server thread still running {} ms after the server began to stop; the server stops without them (minecraft_search_stops_with_server)", left, ms);
        }
    }

    /** The server has stopped: nothing of it kept (C-08); a search still listed here is one that never ended. */
    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        RUNNING.values().removeIf(s -> s == e.getServer());
    }

    private static int count(MinecraftServer server) {
        int n = 0;
        for (MinecraftServer s : RUNNING.values()) if (s == server) n++;
        return n;
    }
}
