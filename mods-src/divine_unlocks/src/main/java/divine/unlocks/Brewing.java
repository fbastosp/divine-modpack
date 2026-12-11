package divine.unlocks;

import divine.stage.Content;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraftforge.common.brewing.BrewingRecipe;
import net.minecraftforge.common.brewing.BrewingRecipeRegistry;
import net.minecraftforge.common.brewing.IBrewingRecipe;
import net.minecraftforge.common.brewing.VanillaBrewingRecipe;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Brewing that doesn't exist yet (step 3). The game keeps its potion recipes in two lists, shared by brewing stands
 * and by what recipe viewers show: vanilla's ("this potion plus this ingredient gives that potion") and Forge's,
 * where mods add theirs. While a stage is closed, the recipes that start from, make, or need something of it are
 * taken out of both lists; they go back when the stage opens. Done once per change, on the server thread; a client
 * of a server elsewhere does the same for its own copy, and in single player the client leaves the lists to the
 * built-in server, whose they are (C-02). Nothing is checked while brewing.
 * <p>
 * A mod may write a brewing recipe as its own code, which can't be asked what it makes. Such a recipe is tried once
 * with every item and every potion to learn what it takes and gives, and judged by that.
 */
final class Brewing {
    private static List<PotionBrewing.Mix<Potion>> vanillaLive, vanillaFull;
    private static List<IBrewingRecipe> forgeLive, forgeFull;
    private static boolean failed;

    /** what a brewing recipe written as code takes and gives, learnt by trying */
    private record Tried(List<ItemStack> ingredients, List<ItemStack> inputs, List<ItemStack> outputs) { }

    private static final Map<IBrewingRecipe, Tried> TRIED = new IdentityHashMap<>();

    private Brewing() { }

    /** Rebuilds the game's lists of potion recipes for what exists now. */
    @SuppressWarnings("unchecked")
    static synchronized void apply() {
        if (failed) return;
        try {
            if (vanillaLive == null) {
                vanillaLive = ObfuscationReflectionHelper.getPrivateValue(PotionBrewing.class, null, "f_43494_"); // POTION_MIXES
                vanillaFull = List.copyOf(vanillaLive);
                Field f = BrewingRecipeRegistry.class.getDeclaredField("recipes"); // Forge's own class: the name is as written
                f.setAccessible(true);
                forgeLive = (List<IBrewingRecipe>) f.get(null);
                forgeFull = List.copyOf(forgeLive);
            }
            List<PotionBrewing.Mix<Potion>> vanilla = new ArrayList<>(vanillaFull.size());
            for (PotionBrewing.Mix<Potion> mix : vanillaFull) if (!absent(mix)) vanilla.add(mix);
            List<IBrewingRecipe> forge = new ArrayList<>(forgeFull.size());
            for (IBrewingRecipe recipe : forgeFull) if (!absent(recipe)) forge.add(recipe);
            if (vanilla.size() == vanillaLive.size() && forge.size() == forgeLive.size()) return;
            noteWriter(false);
            vanillaLive.clear();
            vanillaLive.addAll(vanilla);
            forgeLive.clear();
            forgeLive.addAll(forge);
            DivineUnlocks.LOG.info("divine_unlocks: potion recipes: {} of {} exist now", vanilla.size() + forge.size(), vanillaFull.size() + forgeFull.size());
        } catch (ReflectiveOperationException | RuntimeException ex) {
            failed = true;
            DivineUnlocks.LOG.error("divine_unlocks: could not reach the game's potion recipes; brewing is left as it is", ex);
        }
    }

    /** Quiet-viewer mode: every potion recipe in place while the viewer builds itself (true), what exists again afterwards (false). */
    static synchronized void viewerBuilding(boolean on) {
        if (failed) return;
        if (!on) { apply(); return; }
        try {
            if (vanillaLive == null) apply(); // first use: finds the lists
            if (vanillaLive == null) return;
            noteWriter(true);
            vanillaLive.clear();
            vanillaLive.addAll(vanillaFull);
            forgeLive.clear();
            forgeLive.addAll(forgeFull);
        } catch (RuntimeException ex) {
            DivineUnlocks.LOG.error("divine_unlocks: could not put every potion recipe in place for the viewer", ex);
        }
    }

    // ------------------------------------------------------------------ the two sides kept apart (C-02)
    private static final java.util.concurrent.atomic.AtomicInteger OUTSIDE_WRITES = new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.concurrent.atomic.AtomicInteger OUTSIDE_EVERYTHING = new java.util.concurrent.atomic.AtomicInteger();

