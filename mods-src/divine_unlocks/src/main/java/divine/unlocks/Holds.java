package divine.unlocks;

import divine.stage.Content;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

/**
 * What a piece of a loot table, a trade or a loot modifier holds that may not exist yet, found by looking (step 4).
 * Loot functions, trades and modifiers keep what they give in their own fields, each mod in its own way, so the
 * object is searched: items, stacks (and the ids their data names), ingredients, potions, enchantments, effects,
 * mobs, ids and tags. Nothing is named by mod (E-05). Done once per thing when the rules or tags load; opening a
 * stage then only compares names (E-02, E-03).
 * <p>
 * The answer is a {@link Need}: stages that must all be open, and choices (a tag, a list of enchantments to pick
 * from, the structures a map may point to, the villager types of a trade) that need one option fully open.
 * <p>
 * An advancement's goal is searched the same way (goal, step 8), with the differences of something that asks rather than gives.
 */
final class Holds {
    private Holds() { }

    /** What something waits for: every stage in `all`, and for each slot one option whose stages are all open. */
    record Need(String[] all, String[][][] slots) {
        static final Need NOTHING = new Need(new String[0], new String[0][][]);

        boolean isNothing() { return all.length == 0 && slots.length == 0; }

        /** Whether it exists with the stages open now. */
        boolean open() {
            for (String s : all) if (!Content.isOpen(s)) return false;
            slots:
            for (String[][] slot : slots) {
                options:
                for (String[] option : slot) {
                    for (String s : option) if (!Content.isOpen(s)) continue options;
                    continue slots;
                }
                return false;
            }
            return true;
        }

        /** For logs: the stages it waits for. */
        String describe() {
            Set<String> s = new TreeSet<>(List.of(all));
            for (String[][] slot : slots) for (String[] o : slot) s.addAll(List.of(o));
            return String.join(",", s);
        }
    }

    /** Collects a Need while looking. */
    static final class Builder {
        final RegistryAccess registries;
        final Set<String> all = new TreeSet<>();
        final List<List<Set<String>>> slots = new ArrayList<>();
        /** how many things of content were found, locked or not: "the search told nothing" when 0 */
        int found;
        /** An advancement's goal is being read (goal): the mod the advancement is of, and its trigger's own id, which is no thing. Null for loot and trades. */
        String goalOf;
        private ResourceLocation trigger;
        /** A goal: whether it can't be met without something of the advancement's own mod. */
        boolean namesOwn;
        /** The first thing met that failed when it was looked into: what it holds is missing from what was found. Null when all could be read. */
        Throwable unread;

        Builder(RegistryAccess registries) { this.registries = registries; }

        /** An empty one that reads the same way. */
        private Builder again() { Builder b = new Builder(registries); b.goalOf = goalOf; b.trigger = trigger; return b; }

        private boolean own(ResourceLocation id) { return goalOf != null && id.getNamespace().equals(goalOf); }

        void id(ResourceLocation id) { if (id == null) return; found++; namesOwn |= own(id); Content.stageOf(id, all); }

        void stack(ItemStack s) { if (s == null || s.isEmpty()) return; found++; namesOwn |= own(BuiltInRegistries.ITEM.getKey(s.getItem())); Content.stagesOf(s, all); }

        /** A block a goal names: itself, since a portal or a plant's stem has no item of its name. */
        private void block(Block block) {
            ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
            if (id != null && id.equals(BuiltInRegistries.ITEM.getKey(block.asItem()))) item(block.asItem()); // by its item: a rule by #tag reaches it
            else id(id);
        }

        void item(Item item) { if (item != null && item != Items.AIR) stack(new ItemStack(item)); }

        /** A choice: it exists when one option exists. An option that waits for nothing makes the whole choice free. */
        void choice(List<Set<String>> options) { choice(options, false); }

