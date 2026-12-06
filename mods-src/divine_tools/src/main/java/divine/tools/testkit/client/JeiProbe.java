package divine.tools.testkit.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import divine.tools.testkit.DivineTestkit;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Looks at what JEI shows, the way a person browsing it would see it, and counts it by mod: which entries are in
 * its lists, and which pages each category has. An entry or a page counts for a mod when it is that mod's, carries
 * something of it (a potion, an enchantment), shows something of it in a slot, or is about something of it (a mob).
 * JEI finds this class by its annotation and loads it only when JEI is installed.
 */
@JeiPlugin
public final class JeiProbe implements IModPlugin {
    private static final ResourceLocation UID = new ResourceLocation(divine.tools.DivineTools.MOD_ID, "jei_probe");
    private static volatile IJeiRuntime runtime;
    private static volatile int starts;

    @Override
    public ResourceLocation getPluginUid() { return UID; }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jei) { runtime = jei; starts++; }

    @Override
    public void onRuntimeUnavailable() { runtime = null; }

    static boolean ready() { return runtime != null; }

    /** How many times JEI has started in this run: it goes up when JEI restarts. */
    static int starts() { return starts; }

    static void search(String text) {
        IJeiRuntime jei = runtime;
        if (jei != null) jei.getIngredientFilter().setFilterText(text);
    }

    /**
     * Everything JEI shows now. "entries": per mod, how many list entries count for it, and their ids. "pages": per
     * category, how many pages are shown, how many are hidden, how many are shown with a hole (a slot whose every
     * entry JEI has hidden), and per mod how many shown pages count for it (by what a person can see in them).
     */
    static JsonObject dump() {
        JsonObject out = new JsonObject();
        IJeiRuntime jei = runtime;
        if (jei == null) { out.addProperty("error", "JEI is not running"); return out; }
        IIngredientManager manager = jei.getIngredientManager();
        Map<String, Set<String>> byMod = new TreeMap<>();
        int total = 0;
        for (IIngredientType<?> type : manager.getRegisteredIngredientTypes()) total += entries(manager, type, byMod);
        JsonObject entries = new JsonObject();
        JsonObject entryIds = new JsonObject();
        for (Map.Entry<String, Set<String>> e : byMod.entrySet()) {
            entries.addProperty(e.getKey(), e.getValue().size());
            JsonArray ids = new JsonArray();
            int n = 0;
            for (String id : e.getValue()) { if (n++ >= 400) break; ids.add(id); }
            entryIds.add(e.getKey(), ids);
        }
        out.addProperty("entriesTotal", total);
        out.add("entries", entries);
        out.add("entryIds", entryIds);

        IRecipeManager recipes = jei.getRecipeManager();
        IFocusGroup none = jei.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
        JsonObject pages = new JsonObject();
        int shownTotal = 0, blankTotal = 0;
        mezz.jei.api.runtime.IIngredientVisibility visibility = jei.getIngredientVisibility();
        for (IRecipeCategory<?> category : recipes.createRecipeCategoryLookup().includeHidden().get().toList()) {
            JsonObject c = pages(recipes, manager, visibility, category, none);
            shownTotal += c.get("shown").getAsInt();
            blankTotal += c.get("blank").getAsInt();
            pages.add(category.getRecipeType().getUid().toString(), c);
        }
        out.addProperty("pagesShown", shownTotal);
        out.addProperty("pagesBlank", blankTotal);
        out.add("pages", pages);
        return out;
    }

    private static <V> int entries(IIngredientManager manager, IIngredientType<V> type, Map<String, Set<String>> byMod) {
        IIngredientHelper<V> helper = manager.getIngredientHelper(type);
        int n = 0;
        for (V ingredient : manager.getAllIngredients(type)) {
            n++;
            Set<String> mods = new TreeSet<>();
            String id = mods(ingredient, helper, mods);
            for (String mod : mods) byMod.computeIfAbsent(mod, k -> new TreeSet<>()).add(id);
        }
        return n;
    }

    /** Adds the mods an entry counts for; returns a name for it. */
    private static <V> String mods(V ingredient, IIngredientHelper<V> helper, Set<String> mods) {
        String name;
        try {
            ResourceLocation id = helper.getResourceLocation(ingredient);
            name = String.valueOf(id);
            if (id != null) mods.add(id.getNamespace());
        } catch (RuntimeException ex) { name = "?"; }
        if (ingredient instanceof ItemStack stack && stack.hasTag()) {
            Set<String> carried = new TreeSet<>();
            carried(stack.getTag(), 0, carried);
            if (!carried.isEmpty()) {
                mods.addAll(carried.stream().map(s -> s.substring(0, s.indexOf(':'))).toList());
                name += " carrying " + carried;
            }
        }
        return name;
    }

    /** The ids a stack's data names (a potion, an enchantment, a trim...). */
    private static void carried(Tag tag, int depth, Set<String> out) {
        if (depth > 8) return;
        if (tag instanceof StringTag s) {
            String v = s.getAsString();
            if (v.length() >= 3 && v.length() <= 128 && v.indexOf(':') > 0 && ResourceLocation.tryParse(v) != null) out.add(v);
        } else if (tag instanceof CompoundTag c) {
            for (String key : c.getAllKeys()) carried(c.get(key), depth + 1, out);
        } else if (tag instanceof ListTag l) {
            for (Tag e : l) carried(e, depth + 1, out);
        }
    }

    private static <R> JsonObject pages(IRecipeManager recipes, IIngredientManager manager, mezz.jei.api.runtime.IIngredientVisibility visibility, IRecipeCategory<R> category, IFocusGroup none) {
        JsonObject c = new JsonObject();
        int shown = 0, all = 0, blank = 0;
        Map<String, Integer> byMod = new TreeMap<>();
        // for each mod other than vanilla, a few of its pages spelled out: what a person can see in them
        Map<String, java.util.List<String>> examples = new TreeMap<>();
        try {
            all = (int) recipes.createRecipeLookup(category.getRecipeType()).includeHidden().get().count();
            for (R page : recipes.createRecipeLookup(category.getRecipeType()).get().toList()) {
                shown++;
                Set<String> mods = new TreeSet<>();
                Map<String, String> firstOf = new TreeMap<>(); // per mod, the first thing seen that counts for it
                java.util.List<String> seen = new java.util.ArrayList<>();
                ResourceLocation id = category.getRegistryName(page);
                if (id != null) seen.add("page " + id);
                if (id != null) mods.add(id.getNamespace());
                about(page, 0, mods);
                try {
                    Optional<IRecipeLayoutDrawable<R>> layout = recipes.createRecipeLayoutDrawable(category, page, none);
                    boolean blankSlot = false;
                    if (layout.isPresent())
                        for (IRecipeSlotView slot : layout.get().getRecipeSlotsView().getSlotViews()) {
                            // JEI leaves entries it has hidden out of a slot: a person sees only the visible ones
                            boolean any = false, anyVisible = false;
                            for (ITypedIngredient<?> shownIngredient : slot.getAllIngredients().toList()) {
                                any = true;
                                if (!visibility.isIngredientVisible(shownIngredient)) continue;
                                anyVisible = true;
                                Set<String> of = new TreeSet<>();
                                String name = typedName(manager, shownIngredient, of);
                                mods.addAll(of);
                                for (String m : of) firstOf.putIfAbsent(m, name);
                                if (seen.size() < 14 && !seen.contains(name)) seen.add(name);
                            }
                            if (any && !anyVisible) blankSlot = true; // a slot with nothing left to show: a page with a hole
                        }
                    if (blankSlot) blank++;
                } catch (RuntimeException ex) { mods.add("(page could not be laid out)"); }
                for (String mod : mods) {
                    byMod.merge(mod, 1, Integer::sum);
                    if (mod.equals("minecraft")) continue;
                    java.util.List<String> ex = examples.computeIfAbsent(mod, k -> new java.util.ArrayList<>());
                    if (ex.size() < 4) ex.add((firstOf.containsKey(mod) ? "[" + firstOf.get(mod) + "] " : "") + String.join(" | ", seen));
                }
            }
        } catch (RuntimeException ex) {
            c.addProperty("error", String.valueOf(ex));
        }
        c.addProperty("shown", shown);
        c.addProperty("hidden", all - shown);
        c.addProperty("blank", blank);
        JsonObject m = new JsonObject();
        byMod.forEach(m::addProperty);
        c.add("mods", m);
        JsonObject e = new JsonObject();
        examples.forEach((mod, list) -> { JsonArray a = new JsonArray(); list.forEach(a::add); e.add(mod, a); });
        c.add("examples", e);
        return c;
    }

    private static <V> String typedName(IIngredientManager manager, ITypedIngredient<V> shown, Set<String> mods) {
        return mods(shown.getIngredient(), manager.getIngredientHelper(shown.getType()), mods);
    }

    /** What a page is about when that isn't in a slot: a mob, an effect, an enchantment, a profession, held in the page's own object. */
    private static void about(Object o, int depth, Set<String> mods) {
        if (o == null || depth > 2) return;
        Class<?> k = o.getClass();
        String n = k.getName();
        if (k.isArray() || n.startsWith("java.") || n.startsWith("javax.") || n.startsWith("net.minecraft.") || n.startsWith("net.minecraftforge.")
                || n.startsWith("com.mojang.") || n.startsWith("mezz.jei.") || n.startsWith("it.unimi.") || n.startsWith("com.google.")) return;
        try {
            for (; k != null && k != Object.class && k != Record.class; k = k.getSuperclass()) {
                for (Field f : k.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive() || !f.trySetAccessible()) continue;
                    Object v = f.get(o);
                    if (!subject(v, mods)) about(v, depth + 1, mods);
                }
                for (Method m : k.getDeclaredMethods()) {
                    if (Modifier.isStatic(m.getModifiers()) || !Modifier.isPublic(m.getModifiers()) || m.getParameterCount() != 0 || !m.getName().startsWith("get")) continue;
                    Class<?> t = m.getReturnType();
                    if ((Entity.class.isAssignableFrom(t) || EntityType.class.isAssignableFrom(t)) && m.trySetAccessible()) subject(m.invoke(o), mods);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            // a page we can't look inside: counted by its slots only
        }
    }

    private static boolean subject(Object v, Set<String> mods) {
        ResourceLocation id = null;
        if (v instanceof Entity e) id = EntityType.getKey(e.getType());
        else if (v instanceof EntityType<?> t) id = EntityType.getKey(t);
        else if (v instanceof MobEffect e) id = ForgeRegistries.MOB_EFFECTS.getKey(e);
        else if (v instanceof Enchantment e) id = ForgeRegistries.ENCHANTMENTS.getKey(e);
        else if (v instanceof VillagerProfession p) id = ForgeRegistries.VILLAGER_PROFESSIONS.getKey(p);
        else return false;
        if (id != null) mods.add(id.getNamespace());
        return true;
    }
}
