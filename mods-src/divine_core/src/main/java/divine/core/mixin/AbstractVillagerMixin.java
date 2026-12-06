package divine.core.mixin;

import divine.core.Villagers;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * D-037: a villager's offers, to be dropped when one nobody has traded with should pick again (Villagers). The game
 * makes them anew the next time it asks for them, as for a new villager.
 */
@Mixin(AbstractVillager.class)
public abstract class AbstractVillagerMixin implements Villagers.Offers {
    @Shadow protected MerchantOffers offers;

    @Override
    public MerchantOffers divine$offers() { return this.offers; }

    @Override
    public void divine$setOffers(MerchantOffers offers) { this.offers = offers; }
}
