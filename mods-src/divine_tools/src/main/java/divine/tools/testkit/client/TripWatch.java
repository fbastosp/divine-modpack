package divine.tools.testkit.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * A trip through a portal as the player lives it (the client driver's step "trip"; docs/guides/test-tools.md): what
 * the screen shows, tick by tick, beside what the game's own server is doing meanwhile. It answers, with numbers, what
 * a person would say of a portal: did the swirl come, how fast, did stepping out stop the trip, did the game freeze, how
 * long did it take, where did I end up.
 * <ul>
 * <li><b>The player's side</b>, once a client tick: the dimension, the place, the swirl's strength (the game's own number,
 * 0 to 1, for any portal: it draws both the spin and the colour over the screen), the block at the feet, the screen in the
 * way (the "loading terrain" one).</li>
 * <li><b>The server's side</b>, once a server tick: when it began and how long its work took (a freeze is one long tick, or
 * a long wait before the next), and where the server has the player.</li>
 * </ul>
 * It names no portal mod: everything is read from the game itself, so one script judges vanilla's portal, a library's and
 * ours alike. One trip at a time. Threads: the client's side on the client thread, the server's on the server thread, each
 * into its own list; the server's is a concurrent queue, read when the trip ends (C-03, C-04).
 */
final class TripWatch {
    private record Seen(double ms, String dim, double x, double y, double z, float swirl, String feet, String screen) { }

    private record ServerTick(double ms, double workMs, String dim, double x, double y, double z) { }

    private static volatile TripWatch current;

    private final String name;
    private final long start = System.nanoTime();
    private final List<Seen> seen = new ArrayList<>();
    private final ConcurrentLinkedQueue<ServerTick> server = new ConcurrentLinkedQueue<>();
    private long tickStart;

    private TripWatch(String name) { this.name = name; }

    /** Begins watching. Client thread. */
    static void start(String name) { current = new TripWatch(name); }

    static boolean running() { return current != null; }

    /** One client tick is over. Client thread. */
    static void clientTick(Minecraft mc) {
        TripWatch w = current;
        LocalPlayer p = mc.player;
        if (w == null || p == null || mc.level == null) return;
        BlockState feet = mc.level.getBlockState(BlockPos.containing(p.getX(), p.getY() + 0.1, p.getZ()));
        w.seen.add(new Seen((System.nanoTime() - w.start) / 1e6, mc.level.dimension().location().toString(), p.getX(), p.getY(), p.getZ(),
                p.spinningEffectIntensity, String.valueOf(ForgeRegistries.BLOCKS.getKey(feet.getBlock())), mc.screen == null ? "" : mc.screen.getClass().getSimpleName()));
    }

    /** A server tick begins or is over. Server thread. */
    static void serverTick(TickEvent.ServerTickEvent e) {
        TripWatch w = current;
        if (w == null) return;
        long now = System.nanoTime();
        if (e.phase == TickEvent.Phase.START) { w.tickStart = now; return; }
        if (w.tickStart == 0) return; // the watch began in the middle of this tick
        MinecraftServer s = e.getServer();
        ServerPlayer p = s.getPlayerList().getPlayers().isEmpty() ? null : s.getPlayerList().getPlayers().get(0);
        w.server.add(new ServerTick((w.tickStart - w.start) / 1e6, (now - w.tickStart) / 1e6, p == null ? "" : p.level().dimension().location().toString(),
                p == null ? 0 : p.getX(), p == null ? 0 : p.getY(), p == null ? 0 : p.getZ()));
    }

    /** What a finished trip says: a line for the report, numbers for a script's expectations, every tick for a person. */
    record Result(String line, JsonObject numbers, JsonObject record) { }

    /** Ends the watch. Client thread. */
    static Result stop() {
        TripWatch w = current;
        current = null;
        return w == null ? null : w.result();
    }

