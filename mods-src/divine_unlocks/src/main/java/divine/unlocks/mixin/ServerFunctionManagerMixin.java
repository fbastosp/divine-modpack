package divine.unlocks.mixin;

import divine.unlocks.Functions;
import net.minecraft.commands.CommandFunction;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.ServerFunctionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A function that doesn't exist yet isn't run (Functions). Every way of running one passes here: the game's lists of
 * what runs on loading and on every tick, a function calling another, a timer, an advancement, an operator. It answers as
 * an empty function would, zero commands run. Server thread, once per call of a function: one lookup.
 */
@Mixin(ServerFunctionManager.class)
public abstract class ServerFunctionManagerMixin {
    @Inject(method = "execute(Lnet/minecraft/commands/CommandFunction;Lnet/minecraft/commands/CommandSourceStack;Lnet/minecraft/server/ServerFunctionManager$TraceCallbacks;)I", at = @At("HEAD"), cancellable = true)
    private void divine$notYet(CommandFunction function, CommandSourceStack source, ServerFunctionManager.TraceCallbacks trace, CallbackInfoReturnable<Integer> cir) {
        if (Functions.held(function.getId())) cir.setReturnValue(0);
    }

    /** Once per tick, a flag: after a stage opened, what its mods run on loading goes before what they run on every tick. */
    @Inject(method = "tick", at = @At("HEAD"))
    private void divine$openedLoadFirst(CallbackInfo ci) { Functions.loadOpened((ServerFunctionManager) (Object) this); }
}
