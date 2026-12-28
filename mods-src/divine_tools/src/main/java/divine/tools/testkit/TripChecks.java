package divine.tools.testkit;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Trips through portals, there and back, many times over (/testkit trips start PLAYER FRAME IGNITER PLACES NAME, then
 * /testkit trips result): for places picked at random, a frame of that block is built in the air of the player's
 * dimension, lit by the test player's own click with that item, walked into, and walked back through. Each arrival is
 * looked at: open sky or a cave, dry land or water around, how far from the matching place, how long it took; each way
 * back must end in the very portal used. It names no portal mod and calls none of its code: what it does is what a player
 * does (creative, so nobody waits 4 seconds each time; the swirl's timing is the client test's).
 * <p>
 * The game's land around the player is kept small meanwhile (a view of 2 chunks), so the times are the trips' own. Writes
 * divine_testkit/trips-NAME.json. One run at a time; server thread; forgotten when the server stops (C-08).
 */
final class TripChecks {
    private enum Step { LAND, BUILD, IN, OUT, BACK }

    private static TripChecks run;

    private final ServerPlayer player;
    private final ServerLevel home;
    private final Block frame;
    private final ItemStack igniter;
    private final int places, view;
    private final String name;
    private final Random dice = new Random(20261228L);

    private Step step = Step.LAND;
    private int done, waited;
    private BlockPos corner;       // the opening's lowest corner on this side
    private Vec3 arrived;
    private long since;
    private long tickStart;
    private double longestTick;
    private String longestWhen = "";

    private int dry, water, cave, air, back;
    private final List<Double> there = new ArrayList<>(), andBack = new ArrayList<>(), far = new ArrayList<>();
    private final List<String> lines = new ArrayList<>(), wrong = new ArrayList<>();

    private TripChecks(ServerPlayer player, Block frame, ItemStack igniter, int places, String name) {
        this.player = player;
        this.home = player.serverLevel();
        this.frame = frame;
        this.igniter = igniter;
        this.places = places;
        this.name = name;
        this.view = player.server.getPlayerList().getViewDistance();
        player.server.getPlayerList().setViewDistance(2);
        player.setGameMode(GameType.CREATIVE);
    }

    static String start(ServerPlayer player, Block frame, ItemStack igniter, int places, String name) {
        run = new TripChecks(player, frame, igniter, places, name);
        return places + " trips begin in " + player.level().dimension().location();
    }

    static void forget() { run = null; }

    /** A server tick begins: how long its work takes is the server standing still. */
    static void tickStarts() { if (run != null) run.tickStart = System.nanoTime(); }

    static void tick() {
        TripChecks r = run;
        if (r == null || r.done >= r.places) return;
        double took = r.tickStart == 0 || r.step == Step.BUILD ? 0 : (System.nanoTime() - r.tickStart) / 1e6;
        if (took > r.longestTick) { r.longestTick = took; r.longestWhen = r.step + (r.corner == null ? "" : " of the trip from " + r.corner.toShortString()); }
        r.go();
        if (r.done >= r.places) r.end();
    }

    private void next(Step s) { step = s; waited = 0; }

    private void wrong(String what) {
        wrong.add("from " + corner.toShortString() + ": " + what);
        lines.add("WRONG: from " + corner.toShortString() + ": " + what);
        done++;
        if (player.level() != home) player.teleportTo(home, corner.getX(), corner.getY() + 20, corner.getZ(), 0, 0);
        player.hasChangedDimension();
        next(Step.LAND);
        corner = null;
    }

