package divine.unlocks;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import divine.unlocks.mixin.LootItemAccessor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootDataId;
import net.minecraft.world.level.storage.loot.LootDataManager;
import net.minecraft.world.level.storage.loot.LootDataType;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.CompositeEntryBase;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.NumberProvider;
import net.minecraft.world.level.storage.loot.providers.number.UniformGenerator;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Loot by stage (D-043): what a loot table gives changes when a stage opens, as the design file says under each stage
 * (D-041); the generator writes it into divine_unlocks.json as "loot_by_stage", stage by stage, table by table:
 * <ul>
 * <li><b>add</b>: entries added to one of the table's pools (the first, unless an entry names another), among what
 * that pool picks from once their stage is open;</li>
 * <li><b>add_pool</b>: a pool of its own, rolled beside the others once its stage is open (extra loot that takes
 * nothing away from the rest);</li>
 * <li><b>remove</b>: every entry of the table that gives one of these items (an id or a #tag), gone once the stage is
 * open; this reaches what other stages add too;</li>
 * <li><b>weight</b>: every entry of the table that gives one of these items, picked that many times as often as the
 * pack has it once the stage is open (0: never; the original weight comes back if the stage closes);</li>
 * <li><b>replace</b>: the whole table rolls another one once its stage is open.</li>
 * </ul>
 * Stages override each other (D-044, the owner's rule): where several open stages say something about the same entry
 * (remove it, reweight it, or, for an entry a stage added, add it) or replace the same table, the stage opened last
 * wins (divine_stage keeps the order, saved with the world). A factor is always against the pack's own weight, never
 * against an earlier stage's. Within one stage, a remove beats its weight, and its weight reaches what it adds.
 * Built on step 4: an added entry is an ordinary entry in its pool, judged for absence like any other (if it gives
 * something of a locked mod, it waits for that mod too), and kept out of rolls the same way, by a mark the roll
 * reads. Worked out when the loot loads and when the stages change; a roll only reads marks, weights and the
 * replacement. Remove and weight find single item entries; an entry that gives a tag's items or rolls another table is
 * left as it is.
 * <p>
 * Threads: the server thread (its methods take one lock, so reading the rules, preparing and applying never overlap);
 * rolls only read the marks it leaves on the entries.
 */
final class LootByStage {
    /** an entry a stage adds; pool counts from 1 */
    record Add(ResourceLocation item, int weight, int min, int max, int pool) { }

    /** remove and weight keys: item ids or #tags, as written */
    record Rule(List<Add> add, List<Add> pool, int poolRolls, List<String> remove, Map<String, Double> weight, ResourceLocation replace) { }

    /** stage -> table -> what changes, in the design's order */
    private static volatile Map<String, Map<ResourceLocation, Rule>> rules = Map.of();
    private static volatile int version;
    private static final List<String> problems = new ArrayList<>();

    /** what was done to the loaded loot, for one load of the loot data and one version of the rules */
    private static LootDataManager builtFor;
    private static int builtVersion = -1;
    private static final Map<LootPool, LootPoolEntryContainer[]> ORIGINAL_ENTRIES = new IdentityHashMap<>();
    private static final Map<LootTable, List<LootPool>> ORIGINAL_POOLS = new IdentityHashMap<>();
    private static final Map<Loot.Gated, Gate> GATES = new IdentityHashMap<>();
    private static final Map<Loot.Weighted, Reweight> REWEIGHTS = new IdentityHashMap<>();
    private static final Map<Loot.Replaceable, List<String[]>> REPLACES = new IdentityHashMap<>();
    /** what the rules name but the loaded loot doesn't have: a table, a pool, an item no entry gives */
    private static final List<String> unmatched = new ArrayList<>();
    private static int tablesWithRules, added, addedPools;
    private static int closedNow, reweightedNow, replacedNow;

    /** an entry that needs its stages open, or goes away once one of its stages opens */
    private static final class Gate {
        final Set<String> needs = new TreeSet<>();
        final Set<String> goneWith = new TreeSet<>();
    }

    private static final class Reweight {
        final int original;
        final List<Map.Entry<String, Double>> factors = new ArrayList<>();

        Reweight(int original) { this.original = original; }
    }

    private LootByStage() { }

    // ------------------------------------------------------------------ the rules (divine_unlocks.json)

    /** Reads "loot_by_stage" (null: none). A rule that can't be read is left out and noted. Returns a one-line summary. */
    static synchronized String setRules(JsonObject byStage) {
        Map<String, Map<ResourceLocation, Rule>> out = new LinkedHashMap<>();
        problems.clear();
        int tables = 0;
        if (byStage != null) for (Map.Entry<String, JsonElement> s : byStage.entrySet()) {
            String stage = s.getKey();
            if (!divine.stage.Stages.validName(stage) || !s.getValue().isJsonObject()) { problems.add("not a stage with tables under it: " + stage); continue; }
            Map<ResourceLocation, Rule> byTable = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> t : s.getValue().getAsJsonObject().entrySet()) {
                ResourceLocation table = ResourceLocation.tryParse(t.getKey());
                String where = stage + ", " + t.getKey();
                if (table == null || !t.getValue().isJsonObject()) { problems.add(where + ": not a loot table with its changes"); continue; }
                try {
                    Rule rule = rule(t.getValue().getAsJsonObject(), where);
                    byTable.put(table, rule);
                    tables++;
                } catch (RuntimeException ex) {
                    problems.add(where + ": could not be read (" + ex.getMessage() + ")");
                }
            }
            if (!byTable.isEmpty()) out.put(stage, byTable);
        }
        rules = out;
        version++;
        for (String p : problems) DivineUnlocks.LOG.warn("divine_unlocks: loot by stage: {}", p);
        return out.isEmpty() ? "no loot by stage" : "loot by stage: " + tables + " table rule(s) in " + out.size() + " stage(s)" + (problems.isEmpty() ? "" : ", " + problems.size() + " problem(s) (see the log)");
    }

    private static Rule rule(JsonObject r, String where) {
        List<Add> add = adds(r.get("add"), where, true);
        List<Add> pool = List.of();
        int rolls = 1;
        if (r.has("add_pool") && r.get("add_pool").isJsonObject()) {
            JsonObject p = r.getAsJsonObject("add_pool");
            pool = adds(p.get("entries"), where + ", add_pool", false);
            rolls = p.has("rolls") ? Math.max(1, p.get("rolls").getAsInt()) : 1;
        }
        List<String> remove = new ArrayList<>();
        if (r.has("remove") && r.get("remove").isJsonArray())
            for (JsonElement e : r.getAsJsonArray("remove")) { String k = key(e.getAsString(), where + ", remove"); if (k != null) remove.add(k); }
        Map<String, Double> weight = new LinkedHashMap<>();
        if (r.has("weight") && r.get("weight").isJsonObject())
            for (Map.Entry<String, JsonElement> w : r.getAsJsonObject("weight").entrySet()) {
                String k = key(w.getKey(), where + ", weight");
                double f = w.getValue().getAsDouble();
                if (k != null && f >= 0) weight.put(k, f); else if (k != null) problems.add(where + ": a weight factor can't be negative: " + w.getKey());
            }
        ResourceLocation replace = r.has("replace") ? ResourceLocation.tryParse(r.get("replace").getAsString()) : null;
        if (r.has("replace") && replace == null) problems.add(where + ": not a loot table to roll instead: " + r.get("replace"));
        return new Rule(List.copyOf(add), List.copyOf(pool), rolls, List.copyOf(remove), Map.copyOf(weight), replace);
    }

    private static List<Add> adds(JsonElement list, String where, boolean pools) {
        List<Add> out = new ArrayList<>();
        if (list == null || !list.isJsonArray()) return out;
        for (JsonElement e : list.getAsJsonArray()) {
            if (!e.isJsonObject() || !e.getAsJsonObject().has("item")) { problems.add(where + ": an entry needs an item: " + e); continue; }
            JsonObject o = e.getAsJsonObject();
            ResourceLocation id = item(o.get("item").getAsString(), where);
            if (id == null) continue;
            int weight = o.has("weight") ? Math.max(1, o.get("weight").getAsInt()) : 1;
            int min = 1, max = 1;
            if (o.has("count")) {
                JsonElement c = o.get("count");
                if (c.isJsonArray() && c.getAsJsonArray().size() == 2) { min = c.getAsJsonArray().get(0).getAsInt(); max = c.getAsJsonArray().get(1).getAsInt(); }
                else { min = max = c.getAsInt(); }
            }
            if (min < 1 || max < min) { problems.add(where + ": not a count: " + o.get("count")); continue; }
            int pool = pools && o.has("pool") ? o.get("pool").getAsInt() : 1;
            if (pool < 1) { problems.add(where + ": pools count from 1: " + o.get("pool")); continue; }
            out.add(new Add(id, weight, min, max, pool));
        }
        return out;
    }

    /**
     * Whether the game knows an item of this id. A question of its own so that reading the rules can be tested without
     * a running game (D-054: the test asks a list of its own).
     */
    static java.util.function.Predicate<ResourceLocation> knownItem = id -> BuiltInRegistries.ITEM.get(id) != Items.AIR;

    /** An item id the game knows, or null after noting why. */
    private static ResourceLocation item(String s, String where) {
        ResourceLocation id = ResourceLocation.tryParse(s);
        if (id == null || !knownItem.test(id)) { problems.add(where + ": not an item: " + s); return null; }
        return id;
    }

    /** What was read last, by stage and table, and what couldn't be read (for the unit tests). */
    static synchronized Map<String, Map<ResourceLocation, Rule>> rulesRead() { return rules; }

    static synchronized List<String> problemsRead() { return List.copyOf(problems); }

    /** An item id the game knows or a #tag, as a key; null after noting why. */
    private static String key(String s, String where) {
        if (s.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(s.substring(1));
            if (tag == null) { problems.add(where + ": not a tag: " + s); return null; }
            return "#" + tag;
        }
        ResourceLocation id = item(s, where);
        return id == null ? null : id.toString();
    }

    // ------------------------------------------------------------------ applying them to the loaded loot

    /**
     * Puts the rules on the loaded loot, once per load of the loot data and per version of the rules: the entries and
     * pools stages add, then the entries stages remove or reweight (among all of them, added ones too), then the
     * replacements, are found and remembered. Returns whether the tables changed (step 4 must judge their entries
     * again).
     */
    static synchronized boolean prepare(LootDataManager data) {
        if (data == builtFor && version == builtVersion) return false;
        boolean hadChanges = !(ORIGINAL_ENTRIES.isEmpty() && ORIGINAL_POOLS.isEmpty());
        undo();
        builtFor = data;
        builtVersion = version;
        added = 0; addedPools = 0;
        unmatched.clear();
        Map<String, Map<ResourceLocation, Rule>> rs = rules;
        Set<ResourceLocation> named = new HashSet<>();
        if (rs.isEmpty()) { tablesWithRules = 0; return hadChanges; }
        // 1. what stages add: entries into a pool of the table, and pools of their own
        for (Map.Entry<String, Map<ResourceLocation, Rule>> s : rs.entrySet())
            for (Map.Entry<ResourceLocation, Rule> t : s.getValue().entrySet()) {
                LootTable table = table(data, t.getKey(), s.getKey());
                if (table == null) continue;
                named.add(t.getKey());
                for (Add a : t.getValue().add()) addEntry(table, t.getKey(), a, s.getKey());
                if (!t.getValue().pool().isEmpty()) addPool(table, t.getValue(), s.getKey());
            }
        tablesWithRules = named.size();
        // 2. what stages take away or reweight, among every entry of the table, its own and those added above
        for (Map.Entry<String, Map<ResourceLocation, Rule>> s : rs.entrySet())
            for (Map.Entry<ResourceLocation, Rule> t : s.getValue().entrySet()) {
                Rule r = t.getValue();
                if (r.remove().isEmpty() && r.weight().isEmpty()) continue;
                LootTable table = table(data, t.getKey(), null);
                if (table == null) continue;
                Set<String> hit = new HashSet<>();
                for (LootPool pool : ((Loot.Pools) table).divine$pools())
                    for (LootPoolEntryContainer e : ((Loot.Entries) pool).divine$entries()) visit(e, s.getKey(), r, hit);
                for (String k : r.remove()) if (!hit.contains(k)) unmatched(s.getKey() + ": no entry of " + t.getKey() + " gives " + k + " to remove");
                for (String k : r.weight().keySet()) if (!hit.contains(k)) unmatched(s.getKey() + ": no entry of " + t.getKey() + " gives " + k + " to reweight");
            }
        // 3. tables that roll another while a stage is open
        for (Map.Entry<String, Map<ResourceLocation, Rule>> s : rs.entrySet())
            for (Map.Entry<ResourceLocation, Rule> t : s.getValue().entrySet()) {
                if (t.getValue().replace() == null) continue;
                LootTable table = table(data, t.getKey(), null);
                if (table != null) REPLACES.computeIfAbsent((Loot.Replaceable) table, k -> new ArrayList<>()).add(new String[] { s.getKey(), t.getValue().replace().toString() });
            }
        return true;
    }

    private static LootTable table(LootDataManager data, ResourceLocation id, String stageForWarning) {
        LootTable table = data.getElement(new LootDataId<>(LootDataType.TABLE, id));
        if (table == null || table == LootTable.EMPTY) {
            if (stageForWarning != null) unmatched(stageForWarning + ": no loot table " + id);
            return null;
        }
        return table;
    }

    private static void unmatched(String what) {
        unmatched.add(what);
        DivineUnlocks.LOG.warn("divine_unlocks: loot by stage: {}", what);
    }

    private static void addEntry(LootTable table, ResourceLocation id, Add a, String stage) {
        List<LootPool> pools = ((Loot.Pools) table).divine$pools();
        if (a.pool() > pools.size()) {
            unmatched(stage + ": " + id + " has " + pools.size() + " pool(s), no pool " + a.pool() + " for " + a.item() + (pools.isEmpty() ? " (add_pool makes one)" : ""));
            return;
        }
        LootPool pool = pools.get(a.pool() - 1);
        Loot.Entries entries = (Loot.Entries) pool;
        ORIGINAL_ENTRIES.putIfAbsent(pool, entries.divine$entries());
        LootPoolEntryContainer e = builder(a).build();
        LootPoolEntryContainer[] now = Arrays.copyOf(entries.divine$entries(), entries.divine$entries().length + 1);
        now[now.length - 1] = e;
        entries.divine$setEntries(now);
        gate(e).needs.add(stage);
        added++;
    }

    private static void addPool(LootTable table, Rule r, String stage) {
        LootPool.Builder b = LootPool.lootPool().setRolls(ConstantValue.exactly(r.poolRolls())).name("divine_unlocks:" + stage);
        for (Add a : r.pool()) b.add(builder(a));
        LootPool pool = b.build();
        for (LootPoolEntryContainer e : ((Loot.Entries) pool).divine$entries()) { gate(e).needs.add(stage); added++; }
        List<LootPool> pools = ((Loot.Pools) table).divine$pools();
        ORIGINAL_POOLS.putIfAbsent(table, pools);
        List<LootPool> withIt = new ArrayList<>(pools);
        withIt.add(pool);
        ((Loot.Pools) table).divine$setPools(withIt);
        addedPools++;
    }

    /** The entries that give an item a stage removes or reweights, at any depth; one weight factor per entry and stage (an id before a tag). */
    private static void visit(LootPoolEntryContainer e, String stage, Rule r, Set<String> hit) {
        if (e instanceof CompositeEntryBase c) {
            for (LootPoolEntryContainer child : ((Loot.Children) c).divine$children()) visit(child, stage, r, hit);
            return;
        }
        if (!(e instanceof LootItem item)) return;
        Item it = ((LootItemAccessor) item).divine$item();
        String id = BuiltInRegistries.ITEM.getKey(it).toString();
        for (String k : r.remove()) if (matches(it, id, k)) { gate(e).goneWith.add(stage); hit.add(k); }
        String factorKey = r.weight().containsKey(id) ? id : null;
        if (factorKey == null) for (String k : r.weight().keySet()) if (k.startsWith("#") && matches(it, id, k)) { factorKey = k; break; }
        if (factorKey != null) {
            hit.add(factorKey);
            REWEIGHTS.computeIfAbsent((Loot.Weighted) e, w -> new Reweight(w.divine$weight())).factors.add(Map.entry(stage, r.weight().get(factorKey)));
        }
    }

    @SuppressWarnings("deprecation")
    private static boolean matches(Item item, String id, String key) {
        if (!key.startsWith("#")) return key.equals(id);
        return item.builtInRegistryHolder().is(TagKey.create(Registries.ITEM, new ResourceLocation(key.substring(1))));
    }

    private static Gate gate(LootPoolEntryContainer e) { return GATES.computeIfAbsent((Loot.Gated) e, g -> new Gate()); }

    private static LootPoolSingletonContainer.Builder<?> builder(Add a) {
        Item item = BuiltInRegistries.ITEM.get(a.item());
        NumberProvider count = a.min() == a.max() ? ConstantValue.exactly(a.min()) : UniformGenerator.between(a.min(), a.max());
        LootPoolSingletonContainer.Builder<?> b = LootItem.lootTableItem(item).setWeight(a.weight());
        if (a.min() != 1 || a.max() != 1) b.apply(SetItemCountFunction.setCount(count));
        return b;
    }

    /** Every change undone: the tables as they were loaded. */
    private static void undo() {
        for (Map.Entry<LootPool, LootPoolEntryContainer[]> e : ORIGINAL_ENTRIES.entrySet()) ((Loot.Entries) e.getKey()).divine$setEntries(e.getValue());
        for (Map.Entry<LootTable, List<LootPool>> e : ORIGINAL_POOLS.entrySet()) ((Loot.Pools) e.getKey()).divine$setPools(e.getValue());
        for (Loot.Gated g : GATES.keySet()) g.divine$setClosed(false);
        for (Map.Entry<Loot.Weighted, Reweight> e : REWEIGHTS.entrySet()) e.getKey().divine$setWeight(e.getValue().original);
        for (Loot.Replaceable t : REPLACES.keySet()) t.divine$setReplacement(null);
        ORIGINAL_ENTRIES.clear(); ORIGINAL_POOLS.clear(); GATES.clear(); REWEIGHTS.clear(); REPLACES.clear();
    }

    /** The open stages decide, for what prepare found: which entries are out, the weights, the replacements. Server thread. */
    static synchronized void apply(LootDataManager data) {
        if (GATES.isEmpty() && REWEIGHTS.isEmpty() && REPLACES.isEmpty()) { closedNow = reweightedNow = replacedNow = 0; return; }
        Set<String> open = divine.stage.Stages.open();
        // where open stages say something about the same entry or table, the one opened last wins (D-044)
        Map<String, Integer> when = new HashMap<>();
        List<String> order = divine.stage.Stages.order();
        for (int i = 0; i < order.size(); i++) when.put(order.get(i), i);
        int closed = 0, reweighted = 0, replaced = 0;
        for (Map.Entry<Loot.Gated, Gate> e : GATES.entrySet()) {
            Gate g = e.getValue();
            boolean out = !open.containsAll(g.needs); // an added entry waits for the stage that adds it
            if (!out) {
                // removed if a remove is the last word on it: no stage that adds or reweights it opened after
                int removedAt = latest(g.goneWith, when);
                if (removedAt >= 0) {
                    Reweight rw = e.getKey() instanceof Loot.Weighted w ? REWEIGHTS.get(w) : null;
                    int keptAt = Math.max(latest(g.needs, when), rw == null ? -1 : latestFactor(rw, when));
                    out = removedAt >= keptAt; // within one stage, its remove beats what it adds or reweights
                }
            }
            e.getKey().divine$setClosed(out);
            if (out) closed++;
        }
        for (Map.Entry<Loot.Weighted, Reweight> e : REWEIGHTS.entrySet()) {
            Reweight r = e.getValue();
            double f = 1;
            int at = latestFactor(r, when);
            if (at >= 0) {
                f = r.factors.stream().filter(x -> when.containsKey(x.getKey()) && when.get(x.getKey()) == at).findFirst().get().getValue();
                Gate g = e.getKey() instanceof Loot.Gated gated ? GATES.get(gated) : null;
                if (g != null && latest(g.needs, when) > at) f = 1; // the stage that added it opened later: its own weight
            }
            int w = f == 1 ? r.original : f <= 0 ? 0 : Math.max(1, (int) Math.round(r.original * f));
            e.getKey().divine$setWeight(w);
            if (w != r.original) reweighted++;
        }
        Set<String> missing = new LinkedHashSet<>();
        for (Map.Entry<Loot.Replaceable, List<String[]>> e : REPLACES.entrySet()) {
            LootTable with = null;
            int withAt = -1;
            for (String[] sr : e.getValue()) {
                Integer at = when.get(sr[0]);
                if (at == null || at < withAt) continue;
                LootTable t = data.getElement(new LootDataId<>(LootDataType.TABLE, new ResourceLocation(sr[1])));
                if (t != null && t != LootTable.EMPTY) { with = t; withAt = at; } else missing.add(sr[1] + " (stage " + sr[0] + ")");
            }
            e.getKey().divine$setReplacement(with);
            if (with != null) replaced++;
        }
        for (String m : missing) DivineUnlocks.LOG.warn("divine_unlocks: loot by stage: no loot table {} to roll instead", m);
        closedNow = closed; reweightedNow = reweighted; replacedNow = replaced;
        DivineUnlocks.LOG.info("divine_unlocks: loot by stage: {} entries added ({} pool(s) of their own); {} entries out now (added ones whose stage is closed, removed ones whose stage is open); {} reweighted now; {} table(s) rolling another now",
                added, addedPools, closed, reweighted, replaced);
    }

    /** The place in the opening order of the last open stage of these, or -1 if none is open. */
    static int latest(Set<String> stages, Map<String, Integer> when) {
        int at = -1;
        for (String s : stages) { Integer w = when.get(s); if (w != null && w > at) at = w; }
        return at;
    }

    /** The place in the opening order of the last open stage that reweights this entry, or -1 if none is open. */
    private static int latestFactor(Reweight r, Map<String, Integer> when) {
        int at = -1;
        for (Map.Entry<String, Double> x : r.factors) { Integer w = when.get(x.getKey()); if (w != null && w > at) at = w; }
        return at;
    }

    /** The server stopped: the tables as they were loaded, nothing kept. */
    static synchronized void forget() {
        undo();
        builtFor = null;
        builtVersion = -1;
    }

    static synchronized String summary() {
        if (rules.isEmpty()) return "No loot by stage.";
        return "Loot by stage: rules for " + tablesWithRules + " table(s); " + added + " entries added (" + addedPools + " pool(s) of their own); " + closedNow
                + " entries out now (added ones whose stage is closed, removed ones whose stage is open); " + reweightedNow + " reweighted now; " + replacedNow + " table(s) rolling another now"
                + (unmatched.isEmpty() ? "" : "; named but not found: " + unmatched)
                + (problems.isEmpty() ? "" : "; problems in the settings: " + problems) + ".";
    }
}
