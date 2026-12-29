package divine.unlocks.mixin;

import divine.unlocks.Functions;
import net.minecraft.advancements.Advancement;
import net.minecraft.server.PlayerAdvancements;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * An advancement that would run a function that doesn't run yet can't be earned yet (Functions, rule 2): the player's game
 * goes on listening for it, so that it works from the moment its stage opens. Every other advancement of a locked mod can be
 * earned (Advancements). Server thread, when a player meets a goal: a field and, for the few that run a function, one lookup.
 */
@Mixin(PlayerAdvancements.class)
public abstract class PlayerAdvancementsMixin {
    @Inject(method = "award", at = @At("HEAD"), cancellable = true)
    private void divine$notYet(Advancement advancement, String goal, CallbackInfoReturnable<Boolean> cir) {
        if (Functions.waits(advancement)) cir.setReturnValue(false);
    }
}
