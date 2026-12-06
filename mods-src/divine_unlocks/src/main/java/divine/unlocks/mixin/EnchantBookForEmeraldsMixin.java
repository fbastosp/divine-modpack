package divine.unlocks.mixin;

import divine.unlocks.Enchants;
import net.minecraft.core.Registry;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.stream.Stream;

/**
 * Step 4 (Enchants): the librarian's enchanted book picks from the enchantments that exist. If none that can be
 * traded exists (only if a design locks every one), the trade gives nothing instead of failing.
 */
@Mixin(targets = "net.minecraft.world.entity.npc.VillagerTrades$EnchantBookForEmeralds")
public abstract class EnchantBookForEmeraldsMixin {
    @Inject(method = "getOffer", at = @At("HEAD"), cancellable = true)
    private void divine$nothingToSell(Entity trader, RandomSource random, CallbackInfoReturnable<MerchantOffer> cir) {
        if (!Enchants.anyTradeable()) cir.setReturnValue(null);
    }

    @Redirect(method = "getOffer", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Registry;stream()Ljava/util/stream/Stream;"))
    private Stream<Enchantment> divine$open(Registry<?> registry) {
        return Enchants.stream(registry);
    }
}
