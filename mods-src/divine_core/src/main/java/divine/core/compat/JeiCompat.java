package divine.core.compat;

import divine.core.ClientHooks;
import divine.core.Content;
import divine.core.DivineCore;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * JEI's item list follows the stages (step 3): an item that doesn't exist yet isn't listed, and appears when its
 * stage opens. That covers what a vanilla item carries too: a potion, a tipped arrow or an enchanted book of a
 * potion or enchantment whose stage is closed. Recipes need nothing here: the server never sends them. JEI finds this class by its annotation
 * and loads it only when JEI is installed.
 */
@JeiPlugin
public final class JeiCompat implements IModPlugin {
    private static final ResourceLocation UID = new ResourceLocation(DivineCore.MOD_ID, "jei");
    private static volatile IJeiRuntime runtime;
    /** the stacks taken out of JEI's list, to put back when their stage opens */
    private static final List<ItemStack> HIDDEN = new ArrayList<>();
    private static boolean listening;

    @Override
    public ResourceLocation getPluginUid() { return UID; }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jei) {
        runtime = jei;
        synchronized (HIDDEN) { HIDDEN.clear(); } // a new runtime lists everything again
        if (!listening) { listening = true; ClientHooks.onChange(JeiCompat::sync); }
        sync();
    }

    @Override
    public void onRuntimeUnavailable() { runtime = null; }

    /** Brings JEI's item list in line with what exists now. */
    private static void sync() {
        IJeiRuntime jei = runtime;
        if (jei == null) return;
        try {
            IIngredientManager manager = jei.getIngredientManager();
            List<ItemStack> hide = new ArrayList<>(), show = new ArrayList<>();
            synchronized (HIDDEN) {
                for (ItemStack stack : manager.getAllIngredients(VanillaTypes.ITEM_STACK)) if (Content.locked(stack)) hide.add(stack);
                for (ItemStack stack : HIDDEN) if (!Content.locked(stack)) show.add(stack);
                HIDDEN.removeAll(show);
                HIDDEN.addAll(hide);
            }
            if (!hide.isEmpty()) manager.removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, hide);
            if (!show.isEmpty()) manager.addIngredientsAtRuntime(VanillaTypes.ITEM_STACK, show);
        } catch (RuntimeException ex) {
            DivineCore.LOG.error("divine_core: could not bring JEI's item list in line with the stages", ex);
        }
    }
}
