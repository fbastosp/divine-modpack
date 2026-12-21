package divine.patches.fixes.asynclocator.mixin;

import divine.patches.fixes.asynclocator.StandIns;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Async Locator 1.3.0's cartographer trades (asynclocator_stand_ins): where it makes a trade whose map is a stand-in and
 * starts the search (MerchantLogic.updateMapAsync, the structure-tag kind the game's trades use; called by its hook on
 * VillagerTrades.TreasureMapForEmeralds.getOffer), and where the answer comes back on the server thread
 * (handleLocationFound). The search is written into the stand-in, and the answer kept for later meetings (StandIns).
 * Optional hooks into another mod (require = 0, C-19), counted by our test tools (expect = 1).
 */
@Pseudo
@Mixin(targets = "brightspark.asynclocator.logic.MerchantLogic", remap = false)
public abstract class MerchantLogicMixin {
    @Inject(method = "updateMapAsync(Lnet/minecraft/world/entity/Entity;ILjava/lang/String;Lnet/minecraft/world/level/saveddata/maps/MapDecoration$Type;IILnet/minecraft/tags/TagKey;)Lnet/minecraft/world/item/trading/MerchantOffer;",
            at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private static void divine$made(Entity trader, int emeraldCost, String displayName, MapDecoration.Type decoration, int maxUses, int villagerXp,
                                    TagKey<Structure> structures, CallbackInfoReturnable<MerchantOffer> cir) {
        StandIns.madeForTrade(cir.getReturnValue(), trader, displayName, decoration, structures);
    }

    /** The answer, kept for later meetings; left alone when it comes back off the server thread, as a stopping server does (StandIns.answered). */
    @Inject(method = "handleLocationFound(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/npc/AbstractVillager;Lnet/minecraft/world/item/ItemStack;Ljava/lang/String;Lnet/minecraft/world/level/saveddata/maps/MapDecoration$Type;Lnet/minecraft/core/BlockPos;)V",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private static void divine$answered(ServerLevel level, AbstractVillager trader, ItemStack standIn, String displayName, MapDecoration.Type decoration,
                                        BlockPos found, CallbackInfo ci) {
        if (!StandIns.answered(standIn, found, level.getServer())) {
            ci.cancel();
            return;
        }
        // the map arrives finished: its picture first, worked out off the server thread, then this hand-over again (a trade's map: zoom 2)
        if (StandIns.pictureFirst(level, found, 2, "brightspark.asynclocator.logic.MerchantLogic", level, trader, standIn, displayName, decoration, found)) ci.cancel();
    }
}