        /** `allOwn`: every option is of the advancement's own mod. "Any flower of this list" with one of Minecraft's in it asks for nothing of the mod. */
        void choice(List<Set<String>> options, boolean allOwn) {
            if (options.isEmpty()) return;
            found++;
            namesOwn |= allOwn;
            for (Set<String> o : options) if (o.isEmpty()) return;
            slots.add(options);
        }

        /** More ways than this and they aren't told apart any more. */
        private static final int MANY_WAYS = 500;

        /**
         * Every way what was found can be had, each as the stages it waits for: one option of each choice, with what is always needed.
         * They are sets of stages, not of things: a goal of two hundred blocks has as many ways as stages hold them. Should many choices
         * multiply into too many all the same, it waits for everything named: late, never early.
         */
        List<Set<String>> ways() {
            Set<Set<String>> ways = new LinkedHashSet<>();
            ways.add(new TreeSet<>(all));
            for (List<Set<String>> slot : slots) {
                Set<Set<String>> next = new LinkedHashSet<>();
                for (Set<String> way : ways) for (Set<String> option : slot) { Set<String> both = new TreeSet<>(way); both.addAll(option); next.add(both); }
                if (next.size() > MANY_WAYS) {
                    Set<String> everything = new TreeSet<>(all);
                    for (List<Set<String>> each : slots) for (Set<String> option : each) everything.addAll(option);
                    return new ArrayList<>(List.of(everything));
                }
                ways = next;
            }
            return new ArrayList<>(ways);
        }

        Need build() {
            if (all.isEmpty() && slots.isEmpty()) return Need.NOTHING;
            List<String[][]> s = new ArrayList<>();
            for (List<Set<String>> slot : slots) {
                Set<List<String>> distinct = new LinkedHashSet<>();
                for (Set<String> o : slot) distinct.add(List.copyOf(new TreeSet<>(o)));
                String[][] arr = new String[distinct.size()][];
                int i = 0;
                for (List<String> o : distinct) arr[i++] = o.toArray(new String[0]);
                s.add(arr);
            }
            return new Need(all.toArray(new String[0]), s.toArray(new String[0][][]));
        }
    }

    /** The stages one item waits for. */
    static Set<String> stagesOf(Item item) { Set<String> out = new TreeSet<>(); Content.stagesOf(new ItemStack(item), out); return out; }

    // ------------------------------------------------------------------ whose code it is

    /** a jar's module name -> the ids of the mods in that jar */
    private static volatile Map<String, List<String>> MODULE_MODS;

    /**
     * The stages of the mod whose jar a piece of code comes from: a trade, a loot function or a loot modifier written
     * by a mod that doesn't exist yet doesn't exist either, whatever it holds (a mod's map trade to its own structure
     * holds nothing readable: its code picks the structure). Minecraft's, Forge's and a library's code wait for
     * nothing; a jar with a mod in no stage counts as open.
     */
    static void codeStages(Class<?> c, Set<String> out) {
        int e = Content.epoch();
        if (e != codeEpoch) { CODE = new java.util.concurrent.ConcurrentHashMap<>(); codeEpoch = e; } // the rules or tags changed
        Set<String> s = CODE.computeIfAbsent(c, Holds::codeStagesOf);
        if (!s.isEmpty()) out.addAll(s);
    }

    private static volatile Map<Class<?>, Set<String>> CODE = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile int codeEpoch = -1;

    private static Set<String> codeStagesOf(Class<?> type) {
        try {
            Module m = type.getModule();
            if (m == null || !m.isNamed()) return Set.of();
            List<String> mods = moduleMods().get(m.getName());
            if (mods == null || mods.isEmpty()) return Set.of();
            Set<String> stages = new TreeSet<>();
            for (String mod : mods) {
                if ("minecraft".equals(mod) || "forge".equals(mod)) return Set.of();
                ResourceLocation probe = ResourceLocation.tryBuild(mod, "divine_stage/whole_mod");
                Set<String> one = new TreeSet<>();
                if (probe != null) Content.stageOf(probe, one);
                if (one.isEmpty()) return Set.of(); // a mod of this jar is in no stage: its code is always there
                stages.addAll(one);
            }
            return Set.copyOf(stages);
        } catch (RuntimeException | LinkageError ex) {
            return Set.of();
        }
    }

