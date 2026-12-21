package divine.patches.fixes.minecraft;

import divine.patches.DivinePatches;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

/**
 * A new map's picture, worked out off the server thread (minecraft_map_picture_off_thread; D-083;
 * docs/systems/patches.md). A treasure or explorer map is made with a picture already on it: the outline of land and
 * water around its target (MapItem.renderBiomePreviewMap). For that the game asks the biome at 16,384 places, one after
 * the other, on the server thread, wherever the map is made: a chest's loot, a cartographer's trade, a mod's own map.
 * With a pack's biome mods each answer goes through all of them: 6.5 s without a tick on the old instance, for every
 * map, however the search for its target was run.
 * <p>
 * Here the 16,384 answers are worked out by the game's own worker threads (the ones that make new land, which ask the
 * same question the same way for every new chunk), a row of the picture at a time; when they are in, the server thread
 * runs the game's own drawing method, which is given the answers in the order it asks instead of asking again
 * (MapItemPictureMixin). The picture is the game's own, drawn by its own code: the same answers (a loaded chunk's own
 * biomes where the land is loaded, the biome map elsewhere, as the game reads them), the same colours, and whatever
 * another mod changes in that method. The map exists at once, as before; its picture lands when it is worked out. Code
 * that must hand a map over finished can ask for the picture first (prepare) and make the map when it is there.
 * <p>
 * A picture depends only on the dimension, the map's middle and its scale, so the last few are kept a few minutes: a
 * second map to the same target (the same trade bought again, a chest's table rolled again) is drawn at once (C-26: 16
 * pictures at most, each 16 KB, five minutes). Pictures are worked out one at a time, so a burst of maps can't crowd
 * new land off the worker threads; more than 64 waiting, and a map is drawn the game's own way. When the server stops,
 * the maps still waiting get their picture before the world is saved. Counted (C-24), said when the server stops.
 * Threads: everything on the server thread but row, which runs on the game's worker threads and touches only its own
 * picture's array (handed back by the future that ends it, C-04).
 */
@Mod.EventBusSubscriber(modid = DivinePatches.MOD_ID)
public final class MapPictures {
    private static final int SIDE = 128, KEPT = 16, WAITING_LIMIT = 64;
    private static final long KEPT_NANOS = TimeUnit.MINUTES.toNanos(5);
    private static final long STOP_WAIT_NANOS = TimeUnit.SECONDS.toNanos(15);

    /** Which picture: a dimension, a map's middle and its scale. */
    private record Key(ResourceKey<Level> dimension, int centerX, int centerZ, byte scale) { }

    /** One picture: where its land is water, and what waits for it. */
    private static final class Picture {
        final Key key;
        final ServerLevel level;
        final boolean[] water = new boolean[SIDE * SIDE];
        /** What to do once it is worked out (the server thread); null once it is. */
        List<Runnable> waiting = new ArrayList<>();
        CompletableFuture<Void> rows;
        boolean done, failed;
        long doneNanos;
        /** Where the game's drawing method is in the picture while it is replayed. */
        int next;

        Picture(Key key, ServerLevel level) {
            this.key = key;
            this.level = level;
        }
    }

    // all of these: the server thread only
    private static final Map<Key, Picture> PICTURES = new LinkedHashMap<>();
    private static final ArrayDeque<Picture> QUEUE = new ArrayDeque<>();
    private static Picture working;
    private static Picture replaying;
    private static Holder<Biome> standInBiome;
    private static MinecraftServer server;
    /** pictures worked out off the server thread; maps drawn from one; maps drawn the game's own way; the time off the server thread */
    private static long drawn, maps, gameWay, nanosOff;
    private static boolean logged;
    /** Set as the server stops: no picture is begun any more, and one left unfinished counts as not worked out. */
    private static boolean serverStopping;

    private MapPictures() { }

    /** Whether the fix is on (its switch, read at mod setup). */
    public static boolean on() {
        return DivinePatches.on(MinecraftFixes.MAP_PICTURE_OFF_THREAD);
    }

    // ------------------------------------------------------------------ asked by the game's drawing method

