package divine.core;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraftforge.common.MinecraftForge;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * The world's unlocked stages (D-015): one set for the whole world, saved with it, the same for every player.
 * Every gate in the pack asks here and keeps no list of its own. A stage is a name; it opens once and stays open
 * (only an admin command closes it again).
 * <p>
 * Reading is a plain field read from any thread. Changes happen on the server thread; each part that depends on the
 * stages recomputes once when told (onChange, or StagesChangedEvent), so nothing is checked per tick.
 */
public final class Stages {
    private static final Pattern NAME = Pattern.compile("[a-z0-9_]{1,64}");

    private static volatile Set<String> open = Set.of();
    private static volatile int version;
    private static volatile MinecraftServer loadedFor;
    private static final List<Consumer<Set<String>>> LISTENERS = new CopyOnWriteArrayList<>();

    /** On a client: the open stages as the server last told them (empty in a world whose server lacks the mod). */
    static volatile Set<String> client = Set.of();

    private Stages() { }

    /** Whether this stage is open in the running world. */
    public static boolean isOpen(String stage) { return open.contains(stage); }

    /** The open stages, sorted. Never changes: a change makes a new set. */
    public static Set<String> open() { return open; }

    /** Goes up at every change, for what other parts remember about the stages. */
    public static int version() { return version; }

    /** On a client, the open stages of the world it is in. */
    public static Set<String> clientOpen() { return client; }

    /** Whether a name can be a stage: lower-case letters, digits and underscores. */
    public static boolean validName(String stage) { return stage != null && NAME.matcher(stage).matches(); }

    /**
     * Runs on the server thread with the new set after every change, and after the world's stages are read at start.
     * For our own mods; scripts and other mods can listen to StagesChangedEvent.
     */
    public static void onChange(Consumer<Set<String>> listener) { LISTENERS.add(listener); }

    /**
     * Reads the world's stages. Safe to call more than once; the first caller after the overworld exists does the
     * work. A new world's spawn area generates right after the overworld loads, so parts that gate generation call
     * this when the overworld loads, before reading.
     */
    public static synchronized void load(MinecraftServer server) {
        if (loadedFor == server) return;
        DimensionDataStorage storage = server.overworld().getDataStorage();
        StageData data = storage.get(StageData::load, StageData.NAME);
        if (data == null) {
            data = storage.computeIfAbsent(StageData::load, StageData::new, StageData.NAME);
            // worlds from before the core existed kept their stages in divine_worldgen's stand-in list
            StageData old = storage.get(StageData::load, StageData.OLD_NAME);
            if (old != null && !old.stages.isEmpty()) {
                data.stages.addAll(old.stages);
                data.setDirty();
                DivineCore.LOG.info("divine_core: carried over {} stage(s) from divine_worldgen's list: {}", old.stages.size(), old.stages);
            }
        }
        loadedFor = server;
        publish(Set.copyOf(new TreeSet<>(data.stages)), null, false);
        DivineCore.LOG.info("divine_core: open stages: {}", open);
    }

    /** Opens or closes a stage. Returns whether anything changed. Server thread. */
    public static boolean set(MinecraftServer server, String stage, boolean opened) {
        if (!validName(stage)) throw new IllegalArgumentException("not a stage name: " + stage);
        load(server);
        StageData data = data(server);
        boolean changed = opened ? data.stages.add(stage) : data.stages.remove(stage);
        if (!changed) return false;
        data.setDirty();
        publish(Set.copyOf(new TreeSet<>(data.stages)), stage, opened);
        StageNetwork.sendToAll(server);
        Triggers.changed(server, stage, opened); // its commands, and the stages that were waiting for it
        return true;
    }

    /** Closes every stage. Returns how many were open. Server thread. */
    public static int reset(MinecraftServer server) {
        load(server);
        StageData data = data(server);
        int n = data.stages.size();
        Set<String> were = Set.copyOf(data.stages);
        Triggers.resetAll(server, were); // triggers that had fired are forgotten too
        if (n == 0) return 0;
        data.stages.clear();
        data.setDirty();
        publish(Set.of(), null, false);
        StageNetwork.sendToAll(server);
        return n;
    }

    /** Whether this server's stages have been read. */
    static boolean loaded(MinecraftServer server) { return loadedFor == server; }

    /** The server stopped: the next world starts from its own saved stages. */
    static synchronized void forget() {
        loadedFor = null;
        open = Set.of();
        version++;
    }

    static StageData data(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(StageData::load, StageData::new, StageData.NAME);
    }

    private static void publish(Set<String> now, String changed, boolean opened) {
        // sorted for display; lookups stay constant-time
        open = java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(new TreeSet<>(now)));
        version++;
        for (Consumer<Set<String>> l : LISTENERS) {
            try { l.accept(open); }
            catch (RuntimeException ex) { DivineCore.LOG.error("divine_core: a part failed to follow the stage change", ex); }
        }
        MinecraftForge.EVENT_BUS.post(new StagesChangedEvent(open, changed, opened));
    }
}
