package divine.tools.testkit.asynclocator;

import divine.tools.testkit.DivineTestkit;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * A hold on Async Locator's search thread, for the background search test (tools\background-search-test.ps1, step 7).
 * Async Locator searches one at a time, on one thread: a task of the test kit's put on that thread waits, and every search
 * asked for after it waits behind it. So the test's maps are certainly still waiting when the server stops, however fast a
 * search is (on vanilla a few hundred milliseconds: over before the stop arrived, seen 2026-12-21).
 * <p>
 * A hold ends when the server begins to stop ({@link Until#STOPPING}, its stopping event: the searches waiting then run
 * while it stops, as a queue left at a stop does), or once it has stopped ({@link Until#STOPPED}, its stopped event: the
 * game then runs what a search hands it at once, on Async Locator's thread, the moment divine_patches'
 * asynclocator_stand_ins fix leaves alone). A hold left by a test that went wrong ends by itself after LIMIT_SECONDS.
 * <p>
 * Written for Async Locator 1.3.0, whose executor is the private field LOCATING_EXECUTOR_SERVICE of
 * brightspark.asynclocator.AsyncLocator, reached by reflection; if it can't be reached nothing is held, the log says why
 * and so does the command, and the test stops there (C-28, C-32). Threads: {@link #hold} and {@link #release} on the
 * server thread, the hold itself on Async Locator's thread; a latch hands the release over (C-03, C-04). Nothing outlives
 * the server (C-08): its stopped event releases every hold left.
 */
public final class SearchHold {
    /** When a hold ends. */
    public enum Until { STOPPING, STOPPED }

    /** A hold's own end, should the server never stop it. */
    private static final long LIMIT_SECONDS = 600;
    /** The holds not yet released, each with when it ends. */
    private static final Map<CountDownLatch, Until> HOLDS = new ConcurrentHashMap<>();

    private SearchHold() { }

    /** Puts a hold on Async Locator's search thread, ending as {@code until} says; the command's answer. */
    public static String hold(Until until) {
        ExecutorService executor;
        try {
            Field field = Class.forName("brightspark.asynclocator.AsyncLocator").getDeclaredField("LOCATING_EXECUTOR_SERVICE");
            field.setAccessible(true);
            executor = (ExecutorService) field.get(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            DivineTestkit.LOG.warn("divine_testkit: Async Locator's search thread can't be reached (written for Async Locator 1.3.0); nothing held", ex);
            return "nothing held: Async Locator's search thread can't be reached (" + ex + ")";
        }
        if (executor == null || executor.isShutdown()) return "nothing held: Async Locator's search thread isn't running";
        CountDownLatch latch = new CountDownLatch(1);
        HOLDS.put(latch, until);
        executor.execute(() -> {
            try {
                if (!latch.await(LIMIT_SECONDS, TimeUnit.SECONDS)) {
                    DivineTestkit.LOG.warn("divine_testkit: a hold on Async Locator's search thread ended by itself after {} s", LIMIT_SECONDS);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } finally {
                HOLDS.remove(latch);
            }
        });
        return "Async Locator's search thread held until the server " + (until == Until.STOPPING ? "begins to stop" : "has stopped");
    }

    /**
     * /testkit holdsearches release: every hold ends now, while the server runs. A test holds the thread, has a map's
     * stand-in made (its search waits behind the hold), does what must happen before the answer (the world saved), and
     * lets the search go.
     */
    public static String releaseNow() {
        int held = HOLDS.size();
        release(Until.STOPPED);
        return held == 0 ? "no hold on Async Locator's search thread" : held + " hold(s) on Async Locator's search thread released";
    }

    /** The server begins to stop (STOPPING) or has stopped (STOPPED): the holds that end then end; once it has stopped, all. */
    public static void release(Until moment) {
        HOLDS.forEach((latch, until) -> {
            if (moment == Until.STOPPED || until == moment) latch.countDown();
        });
        if (moment == Until.STOPPED) HOLDS.clear();
    }
}