    /**
     * The game is about to draw a map's picture (MapItem.renderBiomePreviewMap): true when it is taken over (worked
     * out off the server thread, drawn when it is there), false when the game must draw it its own way now.
     *
     * @param draw the game's own drawing method, to run on the server thread once the answers are in
     */
    public static boolean take(ServerLevel level, ItemStack map, BiConsumer<ServerLevel, ItemStack> draw) {
        MinecraftServer s = level.getServer();
        if (!on() || !s.isSameThread()) return false;
        MapItemSavedData data = MapItem.getSavedData(map, level);
        Integer id = MapItem.getMapId(map);
        if (data == null || id == null || level.dimension() != data.dimension) return false; // the game draws nothing then
        Key key = new Key(level.dimension(), data.centerX, data.centerZ, data.scale);
        if (!s.isRunning() || serverStopping) {
            // the server is stopping: no picture is begun any more (the map can't wait for one: the world is about to be
            // saved), but one already worked out is still what the map is drawn from
            Picture kept = server == s ? PICTURES.get(key) : null;
            if (kept == null || !kept.done || kept.failed) return false;
            replay(kept, id, draw);
            return true;
        }
        Picture picture = picture(s, level, key);
        if (picture == null) {
            gameWay++;
            return false;
        }
        int mapId = id;
        whenThere(picture, () -> replay(picture, mapId, draw));
        return true;
    }

    /** While the game's drawing method is replayed: it doesn't ask the biome. */
    public static boolean replaying() {
        return replaying != null;
    }

    /**
     * While the game's drawing method is replayed: what it gets in place of the biome it didn't ask for. Never read by
     * the game (its next call, "is this biome water on a map", is answered from the picture); a real biome all the
     * same, so that another mod's code between the two calls finds one.
     */
    public static Holder<Biome> standInBiome() {
        return standInBiome;
    }

    /** While the game's drawing method is replayed: its next answer, in the order it asks (row by row). */
    public static boolean nextIsWater() {
        Picture p = replaying;
        return p.next < p.water.length && p.water[p.next++];
    }

    // ------------------------------------------------------------------ asked by code that hands maps over

    /**
     * The picture a map to this place would get, worked out ahead: then runs on the server thread once it is there (at
     * once if it already is, or if pictures aren't taken over), and a map made right then is drawn without a wait.
     * For code that must hand a map over finished (a mod that fills a map in when its search ends).
     */
    public static void prepare(ServerLevel level, int x, int z, int scale, Runnable then) {
        MinecraftServer s = level.getServer();
        if (!on() || !s.isSameThread() || !s.isRunning()) {
            then.run();
            return;
        }
        Picture picture = picture(s, level, keyOfMapTo(level, x, z, scale));
        if (picture == null) then.run();
        else whenThere(picture, then);
    }

    /** Whether a map to this place would be drawn without a wait: its picture is kept, or pictures aren't taken over right now. */
    public static boolean ready(ServerLevel level, int x, int z, int scale) {
        MinecraftServer s = level.getServer();
        if (!on() || !s.isSameThread() || !s.isRunning()) return true;
        if (server != s) return false;
        Picture picture = PICTURES.get(keyOfMapTo(level, x, z, scale));
        return picture != null && picture.done;
    }

    /** The picture of a map made for this target: a map's middle, as the game works it out (MapItemSavedData.createFresh). */
    private static Key keyOfMapTo(ServerLevel level, int x, int z, int scale) {
        return new Key(level.dimension(), middle(x, scale), middle(z, scale), (byte) scale);
    }

    /** A map's middle along one axis, for a target there: the middle of the square of the map's size the target falls in, as the game lays maps out. */
    static int middle(int target, int scale) {
        int size = SIDE * (1 << scale);
        return Math.floorDiv(target + 64, size) * size + size / 2 - 64;
    }

    // ------------------------------------------------------------------ the pictures

