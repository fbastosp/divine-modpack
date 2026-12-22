package divine.tools.testkit;

import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;

/**
 * Checks on maps, for the finders test (tools\finders-test.ps1; docs/guides/test-tools.md).
 * <ul>
 * <li><b>/testkit map ID</b>: a map's picture as a fingerprint (a checksum of its 16,384 colours) with how much of it
 * is coloured, its middle, its scale and its marks. Two maps to the same place must have the same fingerprint however
 * their picture was drawn (divine_patches' minecraft_map_picture_off_thread on or off), and a map whose picture never
 * landed shows as 0 coloured.</li>
 * <li><b>/testkit holdworkers SECONDS</b> (and <b>release</b>): every one of the game's worker threads (the ones that
 * make new land, and that work a map's picture out with that fix) is kept busy with a wait, so what is handed to them
 * meanwhile waits: the test's way to have a map's picture certainly still waiting when the server stops, however fast
 * a picture is (T-42). New land waits too while it lasts, so the test holds them only around that one step. The hold
 * ends by itself after its seconds, at release, and when the server has stopped (C-08).</li>
 * </ul>
 * Threads: the commands on the server thread; the waits on the game's worker threads, ended through a latch (C-03).
 */
public final class MapChecks {
    /** The hold in force, if any: counted down to end it. */
    private static volatile CountDownLatch release;

    private MapChecks() { }

    /** /testkit map ID */
    public static String picture(MinecraftServer server, int id) {
        MapItemSavedData data = server.overworld().getMapData(MapItem.makeKey(id));
        if (data == null) return "map " + id + ": none";
        CRC32 sum = new CRC32();
        sum.update(data.colors);
        int coloured = 0, marks = 0;
        for (byte colour : data.colors) if (colour != 0) coloured++;
        StringBuilder kinds = new StringBuilder();
        for (MapDecoration mark : data.getDecorations()) {
            marks++;
            if (kinds.length() < 120) kinds.append(kinds.length() == 0 ? "" : ",").append(mark.getType().name().toLowerCase(Locale.ROOT));
        }
        return String.format(Locale.ROOT, "map %d: scale %d, middle %d %d in %s, picture %08x, %d of %d coloured, %d mark(s)%s",
                id, data.scale, data.centerX, data.centerZ, data.dimension.location(), sum.getValue(), coloured, data.colors.length, marks,
                marks == 0 ? "" : " (" + kinds + ")");
    }

    /**
     * /testkit unsaved X Z: whether the loaded chunk holding that block waits to be saved. After "save-all flush" no
     * chunk does; a chest that is then told it changed makes its chunk wait again, and one changed without being told
     * (Async Locator filling its map) doesn't: what is on disk stays as it was at the last save.
     */
    public static String unsaved(net.minecraft.server.level.ServerLevel level, int x, int z) {
        net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return "chunk " + (x >> 4) + " " + (z >> 4) + " in " + level.dimension().location() + ": not loaded";
        String seen = watched == chunk ? ", seen waiting at the start of " + watchedTicks + " tick(s) since the watch began" : "";
        return "chunk " + (x >> 4) + " " + (z >> 4) + " in " + level.dimension().location() + ": unsaved=" + chunk.isUnsaved() + seen;
    }

    /** The chunk watched by /testkit unsaved X Z watch, and at how many ticks' start it waited to be saved. The server thread. */
    private static net.minecraft.world.level.chunk.LevelChunk watched;
    private static int watchedTicks;

    /**
     * /testkit unsaved X Z watch: from now on, at the start of every server tick, whether that chunk waits to be saved
     * is looked at and counted (said by /testkit unsaved X Z). Reading "unsaved" once isn't enough: the game saves a
     * chunk that waits within a tick or so, when it hasn't saved it in the last 10 s, so a chunk marked and saved again
     * between two readings looks as if nothing had marked it. A mark made between two ticks (where the server runs what
     * other threads hand it: a map's answer) is still there at the next tick's start, before the game's own saving.
     */
    public static String watchUnsaved(net.minecraft.server.level.ServerLevel level, int x, int z) {
        net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return "chunk " + (x >> 4) + " " + (z >> 4) + " in " + level.dimension().location() + ": not loaded, not watched";
        watched = chunk;
        watchedTicks = 0;
        return "watching chunk " + (x >> 4) + " " + (z >> 4) + " in " + level.dimension().location() + ": unsaved=" + chunk.isUnsaved();
    }

    /** Each server tick's start (DivineTestkit): the watched chunk looked at. */
    public static void tickStarts() {
        net.minecraft.world.level.chunk.LevelChunk chunk = watched;
        if (chunk != null && chunk.isUnsaved()) watchedTicks++;
    }

    /** The server has stopped: nothing of it is kept (C-08). */
    public static void forget() {
        watched = null;
        watchedTicks = 0;
    }

    /** /testkit holdworkers SECONDS */
    public static String holdWorkers(int seconds) {
        CountDownLatch held = release;
        if (held != null && held.getCount() > 0) return "the worker threads are held already";
        Executor workers = Util.backgroundExecutor();
        if (!(workers instanceof ForkJoinPool pool)) return "NOT HELD: the game's worker threads are not the pool this was written for (" + workers.getClass().getName() + ")";
        int threads = pool.getParallelism();
        CountDownLatch end = new CountDownLatch(1), waiting = new CountDownLatch(threads);
        release = end;
        for (int i = 0; i < threads; i++) {
            workers.execute(() -> {
                waiting.countDown();
                try {
                    end.await(seconds, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        boolean all;
        try {
            all = waiting.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            all = false;
        }
        if (!all) {
            end.countDown();
            return "NOT HELD: only " + (threads - waiting.getCount()) + " of the " + threads + " worker threads took the wait in 10 s (they are busy); released";
        }
        return "holding the game's " + threads + " worker threads for " + seconds + " s";
    }

    /** /testkit holdworkers release; and the server's stop. */
    public static String releaseWorkers() {
        CountDownLatch held = release;
        release = null;
        if (held == null || held.getCount() == 0) return "no worker threads were held";
        held.countDown();
        return "the worker threads are released";
    }
}
