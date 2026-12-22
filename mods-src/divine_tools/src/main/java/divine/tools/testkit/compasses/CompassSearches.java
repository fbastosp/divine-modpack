package divine.tools.testkit.compasses;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import divine.tools.testkit.DivineTestkit;
import divine.tools.testkit.TestPlayers;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The test player searches with Explorer's Compass and Nature's Compass (tools\finders-measure.ps1, the finders test;
 * docs/guides/test-tools.md). A person picks a structure or a biome in the compass's screen, and the game client sends
 * the choice to the server; the server then calls the compass's own search with the compass the player holds. The test
 * player has no screen, so the test kit makes that same call: the compass put in its main hand, the search started from
 * where it stands, as the server does on the client's message. What the search writes into the compass (searching,
 * found with its place, not found with how far it looked) is read every tick, timed, logged, and kept for
 * /testkit compass result.
 * <p>
 * Written for Explorer's Compass 1.4.0 and Nature's Compass 1.12.0 (and their 1.3.3 and 1.11.2), whose search methods
 * are reached by reflection: when one can't be reached the command says so and nothing is searched (C-28, C-32). The
 * test kit never ships and may look inside a mod (D-050). Threads: the server thread only (commands, the tick). Nothing
 * outlives the server (C-08).
 */
public final class CompassSearches {
    /** Which compass. */
    public enum Kind {
        EXPLORER("explorerscompass", "com.chaosthedude.explorerscompass.items.ExplorersCompassItem",
                "com.chaosthedude.explorerscompass.util.StructureUtils", "getAllowedStructureKeys"),
        NATURE("naturescompass", "com.chaosthedude.naturescompass.items.NaturesCompassItem",
                "com.chaosthedude.naturescompass.util.BiomeUtils", "getAllowedBiomeKeys");

        final String id, itemClass, utilClass, listMethod;

        Kind(String id, String itemClass, String utilClass, String listMethod) {
            this.id = id;
            this.itemClass = itemClass;
            this.utilClass = utilClass;
            this.listMethod = listMethod;
        }

        public static Kind of(String word) {
            return word.toLowerCase(Locale.ROOT).startsWith("n") ? NATURE : EXPLORER;
        }
    }

    /** The compass's own states, as it writes them into its item (CompassState in both mods). */
    private static final int INACTIVE = 0, SEARCHING = 1, FOUND = 2, NOT_FOUND = 3;

    /** One search watched per player and compass: the last one asked for. */
    private static final Map<String, Run> RUNS = new ConcurrentHashMap<>();

    private CompassSearches() { }

    private static final class Run {
        final Kind kind;
        final String what;
        final ServerPlayer player;
        final ItemStack compass;
        final BlockPos from;
        final String dimension;
        final long startNanos = System.nanoTime();
        int ticks;
        String result; // null while it searches

        Run(Kind kind, String what, ServerPlayer player, ItemStack compass) {
            this.kind = kind;
            this.what = what;
            this.player = player;
            this.compass = compass;
            this.from = player.blockPosition();
            this.dimension = player.level().dimension().location().toString();
        }
    }

    // ------------------------------------------------------------------ commands