    /** The picture for this key: kept, being worked out, or begun now; null when too many wait already. */
    private static Picture picture(MinecraftServer s, ServerLevel level, Key key) {
        if (server != s) forget(); // another world (C-08)
        server = s;
        long now = System.nanoTime();
        for (Iterator<Picture> it = PICTURES.values().iterator(); it.hasNext(); ) {
            Picture old = it.next();
            if (old.done && now - old.doneNanos > KEPT_NANOS) it.remove();
        }
        Picture picture = PICTURES.get(key);
        if (picture != null) return picture;
        if (QUEUE.size() >= WAITING_LIMIT) return null;
        picture = new Picture(key, level);
        PICTURES.put(key, picture);
        QUEUE.add(picture);
        workOnNext();
        if (!logged) {
            logged = true;
            DivinePatches.LOG.info("divine_patches: a new map's picture is worked out off the server thread (minecraft_map_picture_off_thread)");
        }
        return picture;
    }

    private static void whenThere(Picture picture, Runnable then) {
        if (picture.done) then.run();
        else picture.waiting.add(then);
    }

    /** One picture at a time: its 128 rows go to the game's worker threads, and it comes back to the server thread when all are in. */
    private static void workOnNext() {
        if (working != null || serverStopping) return;
        Picture picture = QUEUE.poll();
        if (picture == null) return;
        working = picture;
        begin(picture);
    }

    /** A picture's 128 rows handed to the game's worker threads; when all are in, it comes back to the server thread (there). */
    private static void begin(Picture picture) {
        MinecraftServer s = server;
        ServerLevel level = picture.level;
        ServerChunkCache chunks = level.getChunkSource();
        BiomeSource source = chunks.getGenerator().getBiomeSource();
        Climate.Sampler sampler = chunks.randomState().sampler();
        // the biome at a place, as the game reads it for a map: the chunk's own where the chunk is loaded, the biome map elsewhere
        BiomeManager biomes = level.getBiomeManager().withDifferentSource((qx, qy, qz) ->
                chunks.getChunkForLighting(QuartPos.toSection(qx), QuartPos.toSection(qz)) instanceof ChunkAccess loaded
                        ? loaded.getNoiseBiome(qx, qy, qz) : source.getNoiseBiome(qx, qy, qz, sampler));
        int step = 1 << picture.key.scale(), left = picture.key.centerX() / step - 64, top = picture.key.centerZ() / step - 64;
        long t0 = System.nanoTime();
        CompletableFuture<?>[] rows = new CompletableFuture<?>[SIDE];
        for (int r = 0; r < SIDE; r++) {
            int row = r;
            rows[r] = CompletableFuture.runAsync(() -> row(picture.water, row, biomes, step, left, top), Util.backgroundExecutor());
        }
        picture.rows = CompletableFuture.allOf(rows);
        picture.rows.whenComplete((nothing, error) -> {
            long nanos = System.nanoTime() - t0;
            // back to the server thread; a server that has stopped runs this at once on the thread that hands it, so it looks where it is
            if (s.isRunning()) s.execute(() -> { if (s.isSameThread()) there(picture, error, false, nanos); });
        });
    }