    private static Map<String, List<String>> moduleMods() {
        Map<String, List<String>> m = MODULE_MODS;
        if (m != null) return m;
        Map<String, List<String>> out = new java.util.HashMap<>();
        for (net.minecraftforge.forgespi.language.IModFileInfo file : net.minecraftforge.fml.ModList.get().getModFiles()) {
            try {
                List<String> ids = new ArrayList<>();
                for (net.minecraftforge.forgespi.language.IModInfo mod : file.getMods()) ids.add(mod.getModId());
                out.put(file.getFile().getSecureJar().name(), ids);
            } catch (RuntimeException | LinkageError ex) { /* a jar without a module name: its code counts as open */ }
        }
        MODULE_MODS = out;
        return out;
    }

    /** The stages one id waits for. */
    static Set<String> stagesOf(ResourceLocation id) { Set<String> out = new TreeSet<>(); Content.stageOf(id, out); return out; }

    // ------------------------------------------------------------------ the search

    /**
     * Searches `root` (its own fields, and what they hold, a few levels deep). Objects of class `stop` met inside are
     * not searched but handed to `nested` (loot entries inside a function: they are judged on their own).
     */
    static void search(Object root, Builder b, Class<?> stop, Consumer<Object> nested) {
        walk(root, b, 0, new IdentityHashMap<>(), stop, nested, true);
    }

    private static final int DEPTH = 4;

    /**
     * What one goal of an advancement asks for (step 8): the creature to kill, the item to hold, the place to be in. Read as
     * search does, but it asks, it doesn't give: the game's conditions are what it is made of and don't count as levels (the
     * creature a player rides, what that one wears; what a mod adds of its own does), a set of things is a choice among them, and
     * whose code it is says nothing by itself when that is the advancement's own mod. Another mod's kind of goal can only be met
     * with that mod.
     */
    static Builder goal(net.minecraft.advancements.CriterionTriggerInstance goal, String mod, RegistryAccess registries) {
        Builder b = new Builder(registries);
        b.goalOf = mod;
        if (goal == null) return b;
        b.trigger = goal.getCriterion();
        walk(goal, b, 0, new IdentityHashMap<>(), null, null, true);
        if (b.trigger != null && !b.trigger.getNamespace().equals(mod)) {
            ResourceLocation whole = ResourceLocation.tryBuild(b.trigger.getNamespace(), "divine_stage/whole_mod");
            if (whole != null) Content.stageOf(whole, b.all);
        }
        return b;
    }

    /** Any one of these is enough: each is read by itself. */
    private static void anyOf(Iterable<?> things, Builder b, int depth) {
        List<Set<String>> options = new ArrayList<>();
        boolean allOwn = true;
        for (Object x : things) {
            Builder one = b.again();
            walk(x, one, depth + 1, new IdentityHashMap<>(), null, null, false);
            options.addAll(one.ways());
            allOwn &= one.namesOwn;
            if (b.unread == null) b.unread = one.unread;
        }
        b.choice(options, allOwn);
    }