    /** The player searches for a structure (Explorer's Compass; group: every structure of that structure set) or a biome (Nature's Compass). */
    public static String search(ServerPlayer player, Kind kind, ResourceLocation what, boolean group) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(kind.id, kind.id));
        if (item == null || !ForgeRegistries.ITEMS.containsKey(new ResourceLocation(kind.id, kind.id))) return "the mod " + kind.id + " isn't installed";
        ItemStack compass = intoHand(player, item);
        ServerLevel level = player.serverLevel();
        BlockPos from = player.blockPosition();
        Run run = new Run(kind, what + (group ? " (group)" : ""), player, compass);
        try {
            if (kind == Kind.EXPLORER) searchForStructure(item, level, player, from, what, group, compass);
            else method(item.getClass(), "searchForBiome", 5).invoke(item, level, player, what, from, compass);
        } catch (InvocationTargetException ex) {
            DivineTestkit.LOG.warn("divine_testkit: the search of {} for {} failed", kind.id, what, ex.getCause());
            return "the search failed: " + ex.getCause();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            DivineTestkit.LOG.warn("divine_testkit: the search of {} can't be reached (written for Explorer's Compass 1.4.0 and Nature's Compass 1.12.0)", kind.id, ex);
            return "the search of " + kind.id + " can't be reached: " + ex;
        }
        RUNS.put(key(player, kind), run);
        look(run); // one that ended at once (nothing to search) is known now
        return player.getGameProfile().getName() + " searches with " + kind.id + " for " + run.what + " from " + from.getX() + " " + from.getY() + " " + from.getZ()
                + " in " + run.dimension + (run.result == null ? "" : ": " + run.result);
    }

    /**
     * The player's compass of this kind, in its main hand, as a person has it: the one already in the hand; else one
     * carried elsewhere, changed places with what the hand holds (the same item object, so a search running for either
     * goes on, as when a person picks another hotbar slot); else a new one, what the hand held put in a free slot. A
     * search with a compass that is already searching is then that compass's second search, which ends its first.
     */
    private static ItemStack intoHand(ServerPlayer player, Item item) {
        ItemStack held = player.getMainHandItem();
        if (held.is(item)) return held;
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack carried = inventory.getItem(slot);
            if (carried != held && carried.is(item)) {
                inventory.setItem(slot, held);
                player.setItemInHand(InteractionHand.MAIN_HAND, carried);
                return carried;
            }
        }
        ItemStack made = new ItemStack(item);
        int free = held.isEmpty() ? -1 : inventory.getFreeSlot();
        player.setItemInHand(InteractionHand.MAIN_HAND, made);
        if (free >= 0) inventory.setItem(free, held);
        return made;
    }

    /** The player takes its compass of this kind into its main hand (a new one if it carries none), and nothing else: what the compass says then. */
    public static String hold(ServerPlayer player, Kind kind) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(kind.id, kind.id));
        if (item == null || !ForgeRegistries.ITEMS.containsKey(new ResourceLocation(kind.id, kind.id))) return "the mod " + kind.id + " isn't installed";
        intoHand(player, item);
        return held(player, kind);
    }

    /**
     * What the compass of this kind the player carries says now (the one in the main hand, else the first carried),
     * read from the item itself: after the player joined again nothing of an earlier search is kept here, and the
     * compass's own data is all there is. With our notes in it (the dimension its search began in, "search for next").
     */
    public static String held(ServerPlayer player, Kind kind) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(kind.id, kind.id));
        ItemStack compass = player.getMainHandItem();
        if (item == null || !compass.is(item)) {
            compass = ItemStack.EMPTY;
            var inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize() && compass.isEmpty(); slot++) if (item != null && inventory.getItem(slot).is(item)) compass = inventory.getItem(slot);
        }
        if (compass.isEmpty()) return player.getGameProfile().getName() + " carries no compass of " + kind.id;
        CompoundTag tag = compass.getTag();
        int state = tag == null ? INACTIVE : tag.getInt("State");
        String what = tag == null ? "" : tag.getString(kind == Kind.EXPLORER ? "StructureKey" : "BiomeKey");
        String notes = tag == null ? "" : " dimension=" + (tag.getString("DivineDimension").isEmpty() ? "none" : tag.getString("DivineDimension"))
                + (tag.getBoolean("DivineNext") ? " next-of=" + tag.getString("DivineNextOf") : "");
        String how = switch (state) {
            case SEARCHING -> "SEARCHING radius " + tag.getInt("SearchRadius");
            case FOUND -> "FOUND at " + tag.getInt("FoundX") + " " + tag.getInt("FoundZ");
            case NOT_FOUND -> "NOT_FOUND radius " + tag.getInt("SearchRadius") + ", samples " + tag.getInt("Samples");
            default -> "IDLE";
        };
        return kind.id + " of " + player.getGameProfile().getName() + ": " + how + " for " + (what.isEmpty() ? "nothing" : what) + notes
                + " levels=" + player.experienceLevel;
    }

    /** The player searches for the next one of what its compass found (the compass's "search for next"). */
    public static String next(ServerPlayer player, Kind kind) {
        Run last = RUNS.get(key(player, kind));
        if (last == null || last.compass != player.getMainHandItem()) return "no compass of " + kind.id + " in hand that this test searched with";
        Item item = last.compass.getItem();
        Run run = new Run(kind, last.what.replace(" (next)", "") + " (next)", player, last.compass);
        try {
            method(item.getClass(), kind == Kind.EXPLORER ? "searchForNextStructure" : "searchForNextBiome", 4).invoke(item, player.serverLevel(), player, player.blockPosition(), last.compass);
        } catch (InvocationTargetException ex) {
            return "the search failed: " + ex.getCause();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            return "the search for the next one can't be reached in " + kind.id + ": " + ex;
        }
        RUNS.put(key(player, kind), run);
        look(run);
        return player.getGameProfile().getName() + " searches with " + kind.id + " for the next " + run.what + (run.result == null ? "" : ": " + run.result);
    }

    /** How the player's last search with that compass stands. */
    public static String result(ServerPlayer player, Kind kind) {
        Run run = RUNS.get(key(player, kind));
        if (run == null) return "no search with " + kind.id + " was asked for";
        if (run.result != null) return run.result;
        CompoundTag tag = run.compass.getTag();
        return String.format(Locale.ROOT, "SEARCHING for %.0f ms (%d ticks); radius %d", (System.nanoTime() - run.startNanos) / 1e6, run.ticks, tag == null ? 0 : tag.getInt("SearchRadius"));
    }

    /** The player stops its search as a person does: a right-click with the compass while sneaking. */
    public static String stop(ServerPlayer player, Kind kind) {
        Run run = RUNS.get(key(player, kind));
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(kind.id, kind.id));
        // a compass this test searched with, or one whose search began without it (begun again when its player joined)
        boolean watched = run != null && run.compass == player.getMainHandItem();
        if (!watched && (item == null || !player.getMainHandItem().is(item))) return "no compass of " + kind.id + " in hand";
        // sneaking as the mods ask it (isCrouching, the pose): a real player's pose follows the key at its next tick,
        // and this right-click comes within the same one
        Pose before = player.getPose();
        player.setShiftKeyDown(true);
        player.setPose(Pose.CROUCHING);
        try {
            String used = TestPlayers.use(player);
            if (!watched) return used + "; " + held(player, kind);
            look(run); // the compass's state changed with the right-click: known now
            return used + "; " + result(player, kind);
        } finally {
            player.setPose(before);
            player.setShiftKeyDown(false);
        }
    }

    /**
     * What the compass would list for the player now: the ids its own code gathers when a player right-clicks with it
     * (the server sends them to the player's screen). Written to divine_testkit/compass-KIND-LABEL.json.
     */
    public static String list(ServerPlayer player, Kind kind, String label) {
        try {
            Class<?> util = Class.forName(kind.utilClass);
            Method m = null;
            for (Method c : util.getMethods()) if (c.getName().equals(kind.listMethod) && c.getParameterCount() == 1) m = c;
            if (m == null) return "the list of " + kind.id + " can't be reached: no " + kind.listMethod;
            long t0 = System.nanoTime();
            Collection<?> ids = (Collection<?>) m.invoke(null, player.serverLevel());
            double ms = (System.nanoTime() - t0) / 1e6;
            JsonObject o = new JsonObject();
            o.addProperty("compass", kind.id);
            o.addProperty("dimension", player.level().dimension().location().toString());
            o.addProperty("count", ids.size());
            JsonArray a = new JsonArray();
            TreeSet<String> sorted = new TreeSet<>();
            for (Object id : ids) sorted.add(String.valueOf(id));
            sorted.forEach(a::add);
            o.add("ids", a);
            Path dir = FMLPaths.GAMEDIR.get().resolve(DivineTestkit.NAME);
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("compass-" + kind.id + "-" + label + ".json"), new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(o) + "\n", StandardCharsets.UTF_8);
            return String.format(Locale.ROOT, "%s lists %d in %s (gathered in %.1f ms)", kind.id, ids.size(), player.level().dimension().location(), ms);
        } catch (InvocationTargetException ex) {
            return "the list of " + kind.id + " failed: " + ex.getCause();
        } catch (Exception | LinkageError ex) {
            return "the list of " + kind.id + " can't be reached: " + ex;
        }
    }

    // ------------------------------------------------------------------ every tick, and the end

    /** Every server tick: each search still running is looked at. */
    public static void tick() {
        for (Run run : RUNS.values()) {
            if (run.result != null) continue;
            run.ticks++;
            look(run);
        }
    }

    /** The server has stopped: nothing of its searches is kept (C-08). */
    public static void forget() {
        RUNS.clear();
    }

    /** What the compass says now; once it no longer says "searching", the search has ended: timed, logged, kept. */
    private static void look(Run run) {
        CompoundTag tag = run.compass.getTag();
        int state = tag == null ? INACTIVE : tag.getInt("State");
        if (state == SEARCHING) return;
        double ms = (System.nanoTime() - run.startNanos) / 1e6;
        String how;
        if (state == FOUND) {
            int x = tag.getInt("FoundX"), z = tag.getInt("FoundZ");
            long dx = x - run.from.getX(), dz = z - run.from.getZ();
            how = String.format(Locale.ROOT, "FOUND at %d %d (%d blocks) after %.0f ms (%d ticks); samples %d", x, z, (long) Math.sqrt((double) (dx * dx + dz * dz)), ms, run.ticks, tag.getInt("Samples"));
        } else if (state == NOT_FOUND) {
            how = String.format(Locale.ROOT, "NOT_FOUND after %.0f ms (%d ticks); radius %d, samples %d", ms, run.ticks, tag.getInt("SearchRadius"), tag.getInt("Samples"));
        } else {
            how = String.format(Locale.ROOT, "STOPPED after %.0f ms (%d ticks)", ms, run.ticks);
        }
        run.result = how;
        DivineTestkit.LOG.info("divine_testkit: compass {} for {} from {} {} {} in {}: {}", run.kind.id, run.what, run.from.getX(), run.from.getY(), run.from.getZ(), run.dimension, how);
    }

    // ------------------------------------------------------------------ the mods' own methods

    /**
     * Explorer's Compass's search, as its server side calls it on the client's message: 1.4.0 takes the structure's or
     * the group's id and whether it is a group; 1.3.3 took the id shown and the list of structures to search.
     */
    private static void searchForStructure(Item item, ServerLevel level, ServerPlayer player, BlockPos from, ResourceLocation what, boolean group, ItemStack compass)
            throws ReflectiveOperationException {
        Method m = method(item.getClass(), "searchForStructure", 6);
        Class<?>[] p = m.getParameterTypes();
        if (p[2] == BlockPos.class) {
            m.invoke(item, level, player, from, what, group, compass); // 1.4.0
        } else {
            List<ResourceLocation> structures = new ArrayList<>();
            if (group) {
                var sets = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE_SET);
                var structureIds = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
                var set = sets.get(what);
                if (set != null) for (var entry : set.structures()) {
                    ResourceLocation id = structureIds.getKey(entry.structure().value());
                    if (id != null) structures.add(id);
                }
            } else {
                structures.add(what);
            }
            m.invoke(item, level, player, what, structures, from, compass); // 1.3.3
        }
    }

    /** A public method of the compass's item by its name and number of parameters (its parameter types differ between versions). */
    private static Method method(Class<?> type, String name, int parameters) throws NoSuchMethodException {
        for (Method m : type.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == parameters) return m;
        }
        throw new NoSuchMethodException(type.getName() + "." + name + " with " + parameters + " parameters");
    }

    private static String key(Player player, Kind kind) {
        return player.getGameProfile().getName() + "|" + kind.id;
    }
}
