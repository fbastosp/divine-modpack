package divine.patches.fixes.asynclocator.mixin;

import divine.patches.fixes.asynclocator.AsyncLocatorFixes;
import divine.patches.fixes.asynclocator.StandIns;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Async Locator 1.3.0's chest maps (asynclocator_stand_ins): where it makes a stand-in and starts its search
 * (ExplorationMapFunctionLogic.updateMapAsync, called by its hook on the loot function exploration_map), and where the
 * search's answer comes back on the server thread (handleLocationFound). The search is written into the stand-in, and
 * the answer kept for the copies (StandIns). Optional hooks into another mod (require = 0, C-19): our test tools count
 * them (expect = 1); a new Async Locator version that moves these methods fails our tests, never a player's game.
 */
@Pseudo
@Mixin(targets = "brightspark.asynclocator.logic.ExplorationMapFunctionLogic", remap = false)
public abstract class ExplorationMapFunctionLogicMixin {
    @Inject(method = "updateMapAsync(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;IIZLnet/minecraft/world/level/saveddata/maps/MapDecoration$Type;Lnet/minecraft/tags/TagKey;)Lnet/minecraft/world/item/ItemStack;",
            at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private static void divine$made(ServerLevel level, BlockPos from, int zoom, int radius, boolean skipKnown, MapDecoration.Type decoration,
                                    TagKey<Structure> structures, CallbackInfoReturnable<ItemStack> cir) {
        StandIns.madeForChest(cir.getReturnValue(), level, from, zoom, radius, skipKnown, decoration, structures);
    }

    /**
     * The answer, kept for the copies; left alone (the method ends here) when it comes back off the server thread, which
     * only a stopping server does (StandIns.answered). A cancel at the start: it skips Async Locator's own code, and any
     * other mod's hook later in this method, only while the server stops.
     */
    @Inject(method = "handleLocationFound(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/level/saveddata/maps/MapDecoration$Type;Lnet/minecraft/core/BlockPos;)V",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private static void divine$answered(ItemStack standIn, ServerLevel level, BlockPos found, int zoom, MapDecoration.Type decoration, BlockPos chest,
                                        CallbackInfo ci) {
        if (!StandIns.answered(standIn, found, level.getServer())) {
            ci.cancel();
            return;
        }
        // the map arrives finished: its picture first, worked out off the server thread, then this hand-over again (StandIns.pictureFirst)
        if (StandIns.pictureFirst(level, found, zoom, "brightspark.asynclocator.logic.ExplorationMapFunctionLogic", standIn, level, found, zoom, decoration, chest)) ci.cancel();
    }

    /**
     * The hand-over has run (asynclocator_chest_saved): the chest it was for is told that it changed
     * (AsyncLocatorFixes.chestChanged). Not reached when the hook above ends the method early (the hand-over then comes
     * through again, and through here, once its picture is there).
     */
    @Inject(method = "handleLocationFound(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/level/saveddata/maps/MapDecoration$Type;Lnet/minecraft/core/BlockPos;)V",
            at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private static void divine$handedOver(ItemStack standIn, ServerLevel level, BlockPos found, int zoom, MapDecoration.Type decoration, BlockPos chest,
                                          CallbackInfo ci) {
        AsyncLocatorFixes.chestChanged(level, chest);
    }
}
