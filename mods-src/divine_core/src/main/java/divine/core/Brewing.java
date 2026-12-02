package divine.core;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraftforge.common.brewing.BrewingRecipe;
import net.minecraftforge.common.brewing.BrewingRecipeRegistry;
import net.minecraftforge.common.brewing.IBrewingRecipe;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * Brewing that doesn't exist yet (step 3). The game keeps its potion recipes in two lists, shared by brewing stands
 * and by what recipe viewers show: vanilla's ("this potion plus this ingredient gives that potion") and Forge's,
 * where mods add theirs. While a stage is closed, the recipes that start from, make, or need something of it are
 * taken out of both lists; they go back when the stage opens. Done once per change, on the server and on each
 * client; nothing is checked while brewing.
 * <p>
 * Limit: a mod's brewing recipe written as its own code (not Forge's standard kind) can't be asked what it makes,
 * so it is left in place.
 */
final class Brewing {
    private static List<PotionBrewing.Mix<Potion>> vanillaLive, vanillaFull;
    private static List<IBrewingRecipe> forgeLive, forgeFull;
    private static boolean failed;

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
            vanillaLive.clear();
            vanillaLive.addAll(vanilla);
            forgeLive.clear();
            forgeLive.addAll(forge);
            DivineCore.LOG.info("divine_core: potion recipes: {} of {} exist now", vanilla.size() + forge.size(), vanillaFull.size() + forgeFull.size());
        } catch (ReflectiveOperationException | RuntimeException ex) {
            failed = true;
            DivineCore.LOG.error("divine_core: could not reach the game's potion recipes; brewing is left as it is", ex);
        }
    }

    private static boolean absent(PotionBrewing.Mix<Potion> mix) {
        return lockedPotion(mix.from.get()) || lockedPotion(mix.to.get()) || allLocked(mix.ingredient.getItems());
    }

    private static boolean absent(IBrewingRecipe recipe) {
        if (!(recipe instanceof BrewingRecipe r)) return false; // vanilla's own entry, or a mod's code: can't be asked
        return Content.locked(r.getOutput()) || allLocked(r.getIngredient().getItems()) || allLocked(r.getInput().getItems());
    }

    /** Whether a slot can only be filled with things that don't exist yet. */
    private static boolean allLocked(ItemStack[] options) {
        if (options.length == 0) return false;
        for (ItemStack option : options) if (!Content.locked(option)) return false;
        return true;
    }

    private static boolean lockedPotion(Potion potion) {
        var id = ForgeRegistries.POTIONS.getKey(potion);
        return id != null && Content.locked(id);
    }
}
