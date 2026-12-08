package divine.unlocks.compat.jei;

import divine.unlocks.ClientHooks;
import divine.stage.Content;
import divine.unlocks.DivineUnlocks;
import divine.unlocks.client.Subjects;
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
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * JEI follows the stages (step 3): nothing that doesn't exist yet is listed or shown in any page.
 * <p>
 * Two general passes, for JEI itself and every add-on that shows its pages through JEI (Just Enough Resources,
 * Breeding, Professions, Effect Descriptions, and any mod's own category):
 * <ul>
 * <li><b>The lists.</b> Every kind of thing JEI lists is checked, not only items: fluids, and the kinds mods add
 * (effects, gases, spells). An item is judged with what it carries; anything else by its id. Done at once when JEI
 * starts: 9 ms for 366 entries in the owner's client.</li>
 * <li><b>The pages.</b> Pages that are recipes are judged as the server judges a recipe, without laying the page out:
 * those the server sent all exist (D-033), and the few the viewer makes itself in that shape (a tipped arrow for
 * every potion) are caught. The slower look is for the rest, built on the client from everything
 * installed, with no list of ours behind them: fuel, composting, a mob's page in an add-on. Such a page is hidden when
 * a slot can only show things that don't exist yet, when its own id belongs to a closed stage, or when what it is
 * about does (Subjects). Looking at a page costs about 0.1 to 0.2 ms. The look is spread over game ticks, a few
 * milliseconds each; if a screen that can show JEI opens before it is over, the rest is done at once, so nothing
 * locked is ever seen. When a stage opens, only the pages hidden before are looked at again. The log says how many pages each
 * category had hidden: a category that shows up there is one whose source isn't right yet.</li>
 * </ul>
 * Not reached: text a page writes among things that exist (one locked enchantment in a list of an item's possible
 * enchantments). JEI finds this class by its annotation and loads it only when JEI is installed.
 * <p>
 * Everything divine_unlocks has for JEI is in this folder (D-050): this plugin, and the one hook into JEI's inner code
 * (mixin/JeiStarterMixin, config divine/unlocks/compat/jei/mixins.json) through which the quiet viewer (ViewerRecipes)
 * holds JEI's start back, has the full recipe list in place while it builds, and keeps it standing during a quiet
 * update. JEI's own classes are named to the general page search (Subjects) from here.
 */
@JeiPlugin
public final class JeiCompat implements IModPlugin {
    static {
        Subjects.viewerClasses("mezz.jei."); // JEI's own classes: what a page is about is never in them
    }

    private static final java.util.Set<String> APPLIED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** The hook into JEI's inner code (mixin/): logs the first time each of its parts applies (E-08). */
    public static void applied(String part) {
        if (APPLIED.add(part)) DivineUnlocks.LOG.info("divine_unlocks: hook jei|{} applies", part);
    }

    private static final ResourceLocation UID = new ResourceLocation(DivineUnlocks.MOD_ID, "jei");
    /** how long one slice of the page pass may take, per game tick */
    private static final long SLICE_NANOS = 5_000_000;

    private static volatile IJeiRuntime runtime;
    /** what was taken out of JEI's lists, by kind, to put back when its stage opens */
    private static final Map<IIngredientType<?>, List<Object>> HIDDEN = new HashMap<>();
    /** the pages hidden, by category */
    private static final Map<RecipeType<?>, List<Object>> HIDDEN_PAGES = new HashMap<>();
    /** locked items that JEI's own list never had, hidden so that a slot cycling through a tag doesn't show them */
    private static final java.util.Set<net.minecraft.world.item.Item> UNLISTED = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private static boolean listening;

    /** the page pass under way, or null */
    private static PagePass pass;
    /** the state the last pass was started for: the runtime, and what was locked then */
    private static IJeiRuntime passRuntime;
    private static int passVersion = -1;
    private static boolean listsDirty;
    /** the state the last finished pass was for: when only stages opened since, nothing new needs hiding */
    private static IJeiRuntime doneRuntime;
    private static java.util.Set<String> doneOpen;
    private static int doneRules;

    @Override
    public ResourceLocation getPluginUid() { return UID; }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jei) {
        runtime = jei;
        HIDDEN.clear();
        UNLISTED.clear();
        HIDDEN_PAGES.clear(); // a new runtime shows everything again
        pass = null;
        passRuntime = null;
        if (!listening) {
            listening = true;
            ClientHooks.onChange(JeiCompat::changed);
            MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> { if (e.phase == TickEvent.Phase.END) work(false); });
            // JEI is only ever seen beside an inventory-like screen. If one opens while pages still wait to be looked
            // at, the rest is done right then, before the screen shows: nothing that doesn't exist yet is ever seen.
            MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.ScreenEvent.Opening e) -> {
                if (e.getNewScreen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> && unfinished()) work(true);
            });
        }
        syncLists(jei);
        if (divine.unlocks.client.ViewerRecipes.quiet()) hideLockedRecipesNow(jei);
        // the pages start on a later tick: inside this call JEI can't lay out its own pages yet (each attempt fails
        // with an error and a stack trace: a ten-second freeze, measured 2026-12-04)
    }

    /**
     * Quiet-viewer mode: JEI was just built from every recipe, existing or not, so that it never has to be rebuilt.
     * The recipes that don't exist yet are hidden here, before anyone can open a page. They are recipe objects,
     * judged as the server judges them, with no page to lay out.
     */
    private static void hideLockedRecipesNow(IJeiRuntime jei) {
        long t0 = System.nanoTime();
        int hiddenNow = 0, judged = 0;
        try {
            net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
            if (level == null) return;
            IRecipeManager recipes = jei.getRecipeManager();
            for (IRecipeCategory<?> category : recipes.createRecipeCategoryLookup().includeHidden().get().toList()) {
                int[] n = hideLockedRecipes(recipes, category, level.registryAccess());
                judged += n[0];
                hiddenNow += n[1];
            }
        } catch (RuntimeException ex) {
            DivineUnlocks.LOG.error("divine_unlocks: could not hide the recipes that don't exist yet in JEI", ex);
        }
        DivineUnlocks.LOG.info("divine_unlocks: JEI (quiet viewer): {} recipes judged, {} that don't exist yet hidden; {} ms", judged, hiddenNow, (System.nanoTime() - t0) / 1_000_000);
    }

    private static <R> int[] hideLockedRecipes(IRecipeManager recipes, IRecipeCategory<R> category, net.minecraft.core.RegistryAccess registries) {
        RecipeType<R> type = category.getRecipeType();
        List<R> pages = recipes.createRecipeLookup(type).get().toList();
        if (pages.isEmpty() || !(pages.get(0) instanceof net.minecraft.world.item.crafting.Recipe<?>)) return new int[] { 0, 0 };
        List<R> hide = new ArrayList<>();
        for (R page : pages) if (page instanceof net.minecraft.world.item.crafting.Recipe<?> r && divine.unlocks.Recipes.lockedRecipe(r, registries)) hide.add(page);
        if (!hide.isEmpty()) {
            HIDDEN_PAGES.computeIfAbsent(type, t -> new ArrayList<>()).addAll(hide);
            recipes.hideRecipes(type, hide);
        }
        return new int[] { pages.size(), hide.size() };
    }

    @Override
    public void onRuntimeUnavailable() {
        runtime = null;
        pass = null;
    }

    /** The stages or their content changed while JEI is running. */
    private static void changed() { listsDirty = true; } // done on the next tick, in a frame of its own

    /** Whether pages still wait to be looked at (or a look has yet to start). */
    private static boolean unfinished() {
        IJeiRuntime jei = runtime;
        return jei != null && (listsDirty || pass != null || passRuntime != jei || passVersion != Content.version());
    }

    /**
     * The look at JEI's pages. Once per game tick it does one slice (starting a new look when the state changed since
     * the last one). `finishNow`: do all that remains at once, because a screen that can show JEI is about to open.
     * So the work is spread out and never felt when the player takes a while to open a screen, and it is never seen
     * unfinished when they don't (the owner's choice, 2026-12-05: nothing locked visible even for a moment).
     */
    private static void work(boolean finishNow) {
        IJeiRuntime jei = runtime;
        if (jei == null) return;
        if (listsDirty) { listsDirty = false; syncLists(jei); if (!finishNow) return; } // the lists first, alone in their frame
        if (pass == null && (passRuntime != jei || passVersion != Content.version())) {
            passRuntime = jei;
            passVersion = Content.version();
            // Since the last finished pass, did stages only open (same viewer, same rules)? Then every page shown is
            // still right and nothing new needs hiding: only the pages hidden before are looked at again.
            java.util.Set<String> open = java.util.Set.copyOf(divine.stage.Stages.clientOpen());
            boolean onlyOpened = doneRuntime == jei && doneRules == Content.rulesSignature() && doneOpen != null && open.containsAll(doneOpen);
            try { pass = new PagePass(jei, onlyOpened, open); }
            catch (RuntimeException ex) { DivineUnlocks.LOG.error("divine_unlocks: could not start looking at JEI's pages", ex); }
        }
        if (pass == null) return;
        if (pass.jei != runtime || pass.version != Content.version()) { pass = null; return; } // out of date: a new one starts next tick
        try {
            long t0 = System.nanoTime();
            boolean finished = pass.slice();
            int before = pass.slices;
            // Hurried only when something may still need hiding. When stages only opened, every page left to look at
            // is one coming back: opening a screen meanwhile shows nothing wrong, the last pages just arrive a moment later.
            while (!finished && finishNow && !pass.recheckOnly) finished = pass.slice();
            if (finishNow && pass.slices > before)
                DivineUnlocks.LOG.info("divine_unlocks: JEI pages: a screen opened before the look was over; the rest done at once in {} ms", (System.nanoTime() - t0) / 1_000_000);
            if (finished) {
                doneRuntime = pass.jei;
                doneOpen = pass.open;
                doneRules = pass.rules;
                pass = null;
            }
        } catch (RuntimeException ex) {
            DivineUnlocks.LOG.error("divine_unlocks: could not bring JEI's pages in line with the stages", ex);
            pass = null;
        }
    }

    // ------------------------------------------------------------------ the lists
    private static void syncLists(IJeiRuntime jei) {
        long t0 = System.nanoTime();
        int[] counts = new int[2];
        try {
            IIngredientManager manager = jei.getIngredientManager();
            for (IIngredientType<?> type : manager.getRegisteredIngredientTypes()) syncList(manager, type, counts);
            hideUnlisted(manager, counts);
            showUnlisted(jei, manager);
        } catch (RuntimeException ex) {
            DivineUnlocks.LOG.error("divine_unlocks: could not bring JEI's lists in line with the stages", ex);
        }
        DivineUnlocks.LOG.info("divine_unlocks: JEI lists: {} entries hidden, {} shown again; {} ms", counts[0], counts[1], (System.nanoTime() - t0) / 1_000_000);
    }

    /**
     * Items that exist in the game but not in JEI's list (their mod keeps them out of the creative tabs: switched-off
     * features, technical items) can still be in a tag, and a slot showing "any planks" cycles through the whole tag.
     * The locked ones are hidden too, so no slot shows them. When their stage opens they must be seen in slots again
     * (a mob-drops page would have a hole) without entering JEI's list, where their own mod never wanted them: JEI's
     * interface has no call for that, so its own record of hidden things is reached directly (showUnlisted).
     */
    private static void hideUnlisted(IIngredientManager manager, int[] counts) {
        java.util.Set<net.minecraft.world.item.Item> listed = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (ItemStack s : manager.getAllIngredients(mezz.jei.api.constants.VanillaTypes.ITEM_STACK)) listed.add(s.getItem());
        List<Object> ours = HIDDEN.get(mezz.jei.api.constants.VanillaTypes.ITEM_STACK);
        if (ours != null) for (Object o : ours) if (o instanceof ItemStack s) listed.add(s.getItem());
        List<ItemStack> extra = new ArrayList<>();
        for (net.minecraft.world.item.Item item : Content.lockedItems())
            if (!listed.contains(item) && UNLISTED.add(item)) extra.add(new ItemStack(item));
        if (extra.isEmpty()) return;
        manager.removeIngredientsAtRuntime(mezz.jei.api.constants.VanillaTypes.ITEM_STACK, extra);
        counts[0] += extra.size();
        DivineUnlocks.LOG.info("divine_unlocks: JEI lists: {} locked item(s) that were never in JEI's list hidden from its slots too", extra.size());
    }

    /** The unlisted items whose stage opened: taken off JEI's record of hidden things, without adding them to its list. */
    private static void showUnlisted(IJeiRuntime jei, IIngredientManager manager) {
        List<net.minecraft.world.item.Item> back = new ArrayList<>();
        for (net.minecraft.world.item.Item item : UNLISTED) if (!Content.locked(item)) back.add(item);
        if (back.isEmpty()) return;
        try {
            Object visibility = jei.getIngredientVisibility();
            java.lang.reflect.Field f = visibility.getClass().getDeclaredField("blacklist");
            f.setAccessible(true);
            Object blacklist = f.get(visibility);
            java.lang.reflect.Method remove = blacklist.getClass().getMethod("removeIngredientFromBlacklist", ITypedIngredient.class, IIngredientHelper.class);
            IIngredientHelper<ItemStack> helper = manager.getIngredientHelper(mezz.jei.api.constants.VanillaTypes.ITEM_STACK);
            for (net.minecraft.world.item.Item item : back) {
                Optional<ITypedIngredient<ItemStack>> typed = manager.createTypedIngredient(mezz.jei.api.constants.VanillaTypes.ITEM_STACK, new ItemStack(item));
                if (typed.isPresent()) remove.invoke(blacklist, typed.get(), helper);
            }
            back.forEach(UNLISTED::remove);
            DivineUnlocks.LOG.info("divine_unlocks: JEI lists: {} item(s) that were never in JEI's list can be seen in its slots again", back.size());
        } catch (ReflectiveOperationException | RuntimeException ex) {
            back.forEach(UNLISTED::remove); // not tried again every tick
            DivineUnlocks.LOG.warn("divine_unlocks: {} item(s) outside JEI's list stay hidden from its slots until JEI next starts (this JEI version keeps its hidden record elsewhere)", back.size(), ex);
        }
    }

    /** JEI's own record of the entries hidden through its interface (by unique id), or null if this JEI keeps it elsewhere. */
    @SuppressWarnings("unchecked")
    private static java.util.Set<String> hiddenRecord() {
        IJeiRuntime jei = runtime;
        if (jei == null) return null;
        try {
            Object visibility = jei.getIngredientVisibility();
            java.lang.reflect.Field f = visibility.getClass().getDeclaredField("blacklist");
            f.setAccessible(true);
            Object blacklist = f.get(visibility);
            java.lang.reflect.Field uids = blacklist.getClass().getDeclaredField("uidBlacklist");
            uids.setAccessible(true);
            return (java.util.Set<String>) uids.get(blacklist);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return null;
        }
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
        if (!show.isEmpty()) { // by identity, in one go: a list asked to remove a list searches itself once per entry
            java.util.Set<Object> back = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            back.addAll(show);
            hidden.removeIf(back::contains);
        }
        hidden.addAll(hide);
        if (!hide.isEmpty()) manager.removeIngredientsAtRuntime(type, hide);
        if (!show.isEmpty()) {
            // JEI takes each entry off its record of hidden things one by one, and for each one tells its list on
            // screen, which sorts every entry again: with the inventory open that was 3 ms an entry, 1.2 s for 400
            // (the owner's freeze of 2026-12-05). So all but one are taken off that record here first, silently; JEI
            // then finds nothing to announce for them, shows them, and the one left makes it refresh the list once.
            java.util.Set<String> record = hiddenRecord();
            if (record != null)
                for (int i = 1; i < show.size(); i++) {
                    try { record.remove(helper.getUniqueId(show.get(i), mezz.jei.api.ingredients.subtypes.UidContext.Ingredient)); }
                    catch (RuntimeException ex) { /* JEI handles this one itself, the slow way */ }
                }
            manager.addIngredientsAtRuntime(type, show);
        }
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

    // ------------------------------------------------------------------ the pages, a slice per tick
    /** One pass over the pages that aren't game recipes, for one runtime and one state of what is locked. */
    private static final class PagePass {
        final IJeiRuntime jei;
        final int version = Content.version();
        final IRecipeManager recipes;
        final IIngredientManager manager;
        final IFocusGroup none;
        final Iterator<IRecipeCategory<?>> categories;
        Category<?> current;
        final Map<String, Integer> byCategory = new TreeMap<>();
        int skipped, looked, hidden, shown, slices;
        long nanos, worst, unhideNanos;

        final boolean recheckOnly;
        final java.util.Set<String> open;
        final int rules = Content.rulesSignature();

        PagePass(IJeiRuntime jei, boolean recheckOnly, java.util.Set<String> open) {
            this.recheckOnly = recheckOnly;
            this.open = open;
            this.jei = jei;
            this.recipes = jei.getRecipeManager();
            this.manager = jei.getIngredientManager();
            this.none = jei.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
            List<IRecipeCategory<?>> all = recipes.createRecipeCategoryLookup().includeHidden().get().toList();
            if (recheckOnly) all = all.stream().filter(c -> { List<Object> h = HIDDEN_PAGES.get(c.getRecipeType()); return h != null && !h.isEmpty(); }).toList();
            this.categories = all.iterator();
        }

        /** Works for a few milliseconds. Returns true when the pass is finished. */
        boolean slice() {
            long t0 = System.nanoTime();
            slices++;
            while (System.nanoTime() - t0 < SLICE_NANOS) {
                if (current == null) {
                    if (!categories.hasNext()) { finish(t0); return true; }
                    current = open(categories.next());
                    continue;
                }
                if (!current.step(this)) current = null;
            }
            long spent = System.nanoTime() - t0;
            nanos += spent;
            worst = Math.max(worst, spent);
            return false;
        }

        private <R> Category<R> open(IRecipeCategory<R> category) {
            try {
                if (recheckOnly) { // only what was hidden before is looked at; the shown pages are left alone
                    List<Object> hiddenPages = HIDDEN_PAGES.get(category.getRecipeType());
                    boolean recipeShaped = hiddenPages != null && !hiddenPages.isEmpty() && hiddenPages.get(0) instanceof net.minecraft.world.item.crafting.Recipe<?>;
                    return new Category<>(category, List.of(), recipeShaped);
                }
                List<R> pages = recipes.createRecipeLookup(category.getRecipeType()).get().toList();
                // Pages that are recipe objects are judged as the server judges a recipe (a few microseconds, no page
                // to lay out). The ones the server sent all exist; this is for the ones the viewer makes itself in the
                // same shape: JEI adds a tipped-arrow recipe for every potion installed.
                boolean direct = !pages.isEmpty() && pages.get(0) instanceof net.minecraft.world.item.crafting.Recipe<?>;
                return new Category<>(category, pages, direct);
            } catch (RuntimeException ex) {
                DivineUnlocks.LOG.warn("divine_unlocks: JEI category {} could not be checked against the stages", category.getRecipeType().getUid(), ex);
                return null;
            }
        }

        private void finish(long t0) {
            long spent = System.nanoTime() - t0;
            nanos += spent;
            worst = Math.max(worst, spent);
            DivineUnlocks.LOG.info("divine_unlocks: JEI pages{}: {} are recipes (judged as the server judges them), {} looked at, {} hidden {}, {} shown again; {} ms of work in {} slices, the longest {} ms; {} ms of it in JEI's own call to show pages again",
                    recheckOnly ? " (stages only opened: only the hidden ones)" : "", skipped, looked, hidden, byCategory, shown, nanos / 1_000_000, slices, String.format(java.util.Locale.ROOT, "%.1f", worst / 1e6), unhideNanos / 1_000_000);
        }
    }

    /** One category's pages, looked at a few at a time; what is to hide is hidden as each step ends. */
    private static final class Category<R> {
        final IRecipeCategory<R> category;
        final RecipeType<R> type;
        final Iterator<R> pages;
        final List<Object> hiddenBefore;
        /** the pages hidden earlier in this runtime, looked at again a few at a time: their stage may have opened since */
        final Iterator<Object> recheck;
        final List<R> show = new ArrayList<>();

        final boolean direct;

        Category(IRecipeCategory<R> category, List<R> pages, boolean direct) {
            this.direct = direct;
            this.category = category;
            this.type = category.getRecipeType();
            this.pages = pages.iterator();
            this.hiddenBefore = HIDDEN_PAGES.computeIfAbsent(type, t -> new ArrayList<>());
            this.recheck = new ArrayList<>(hiddenBefore).iterator();
        }

        private boolean absent(PagePass pass, R page) {
            if (direct && page instanceof net.minecraft.world.item.crafting.Recipe<?> recipe) {
                net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
                return level != null && divine.unlocks.Recipes.lockedRecipe(recipe, level.registryAccess());
            }
            return JeiCompat.absent(pass.recipes, pass.manager, category, page, pass.none);
        }

        /** Looks at one page (some are slow: an add-on may build a mob to draw it), so the slice can stop in time. Returns false when the category is done. */
        boolean step(PagePass pass) {
            if (recheck.hasNext()) {
                for (int i = 0; i < (direct ? 64 : 1) && recheck.hasNext(); i++) {
                    @SuppressWarnings("unchecked") R page = (R) recheck.next();
                    if (direct) pass.skipped++; else pass.looked++;
                    if (!absent(pass, page)) show.add(page);
                }
                if (!show.isEmpty() && !recheck.hasNext()) { // shown again in one call per category: JEI's call is what costs, not the page
                    long u0 = System.nanoTime();
                    // As a set that tells pages apart by identity: JEI removes them from its own set with removeAll, which
                    // asks the collection it is given "do you hold this?" for every page; a list answers by searching
                    // itself (3.7 s for 34,000 pages), and a page's own equals can be slow.
                    java.util.Set<R> back = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
                    back.addAll(show);
                    hiddenBefore.removeIf(back::contains);
                    pass.recipes.unhideRecipes(type, back);
                    pass.unhideNanos += System.nanoTime() - u0;
                    pass.shown += show.size();
                    show.clear();
                }
                return recheck.hasNext() || !pass.recheckOnly;
            }
            if (pass.recheckOnly) return false;
            List<R> hide = new ArrayList<>();
            for (int i = 0; i < (direct ? 64 : 1) && pages.hasNext(); i++) {
                R page = pages.next();
                if (direct) pass.skipped++; else pass.looked++;
                if (absent(pass, page)) hide.add(page);
            }
            if (!hide.isEmpty()) {
                hiddenBefore.addAll(hide);
                pass.recipes.hideRecipes(type, hide);
                pass.hidden += hide.size();
                pass.byCategory.merge(type.getUid().toString(), hide.size(), Integer::sum);
            }
            return pages.hasNext();
        }
    }

    /** Whether a page shows something that doesn't exist yet: by its own id, what it is about, or a slot that can only show such things. */
    private static <R> boolean absent(IRecipeManager recipes, IIngredientManager manager, IRecipeCategory<R> category, R page, IFocusGroup none) {
        Boolean own = jeiOwnPage(manager, page);
        if (own != null) return own;
        ResourceLocation id = category.getRegistryName(page);
        if (id != null && (Content.locked(id) || Content.namesLocked(id))) return true;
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

    /**
     * JEI's own kinds of page (anvil combinations, fuel, composting, brewing, information) say what they hold when
     * asked, so they are judged from that, with no page to lay out: the same rule (a slot that can only show things
     * that don't exist yet), a few hundred times faster. In a large pack these are most of the pages: 15,726 anvil
     * combinations out of 23,030 pages in the old instance. Returns null for any other page.
     */
    private static Boolean jeiOwnPage(IIngredientManager manager, Object page) {
        if (page instanceof mezz.jei.api.recipe.vanilla.IJeiAnvilRecipe r)
            return allLocked(r.getLeftInputs()) || allLocked(r.getRightInputs()) || allLocked(r.getOutputs());
        if (page instanceof mezz.jei.api.recipe.vanilla.IJeiFuelingRecipe r) return allLocked(r.getInputs());
        if (page instanceof mezz.jei.api.recipe.vanilla.IJeiCompostingRecipe r) return allLocked(r.getInputs());
        if (page instanceof mezz.jei.api.recipe.vanilla.IJeiBrewingRecipe r)
            return allLocked(r.getPotionInputs()) || allLocked(r.getIngredients()) || Content.locked(r.getPotionOutput());
        if (page instanceof mezz.jei.api.recipe.vanilla.IJeiIngredientInfoRecipe r) {
            List<ITypedIngredient<?>> shown = r.getIngredients();
            if (shown.isEmpty()) return false;
            for (ITypedIngredient<?> i : shown) if (!lockedTyped(manager, i)) return false;
            return true;
        }
        return null;
    }

    /** Whether a slot holding these can only show things that don't exist yet. */
    private static boolean allLocked(List<ItemStack> stacks) {
        if (stacks.isEmpty()) return false;
        for (ItemStack s : stacks) if (!Content.locked(s)) return false;
        return true;
    }

    private static <V> boolean lockedTyped(IIngredientManager manager, ITypedIngredient<V> shown) {
        return locked(shown.getIngredient(), manager.getIngredientHelper(shown.getType()));
    }
}