    /**
     * The game's lists of potion recipes are about to be rewritten. In single player the built-in server's brewing
     * stands read the same lists, and only the server may rewrite them: a rewrite from another thread while this game's
     * own server runs is counted (the code audit's finding U-2), and so is one that puts every recipe in place for the
     * viewer. /divine brewing shows both; a test expects none.
     */
    private static void noteWriter(boolean everything) {
        net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null || server.isSameThread()) return;
        if (OUTSIDE_WRITES.getAndIncrement() == 0)
            DivineUnlocks.LOG.warn("divine_unlocks: the game's potion recipes were rewritten from outside the server thread ({}) while this game's own server runs", Thread.currentThread().getName());
        if (everything) OUTSIDE_EVERYTHING.incrementAndGet();
    }

    /** For /divine brewing: what the game's lists hold now, and who else rewrote them. */
    static synchronized String summary() {
        if (failed) return "could not reach the game's potion recipes; brewing is left as it is";
        if (vanillaLive == null) return "the game's potion recipes haven't been looked at yet (nothing is locked)";
        int locked = 0;
        for (PotionBrewing.Mix<Potion> mix : List.copyOf(vanillaLive)) if (absent(mix)) locked++;
        for (IBrewingRecipe recipe : List.copyOf(forgeLive)) if (absent(recipe)) locked++;
        return (vanillaLive.size() + forgeLive.size()) + " of " + (vanillaFull.size() + forgeFull.size()) + " potion recipes are in the game's lists, "
                + locked + " of them of things that don't exist yet; rewritten from outside the server thread while this game's own server runs: "
                + OUTSIDE_WRITES.get() + " times, with every recipe put in place for the viewer: " + OUTSIDE_EVERYTHING.get() + " times"
                + "; a brewing stand was kept from starting on something that doesn't exist yet in " + Nets.keptFromStarting() + " ticks";
    }

    private static boolean absent(PotionBrewing.Mix<Potion> mix) {
        return lockedPotion(mix.from.get()) || lockedPotion(mix.to.get()) || allLocked(mix.ingredient.getItems());
    }

    private static boolean absent(IBrewingRecipe recipe) {
        if (recipe instanceof VanillaBrewingRecipe) return false; // vanilla's list, handled above
        if (recipe instanceof BrewingRecipe r)
            return Content.locked(r.getOutput()) || allLocked(r.getIngredient().getItems()) || allLocked(r.getInput().getItems());
        Tried t = TRIED.computeIfAbsent(recipe, Brewing::tryOut);
        return allLocked(t.ingredients()) || allLocked(t.inputs()) || allLocked(t.outputs());
    }

    /** Learns what a recipe written as code takes and gives, by asking it about every item and every potion bottle. Once per recipe. */
    private static Tried tryOut(IBrewingRecipe recipe) {
        List<ItemStack> ingredients = new ArrayList<>(), inputs = new ArrayList<>(), outputs = new ArrayList<>();
        try {
            List<ItemStack> candidates = new ArrayList<>();
            for (Item item : BuiltInRegistries.ITEM) candidates.add(new ItemStack(item));
            for (Item bottle : new Item[] { Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION })
                for (Potion potion : ForgeRegistries.POTIONS) candidates.add(PotionUtils.setPotion(new ItemStack(bottle), potion));
            for (ItemStack c : candidates) {
                if (recipe.isIngredient(c)) ingredients.add(c);
                if (recipe.isInput(c)) inputs.add(c);
            }
            int tries = 0;
            for (ItemStack input : inputs) for (ItemStack ingredient : ingredients) {
                if (++tries > 20_000) break;
                ItemStack out = recipe.getOutput(input.copy(), ingredient.copy());
                if (!out.isEmpty()) outputs.add(out);
            }
        } catch (RuntimeException ex) {
            DivineUnlocks.LOG.warn("divine_unlocks: a brewing recipe ({}) could not be tried out; it is left in place", recipe.getClass().getName(), ex);
            return new Tried(List.of(), List.of(), List.of());
        }
        return new Tried(ingredients, inputs, outputs);
    }

    /** Whether a slot can only be filled with things that don't exist yet. */
    private static boolean allLocked(ItemStack[] options) {
        if (options.length == 0) return false;
        for (ItemStack option : options) if (!Content.locked(option)) return false;
        return true;
    }

    private static boolean allLocked(List<ItemStack> options) {
        if (options.isEmpty()) return false;
        for (ItemStack option : options) if (!Content.locked(option)) return false;
        return true;
    }

    private static boolean lockedPotion(Potion potion) {
        var id = ForgeRegistries.POTIONS.getKey(potion);
        return id != null && Content.locked(id);
    }
}
