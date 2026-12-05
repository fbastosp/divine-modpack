package divine.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.LootDataId;
import net.minecraft.world.level.storage.loot.LootDataManager;
import net.minecraft.world.level.storage.loot.LootDataType;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.CompositeEntryBase;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifierManager;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModFileInfo;
import net.minecraftforge.forgespi.language.IModInfo;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.Reader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loot that doesn't exist yet (step 4, D-036): locked things are not among what a loot roll picks from.
 * <ul>
 * <li><b>Entries.</b> Every entry of every loot table is judged once (Holds: the item it gives, what its functions put
 * on it, the table it rolls), after every mod has finished changing the tables. Each entry carries a mark, set when
 * the stages change; a roll skips marked entries as if they weren't there (a mixin on the entry's own "can I run"
 * check, at any depth: inside alternatives and groups too). The rest share the pool's weight; a pool rolls as often
 * as before, and a pool with nothing left gives nothing, as in a world without those mods.</li>
 * <li><b>Tag entries</b> ("any item of this tag"): the tag's locked items are left out when the roll expands it.</li>
 * <li><b>Loot modifiers</b> (Forge's global loot modifiers): a modifier of a locked mod, or one that adds something
 * locked, is taken out of the list the roll runs.</li>
 * <li><b>Tables a locked mod replaced</b> (the owner's answer 1): while the mod is locked, the version of the table
 * that would be in place without it (vanilla's own, or the next open mod's) rolls instead, read from the data stack
 * below the mod and loaded the way the game loads tables (Forge's load event included).</li>
 * </ul>
 * Worked out when the world loads, after a datapack reload and when stages change; a roll only reads the marks.
 */
public final class Loot {
    private Loot() { }

    /** Implemented on every single loot entry (mixin): whether it is left out of rolls now. */
    public interface Marked {
        boolean divine$locked();

        void divine$setLocked(boolean locked);
    }

    /** Implemented on every loot table (mixin): another table that rolls in its place, or null. */
    public interface StandInHolder {
        LootTable divine$standIn();

        void divine$setStandIn(LootTable table);
    }

    /** Implemented on LootTable, LootPool and composite entries (accessor mixins). */
    public interface Pools { List<LootPool> divine$pools(); }

    public interface Entries { LootPoolEntryContainer[] divine$entries(); }

    public interface Children { LootPoolEntryContainer[] divine$children(); }

    public interface Modifiers { Map<ResourceLocation, IGlobalLootModifier> divine$modifiers(); }

    // ------------------------------------------------------------------ state

    private static LootDataManager walkedFor;
    private static int walkedEpoch = -1;
    /** the entries that wait for a stage, and what each waits for (the rest never get a mark) */
    private static final List<Marked> marked = new ArrayList<>();
    private static final List<Holds.Need> needs = new ArrayList<>();
    private static final Set<Object> walkedTables = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    private static int tables, entries;

    /** per tag, its items that exist now (or the tag's own list when none is locked); emptied when stages change */
    private static final Map<TagKey<Item>, Iterable<Holder<Item>>> TAGS = new ConcurrentHashMap<>();

    private static volatile Collection<IGlobalLootModifier> openModifiers;
    private static volatile LootModifierManager modifiersFor;
    private static final Map<IGlobalLootModifier, Holds.Need> MODIFIER_NEEDS = new IdentityHashMap<>();
    private static int modifierNeedsEpoch = -1;
    private static final List<String> modifiersOut = new ArrayList<>();

    /** answer 1: the tables that roll another version now, and the versions loaded so far (by table and source pack) */
    private static final List<StandInHolder> standingIn = new ArrayList<>();
    private static final Map<String, LootTable> STAND_INS = new HashMap<>();
    private static ResourceManager standInsFor;
    private static final Map<ResourceLocation, List<Resource>> STACKS = new HashMap<>();
    private static final Map<String, Map<String, List<ResourceLocation>>> PACK_FILES = new HashMap<>();
    private static final List<String> standInLog = new ArrayList<>();

    private static int lockedNow;
    private static long lastMs, walkMs;
    private static String lastWhy = "never";

    /** The server stopped: nothing is kept for the next world. */
    static synchronized void forget() {
        walkedFor = null; walkedEpoch = -1; marked.clear(); needs.clear(); walkedTables.clear(); TAGS.clear();
        openModifiers = null; modifiersFor = null; MODIFIER_NEEDS.clear(); modifiersOut.clear();
        for (StandInHolder h : standingIn) h.divine$setStandIn(null);
        standingIn.clear(); STAND_INS.clear(); standInsFor = null; STACKS.clear(); PACK_FILES.clear(); standInLog.clear();
    }

    /** Brings loot in step with the stages open now. Server thread. */
    static synchronized void apply(MinecraftServer server, String why) {
        long t0 = System.nanoTime();
        LootDataManager data = server.getLootData();
        RegistryAccess registries = server.registryAccess();
        boolean rules = Content.hasRules();
        if (data != walkedFor) { for (StandInHolder h : standingIn) h.divine$setStandIn(null); standingIn.clear(); }
        if (rules) standIns(server, data);
        if (!rules) { for (StandInHolder h : standingIn) h.divine$setStandIn(null); standingIn.clear(); }
        long w0 = System.nanoTime();
        boolean walked = false;
        if (data != walkedFor || Content.epoch() != walkedEpoch) {
            walked = true;
            for (Marked m : marked) m.divine$setLocked(false);
            marked.clear(); needs.clear(); walkedTables.clear(); tables = 0; entries = 0;
            if (rules) for (ResourceLocation id : data.getKeys(LootDataType.TABLE)) walkTable(data.getElement(new LootDataId<>(LootDataType.TABLE, id)), registries);
            walkedFor = data;
            walkedEpoch = Content.epoch();
            walkMs = (System.nanoTime() - w0) / 1_000_000;
        }
        // the versions standing in for tables a locked mod replaced are judged like any table (walkTable skips those already seen)
        if (rules) for (StandInHolder h : standingIn) walkTable(h.divine$standIn(), registries);
        int locked = 0;
        for (int i = 0; i < marked.size(); i++) {
            boolean l = !needs.get(i).open();
            marked.get(i).divine$setLocked(l);
            if (l) locked++;
        }
        lockedNow = locked;
        TAGS.clear();
        modifiers(server);
        lastMs = (System.nanoTime() - t0) / 1_000_000;
        lastWhy = why;
        DivineCore.LOG.info("divine_core: loot: {} of {} judged entries left out ({} tables, {} entries looked at{}), {} loot modifier(s) left out, {} table(s) rolling the version without a locked mod; {} ms ({})",
                locked, marked.size(), tables, entries, walked ? ", " + walkMs + " ms of it judging" : "", modifiersOut.size(), standingIn.size(), lastMs, why);
    }

    private static void walkTable(LootTable table, RegistryAccess registries) {
        if (table == null || !walkedTables.add(table)) return;
        tables++;
        for (LootPool pool : ((Pools) table).divine$pools())
            for (LootPoolEntryContainer e : ((Entries) pool).divine$entries()) visit(e, registries);
    }

    /** Judges one entry (and what it holds: entries inside alternatives, groups, a container's contents). */
    private static void visit(LootPoolEntryContainer e, RegistryAccess registries) {
        if (e == null) return;
        entries++;
        if (e instanceof CompositeEntryBase c) {
            for (LootPoolEntryContainer child : ((Children) c).divine$children()) visit(child, registries);
            return;
        }
        if (!(e instanceof LootPoolSingletonContainer)) return; // a mod's own kind of entry: left as it is (the net after the roll stays)
        Holds.Builder b = new Holds.Builder(registries);
        List<Object> inside = new ArrayList<>();
        Holds.search(e, b, LootPoolEntryContainer.class, inside::add);
        Holds.Need need = b.build();
        if (!need.isNothing()) { marked.add((Marked) e); needs.add(need); }
        for (Object o : inside) visit((LootPoolEntryContainer) o, registries);
    }

    // ------------------------------------------------------------------ during a roll (mixins)

    /** The items of a tag entry that exist now. Remembered per tag until the stages change. */
    public static Iterable<Holder<Item>> tagItems(Iterable<Holder<Item>> all, TagKey<Item> tag) {
        if (!Content.anyLocked()) return all;
        Iterable<Holder<Item>> known = TAGS.get(tag);
        if (known != null) return known;
        List<Holder<Item>> open = new ArrayList<>();
        boolean changed = false;
        for (Holder<Item> h : all) { if (Content.locked(h.value())) changed = true; else open.add(h); }
        Iterable<Holder<Item>> result = changed ? List.copyOf(open) : all;
        TAGS.put(tag, result);
        return result;
    }

    /** The loot modifiers a roll runs: every one, but those of locked mods and those adding locked things. */
    public static Collection<IGlobalLootModifier> modifiers(LootModifierManager manager) {
        Collection<IGlobalLootModifier> open = openModifiers;
        return open != null && manager == modifiersFor ? open : manager.getAllLootMods();
    }

    // ------------------------------------------------------------------ loot modifiers

    private static void modifiers(MinecraftServer server) {
        modifiersOut.clear();
        LootModifierManager manager = manager();
        if (manager == null) return;
        if (!Content.hasRules()) { openModifiers = null; modifiersFor = null; return; }
        if (modifierNeedsEpoch != Content.epoch()) { MODIFIER_NEEDS.clear(); modifierNeedsEpoch = Content.epoch(); }
        Map<ResourceLocation, IGlobalLootModifier> all = ((Modifiers) manager).divine$modifiers();
        List<IGlobalLootModifier> open = new ArrayList<>(all.size());
        for (Map.Entry<ResourceLocation, IGlobalLootModifier> e : all.entrySet()) {
            Holds.Need need = MODIFIER_NEEDS.computeIfAbsent(e.getValue(), m -> {
                Holds.Builder b = new Holds.Builder(server.registryAccess());
                b.id(e.getKey());                                                  // the modifier's own id: its mod
                try { b.id(ForgeRegistries.GLOBAL_LOOT_MODIFIER_SERIALIZERS.get().getKey(m.codec())); } catch (RuntimeException ignored) { }
                Holds.search(m, b, null, null);                                    // what it adds
                return b.build();
            });
            if (need.open()) open.add(e.getValue());
            else modifiersOut.add(e.getKey().toString());
        }
        openModifiers = modifiersOut.isEmpty() ? null : List.copyOf(open);
        modifiersFor = manager;
    }

    private static java.lang.reflect.Method managerGetter;

    /** Forge's loot modifier manager (kept by Forge's internal handler). */
    private static LootModifierManager manager() {
        try {
            if (managerGetter == null) {
                managerGetter = Class.forName("net.minecraftforge.common.ForgeInternalHandler").getDeclaredMethod("getLootModifierManager");
                managerGetter.setAccessible(true);
            }
            return (LootModifierManager) managerGetter.invoke(null);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            DivineCore.LOG.warn("divine_core: loot: could not reach Forge's loot modifiers; they all run (the net after the roll stays)", ex);
            return null;
        }
    }

    // ------------------------------------------------------------------ answer 1: the version without the locked mod

    /**
     * For every loot table file a locked mod's data pack holds for another namespace (a vanilla table it replaced, or
     * another mod's): if the locked mod's version is the one in force, the version below it in the stack that isn't a
     * locked mod's rolls instead. Returns the tables put in place that weren't before (to be judged).
     */
    private static List<LootTable> standIns(MinecraftServer server, LootDataManager data) {
        ResourceManager rm = server.getServerResources().resourceManager();
        if (rm != standInsFor) { STAND_INS.clear(); STACKS.clear(); PACK_FILES.clear(); standInsFor = rm; }
        Set<String> lockedPacks = lockedPacks();
        List<StandInHolder> now = new ArrayList<>();
        List<LootTable> fresh = new ArrayList<>();
        standInLog.clear();
        if (!lockedPacks.isEmpty()) {
            Set<ResourceLocation> files = new TreeSet<>();
            rm.listPacks().forEach(pack -> {
                if (!lockedPacks.contains(pack.packId())) return;
                // what a pack holds doesn't change until the next datapack reload: listed once
                Map<String, List<ResourceLocation>> byNamespace = PACK_FILES.computeIfAbsent(pack.packId(), id -> {
                    Map<String, List<ResourceLocation>> m = new HashMap<>();
                    for (String ns : pack.getNamespaces(PackType.SERVER_DATA)) {
                        List<ResourceLocation> l = new ArrayList<>();
                        pack.listResources(PackType.SERVER_DATA, ns, "loot_tables", (file, io) -> { if (file.getPath().endsWith(".json")) l.add(file); });
                        if (!l.isEmpty()) m.put(ns, l);
                    }
                    return m;
                });
                for (Map.Entry<String, List<ResourceLocation>> e : byNamespace.entrySet())
                    if (!Content.modLocked(e.getKey())) files.addAll(e.getValue()); // a locked mod's own tables: nothing rolls them
            });
            for (ResourceLocation file : files) {
                List<Resource> stack = STACKS.computeIfAbsent(file, rm::getResourceStack);
                if (stack.isEmpty() || !lockedPacks.contains(stack.get(stack.size() - 1).sourcePackId())) continue; // an open pack's version is in force
                Resource below = null;
                for (int i = stack.size() - 2; i >= 0; i--) if (!lockedPacks.contains(stack.get(i).sourcePackId())) { below = stack.get(i); break; }
                String path = file.getPath();
                ResourceLocation tableId = new ResourceLocation(file.getNamespace(), path.substring("loot_tables/".length(), path.length() - ".json".length()));
                LootTable real = data.getElement(new LootDataId<>(LootDataType.TABLE, tableId));
                if (real == null || below == null) continue; // only locked mods define it: its entries are judged like any table's
                String key = tableId + "|" + below.sourcePackId();
                LootTable standIn = STAND_INS.get(key);
                if (standIn == null) {
                    standIn = load(tableId, below);
                    if (standIn == null) continue;
                    STAND_INS.put(key, standIn);
                    fresh.add(standIn);
                }
                StandInHolder holder = (StandInHolder) real;
                holder.divine$setStandIn(standIn);
                now.add(holder);
                standInLog.add(tableId + " <- " + below.sourcePackId());
            }
        }
        for (StandInHolder h : standingIn) if (!now.contains(h)) h.divine$setStandIn(null); // its mod is open again: its own version
        standingIn.clear();
        standingIn.addAll(now);
        return fresh;
    }

    /** Loads a table the way the game does (Forge's load event fires, so other mods add their pools to it as usual). */
    private static LootTable load(ResourceLocation id, Resource source) {
        try (Reader in = source.openAsReader()) {
            JsonElement json = JsonParser.parseReader(in);
            return ForgeHooks.loadLootTable(LootDataType.TABLE.parser(), id, json, false);
        } catch (Exception ex) {
            DivineCore.LOG.warn("divine_core: loot: could not load {} from {}; the locked mod's version stays (the net after the roll stays)", id, source.sourcePackId(), ex);
            return null;
        }
    }

    /** The data packs of mods that are locked as a whole (every mod in the file). */
    private static Set<String> lockedPacks() {
        Set<String> out = new HashSet<>();
        for (IModFileInfo file : ModList.get().getModFiles()) {
            List<IModInfo> mods = file.getMods();
            if (mods.isEmpty()) continue;
            boolean all = true;
            for (IModInfo m : mods) if (!Content.modLocked(m.getModId())) { all = false; break; }
            if (all) out.add(file.getFile().getFileName());
        }
        return out;
    }

    // ------------------------------------------------------------------ for /divine loot

    static synchronized String summary() {
        StringBuilder b = new StringBuilder();
        b.append(lockedNow).append(" of ").append(marked.size()).append(" entries that wait for a stage are left out now (").append(tables).append(" tables, ").append(entries)
                .append(" entries looked at); ").append(modifiersOut.size()).append(" loot modifier(s) left out").append(modifiersOut.isEmpty() ? "" : " " + modifiersOut)
                .append("; ").append(standingIn.size()).append(" table(s) rolling the version without a locked mod").append(standInLog.isEmpty() ? "" : " " + standInLog)
                .append("; last worked out in ").append(lastMs).append(" ms (").append(lastWhy).append(")");
        return b.toString();
    }

}
