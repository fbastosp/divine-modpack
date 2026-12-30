package divine.tools.testkit.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.tools.testkit.StrengthPowers;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ServerItemCooldowns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An item's wait before it can be used again: as LivingEntityWatch. The server's own list only: a player's game keeps a copy. */
@Mixin(value = ItemCooldowns.class, priority = 2000)
public abstract class ItemCooldownsWatch {
    @WrapMethod(method = "addCooldown")
    private void divine_tools$asked(Item item, int ticks, Operation<Void> original) {
        if (!((Object) this instanceof ServerItemCooldowns) || !StrengthPowers.cooldownAsked(item, ticks)) { original.call(item, ticks); return; }
        try { original.call(item, ticks); } finally { StrengthPowers.done(); }
    }

    @Inject(method = "onCooldownStarted", at = @At("HEAD"))
    private void divine_tools$given(Item item, int ticks, CallbackInfo c) { if ((Object) this instanceof ServerItemCooldowns) StrengthPowers.given("cooldown", ticks); }
}
