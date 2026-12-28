package divine.tools.testkit;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.CompletableFuture;

/**
 * How long the land a portal comes out on takes to be made while the game goes on (/testkit landready start PLACES, then
 * /testkit landready result; in the dimension of whoever asks): for places picked at random, the nearest dry land is
 * looked for on a worker thread (LandSearch), then the 3 by 3 chunks around it are asked for the way the game asks for the
 * land around a portal (a ticket), and each server tick looks whether they are there. Nothing waits for them, so a watch
 * of the server's ticks (/testkit ticks) says at the same time whether the game went on. The next place starts when the
 * last is ready.
 * <p>
 * One run at a time. Threads: everything on the server thread but the search. Forgotten when the server stops (C-08).
 */
final class LandReady {
    private static Run run;

    private LandReady() { }

    private static final class Run {
        final ServerLevel level;
        final int places;
        final Random dice = new Random(7L);
        final List<Double> searchMs = new ArrayList<>(), landMs = new ArrayList<>();
        CompletableFuture<LandSearch.Found> search;
        long searchStarted, landStarted;
        ChunkPos at;
        BlockPos pos;
        int waited;

        Run(ServerLevel level, int places) { this.level = level; this.places = places; }
    }

    static String start(ServerLevel level, int places) {
        run = new Run(level, places);
        return "making land for " + places + " places in " + level.dimension().location();
    }

    static void forget() { run = null; }

    /** A server tick is over. Server thread. */
    static void tick() {
        Run r = run;
        if (r == null || r.landMs.size() >= r.places) return;
        if (r.search == null) {
            int x = r.dice.nextInt(40001) - 20000, z = r.dice.nextInt(40001) - 20000;
            r.searchStarted = System.nanoTime();
            r.search = CompletableFuture.supplyAsync(() -> LandSearch.nearest(r.level, x, z, 6000, 64), Util.backgroundExecutor());
            return;
        }
        if (!r.search.isDone()) return;
        if (r.at == null) {
            LandSearch.Found f = r.search.join();
            r.searchMs.add((System.nanoTime() - r.searchStarted) / 1e6);
            r.pos = new BlockPos(f.toX(), f.ground(), f.toZ());
            r.at = new ChunkPos(r.pos);
            r.landStarted = System.nanoTime();
            r.waited = 0;
            ask(r);
            return;
        }
        if (++r.waited % 100 == 0) ask(r); // the game drops such a request after 300 ticks: land that takes longer would never come
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            if (r.level.getChunkSource().getChunkNow(r.at.x + dx, r.at.z + dz) == null) return;
        r.landMs.add((System.nanoTime() - r.landStarted) / 1e6);
        r.search = null;
        r.at = null;
    }

    /** Asks for the 3 by 3 chunks around the place, whole and no more: the game's own request around a portal asks for 7 by 7. */
    private static void ask(Run r) { r.level.getChunkSource().addRegionTicket(TicketType.PORTAL, r.at, 1, r.pos); }

    static String result() {
        Run r = run;
        if (r == null) return "nothing was started";
        List<Double> s = new ArrayList<>(r.searchMs), l = new ArrayList<>(r.landMs);
        s.sort(null);
        l.sort(null);
        if (l.isEmpty()) return "0 of " + r.places + " ready so far";
        return String.format(Locale.ROOT, "%d of %d places ready in %s; the search %.2f s (median), %.2f at the longest; the land %.2f s (median), %.2f at the longest", l.size(), r.places, r.level.dimension().location(),
                s.get(s.size() / 2) / 1000, s.get(s.size() - 1) / 1000, l.get(l.size() / 2) / 1000, l.get(l.size() - 1) / 1000);
    }
}
