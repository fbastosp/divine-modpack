package divine.worldgen.mixin;

import divine.worldgen.ModScope;
import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** What a player places or releases by using an item is the player's doing, not a mod's (ModScope's keep-out). */
@Mixin(ServerPlayerGameMode.class)
public abstract class ServerPlayerGameModeMixin {
    @Inject(method = {"useItemOn", "useItem"}, at = @At("HEAD"))
    private void divine$handStarts(CallbackInfoReturnable<?> cir) { divine.worldgen.Pairs.HAND.start(); ModScope.enterByHand(); }

    @Inject(method = {"useItemOn", "useItem"}, at = @At("RETURN"))
    private void divine$handEnds(CallbackInfoReturnable<?> cir) { divine.worldgen.Pairs.HAND.end(); ModScope.exitByHand(); }
}