    private static void walk(Object o, Builder b, int depth, IdentityHashMap<Object, Boolean> seen, Class<?> stop, Consumer<Object> nested, boolean root) {
        if (o == null || depth > DEPTH || seen.put(o, Boolean.TRUE) != null) return;
        if (!root && stop != null && stop.isInstance(o)) { if (nested != null) nested.accept(o); return; }
        try {
            if (o instanceof Item i) { b.item(i); return; }
            if (o instanceof Block bl) { if (b.goalOf == null) b.item(bl.asItem()); else b.block(bl); return; }
            if (o instanceof ItemStack s) { b.stack(s); return; }
            if (o instanceof Ingredient in) { ingredient(in, b); return; }
            if (o instanceof Potion p) { b.id(ForgeRegistries.POTIONS.getKey(p)); return; }
            if (o instanceof Enchantment e) { b.id(ForgeRegistries.ENCHANTMENTS.getKey(e)); return; }
            if (o instanceof MobEffect e) { b.id(ForgeRegistries.MOB_EFFECTS.getKey(e)); return; }
            if (o instanceof EntityType<?> t) { b.id(EntityType.getKey(t)); return; }
            if (o instanceof TagKey<?> t) { tag(t, b); return; }
            if (o instanceof ResourceKey<?> k) { b.id(k.location()); return; }
            if (o instanceof ResourceLocation id) { if (!id.equals(b.trigger)) b.id(id); return; }
            if (o instanceof String s) { text(s, b); return; }
            if (o instanceof Tag t) { int before = b.all.size(); Content.carriedStages(t, 0, b.all); if (b.all.size() > before) b.found++; return; }
            if (o instanceof RegistryObject<?> r) { if (r.isPresent()) walk(r.get(), b, depth + 1, seen, stop, nested, false); return; }
            if (o instanceof HolderSet<?> hs) { for (Holder<?> h : hs) walk(h, b, depth + 1, seen, stop, nested, false); return; }
            if (o instanceof Holder<?> h) {
                Optional<? extends ResourceKey<?>> key = h.unwrapKey();
                if (key.isPresent()) b.id(key.get().location());
                else if (h.isBound()) walk(h.value(), b, depth + 1, seen, stop, nested, false);
                return;
            }
            if (o instanceof Optional<?> opt) { if (opt.isPresent()) walk(opt.get(), b, depth + 1, seen, stop, nested, false); return; }
            if (b.goalOf != null) {
                if (o instanceof java.util.Set<?> s && !s.isEmpty() && s.stream().allMatch(x -> x instanceof Item || x instanceof Block || x instanceof EntityType)) { anyOf(s, b, depth); return; }
                if (o instanceof net.minecraft.world.level.storage.loot.predicates.AnyOfCondition) {
                    for (Field f : FIELDS.get(o.getClass())) if (f.get(o) instanceof Object[] terms) anyOf(List.of(terms), b, depth);
                    return;
                }
                if (o instanceof net.minecraft.stats.Stat<?> s) { walk(s.getValue(), b, depth + 1, seen, stop, nested, false); return; } // not its kind, which knows every other
                // "having earned another advancement": not a thing, and that one is judged by itself
                if (o instanceof Map<?, ?> m && !m.isEmpty() && m.values().stream().allMatch(v -> v != null && v.getClass().getName().startsWith(ADVANCEMENT_ASKED))) return;
            }
            if (o instanceof Collection<?> c) {
                // a list of enchantments is something to pick one from (a random enchantment from a list)
                if (!c.isEmpty() && c.stream().allMatch(x -> x instanceof Enchantment)) {
                    List<Set<String>> options = new ArrayList<>();
                    for (Object x : c) options.add(stagesOf(ForgeRegistries.ENCHANTMENTS.getKey((Enchantment) x)));
                    b.choice(options);
                    return;
                }
                for (Object x : c) walk(x, b, depth + 1, seen, stop, nested, false);
                return;
            }
            if (o instanceof Map<?, ?> m) {
                // an item per villager type (vanilla's boat trade): the villager's type picks one, so it is a choice
                if (!m.isEmpty() && m.keySet().stream().allMatch(k -> k instanceof net.minecraft.world.entity.npc.VillagerType)) {
                    List<Set<String>> options = new ArrayList<>();
                    for (Object v : m.values()) {
                        Builder one = new Builder(b.registries);
                        walk(v, one, depth + 1, new IdentityHashMap<>(), stop, nested, false);
                        Set<String> st = new TreeSet<>(one.all);
                        options.add(st);
                    }
                    b.choice(options);
                    return;
                }
                for (Map.Entry<?, ?> e : m.entrySet()) { walk(e.getKey(), b, depth + 1, seen, stop, nested, false); walk(e.getValue(), b, depth + 1, seen, stop, nested, false); }
                return;
            }
            if (o instanceof Object[] arr) { for (Object x : arr) walk(x, b, depth + 1, seen, stop, nested, false); return; }
            Class<?> c = o.getClass();
            if (!root && skipped(c) && !(b.goalOf != null && asks(o))) return;
            // whose code it is: a locked mod's trade, loot function or modifier doesn't exist yet, whatever it holds
            int before = b.all.size();
            if (b.goalOf == null) codeStages(c, b.all);
            if (b.all.size() > before) b.found++;
            int below = b.goalOf != null && ofTheGamesConditions(c) ? depth : depth + 1;
            for (Field f : FIELDS.get(c)) walk(f.get(o), b, below, seen, stop, nested, false);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            // something that can't be looked into: what was found so far stands, and whoever asked can say so
            if (b.unread == null) b.unread = ex;
        }
    }