    /** One row of a picture: where the biome is water, as the game's drawing method asks it (the game's worker threads). */
    private static void row(boolean[] water, int row, BiomeManager biomes, int step, int left, int top) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int column = 0; column < SIDE; column++) {
            water[row * SIDE + column] = biomes.getBiome(pos.set((left + column) * step, 0, (top + row) * step)).is(BiomeTags.WATER_ON_MAP_OUTLINES);
        }
    }

    /**
     * A picture is worked out, or couldn't be (an error, said; or left unfinished as the server stops: the game then
     * draws its maps its own way): what waited for it runs, and the next one begins. The server thread.
     */
    private static void there(Picture picture, Throwable error, boolean unfinished, long nanos) {
        if (picture.done) return; // finished already as the server began to stop
        picture.done = true;
        picture.doneNanos = System.nanoTime();
        if (error != null || unfinished) {
            picture.failed = true;
            PICTURES.remove(picture.key, picture);
            if (error != null) DivinePatches.LOG.error("divine_patches: a map's picture could not be worked out off the server thread; the game draws it its own way (minecraft_map_picture_off_thread)", error);
        } else {
            drawn++;
            nanosOff += nanos;
            int kept = 0;
            for (Picture p : PICTURES.values()) if (p.done) kept++;
            for (Iterator<Picture> it = PICTURES.values().iterator(); kept > KEPT && it.hasNext(); ) {
                if (it.next().done) { it.remove(); kept--; }
            }
        }
        if (working == picture) working = null;
        List<Runnable> waiting = picture.waiting;
        picture.waiting = null;
        for (Runnable then : waiting) {
            try {
                then.run();
            } catch (RuntimeException | LinkageError e) {
                DivinePatches.LOG.error("divine_patches: a map could not be drawn from its picture (minecraft_map_picture_off_thread)", e);
            }
        }
        workOnNext();
    }

    /**
     * The game's own drawing method, run on the server thread for the map with this number; while it runs it is given
     * the picture's answers instead of asking the biome (a picture that couldn't be worked out: it asks, as always).
     */
    private static void replay(Picture picture, int mapId, BiConsumer<ServerLevel, ItemStack> draw) {
        ItemStack carrier = new ItemStack(Items.FILLED_MAP);
        carrier.getOrCreateTag().putInt("map", mapId);
        if (picture.failed) {
            gameWay++;
            draw.accept(picture.level, carrier);
            return;
        }
        maps++;
        picture.next = 0;
        Registry<Biome> biomes = picture.level.registryAccess().registryOrThrow(Registries.BIOME);
        standInBiome = biomes.getHolder(Biomes.PLAINS).map(plains -> (Holder<Biome>) plains).orElseGet(() -> biomes.holders().findFirst().map(any -> (Holder<Biome>) any).orElse(null));
        replaying = picture;
        try {
            draw.accept(picture.level, carrier);
        } finally {
            replaying = null;
            standInBiome = null;
        }
    }

    // ------------------------------------------------------------------ the server stops

    /**
     * The server begins to stop (the world is still open): the maps waiting for a picture get it now, before the world
     * is saved. The server thread waits for the one being worked out, then has each waiting one worked out the same way
     * (the game's worker threads, all of them on one picture) and waits for it: 15 s for them all. One not in by then
     * is drawn the game's own way, on the server thread, as the game always did (a map is never left without its
     * picture: it is only drawn when the map is made).
     */
    @SubscribeEvent
    public static void stopping(ServerStoppingEvent e) {
        if (server != e.getServer()) return;
        Picture now = working != null && !working.done ? working : null;
        int left = QUEUE.size() + (now != null ? 1 : 0);
        if (left == 0) return;
        serverStopping = true; // from here pictures are only begun below, one at a time, the server thread waiting
        long deadline = System.nanoTime() + STOP_WAIT_NANOS;
        int late = 0;
        for (Picture picture = now != null ? now : QUEUE.poll(); picture != null; picture = QUEUE.poll()) {
            if (picture.done) continue;
            boolean inTime = System.nanoTime() < deadline;
            if (inTime) {
                if (picture.rows == null) begin(picture);
                try {
                    picture.rows.get(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
                } catch (Exception notIn) {
                    inTime = false; // not in time, or it failed: its maps are drawn the game's own way
                }
            }
            if (!inTime) late++;
            there(picture, null, !inTime, 0);
        }
        DivinePatches.LOG.info("divine_patches: {} map picture(s) still waited as the server began to stop; their maps were drawn before the world is saved{} (minecraft_map_picture_off_thread)",
                left, late == 0 ? "" : ", " + late + " of them the game's own way (not worked out in " + TimeUnit.NANOSECONDS.toSeconds(STOP_WAIT_NANOS) + " s)");
    }

    /** The server has stopped: nothing of its pictures is kept; what was counted goes to the log (C-08). */
    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        if (server != e.getServer()) return;
        if (drawn + maps + gameWay > 0) {
            DivinePatches.LOG.info(String.format(Locale.ROOT, "divine_patches: %d map(s) drawn from %d picture(s) worked out off the server thread (%.1f s in all, off it); "
                    + "%d map(s) drawn the game's own way (minecraft_map_picture_off_thread)", maps, drawn, nanosOff / 1e9, gameWay));
        }
        forget();
    }

    private static void forget() {
        PICTURES.clear();
        QUEUE.clear();
        working = null;
        replaying = null;
        standInBiome = null;
        server = null;
        drawn = maps = gameWay = nanosOff = 0;
        logged = false;
        serverStopping = false;
    }
}
