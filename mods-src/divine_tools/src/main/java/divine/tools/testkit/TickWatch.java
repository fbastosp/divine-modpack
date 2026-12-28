package divine.tools.testkit;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.loading.FMLPaths;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The server's ticks, watched (tools\finders-measure.ps1; docs/guides/test-tools.md): how long each tick took, and what
 * the server thread was doing in the time a tick ran past its 50 ms. A finder that searches on the server thread, or
 * hands it work (land made at a likely spot, a map's picture), shows here as long ticks; a second thread reads the
 * server thread's stack every few milliseconds and sorts what it sees into a few named kinds of work, so the time over
 * 50 ms can be said to be the map's picture, a compass's slice, land for a search, and so on (overMsByKind), and so
 * can all the time the server thread spent in each kind, long tick or not (msByKind): where searches are short (vanilla)
 * no tick runs over, and the second table still says whether the server thread did that work at all.
 * <p>
 * A tick's length is the time from one tick's start to the next one's: the game sleeps out what is left of 50 ms, and
 * runs behind when a tick (or what the server thread does between ticks: the chunks other threads ask it for) takes
 * longer. After a long tick the game catches up with short ones; they are not counted as slow.
 * <p>
 * One watch at a time: /testkit ticks start NAME, /testkit ticks stop (writes divine_testkit/ticks-NAME.json and answers
 * with the summary). Threads: {@link #tickStarts} on the server thread; the sampler on its own daemon thread, which
 * only reads the server thread's stack and the one volatile time of the tick's start, and whose own tables are read
 * after it has ended (C-03, C-04). Nothing outlives the server (C-08): its stopped event ends a watch left running.
 */
public final class TickWatch {
    private static final long BUDGET_NANOS = 50_000_000L;
    /** A tick counted as long: 55 ms from its start to the next one's. On time that is 50 ms, give or take the timer (a
     *  server at rest measured 50 to 52 ms); its time "over" is still what it ran past 50 ms. */
    private static final long SLOW_NANOS = 55_000_000L;
    private static final long SAMPLE_MILLIS = 4;
    /** A tick this far past its time (two ticks lost) is worth an explanation: who asked for it is kept (asker). */
    private static final long VERY_LONG_NANOS = 100_000_000L;
    /** How many whole stacks are kept for a person to read: the first of each kind of work, and of each unnamed top frame. */
    private static final int KEPT_STACKS = 24;

    private static volatile Watch current;

    private TickWatch() { }

    /** Starts a watch; the command's answer. */
    public static String start(MinecraftServer server, String name) {
        if (current != null) return "a watch is already running (" + current.name + "): stop it first";
        Watch w = new Watch(name, server.getRunningThread());
        current = w;
        w.sampler.start();
        return "watching the server's ticks as " + name;
    }

    /** Ends the watch, writes its record and gives the summary; the command's answer. */
    public static String stop() {
        Watch w = current;
        if (w == null) return "no watch is running";
        current = null;
        return w.end(true);
    }

    /** A server tick begins (the server thread). */
    static void tickStarts() {
        Watch w = current;
        if (w != null) w.tick(System.nanoTime());
    }

    /** The server has stopped: a watch left running ends, its record written (C-08). */
    static void forget() {
        Watch w = current;
        current = null;
        if (w != null) DivineTestkit.LOG.info("divine_testkit: {}", w.end(true));
    }

    /**
     * Who asked for what the server thread waits for in a very long tick: the first frame below the waiting itself (the
     * game's own chunk cache and event loop, Java's). "The game's wait for the next tick" when nobody did.
     */
    private static String asker(StackTraceElement[] stack) {
        for (StackTraceElement f : stack) {
            String c = f.getClassName();
            if (c.startsWith("java.") || c.startsWith("jdk.") || c.startsWith("sun.") || c.endsWith("BlockableEventLoop") || c.contains("ServerChunkCache") || c.equals("net.minecraft.world.level.Level") || c.endsWith("LevelReader")) continue;
            return c.startsWith("net.minecraft.server.MinecraftServer") ? "the game's wait for the next tick" : c + "." + f.getMethodName();
        }
        return "?";
    }

    private static final class Watch {
        final String name;
        final Thread serverThread;
        final Thread sampler;
        final long startedNanos = System.nanoTime();
        final long gcCount0, gcMillis0;
        /** each tick's start, in order (the server thread) */
        long[] starts = new long[8192];
        int ticks;
        /** the start of the tick now running: what the sampler measures "over 50 ms" from */
        volatile long tickStart = System.nanoTime();
        volatile boolean running = true;
        // the sampler's own tables, read only once it has ended
        final Map<String, Long> nanosByKind = new TreeMap<>();
        /** every look, whether the tick was past 50 ms or not: how long the server thread spent in each named kind of work (what fits none isn't kept: the game's own ticking, and its wait for the next tick) */
        final Map<String, Long> allNanosByKind = new TreeMap<>();
        final Map<String, Long> nanosByUnnamedTop = new TreeMap<>();
        final Map<String, String[]> keptStacks = new LinkedHashMap<>();
        /** the same for ticks two ticks past their time: who asked for what the server waits for, and one whole stack of each that took a tenth of a second in all */
        final Map<String, Long> nanosByAsker = new TreeMap<>();
        final Map<String, String[]> longStacks = new LinkedHashMap<>();
        long sampledNanos;
        int samples;

        Watch(String name, Thread serverThread) {
            this.name = name;
            this.serverThread = serverThread;
            long[] gc = gc();
            gcCount0 = gc[0];
            gcMillis0 = gc[1];
            sampler = new Thread(this::sample, "divine_testkit-tickwatch");
            sampler.setDaemon(true);
        }

        void tick(long now) {
            if (ticks == starts.length) starts = Arrays.copyOf(starts, starts.length * 2);
            starts[ticks++] = now;
            tickStart = now;
        }

        /** Every few milliseconds: while the tick now running is past 50 ms, what the server thread is doing counts for the time since the last look. */
        void sample() {
            long last = System.nanoTime();
            while (running) {
                try { Thread.sleep(SAMPLE_MILLIS); } catch (InterruptedException ex) { return; }
                long now = System.nanoTime();
                // what the server thread is doing counts for the time since the last look (a look that came late, the
                // whole game paused, counts for a few looks at most)
                long since = Math.min(now - last, 5 * SAMPLE_MILLIS * 1_000_000L);
                last = now;
                StackTraceElement[] stack = serverThread.getStackTrace();
                String kind = kind(stack);
                samples++;
                if (!kind.equals(OTHER)) allNanosByKind.merge(kind, since, Long::sum);
                long over = now - tickStart - BUDGET_NANOS;
                if (over <= 0) continue;
                long share = Math.min(since, over);
                nanosByKind.merge(kind, share, Long::sum);
                sampledNanos += share;
                String key = kind;
                if (kind.equals(OTHER)) {
                    key = OTHER + ": " + top(stack);
                    nanosByUnnamedTop.merge(top(stack), share, Long::sum);
                }
                if (keptStacks.size() < KEPT_STACKS && !keptStacks.containsKey(key)) keptStacks.put(key, frames(stack, 40));
                if (over <= VERY_LONG_NANOS) continue;
                String asker = asker(stack);
                long inAll = nanosByAsker.merge(asker, share, Long::sum);
                // only for who took real time: the many who took a few milliseconds would fill the room there is
                if (inAll >= VERY_LONG_NANOS && longStacks.size() < KEPT_STACKS) longStacks.putIfAbsent(asker, frames(stack, 70));
            }
        }

        String end(boolean write) {
            running = false;
            sampler.interrupt();
            try { sampler.join(2000); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            long endNanos = System.nanoTime();
            // whole ticks, from one start to the next; and the two stretches at the watch's ends (from its start to the
            // first tick's start, from the last tick's start to its end) when they alone are longer than a tick may be:
            // a tick cut by the watch's start or stop is a long tick all the same (a watch stopped right after a long
            // piece of work, before the next tick began, would otherwise not see it)
            long[] lengths = new long[ticks + 1], begins = new long[ticks + 1];
            int n = 0;
            long previous = startedNanos;
            for (int i = 0; i <= ticks; i++) {
                long next = i < ticks ? starts[i] : endNanos, length = next - previous;
                if ((i > 0 && i < ticks) || length > SLOW_NANOS) { begins[n] = previous; lengths[n++] = length; }
                previous = next;
            }
            lengths = Arrays.copyOf(lengths, n);
            long longest = 0, overTotal = 0;
            int over55 = 0, over100 = 0, over250 = 0, over1000 = 0;
            for (long l : lengths) {
                longest = Math.max(longest, l);
                if (l > SLOW_NANOS) { over55++; overTotal += l - BUDGET_NANOS; }
                if (l > 100_000_000L) over100++;
                if (l > 250_000_000L) over250++;
                if (l > 1_000_000_000L) over1000++;
            }
            long[] sorted = lengths.clone();
            Arrays.sort(sorted);
            long[] gc = gc();
            JsonObject o = new JsonObject();
            o.addProperty("name", name);
            o.addProperty("seconds", round((endNanos - startedNanos) / 1e9));
            o.addProperty("ticks", n);
            o.addProperty("longestMs", ms(longest));
            o.addProperty("medianMs", n == 0 ? 0 : ms(sorted[n / 2]));
            o.addProperty("p95Ms", n == 0 ? 0 : ms(sorted[(int) Math.min(n - 1L, Math.round(n * 0.95))]));
            o.addProperty("p99Ms", n == 0 ? 0 : ms(sorted[(int) Math.min(n - 1L, Math.round(n * 0.99))]));
            o.addProperty("over55", over55);
            o.addProperty("over100", over100);
            o.addProperty("over250", over250);
            o.addProperty("over1000", over1000);
            o.addProperty("overMs", ms(overTotal));
            o.addProperty("sampledOverMs", ms(sampledNanos));
            o.addProperty("samples", samples);
            o.addProperty("gcCount", gc[0] - gcCount0);
            o.addProperty("gcMs", gc[1] - gcMillis0);
            // the longest ticks, with when they came
            long[] lengthOf = lengths;
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < n; i++) order.add(i);
            order.sort(Comparator.comparingLong((Integer i) -> lengthOf[i]).reversed());
            JsonArray top = new JsonArray();
            for (int k = 0; k < Math.min(12, n); k++) {
                int i = order.get(k);
                if (lengths[i] <= SLOW_NANOS) break;
                JsonObject t = new JsonObject();
                t.addProperty("ms", ms(lengths[i]));
                t.addProperty("atSec", round((begins[i] - startedNanos) / 1e9));
                top.add(t);
            }
            o.add("longest", top);
            JsonObject kinds = new JsonObject();
            sortedByValue(nanosByKind).forEach((k, v) -> kinds.addProperty(k, ms(v)));
            o.add("overMsByKind", kinds);
            JsonObject askers = new JsonObject();
            sortedByValue(nanosByAsker).forEach((k, v) -> askers.addProperty(k, ms(v)));
            o.add("standstillMsByWhoAsked", askers);
            JsonObject longOnes = new JsonObject();
            longStacks.forEach((k, v) -> { JsonArray a = new JsonArray(); for (String line : v) a.add(line); longOnes.add(k, a); });
            o.add("standstillStacks", longOnes);
            JsonObject all = new JsonObject();
            sortedByValue(allNanosByKind).forEach((k, v) -> all.addProperty(k, ms(v)));
            o.add("msByKind", all);
            JsonObject unnamed = new JsonObject();
            sortedByValue(nanosByUnnamedTop).entrySet().stream().limit(15).forEach(e -> unnamed.addProperty(e.getKey(), ms(e.getValue())));
            o.add("otherByTopFrame", unnamed);
            JsonObject stacks = new JsonObject();
            keptStacks.forEach((k, frames) -> {
                JsonArray a = new JsonArray();
                for (String f : frames) a.add(f);
                stacks.add(k, a);
            });
            o.add("stacks", stacks);
            String summary = String.format(Locale.ROOT, "ticks %s: %d ticks in %.1f s, longest %.0f ms, median %.1f ms, over 55 ms: %d (over 100: %d, over 250: %d, over 1000: %d), %.0f ms past 50 in all; by kind: %s; gc %d ms",
                    name, n, (endNanos - startedNanos) / 1e9, ms(longest), n == 0 ? 0 : ms(sorted[n / 2]), over55, over100, over250, over1000, ms(overTotal), kinds, gc[1] - gcMillis0);
            if (write) {
                try {
                    Path dir = FMLPaths.GAMEDIR.get().resolve(DivineTestkit.NAME);
                    Files.createDirectories(dir);
                    Files.writeString(dir.resolve("ticks-" + name + ".json"), new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(o) + "\n", StandardCharsets.UTF_8);
                } catch (Exception ex) {
                    DivineTestkit.LOG.warn("divine_testkit: the tick record {} could not be written", name, ex);
                    return summary + " (NOT WRITTEN: " + ex + ")";
                }
            }
            return summary;
        }
    }

    // ------------------------------------------------------------------ what the server thread is doing

    static final String OTHER = "other";

    /**
     * The kind of work a stack of the server thread shows, by the classes in it (class names are the game's own at run
     * time; method names are not, so none is used). The first that fits, from the most telling.
     */
    static String kind(StackTraceElement[] stack) {
        boolean survey = false, map = false, worker = false, explorer = false, nature = false, handed = false, chunks = false,
                check = false, generator = false, biomes = false;
        for (StackTraceElement f : stack) {
            String c = f.getClassName();
            if (c.equals("divine.worldgen.Survey")) survey = true;
            else if (c.equals("net.minecraft.world.item.MapItem")) map = true;
            else if (c.equals("net.minecraftforge.common.WorldWorkerManager")) worker = true;
            else if (c.startsWith("com.chaosthedude.explorerscompass.")) explorer = true;
            else if (c.startsWith("com.chaosthedude.naturescompass.")) nature = true;
            else if (c.startsWith("java.util.concurrent.CompletableFuture$AsyncSupply")) handed = true;
            else if (c.startsWith("net.minecraft.server.level.ServerChunkCache")) chunks = true;
            else if (c.equals("net.minecraft.world.level.levelgen.structure.StructureCheck")) check = true;
            else if (c.equals("net.minecraft.world.level.chunk.ChunkGenerator")) generator = true;
            else if (c.startsWith("net.minecraft.world.level.biome.") || c.contains("BiomeSource")) biomes = true;
        }
        if (survey) return "the test's own land (a survey)";
        if (map) return "a map's picture";
        if (explorer && worker) return chunks ? "Explorer's Compass: land at a likely spot" : check ? "Explorer's Compass: checking a spot" : "Explorer's Compass: its loop";
        if (nature && worker) return biomes ? "Nature's Compass: sampling biomes" : "Nature's Compass: its loop";
        // a search the server thread runs itself (the game's own, through the chunk generator): at a spot's check, or in
        // the land it asks for there (which it waits for, running the chunk's steps handed to it meanwhile)
        if (generator && (check || chunks)) return chunks ? "a search on the server thread: land at a likely spot" : "a search on the server thread: checking a spot";
        // a chunk's step handed to the server thread by another thread, with no search of the server thread's own
        // around it: what a search off the server thread asks for at a likely spot
        if (handed && chunks) return "land for a search off the server thread";
        if (explorer) return "Explorer's Compass: other (its list at a right-click, a search's start)";
        if (nature) return "Nature's Compass: other (its list at a right-click, a search's start)";
        return OTHER;
    }

    /** The innermost frame that isn't Java's own: where an unnamed kind of work is. */
    private static String top(StackTraceElement[] stack) {
        for (StackTraceElement f : stack) {
            String c = f.getClassName();
            if (!c.startsWith("java.") && !c.startsWith("jdk.") && !c.startsWith("sun.")) return c + "." + f.getMethodName();
        }
        return stack.length == 0 ? "(no stack)" : stack[0].getClassName() + "." + stack[0].getMethodName();
    }

    private static String[] frames(StackTraceElement[] stack, int max) {
        String[] out = new String[Math.min(max, stack.length)];
        for (int i = 0; i < out.length; i++) out[i] = stack[i].getClassName() + "." + stack[i].getMethodName();
        return out;
    }

    private static long[] gc() {
        long count = 0, millis = 0;
        for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) {
            if (b.getCollectionCount() > 0) count += b.getCollectionCount();
            if (b.getCollectionTime() > 0) millis += b.getCollectionTime();
        }
        return new long[]{count, millis};
    }

    private static <K> Map<K, Long> sortedByValue(Map<K, Long> in) {
        Map<K, Long> out = new LinkedHashMap<>();
        in.entrySet().stream().sorted(Map.Entry.<K, Long>comparingByValue().reversed()).forEach(e -> out.put(e.getKey(), e.getValue()));
        return out;
    }

    private static double ms(long nanos) { return round(nanos / 1e6); }

    private static double round(double v) { return Math.round(v * 10.0) / 10.0; }
}
