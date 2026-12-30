package divine.tools.testkit.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.tools.testkit.StrengthPowers;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Something set on fire, for how many seconds: as LivingEntityWatch. */
@Mixin(value = Entity.class, priority = 2000)
public abstract class EntityWatch {
    @WrapMethod(method = "setSecondsOnFire")
    private void divine_tools$asked(int seconds, Operation<Void> original) {
        if (!StrengthPowers.fireAsked((Entity) (Object) this, seconds)) { original.call(seconds); return; }
        try { original.call(seconds); } finally { StrengthPowers.done(); }
    }

    @Inject(method = "setSecondsOnFire", at = @At("HEAD"))
    private void divine_tools$given(int seconds, CallbackInfo c) { StrengthPowers.given("burning", seconds); }
}
