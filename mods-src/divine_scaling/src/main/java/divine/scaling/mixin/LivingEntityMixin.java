package divine.scaling.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.scaling.Change;
import divine.scaling.Deeds;
import divine.scaling.Turn;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;

/**
 * An effect about to be given to a creature lasts as long as its giver's number makes it, or isn't given at all (Deeds.effect).
 * Forge's event for one that is added can't change it. Around the method, so that whatever other mods do in it sees the
 * effect as it will be. Both sides call it; only the server's is changed.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @WrapMethod(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z")
    private boolean divine$effect(MobEffectInstance effect, Entity by, Operation<Boolean> original) {
        MobEffectInstance now = Deeds.effect((LivingEntity) (Object) this, effect, by);
        return now != null && original.call(now, by);
    }

    @WrapMethod(method = "forceAddEffect")
    private void divine$forcedEffect(MobEffectInstance effect, Entity by, Operation<Void> original) {
        MobEffectInstance now = Deeds.effect((LivingEntity) (Object) this, effect, by);
        if (now != null) original.call(now, by);
    }

    /** What a held item does as it is swung is that item's doing (ItemDoingMixin). */
    @WrapOperation(method = "swing(Lnet/minecraft/world/InteractionHand;Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;onEntitySwing(Lnet/minecraft/world/entity/LivingEntity;)Z", remap = false))
    private boolean divine$swung(ItemStack stack, LivingEntity by, Operation<Boolean> original) {
        Map<String, Change> before = Turn.itemBegins(stack, by.level());
        try { return original.call(stack, by); } finally { Turn.itemEnds(before, by.level()); }
    }

    /** And as somebody stops using it. */
    @WrapOperation(method = "stopUsingItem", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;onStopUsing(Lnet/minecraft/world/entity/LivingEntity;I)V", remap = false))
    private void divine$stopped(ItemStack stack, LivingEntity by, int left, Operation<Void> original) {
        Map<String, Change> before = Turn.itemBegins(stack, by.level());
        try { original.call(stack, by, left); } finally { Turn.itemEnds(before, by.level()); }
    }
}
