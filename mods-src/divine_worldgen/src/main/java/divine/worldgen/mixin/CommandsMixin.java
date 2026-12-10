package divine.worldgen.mixin;

import divine.worldgen.ModScope;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** What a command places or summons is its sender's doing, not a mod's (ModScope's keep-out). */
@Mixin(Commands.class)
public abstract class CommandsMixin {
    @Inject(method = "performCommand", at = @At("HEAD"))
    private void divine$commandStarts(CallbackInfoReturnable<Integer> cir) { divine.worldgen.Pairs.COMMAND.start(); ModScope.enterByHand(); }

    @Inject(method = "performCommand", at = @At("RETURN"))
    private void divine$commandEnds(CallbackInfoReturnable<Integer> cir) { divine.worldgen.Pairs.COMMAND.end(); ModScope.exitByHand(); }
}
