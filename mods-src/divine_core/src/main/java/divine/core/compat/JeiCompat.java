package divine.core.compat;

import divine.core.ClientHooks;
import divine.core.Content;
import divine.core.DivineCore;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * JEI follows the stages (step 3): nothing that doesn't exist yet is listed or shown in any page.
 * <p>
 * Two general passes, for JEI itself and every add-on that shows its pages through JEI (Just Enough Resources,
 * Breeding, Professions, Effect Descriptions, and any mod's own category):
 * <ul>
 * <li><b>The lists.</b> Every kind of thing JEI lists is checked, not only items: fluids, and the kinds mods add
 * (effects, gases, spells). An item is judged with what it carries; anything else by its id.</li>
 * <li><b>The pages.</b> Pages that are the game's own recipes are never looked at: the server sends only the ones
 * that exist, so they are right from the start (D-033). The pass is for the rest, built on the client from everything
 * installed, with no list of ours behind them: fuel, composting, a mob's page in an add-on. Such a page is hidden when
 * a slot can only show things that don't exist yet, or when its own id belongs to a closed stage. The log says how
 * many pages each category had hidden: a category that shows up there is one whose source isn't right yet.</li>
 * </ul>
 * A page about something that isn't in a slot (the mob of a mob-drops page, the profession of a villager page) is
 * judged by that too (Subjects). Not reached: text a page writes among things that exist (one locked enchantment in a
 * list of an item's possible enchantments). JEI finds this class by its annotation and loads it only when JEI is installed.
 */
@JeiPlugin
public final class JeiCompat implements IModPlugin {
    private static final ResourceLocation UID = new ResourceLocation(DivineCore.MOD_ID, "jei");
    private static volatile IJeiRuntime runtime;
    /** what was taken out of JEI's lists, by kind, to put back when its stage opens */
    private static final Map<IIngredientType<?>, List<Object>> HIDDEN = new HashMap<>();
    /** the pages hidden, by category */
    private static final Map<RecipeType<?>, List<Object>> HIDDEN_PAGES = new HashMap<>();
    private static boolean listening;
    /** pages hidden in the last pass, by category: where a source isn't right yet */
    private static final Map<String, Integer> BY_CATEGORY = new java.util.TreeMap<>();

    @Override
    public ResourceLocation getPluginUid() { return UID; }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jei) {
        runtime = jei;
        synchronized (HIDDEN) { HIDDEN.clear(); HIDDEN_PAGES.clear(); } // a new runtime shows everything again
        if (!listening) { listening = true; ClientHooks.onChange(() -> sync(true)); }
        // The lists now. The pages only once JEI has finished starting: inside this call JEI can't lay out its own
        // pages yet, and every attempt failed with an error and a stack trace in the log (about 1,500 of them, ten
        // seconds of freeze, measured 2026-12-04). Queued, it runs on the next frame, when JEI is ready.
        sync(false);
        net.minecraft.client.Minecraft.getInstance().tell(() -> { if (runtime == jei) sync(true); });
    }

    @Override
    public void onRuntimeUnavailable() { runtime = null; }

    /** Brings JEI in line with what exists now: its lists, and its pages too when asked. */
    private static void sync(boolean pages) {
        IJeiRuntime jei = runtime;
        if (jei == null) return;
        long t0 = System.nanoTime();
        int[] counts = new int[6];
        BY_CATEGORY.clear();
        synchronized (HIDDEN) {
            try {
                IIngredientManager manager = jei.getIngredientManager();
                for (IIngredientType<?> type : manager.getRegisteredIngredientTypes()) syncList(manager, type, counts);
            } catch (RuntimeException ex) {
                DivineCore.LOG.error("divine_core: could not bring JEI's lists in line with the stages", ex);
            }
            if (pages) try {
                IRecipeManager recipes = jei.getRecipeManager();
                IFocusGroup none = jei.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
                IIngredientManager manager = jei.getIngredientManager();
                for (IRecipeCategory<?> category : recipes.createRecipeCategoryLookup().includeHidden().get().toList())
                    syncPages(recipes, manager, category, none, counts);
            } catch (RuntimeException ex) {
                DivineCore.LOG.error("divine_core: could not bring JEI's pages in line with the stages", ex);
            }
        }
        if (!pages) {
            DivineCore.LOG.info("divine_core: JEI lists: {} entries hidden, {} shown again; {} ms", counts[0], counts[1], (System.nanoTime() - t0) / 1_000_000);
            return;
        }
        DivineCore.LOG.info("divine_core: JEI: {} entries hidden, {} shown again; pages: {} are game recipes (not looked at), {} looked at, {} hidden {}, {} shown again; {} ms",
                counts[0], counts[1], counts[5], counts[4], counts[2], BY_CATEGORY, counts[3], (System.nanoTime() - t0) / 1_000_000);
    }

    private static <V> void syncList(IIngredientManager manager, IIngredientType<V> type, int[] counts) {
        IIngredientHelper<V> helper = manager.getIngredientHelper(type);
        List<Object> hidden = HIDDEN.computeIfAbsent(type, t -> new ArrayList<>());
        List<V> hide = new ArrayList<>(), show = new ArrayList<>();
        for (V ingredient : manager.getAllIngredients(type)) if (locked(ingredient, helper)) hide.add(ingredient);
        for (Object o : hidden) {
            @SuppressWarnings("unchecked") V ingredient = (V) o;
            if (!locked(ingredient, helper)) show.add(ingredient);
        }
        hidden.removeAll(show);
        hidden.addAll(hide);
        if (!hide.isEmpty()) manager.removeIngredientsAtRuntime(type, hide);
        if (!show.isEmpty()) manager.addIngredientsAtRuntime(type, show);
        counts[0] += hide.size();
        counts[1] += show.size();
    }

    /** An item with what it carries; anything else by the id JEI knows it by. */
    private static <V> boolean locked(V ingredient, IIngredientHelper<V> helper) {
        if (ingredient instanceof ItemStack stack) return Content.locked(stack);
        try {
            ResourceLocation id = helper.getResourceLocation(ingredient);
            return id != null && Content.locked(id);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static <R> void syncPages(IRecipeManager recipes, IIngredientManager manager, IRecipeCategory<R> category, IFocusGroup none, int[] counts) {
        RecipeType<R> type = category.getRecipeType();
        List<Object> hidden = HIDDEN_PAGES.computeIfAbsent(type, t -> new ArrayList<>());
        List<R> hide = new ArrayList<>(), show = new ArrayList<>();
        try {
            List<R> pages = recipes.createRecipeLookup(type).get().toList();
            // the game's own recipes: the server sent only those that exist, nothing to look at
            if (!pages.isEmpty() && pages.get(0) instanceof net.minecraft.world.item.crafting.Recipe<?>) { counts[5] += pages.size(); return; }
            counts[4] += pages.size();
            for (R page : pages) if (absent(recipes, manager, category, page, none)) hide.add(page);
            for (Object o : hidden) {
                @SuppressWarnings("unchecked") R page = (R) o;
                if (!absent(recipes, manager, category, page, none)) show.add(page);
            }
        } catch (RuntimeException ex) {
            DivineCore.LOG.warn("divine_core: JEI category {} could not be checked against the stages", type.getUid(), ex);
            return;
        }
        hidden.removeAll(show);
        hidden.addAll(hide);
        if (!hide.isEmpty()) recipes.hideRecipes(type, hide);
        if (!show.isEmpty()) recipes.unhideRecipes(type, show);
        counts[2] += hide.size();
        counts[3] += show.size();
        if (!hide.isEmpty()) BY_CATEGORY.merge(type.getUid().toString(), hide.size(), Integer::sum);
    }

    /** Whether a page shows something that doesn't exist yet: by its own id, or a slot that can only show such things. */
    private static <R> boolean absent(IRecipeManager recipes, IIngredientManager manager, IRecipeCategory<R> category, R page, IFocusGroup none) {
        ResourceLocation id = category.getRegistryName(page);
        if (id != null && Content.locked(id)) return true;
        if (Subjects.locked(page)) return true; // what the page is about, when that isn't in a slot (a mob, a profession)
        Optional<IRecipeLayoutDrawable<R>> layout = recipes.createRecipeLayoutDrawable(category, page, none);
        if (layout.isEmpty()) return false;
        for (IRecipeSlotView slot : layout.get().getRecipeSlotsView().getSlotViews()) {
            boolean any = false, anyExists = false;
            for (ITypedIngredient<?> shown : slot.getAllIngredients().toList()) {
                any = true;
                if (!lockedTyped(manager, shown)) { anyExists = true; break; }
            }
            if (any && !anyExists) return true;
        }
        return false;
    }

    private static <V> boolean lockedTyped(IIngredientManager manager, ITypedIngredient<V> shown) {
        return locked(shown.getIngredient(), manager.getIngredientHelper(shown.getType()));
    }
}
