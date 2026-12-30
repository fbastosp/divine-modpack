package divine.scaling.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import divine.scaling.Items;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The bar under a worn thing, its length and its colour: the game reckons both from the item's own number of uses and
 * doesn't ask the stack (ItemStackMixin), so a sword with twice the uses would show an empty bar at half its life. The same
 * answer, there too. Both sides, any thread.
 */
@Mixin(Item.class)
public abstract class ItemMixin {
    @ModifyExpressionValue(method = { "getBarWidth", "getBarColor" }, require = 2,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/Item;getMaxDamage(Lnet/minecraft/world/item/ItemStack;)I", remap = false))
    private int divine$uses(int given, ItemStack stack) { return Items.durability(stack, given); }
}
