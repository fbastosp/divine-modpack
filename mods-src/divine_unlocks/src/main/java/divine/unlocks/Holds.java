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

        Builder(RegistryAccess registries) { this.registries = registries; }

        void id(ResourceLocation id) { if (id == null) return; found++; Content.stageOf(id, all); }

        void stack(ItemStack s) { if (s == null || s.isEmpty()) return; found++; Content.stagesOf(s, all); }

        void item(Item item) { if (item != null && item != Items.AIR) stack(new ItemStack(item)); }

        /** A choice: it exists when one option exists. An option that waits for nothing makes the whole choice free. */
        void choice(List<Set<String>> options) {
            if (options.isEmpty()) return;
            found++;
            for (Set<String> o : options) if (o.isEmpty()) return;
            slots.add(options);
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

    private static void walk(Object o, Builder b, int depth, IdentityHashMap<Object, Boolean> seen, Class<?> stop, Consumer<Object> nested, boolean root) {
        if (o == null || depth > DEPTH || seen.put(o, Boolean.TRUE) != null) return;
        if (!root && stop != null && stop.isInstance(o)) { if (nested != null) nested.accept(o); return; }
        try {
            if (o instanceof Item i) { b.item(i); return; }
            if (o instanceof Block bl) { b.item(bl.asItem()); return; }
            if (o instanceof ItemStack s) { b.stack(s); return; }
            if (o instanceof Ingredient in) { ingredient(in, b); return; }
            if (o instanceof Potion p) { b.id(ForgeRegistries.POTIONS.getKey(p)); return; }
            if (o instanceof Enchantment e) { b.id(ForgeRegistries.ENCHANTMENTS.getKey(e)); return; }
            if (o instanceof MobEffect e) { b.id(ForgeRegistries.MOB_EFFECTS.getKey(e)); return; }
            if (o instanceof EntityType<?> t) { b.id(EntityType.getKey(t)); return; }
            if (o instanceof TagKey<?> t) { tag(t, b); return; }
            if (o instanceof ResourceKey<?> k) { b.id(k.location()); return; }
            if (o instanceof ResourceLocation id) { b.id(id); return; }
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
            if (!root && skipped(c)) return;
            // whose code it is: a locked mod's trade, loot function or modifier doesn't exist yet, whatever it holds
            int before = b.all.size();
            codeStages(c, b.all);
            if (b.all.size() > before) b.found++;
            for (Field f : FIELDS.get(c)) walk(f.get(o), b, depth + 1, seen, stop, nested, false);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            // something that can't be looked into: what was found so far stands
        }
    }

    private static void ingredient(Ingredient in, Builder b) {
        ItemStack[] items = in.getItems();
        if (items.length == 0) return;
        List<Set<String>> options = new ArrayList<>();
        for (ItemStack s : items) { Set<String> st = new TreeSet<>(); Content.stagesOf(s, st); options.add(st); }
        b.choice(options);
    }

    /** A tag of items, structures, instruments, mobs: a choice among its members. Other tags tell nothing. */
    private static void tag(TagKey<?> t, Builder b) {
        List<Set<String>> options = new ArrayList<>();
        if (t.registry().equals(Registries.ITEM)) {
            @SuppressWarnings("unchecked") TagKey<Item> it = (TagKey<Item>) t;
            for (Holder<Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(it)) options.add(stagesOf(h.value()));
        } else if (t.registry().equals(Registries.STRUCTURE) && b.registries != null) {
            @SuppressWarnings("unchecked") TagKey<net.minecraft.world.level.levelgen.structure.Structure> st = (TagKey<net.minecraft.world.level.levelgen.structure.Structure>) t;
            b.registries.registry(Registries.STRUCTURE).flatMap(r -> r.getTag(st)).ifPresent(set -> {
                for (Holder<?> h : set) h.unwrapKey().ifPresent(k -> options.add(stagesOf(k.location())));
            });
        } else if (t.registry().equals(Registries.INSTRUMENT)) {
            @SuppressWarnings("unchecked") TagKey<net.minecraft.world.item.Instrument> it = (TagKey<net.minecraft.world.item.Instrument>) t;
            for (Holder<net.minecraft.world.item.Instrument> h : BuiltInRegistries.INSTRUMENT.getTagOrEmpty(it)) h.unwrapKey().ifPresent(k -> options.add(stagesOf(k.location())));
        } else if (t.registry().equals(Registries.ENTITY_TYPE)) {
            @SuppressWarnings("unchecked") TagKey<EntityType<?>> et = (TagKey<EntityType<?>>) t;
            for (Holder<EntityType<?>> h : BuiltInRegistries.ENTITY_TYPE.getTagOrEmpty(et)) options.add(stagesOf(EntityType.getKey(h.value())));
        } else return;
        b.choice(options);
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
