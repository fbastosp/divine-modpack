package divine.scaling.mixin;

import divine.scaling.Items;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ServerItemCooldowns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * An item is ready again when the design says (Items.cooldown). The server's list only: it tells the player's game, whose own
 * copy goes through this same method, and would count the number twice. What the player's game guesses in the meantime lasts
 * until that message, as it always did.
 */
@Mixin(ItemCooldowns.class)
public abstract class ItemCooldownsMixin {
    @ModifyVariable(method = "addCooldown", at = @At("HEAD"), argsOnly = true)
    private int divine$cooldown(int ticks, Item item) { return (Object) this instanceof ServerItemCooldowns ? Items.cooldown(item, ticks) : ticks; }
}
