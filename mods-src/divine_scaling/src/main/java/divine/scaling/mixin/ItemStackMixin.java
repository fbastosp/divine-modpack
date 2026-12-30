package divine.scaling.mixin;

import com.google.common.collect.Multimap;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import divine.scaling.Items;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The two places where the game asks a stack for its stats (Items): what it gives to whoever wears or holds it, and how
 * many uses it has. Forge has an event for the first, but what it hands back forgets the order the stats came in, and a
 * sword's tooltip would then show its speed above its damage in some games: so the answer is changed here, after the event.
 * Both sides, any thread.
 */
@Mixin(ItemStack.class)
public abstract class ItemStackMixin {
    @ModifyReturnValue(method = "getAttributeModifiers", at = @At("RETURN"))
    private Multimap<Attribute, AttributeModifier> divine$stats(Multimap<Attribute, AttributeModifier> given, EquipmentSlot slot) {
        return Items.modifiers((ItemStack) (Object) this, slot, given);
    }

    @ModifyReturnValue(method = "getMaxDamage", at = @At("RETURN"))
    private int divine$uses(int given) { return Items.durability((ItemStack) (Object) this, given); }
}
