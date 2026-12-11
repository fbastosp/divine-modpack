package divine.unlocks.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import divine.unlocks.Enchants;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Iterator;

/**
 * Step 4 (Enchants): the enchanting table's choice (also enchanted loot and villagers' enchanted items) goes through
 * the enchantments that exist instead of every one installed: a locked enchantment is never a candidate.
 */
@Mixin(EnchantmentHelper.class)
public abstract class EnchantmentHelperMixin {
    /**
     * What the registry's iterator gives is adjusted, not the call replaced: another mod changing the same list chains
     * with this (C-17). Any thread that enchants (the server's; world generation for enchanted loot).
     */
    @ModifyExpressionValue(method = "getAvailableEnchantmentResults", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Registry;iterator()Ljava/util/Iterator;", remap = false))
    private static Iterator<?> divine$open(Iterator<?> all) {
        return Enchants.open(all);
    }
}