    /** The game's "has the player earned this other advancement" (PlayerPredicate's two kinds: they aren't public). */
    private static final String ADVANCEMENT_ASKED = "net.minecraft.advancements.critereon.PlayerPredicate$Advancement";

    /** What the game's own goals are built of, one inside the other: never a way into the rest of the game. */
    private static boolean ofTheGamesConditions(Class<?> c) {
        String p = c.getPackageName();
        return p.equals("net.minecraft.advancements.critereon") || p.equals("net.minecraft.world.level.storage.loot.predicates");
    }

    /** A condition, which a goal is made of; "not this" asks for nothing. */
    private static boolean asks(Object o) {
        return o instanceof net.minecraft.world.level.storage.loot.predicates.LootItemCondition && !(o instanceof net.minecraft.world.level.storage.loot.predicates.InvertedLootItemCondition);
    }

    private static void ingredient(Ingredient in, Builder b) {
        ItemStack[] items = in.getItems();
        if (items.length == 0) return;
        List<Set<String>> options = new ArrayList<>();
        boolean allOwn = true;
        for (ItemStack s : items) { Set<String> st = new TreeSet<>(); Content.stagesOf(s, st); options.add(st); allOwn &= b.own(BuiltInRegistries.ITEM.getKey(s.getItem())); }
        b.choice(options, allOwn);
    }

    /** A tag of items, structures, instruments, mobs: a choice among its members. Other tags tell nothing. */
    private static void tag(TagKey<?> t, Builder b) {
        List<Set<String>> options = new ArrayList<>();
        List<ResourceLocation> members = new ArrayList<>();
        if (t.registry().equals(Registries.ITEM)) {
            @SuppressWarnings("unchecked") TagKey<Item> it = (TagKey<Item>) t;
            for (Holder<Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(it)) { options.add(stagesOf(h.value())); members.add(BuiltInRegistries.ITEM.getKey(h.value())); }
        } else if (t.registry().equals(Registries.STRUCTURE) && b.registries != null) {
            @SuppressWarnings("unchecked") TagKey<net.minecraft.world.level.levelgen.structure.Structure> st = (TagKey<net.minecraft.world.level.levelgen.structure.Structure>) t;
            b.registries.registry(Registries.STRUCTURE).flatMap(r -> r.getTag(st)).ifPresent(set -> {
                for (Holder<?> h : set) h.unwrapKey().ifPresent(k -> { options.add(stagesOf(k.location())); members.add(k.location()); });
            });
        } else if (t.registry().equals(Registries.INSTRUMENT)) {
            @SuppressWarnings("unchecked") TagKey<net.minecraft.world.item.Instrument> it = (TagKey<net.minecraft.world.item.Instrument>) t;
            for (Holder<net.minecraft.world.item.Instrument> h : BuiltInRegistries.INSTRUMENT.getTagOrEmpty(it)) h.unwrapKey().ifPresent(k -> options.add(stagesOf(k.location())));
        } else if (t.registry().equals(Registries.ENTITY_TYPE)) {
            @SuppressWarnings("unchecked") TagKey<EntityType<?>> et = (TagKey<EntityType<?>>) t;
            for (Holder<EntityType<?>> h : BuiltInRegistries.ENTITY_TYPE.getTagOrEmpty(et)) { options.add(stagesOf(EntityType.getKey(h.value()))); members.add(EntityType.getKey(h.value())); }
        } else return;
        b.choice(options, b.goalOf != null && members.stream().allMatch(b::own));
    }

