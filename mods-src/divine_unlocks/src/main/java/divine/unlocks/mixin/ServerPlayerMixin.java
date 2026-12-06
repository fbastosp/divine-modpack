package divine.unlocks.mixin;

import divine.unlocks.Nets;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Step 4 (Nets): every merchant's offers reach a player here, when its trading screen opens. A locked offer that a
 * mod added in its own code (no list to take it from) is removed from the merchant before it is sent, and recorded.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    @Inject(method = "sendMerchantOffers", at = @At("HEAD"))
    private void divine$net(int containerId, MerchantOffers offers, int level, int xp, boolean progress, boolean restock, CallbackInfo ci) {
        Nets.offers(offers);
    }
}
