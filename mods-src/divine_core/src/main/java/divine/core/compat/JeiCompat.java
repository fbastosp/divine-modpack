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
 * <li><b>The pages.</b> Every page of every category is checked through what its slots show: a page with a slot that
 * can only show things that don't exist yet is hidden, as is a page whose own id belongs to a closed stage. Crafting
 * recipes are already gone (the server never sends them); this is for pages built on the client from other data:
 * fuel, composting, mob drops, ore distribution, trades, effect descriptions.</li>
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

    @Override
    public ResourceLocation getPluginUid() { return UID; }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jei) {
        runtime = jei;
        synchronized (HIDDEN) { HIDDEN.clear(); HIDDEN_PAGES.clear(); } // a new runtime shows everything again
        if (!listening) { listening = true; ClientHooks.onChange(JeiCompat::sync); }
        sync();
    }

    @Override
    public void onRuntimeUnavailable() { runtime = null; }

    /** Brings JEI in line with what exists now. */
    private static void sync() {
        IJeiRuntime jei = runtime;
        if (jei == null) return;
        long t0 = System.nanoTime();
        int[] counts = new int[4];
        synchronized (HIDDEN) {
            try {
                IIngredientManager manager = jei.getIngredientManager();
                for (IIngredientType<?> type : manager.getRegisteredIngredientTypes()) syncList(manager, type, counts);
            } catch (RuntimeException ex) {
                DivineCore.LOG.error("divine_core: could not bring JEI's lists in line with the stages", ex);
            }
            try {
                IRecipeManager recipes = jei.getRecipeManager();
                IFocusGroup none = jei.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
                IIngredientManager manager = jei.getIngredientManager();
                for (IRecipeCategory<?> category : recipes.createRecipeCategoryLookup().includeHidden().get().toList())
                    syncPages(recipes, manager, category, none, counts);
            } catch (RuntimeException ex) {
                DivineCore.LOG.error("divine_core: could not bring JEI's pages in line with the stages", ex);
            }
        }
        if (counts[0] + counts[1] + counts[2] + counts[3] > 0)
            DivineCore.LOG.info("divine_core: JEI: {} entries hidden, {} shown again; {} pages hidden, {} shown again; {} ms",
                    counts[0], counts[1], counts[2], counts[3], (System.nanoTime() - t0) / 1_000_000);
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
            for (R page : recipes.createRecipeLookup(type).get().toList()) if (absent(recipes, manager, category, page, none)) hide.add(page);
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
