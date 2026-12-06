package divine.unlocks.mixin;

import divine.unlocks.Villagers;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * D-038: a villager's offers, to be dropped when one whose trades no player has seen should pick again, and the moment
 * a player starts trading with it (its trading screen opens: its trades are seen). Villagers (Villagers).
 */
@Mixin(AbstractVillager.class)
public abstract class AbstractVillagerMixin implements Villagers.Offers {
    @Shadow protected MerchantOffers offers;

    @Override
    public MerchantOffers divine$offers() { return this.offers; }

    @Override
    public void divine$setOffers(MerchantOffers offers) { this.offers = offers; }

    @Inject(method = "setTradingPlayer", at = @At("HEAD"))
    private void divine$tradingWith(Player player, CallbackInfo ci) {
        Villagers.tradingWith((AbstractVillager) (Object) this, player);
    }
}
