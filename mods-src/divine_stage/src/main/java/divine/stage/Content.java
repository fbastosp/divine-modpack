package divine.stage;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Which stage a thing belongs to (docs/systems/stage.md, "What belongs to a stage"). The design gives each
 * stage what it opens: a whole mod by default, and single ids, patterns and tags placed independently of their mod.
 * The most specific rule wins: an exact id, then a pattern, then a tag, then the whole mod. "always" rules use the
 * same scale and mean "never locked". Anything no rule names is always available: vanilla stays as it is (D-032).
 * <p>
 * The one answer every mod of ours asks (D-040): divine_unlocks for items, recipes, loot and trades; divine_worldgen
 * for structures, features and mobs. The same rules run on the server and on clients (the server sends them), so
 * both agree on what doesn't exist yet.
 * <p>
 * Threads: asked from any thread (world generation, loot rolls, the client's); written by the server thread only, and
 * by a client's own thread when its server is elsewhere. Each change publishes a new state in one write (C-04).
 */
public final class Content {
    /** `stage` null: an "always available" rule. Exactly one of ns, exact, glob, tag is set. A rule on a mod comes with one for each other name its things carry (StageConfig.otherNames). */
    public record Rule(String stage, String ns, String exact, Pattern glob, String tag, int weight, String text) {
        public static Rule parse(String stage, String s) {
            s = s.trim();
            if (s.startsWith("#")) return new Rule(stage, null, null, null, s.substring(1), 2, s);
            if (s.contains("*")) return new Rule(stage, null, null, Pattern.compile(Pattern.quote(s).replace("*", "\\E.*\\Q")), null, 3, s);
            if (s.contains(":")) return new Rule(stage, null, s, null, null, 4, s);
            return new Rule(stage, s, null, null, null, 1, s);
        }

        public boolean matches(ResourceLocation id, Predicate<String> inTag) {
            if (ns != null) return ns.equals(id.getNamespace());
            if (exact != null) return exact.equals(id.toString());
            if (glob != null) return glob.matcher(id.toString()).matches();
            return inTag != null && inTag.test(tag);
        }
    }

    /**
     * The rules in force and the open stages they are judged by; replaced as a whole when either changes (C-04).
     * `itemStage`, `idStage`: the stage each item and each plain id belongs to ("" for none), remembered until the
     * rules or the tags change. Both are filled by whoever asks first, from any thread, without a lock (C-05): an
     * answer worked out twice is the same answer. Which stage a thing belongs to doesn't depend on which stages are open, so opening a
     * stage costs nothing here: with 65 rules and thousands of items, working it out again was a third of a second.
     */
    private record State(List<Rule> rules, Set<String> open, Map<Item, String> itemStage, Map<ResourceLocation, String> idStage) {
        /** The same rules and open stages with nothing remembered. */
        static State fresh(List<Rule> rules, Set<String> open) { return new State(rules, open, new ConcurrentHashMap<>(), new ConcurrentHashMap<>()); }
    }

    private static volatile State state = State.fresh(List.of(), Set.of());
    private static volatile int version;
    /** goes up when which stage a thing belongs to may have changed (new rules, new tags): never when a stage opens */
    private static volatile int epoch;

    private Content() { }

    /** New rules (the config was read, or the server sent its own to this client). */
    static void setRules(List<Rule> rules) {
        // The same rules again (a player in their own world is sent what this very game already holds, at joining and
        // at every stage change): nothing to forget. Forgetting here made every recipe be worked out again each time.
        if (sameRules(rules, state.rules())) return;
        noteWriter(null);
        epoch++;
        state = State.fresh(List.copyOf(rules), state.open());
        version++;
    }

    /** By stage and text: a rule holds a compiled pattern, which never equals another. */
    private static boolean sameRules(List<Rule> a, List<Rule> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++)
            if (!Objects.equals(a.get(i).stage(), b.get(i).stage()) || !Objects.equals(a.get(i).text(), b.get(i).text())) return false;
        return true;
    }

    /** The tags were loaded again: what a rule on a tag covers may have changed. */
    public static void tagsChanged(boolean tellOthers) {
        epoch++;
        state = State.fresh(state.rules(), state.open());
        if (tellOthers) version++;
    }

    /** The open stages changed. */
    static void setOpen(Set<String> open) {
        State s = state;
        state = new State(s.rules(), Set.copyOf(open), s.itemStage(), s.idStage());
        version++;
        noteWriter(open);
    }

    // ------------------------------------------------------------------ the two sides kept apart (C-02)
    private static final AtomicInteger OUTSIDE_WRITES = new AtomicInteger();
    private static final AtomicInteger OUTSIDE_DIFFERENT = new AtomicInteger();

    /**
     * The rules or the open stages were just written. In single player the built-in server and the client share this
     * class, and only the server may write it: a write from another thread while this game's own server runs is
     * counted (the client's message handler, the code audit's finding S-1), and so is one that left the open stages
     * here different from the server's own (Stages). /divine stage sides shows both; a test expects none.
     */
    private static void noteWriter(Set<String> open) {
        net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null || server.isSameThread()) return;
        if (OUTSIDE_WRITES.getAndIncrement() == 0)
            DivineStage.LOG.warn("divine_stage: what belongs to each stage was written from outside the server thread ({}) while this game's own server runs", Thread.currentThread().getName());
        if (open != null && !Stages.open().equals(open)) OUTSIDE_DIFFERENT.incrementAndGet();
    }

    /** For /divine stage sides: whether the server and what judges "locked" agree, and who else wrote here. */
    static String sides() {
        return "the server's open stages " + Stages.open() + "; what is locked is judged by " + new TreeSet<>(state.open())
                + "; written from outside the server thread while this game's own server runs: " + OUTSIDE_WRITES.get()
                + " times, leaving the two different: " + OUTSIDE_DIFFERENT.get() + " times";
    }

    public static List<Rule> rules() { return state.rules(); }

    /** A number that changes when the rules do (not when stages open). */
    public static int rulesSignature() {
        int h = 17;
        for (Rule r : state.rules()) h = 31 * h + Objects.hash(r.stage(), r.text());
        return h;
    }

    /** Goes up whenever what is locked may have changed. */
    public static int version() { return version; }

    /** The rule that decides for this id, or null when no rule names it. `inTag`: whether the thing is in a tag, or null if it has no tags (a recipe id). */
    public static Rule ruleFor(ResourceLocation id, Predicate<String> inTag) {
        Rule best = null;
        for (Rule r : state.rules()) if ((best == null || r.weight() > best.weight()) && r.matches(id, inTag)) best = r;
        return best;
    }

    /** The stage this id belongs to, or null when it is always available. */
    public static String stageOf(ResourceLocation id, Predicate<String> inTag) {
        Rule r = ruleFor(id, inTag);
        return r == null ? null : r.stage();
    }

    /** Whether something with this id doesn't exist yet: it belongs to a stage that isn't open. For things without tags. */
    public static boolean locked(ResourceLocation id) {
        State s = state;
        if (s.rules().isEmpty()) return false;
        String stage = s.idStage().get(id);
        if (stage == null) {
            Rule best = null;
            for (Rule r : s.rules()) if ((best == null || r.weight() > best.weight()) && r.matches(id, null)) best = r;
            stage = best == null || best.stage() == null ? "" : best.stage();
            if (s.idStage().size() < 200_000) s.idStage().put(id, stage);
        }
        return !stage.isEmpty() && !s.open().contains(stage);
    }

    /**
     * Whether this item doesn't exist yet. Which stage an item belongs to is remembered until the rules or the tags
     * change; asking is then two lookups and no lock. Any thread.
     */
    @SuppressWarnings("deprecation")
    public static boolean locked(Item item) {
        State s = state;
        if (s.rules().isEmpty()) return false;
        String known = s.itemStage().get(item);
        if (known != null) return !known.isEmpty() && !s.open().contains(known);
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        var holder = item.builtInRegistryHolder();
        Rule best = null;
        for (Rule r : s.rules())
            if ((best == null || r.weight() > best.weight())
                    && r.matches(id, tag -> holder.tags().anyMatch(t -> t.location().toString().equals(tag)))) best = r;
        String stage = best == null || best.stage() == null ? "" : best.stage();
        s.itemStage().put(item, stage);
        return !stage.isEmpty() && !s.open().contains(stage);
    }

    /**
     * Whether this stack doesn't exist yet: its item, or anything it carries. Many things are one item told apart by
     * its data: a potion, a tipped arrow or an enchanted book (vanilla items holding a potion or an enchantment), an
     * armour with a trim, a painting, a goat horn, a mod's spell scroll, a tool made of a material. Whatever the
     * data names by id is checked against the rules, so a mod's potion is absent with its mod, and one spell or one
     * material can be given to a stage on its own. (A rule by #tag doesn't reach inside the data.)
     */
    public static boolean locked(ItemStack stack) {
        if (stack.isEmpty() || state.rules().isEmpty()) return false;
        if (locked(stack.getItem())) return true;
        CompoundTag tag = stack.getTag();
        return tag != null && carriesLocked(tag, 0);
    }

    private static boolean carriesLocked(Tag tag, int depth) {
        if (depth > 8) return false;
        if (tag instanceof StringTag s) {
            String v = s.getAsString();
            if (v.length() < 3 || v.length() > 128 || v.indexOf(':') <= 0) return false;
            ResourceLocation id = ResourceLocation.tryParse(v);
            return id != null && locked(id);
        }
        if (tag instanceof CompoundTag c) {
            for (String key : c.getAllKeys()) if (carriesLocked(c.get(key), depth + 1)) return true;
            return false;
        }
        if (tag instanceof ListTag l) {
            for (Tag e : l) if (carriesLocked(e, depth + 1)) return true;
        }
        return false;
    }

    /**
     * Whether an id spells out the id of something that doesn't exist yet. Mods name recipes and pages after what
     * they are about ("breeding/alexsmobs/anaconda", "cutting/alexsmobs/kangaroo_meat"): any two neighbouring parts
     * of the path that together are the id of a mob, an item or an effect are checked.
     */
    public static boolean namesLocked(ResourceLocation id) {
        if (state.rules().isEmpty() || id.getPath().indexOf('/') < 0) return false;
        String[] parts = id.getPath().split("/");
        for (int i = 0; i + 1 < parts.length; i++) {
            ResourceLocation named = ResourceLocation.tryBuild(parts[i], parts[i + 1]);
            if (named == null || "minecraft".equals(named.getNamespace())) continue;
            if ((ForgeRegistries.ENTITY_TYPES.containsKey(named) || ForgeRegistries.ITEMS.containsKey(named)
                    || ForgeRegistries.MOB_EFFECTS.containsKey(named)) && locked(named)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ which stages a thing waits for
    // divine_unlocks asks these once per recipe when the rules or the tags load; opening a stage then only compares names.

    public static int epoch() { return epoch; }

    public static boolean hasRules() { return !state.rules().isEmpty(); }

    /**
     * Whether anything at all doesn't exist yet: some rule names a stage that isn't open. When nothing is locked the
     * step-4 hooks (loot, trades, enchanting, the nets) step aside at once.
     */
    public static boolean anyLocked() {
        int v = version;
        if (anyLockedVersion != v) {
            State s = state;
            boolean any = false;
            for (Rule r : s.rules()) if (r.stage() != null && !s.open().contains(r.stage())) { any = true; break; }
            anyLockedValue = any;
            anyLockedVersion = v;
        }
        return anyLockedValue;
    }

    private static volatile int anyLockedVersion = -1;
    private static volatile boolean anyLockedValue;

    /**
     * Whether a mod as a whole doesn't exist yet: its namespace belongs to a closed stage (a design's "opens: [mod]").
     * Its data packs then count as not installed where the game picks a file from the stack (a loot table it replaced).
     */
    public static boolean modLocked(String modId) {
        ResourceLocation probe = ResourceLocation.tryBuild(modId, "divine_stage/whole_mod");
        return probe != null && locked(probe);
    }

    public static boolean isOpen(String stage) { return state.open().contains(stage); }

    private static volatile int openSignatureVersion = -1;
    private static volatile String openSignature = "";

    /** The stages open now, sorted and joined: what a villager remembers it picked its trades under (D-038). */
    public static String openSignature() {
        int v = version;
        if (openSignatureVersion != v) {
            openSignature = String.join(",", new TreeSet<>(state.open()));
            openSignatureVersion = v;
        }
        return openSignature;
    }

    /** The stage this plain id belongs to, added to `out` if it has one. */
    public static void stageOf(ResourceLocation id, Set<String> out) {
        locked(id); // fills the memory
        String stage = state.idStage().get(id);
        if (stage == null) { // memory full: worked out directly
            Rule best = ruleFor(id, null);
            stage = best == null || best.stage() == null ? "" : best.stage();
        }
        if (!stage.isEmpty()) out.add(stage);
    }

    /** The stages this stack waits for: its item's, and those of everything its data names. */
    public static void stagesOf(ItemStack stack, Set<String> out) {
        if (stack.isEmpty()) return;
        Item item = stack.getItem();
        locked(item); // fills the memory
        String stage = state.itemStage().get(item);
        if (stage != null && !stage.isEmpty()) out.add(stage);
        CompoundTag tag = stack.getTag();
        if (tag != null) carriedStages(tag, 0, out);
    }

    public static void carriedStages(Tag tag, int depth, Set<String> out) {
        if (depth > 8) return;
        if (tag instanceof StringTag s) {
            String v = s.getAsString();
            if (v.length() < 3 || v.length() > 128 || v.indexOf(':') <= 0) return;
            ResourceLocation id = ResourceLocation.tryParse(v);
            if (id != null) stageOf(id, out);
        } else if (tag instanceof CompoundTag c) {
            for (String key : c.getAllKeys()) carriedStages(c.get(key), depth + 1, out);
        } else if (tag instanceof ListTag l) {
            for (Tag e : l) carriedStages(e, depth + 1, out);
        }
    }

    /** The stages of what this id is named after (see namesLocked). */
    public static void stagesNamed(ResourceLocation id, Set<String> out) {
        if (id.getPath().indexOf('/') < 0) return;
        String[] parts = id.getPath().split("/");
        for (int i = 0; i + 1 < parts.length; i++) {
            ResourceLocation named = ResourceLocation.tryBuild(parts[i], parts[i + 1]);
            if (named == null || "minecraft".equals(named.getNamespace())) continue;
            if (ForgeRegistries.ENTITY_TYPES.containsKey(named) || ForgeRegistries.ITEMS.containsKey(named)
                    || ForgeRegistries.MOB_EFFECTS.containsKey(named)) stageOf(named, out);
        }
    }

    /** Every item that doesn't exist yet. */
    public static List<Item> lockedItems() {
        List<Item> out = new ArrayList<>();
        if (state.rules().isEmpty()) return out;
        for (Item item : BuiltInRegistries.ITEM) if (locked(item)) out.add(item);
        return out;
    }
}