    /**
     * What is around the player where the trip ended, read from the land the player's game has: of the 25 places within two
     * blocks, at the head's height, how many see the sky (0: a cave, or under something); of the 289 columns within eight
     * blocks, what share has water on top (1: open sea).
     */
    private static void around(JsonObject n) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        BlockPos head = BlockPos.containing(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ());
        int sky = 0, water = 0;
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
            if (mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, head.getX() + dx, head.getZ() + dz) <= head.getY()) sky++;
        for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++) {
            int x = head.getX() + dx, z = head.getZ() + dz;
            if (!mc.level.getBlockState(new BlockPos(x, mc.level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z)).getFluidState().isEmpty()) water++;
        }
        n.addProperty("endSeesSky", sky);
        n.addProperty("endWaterAround", round(water / 289.0));
    }

    private Result result() {
        String from = seen.isEmpty() ? "" : seen.get(0).dim;
        float max = 0;
        int first = -1, full = -1, screenTicks = 0;
        Seen arrived = null, landed = null;
        for (int i = 0; i < seen.size(); i++) {
            Seen s = seen.get(i);
            if (s.swirl > 0 && first < 0) first = i;
            if (s.swirl >= 0.999f && full < 0) full = i;
            max = Math.max(max, s.swirl);
            if (!s.screen.isEmpty()) screenTicks++;
            if (arrived == null && !s.dim.equals(from)) arrived = s;
            if (landed == null && arrived != null && !s.feet.endsWith("void_air")) landed = s; // the first tick the player's game has the land there
        }
        // where the player stands once everything has settled: the last look, in the dimension the trip ended in
        Seen end = seen.isEmpty() ? null : seen.get(seen.size() - 1);
        double longest = 0, longestAt = 0, slowSum = 0, stopped = (System.nanoTime() - start) / 1e6;
        // from one tick's start to the next one's: a wait between ticks (a player's packet asking for land that isn't there)
        // stands the server still as much as one inside a tick. The last one runs to the watch's end: a server still
        // standing still by then has no next tick to say so
        List<ServerTick> ticks = new ArrayList<>(server);
        for (int i = 0; i < ticks.size(); i++) {
            ServerTick t = ticks.get(i);
            double took = Math.max(t.workMs, (i + 1 < ticks.size() ? ticks.get(i + 1).ms : stopped) - t.ms);
            if (took > longest) { longest = took; longestAt = t.ms; }
            if (took > 55) slowSum += took - 50;
        }
        JsonObject n = new JsonObject();
        n.addProperty("swirlMax", round(max));
        n.addProperty("swirlFirstTick", first);
        n.addProperty("swirlFullTick", full);
        n.addProperty("arrived", arrived == null ? "nowhere" : arrived.dim);
        n.addProperty("arrivedMs", arrived == null ? -1 : round(arrived.ms));
        n.addProperty("arrivedInPortal", landed != null && landed.feet.contains("portal") ? 1 : 0); // or in its frame, or beside it
        n.addProperty("longestServerTickMs", round(longest));
        n.addProperty("serverLateMs", round(slowSum));
        n.addProperty("screenTicks", screenTicks);
        if (end != null) {
            n.addProperty("endDim", end.dim);
            n.addProperty("endX", round(end.x));
            n.addProperty("endY", round(end.y));
            n.addProperty("endZ", round(end.z));
            n.addProperty("endFeet", end.feet);
            n.addProperty("endSwirl", round(end.swirl));
            n.addProperty("endInPortal", end.feet.contains("portal") ? 1 : 0); // by what the block is called: vanilla's, a library's and ours all say so
        }
        around(n);
        String line = String.format(Locale.ROOT, "trip \"%s\": %d ticks watched; swirl %s; %s; the server's longest tick %.0f ms (begun at %.1f s), %.0f ms in all over 50; a screen in the way for %d ticks; at the end in %s at %.1f %.1f %.1f, feet in %s, %s of 25 places around see the sky, %s of the land around under water",
                name, seen.size(),
                max == 0 ? "never came" : String.format(Locale.ROOT, "from tick %d, strongest %.2f%s", first, max, full >= 0 ? ", full at tick " + full : ""),
                arrived == null ? "never left " + from : String.format(Locale.ROOT, "arrived in %s after %.1f s", arrived.dim, arrived.ms / 1000),
                longest, longestAt / 1000, slowSum, screenTicks, end == null ? "?" : end.dim, end == null ? 0 : end.x, end == null ? 0 : end.y, end == null ? 0 : end.z, end == null ? "?" : end.feet,
                n.has("endSeesSky") ? n.get("endSeesSky").getAsString() : "?", n.has("endWaterAround") ? n.get("endWaterAround").getAsString() : "?");
        JsonObject record = new JsonObject();
        record.addProperty("name", name);
        record.add("numbers", n);
        JsonArray client = new JsonArray(), srv = new JsonArray();
        for (Seen s : seen) client.add(String.format(Locale.ROOT, "%.0f ms | %s | %.2f %.2f %.2f | swirl %.3f | %s | %s", s.ms, s.dim, s.x, s.y, s.z, s.swirl, s.feet, s.screen));
        for (ServerTick t : server) srv.add(String.format(Locale.ROOT, "%.0f ms | worked %.1f ms | %s | %.2f %.2f %.2f", t.ms, t.workMs, t.dim, t.x, t.y, t.z));
        record.add("client", client);
        record.add("server", srv);
        return new Result(line, n, record);
    }

    private static double round(double v) { return Math.round(v * 1000) / 1000.0; }
}