    private void go() {
        waited++;
        switch (step) {
            case LAND -> {
                if (corner == null) corner = new BlockPos(dice.nextInt(20001) - 10000, 201, dice.nextInt(20001) - 10000);
                ChunkPos c = new ChunkPos(corner);
                if (waited % 100 == 1) home.getChunkSource().addRegionTicket(TicketType.PORTAL, c, 1, corner);
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (home.getChunkSource().getChunkNow(c.x + dx, c.z + dz) == null) return;
                next(Step.BUILD);
            }
            case BUILD -> {
                if (waited == 1) {
                    for (int x = -1; x <= 2; x++) for (int z = -2; z <= 2; z++) home.setBlockAndUpdate(corner.offset(x, -1, z), Blocks.GLASS.defaultBlockState());
                    for (int x = -1; x <= 2; x++) for (int y = -1; y <= 3; y++) if (x == -1 || x == 2 || y == -1 || y == 3) home.setBlockAndUpdate(corner.offset(x, y, 0), frame.defaultBlockState());
                    player.teleportTo(home, corner.getX() + 1, corner.getY(), corner.getZ() + 2.5, 180, 0);
                    return;
                }
                if (waited < 15) return; // out of the last portal for longer than the 10 ticks nobody may go back in
                ItemStack held = igniter.copy();
                player.setItemInHand(InteractionHand.MAIN_HAND, held);
                BlockPos under = corner.below();
                player.gameMode.useItemOn(player, home, held, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(under).add(0, 0.5, 0), Direction.UP, under, false));
                if (!portal(home.getBlockState(corner.offset(1, 2, 0)))) { wrong("the click didn't light it"); return; }
                player.teleportTo(home, corner.getX() + 1, corner.getY(), corner.getZ() + 0.5, 180, 0);
                since = System.nanoTime();
                next(Step.IN);
            }
            case IN -> {
                if (player.level() == home) { if (waited > 2400) wrong("no trip after two minutes"); return; }
                there.add((System.nanoTime() - since) / 1e6);
                arrived = player.position();
                look(player.serverLevel());
                player.hasChangedDimension(); // what a person's game answers once it is there
                next(Step.OUT);
            }
            case OUT -> {
                if (waited == 1) player.teleportTo(player.serverLevel(), arrived.x, arrived.y + 40, arrived.z, 0, 0);
                if (waited < 15) return;
                player.setDeltaMovement(Vec3.ZERO);
                player.teleportTo(player.serverLevel(), arrived.x, arrived.y, arrived.z, 0, 0);
                since = System.nanoTime();
                next(Step.BACK);
            }
            case BACK -> {
                if (player.level() != home) { if (waited > 2400) wrong("no way back after two minutes"); return; }
                andBack.add((System.nanoTime() - since) / 1e6);
                BlockPos at = player.blockPosition();
                player.hasChangedDimension();
                if (at.getX() < corner.getX() || at.getX() > corner.getX() + 1 || at.getZ() != corner.getZ() || at.getY() < corner.getY() || at.getY() > corner.getY() + 2) {
                    wrong("came back at " + at.toShortString());
                    return;
                }
                back++;
                done++;
                corner = null;
                next(Step.LAND);
            }
        }
    }

    private static boolean portal(BlockState s) {
        return s.hasProperty(BlockStateProperties.HORIZONTAL_AXIS) && String.valueOf(ForgeRegistries.BLOCKS.getKey(s.getBlock())).contains("portal");
    }

    /** Where the trip came out. */
    private void look(ServerLevel level) {
        BlockPos at = player.blockPosition();
        BlockState s = level.getBlockState(at);
        boolean in = portal(s), alongX = !in || s.getValue(BlockStateProperties.HORIZONTAL_AXIS) == Direction.Axis.X;
        BlockPos low = at;
        while (portal(level.getBlockState(low.below()))) low = low.below();
        // open sky over a place somebody can step to, within three blocks before or behind the portal; and something to step on
        boolean sky = false, ground = false;
        for (int out = -3; out <= 3; out++) for (int along = -1; along <= 2; along++) {
            if (out == 0) continue;
            BlockPos p = alongX ? low.offset(along, 0, out) : low.offset(out, 0, along);
            sky |= level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()) <= p.getY() + 1;
            ground |= Math.abs(out) == 2 && level.getBlockState(p.below()).isSolid();
        }
        int wet = 0;
        for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++) {
            int x = low.getX() + dx, z = low.getZ() + dz;
            if (!level.getBlockState(new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z)).getFluidState().isEmpty()) wet++;
        }
        double distance = Math.hypot(low.getX() - corner.getX(), low.getZ() - corner.getZ());
        far.add(distance);
        String what;
        if (!in) { what = "beside its portal"; wrong.add("from " + corner.toShortString() + ": arrived beside the portal at " + at.toShortString()); }
        else if (!sky) { what = "underground"; cave++; }
        else if (!ground) { what = wet > 144 ? "in the air over water" : "in the air"; air++; }
        else if (wet > 144) { what = "with water around"; water++; }
        else { what = "dry"; dry++; }
        lines.add(String.format(Locale.ROOT, "from %s to %s: %s (%.0f blocks from the matching place, on %s, water on %d of 289 columns around, %.1f s)", corner.toShortString(), low.toShortString(), what, distance,
                ForgeRegistries.BLOCKS.getKey(level.getBlockState((alongX ? low.offset(0, -1, 1) : low.offset(1, -1, 0))).getBlock()), wet, there.get(there.size() - 1) / 1000));
    }

    private void end() {
        player.server.getPlayerList().setViewDistance(view);
        JsonObject o = new JsonObject();
        o.addProperty("summary", summary());
        JsonArray l = new JsonArray();
        lines.forEach(l::add);
        o.add("trips", l);
        try {
            Path dir = FMLPaths.GAMEDIR.get().resolve(DivineTestkit.NAME);
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("trips-" + name + ".json"), new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(o), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            DivineTestkit.LOG.error("divine_testkit: could not write the trips", ex);
        }
    }

    private static double at(List<Double> list, double share) {
        if (list.isEmpty()) return -1;
        List<Double> s = new ArrayList<>(list);
        s.sort(null);
        return s.get(Math.min(s.size() - 1, (int) (share * s.size())));
    }

    private String summary() {
        return String.format(Locale.ROOT, "%d of %d trips done: %d on dry land under the sky, %d with water around, %d in the air, %d underground; %d back in the very portal used; from the matching place %.0f blocks (median), %.0f at the farthest; "
                        + "there %.1f s (median), %.1f at the longest; back %.1f s (median), %.1f at the longest; the server's longest tick %.0f ms (%s); wrong: %d%s", done, places, dry, water, air, cave, back, at(far, 0.5), at(far, 1),
                at(there, 0.5) / 1000, at(there, 1) / 1000, at(andBack, 0.5) / 1000, at(andBack, 1) / 1000, longestTick, longestWhen, wrong.size(), wrong.isEmpty() ? "" : " (" + String.join("; ", wrong) + ")");
    }

    static String result() { return run == null ? "no trips were started" : run.summary(); }
}
