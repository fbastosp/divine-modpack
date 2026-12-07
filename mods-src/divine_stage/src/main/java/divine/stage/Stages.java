package divine.stage;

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
    private static volatile List<String> order = List.of();
    private static volatile int version;
    private static volatile MinecraftServer loadedFor;
    private static final List<Consumer<Change>> BEFORE = new CopyOnWriteArrayList<>();
    private static final List<Consumer<Change>> AFTER = new CopyOnWriteArrayList<>();
    private static final List<Consumer<MinecraftServer>> DATAPACK = new CopyOnWriteArrayList<>();
    static final String STAGES = "stages";

    /**
     * What changed, for the mods that follow the stages (D-040). `why`: "stages" when the open stages changed or were
     * read at world start; "/divine reload" when the design's rules were read again.
     */
    public record Change(Set<String> open, String why) {
        /** The open stages changed (or were read at world start), rather than the design's rules. */
        public boolean stages() { return STAGES.equals(why); }
    }

    /** On a client: the open stages as the server last told them (empty in a world whose server lacks the mod). */
    static volatile Set<String> client = Set.of();

    private Stages() { }

    /** Whether this stage is open in the running world. */
    public static boolean isOpen(String stage) { return open.contains(stage); }

    /** The open stages, sorted. Never changes: a change makes a new set. */
    public static Set<String> open() { return open; }

    /**
     * The open stages in the order they opened, the first first; a stage locked and opened again goes to the end.
     * Saved with the world. For the values by stage: where two open stages set the same value, the stage opened last
     * wins (D-044). Never changes: a change makes a new list.
     */
    public static List<String> order() { return order; }

    /** Goes up at every change, for what other parts remember about the stages. */
    public static int version() { return version; }

    /** On a client, the open stages of the world it is in. */
    public static Set<String> clientOpen() { return client; }

    /** Whether a name can be a stage: lower-case letters, digits and underscores. */
    public static boolean validName(String stage) { return stage != null && NAME.matcher(stage).matches(); }

    /**
     * Runs on the server thread at every change, before players' games are told: what their games ask for as soon as
     * they hear (the recipe list) must be ready by then. For the mods that follow the stages (D-040).
     */
    public static void beforeTelling(Consumer<Change> listener) { BEFORE.add(listener); }

    /**
     * Runs on the server thread after every change, once players' games were told; also after the world's stages
     * are read at start, and after the design's rules are read again (/divine reload). For the mods that follow the
     * stages (D-040); scripts and other mods can listen to StagesChangedEvent.
     */
    public static void onChange(Consumer<Change> listener) { AFTER.add(listener); }

    /**
     * Runs on the server thread after a datapack reload (/reload), once the tags are new and what belongs to each
     * stage follows them. The game sends players the new data right after, and the stages go with it.
     */
    public static void onDatapackReload(Consumer<MinecraftServer> listener) { DATAPACK.add(listener); }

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
            // worlds from before this mod had its name kept their stages under divine_core's name (until D-040), or,
            // before the core existed, in divine_worldgen's stand-in list: the first one found is carried over
            for (String oldName : StageData.OLD_NAMES) {
                StageData old = storage.get(StageData::load, oldName);
                if (old == null || (old.stages.isEmpty() && old.fired.isEmpty())) continue;
                data.stages.addAll(old.stages);
                data.fired.addAll(old.fired);
                data.setDirty();
                DivineStage.LOG.info("divine_stage: carried over {} stage(s) from {}: {}", old.stages.size(), oldName, old.stages);
                break;
            }
        }
        loadedFor = server;
        publish(List.copyOf(data.stages), null, false);
        DivineStage.LOG.info("divine_stage: open stages: {} (in the order they opened: {})", open, order);
    }

    /** Opens or closes a stage. Returns whether anything changed. Server thread. */
    public static boolean set(MinecraftServer server, String stage, boolean opened) {
        if (!validName(stage)) throw new IllegalArgumentException("not a stage name: " + stage);
        load(server);
        StageData data = data(server);
        boolean changed = opened ? data.stages.add(stage) : data.stages.remove(stage); // an opened stage goes last
        if (!changed) return false;
        data.setDirty();
        publish(List.copyOf(data.stages), stage, opened); // the followers, and the players' games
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
        publish(List.of(), null, false);
        return n;
    }

    /** Whether this server's stages have been read. */
    static boolean loaded(MinecraftServer server) { return loadedFor == server; }

    /** The server stopped: the next world starts from its own saved stages. */
    static synchronized void forget() {
        loadedFor = null;
        open = Set.of();
        order = List.of();
        version++;
    }

    static StageData data(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(StageData::load, StageData::new, StageData.NAME);
    }

    private static void publish(List<String> inOrder, String changed, boolean opened) {
        // the order they opened in, for the values by stage (D-044); sorted for display, lookups constant-time
        order = List.copyOf(inOrder);
        open = java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(new TreeSet<>(inOrder)));
        version++;
        tell(new Change(open, STAGES), false);
        MinecraftForge.EVENT_BUS.post(new StagesChangedEvent(open, changed, opened));
    }

    /**
     * The open stages or the design's rules changed, in this order (D-040): what belongs to an open stage exists now;
     * the mods that follow get ready; players' games are told (`full`: with everything the followers send after the
     * game's own data, as when a player joins); the followers follow. Server thread.
     */
    static void tell(Change change, boolean full) {
        if (change.stages()) Content.setOpen(change.open());
        run(BEFORE, change);
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server != null) StageNetwork.sendToAll(server, full);
        run(AFTER, change);
    }

    /** A datapack reload: the tags are new (Content follows them already); the followers follow. Server thread. */
    static void datapackReloaded(MinecraftServer server) {
        for (Consumer<MinecraftServer> l : DATAPACK) {
            try { l.accept(server); }
            catch (RuntimeException ex) { DivineStage.LOG.error("divine_stage: a part failed to follow the datapack reload", ex); }
        }
    }

    private static void run(List<Consumer<Change>> listeners, Change change) {
        for (Consumer<Change> l : listeners) {
            try { l.accept(change); }
            catch (RuntimeException ex) { DivineStage.LOG.error("divine_stage: a part failed to follow the change ({})", change.why(), ex); }
        }
    }
}
