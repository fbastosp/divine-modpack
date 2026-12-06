package divine.unlocks.mixin;

import divine.unlocks.Enchants;
import net.minecraft.core.Registry;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Iterator;

/**
 * Step 4 (Enchants): the enchanting table's choice (also enchanted loot and villagers' enchanted items) goes through
 * the enchantments that exist instead of every one installed: a locked enchantment is never a candidate.
 */
@Mixin(EnchantmentHelper.class)
public abstract class EnchantmentHelperMixin {
    @Redirect(method = "getAvailableEnchantmentResults", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Registry;iterator()Ljava/util/Iterator;", remap = false))
    private static Iterator<Enchantment> divine$open(Registry<?> registry) {
        return Enchants.iterator(registry);
    }
}