    /** Text that is the id of an item, a mob, an effect, an enchantment or a potion. */
    private static void text(String s, Builder b) {
        if (s.length() < 3 || s.length() > 128 || s.indexOf(':') <= 0) return;
        ResourceLocation id = ResourceLocation.tryParse(s);
        if (id == null) return;
        if (ForgeRegistries.ITEMS.containsKey(id) || ForgeRegistries.ENTITY_TYPES.containsKey(id) || ForgeRegistries.MOB_EFFECTS.containsKey(id)
                || ForgeRegistries.ENCHANTMENTS.containsKey(id) || ForgeRegistries.POTIONS.containsKey(id)) b.id(id);
    }

    /** Classes not looked into: Java's own, libraries, text, numbers, conditions, and the world itself. */
    private static boolean skipped(Class<?> c) {
        if (c.isEnum() || c.isPrimitive() || c.isArray()) return true;
        String n = c.getName();
        if (n.startsWith("java.") || n.startsWith("javax.") || n.startsWith("jdk.") || n.startsWith("sun.") || n.startsWith("com.google.") || n.startsWith("com.mojang.")
                || n.startsWith("it.unimi.") || n.startsWith("io.netty.") || n.startsWith("org.slf4j.") || n.startsWith("org.apache.") || n.startsWith("org.joml."))
            return true;
        for (Class<?> k : SKIP) if (k.isAssignableFrom(c)) return true;
        return false;
    }

    private static final Class<?>[] SKIP = {
            Number.class, Boolean.class, Character.class, Class.class,
            net.minecraft.network.chat.Component.class, net.minecraft.sounds.SoundEvent.class,
            net.minecraft.world.level.storage.loot.predicates.LootItemCondition.class,
            net.minecraft.world.level.storage.loot.providers.number.NumberProvider.class,
            net.minecraft.world.level.storage.loot.parameters.LootContextParamSet.class,
            net.minecraft.world.level.Level.class, net.minecraft.world.entity.Entity.class, net.minecraft.server.MinecraftServer.class,
            net.minecraft.world.level.block.state.BlockState.class, net.minecraft.util.RandomSource.class,
            net.minecraft.core.Registry.class, com.mojang.serialization.Codec.class,
            net.minecraft.world.level.block.entity.BlockEntityType.class, net.minecraft.world.entity.ai.attributes.Attribute.class,
            // functions that read something rather than put it on the item: the enchantment a bonus counts, the block whose state is copied
            net.minecraft.world.level.storage.loot.functions.ApplyBonusCount.class,
            net.minecraft.world.level.storage.loot.functions.CopyBlockState.class,
    };

    /** The fields worth reading, per class: not static, not primitive, not text-only. A lambda nested inside something is not read. */
    private static final ClassValue<Field[]> FIELDS = new ClassValue<>() {
        @Override
        protected Field[] computeValue(Class<?> type) {
            List<Field> out = new ArrayList<>();
            for (Class<?> k = type; k != null && k != Object.class && k != Record.class; k = k.getSuperclass()) {
                for (Field f : k.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    Class<?> t = f.getType();
                    if (t.isEnum() || Number.class.isAssignableFrom(t) || t == Boolean.class) continue;
                    if (java.util.function.Function.class.isAssignableFrom(t) || java.util.function.BiFunction.class.isAssignableFrom(t)
                            || java.util.function.Predicate.class.isAssignableFrom(t) || java.util.function.Consumer.class.isAssignableFrom(t)) continue;
                    if (f.trySetAccessible()) out.add(f);
                }
            }
            return out.toArray(new Field[0]);
        }
    };
}
