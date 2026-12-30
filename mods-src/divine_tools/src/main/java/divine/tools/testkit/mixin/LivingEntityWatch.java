package divine.tools.testkit.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.tools.testkit.StrengthPowers;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * An effect given to a creature, as it is asked for and as it comes out (StrengthPowers). The high priority puts the wrapper
 * outside every other mod's; the injection stands inside them all. Only while a test reads.
 */
@Mixin(value = LivingEntity.class, priority = 2000)
public abstract class LivingEntityWatch {
    private static final String ADD = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z";

    @WrapMethod(method = ADD)
    private boolean divine_tools$asked(MobEffectInstance effect, Entity by, Operation<Boolean> original) {
        if (!StrengthPowers.effectAsked((LivingEntity) (Object) this, effect, by)) return original.call(effect, by);
        try { return original.call(effect, by); } finally { StrengthPowers.done(); }
    }

    @Inject(method = ADD, at = @At("HEAD"))
    private void divine_tools$given(MobEffectInstance effect, Entity by, CallbackInfoReturnable<Boolean> c) { StrengthPowers.given("effect", effect.getDuration()); }

    @WrapMethod(method = "forceAddEffect")
    private void divine_tools$askedForced(MobEffectInstance effect, Entity by, Operation<Void> original) {
        if (!StrengthPowers.effectAsked((LivingEntity) (Object) this, effect, by)) { original.call(effect, by); return; }
        try { original.call(effect, by); } finally { StrengthPowers.done(); }
    }

    @Inject(method = "forceAddEffect", at = @At("HEAD"))
    private void divine_tools$givenForced(MobEffectInstance effect, Entity by, CallbackInfo c) { StrengthPowers.given("effect", effect.getDuration()); }
}
