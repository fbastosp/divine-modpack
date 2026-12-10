package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.worldgen.ModScope;
import divine.worldgen.Pairs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;

/**
 * What a player places or releases by using an item is the player's doing, not a mod's (ModScope's keep-out). Around
 * each of the two methods as a whole, so "by hand" ends whatever leaves them (C-06). Server thread.
 */
@Mixin(ServerPlayerGameMode.class)
public abstract class ServerPlayerGameModeMixin {
    @WrapMethod(method = "useItemOn")
    private InteractionResult divine$byHandOn(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand, BlockHitResult hit,
                                              Operation<InteractionResult> original) {
        Pairs.HAND.start();
        ModScope.enterByHand();
        try {
            return original.call(player, level, stack, hand, hit);
        } finally {
            ModScope.exitByHand();
            Pairs.HAND.end();
        }
    }

    @WrapMethod(method = "useItem")
    private InteractionResult divine$byHand(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand, Operation<InteractionResult> original) {
        Pairs.HAND.start();
        ModScope.enterByHand();
        try {
            return original.call(player, level, stack, hand);
        } finally {
            ModScope.exitByHand();
            Pairs.HAND.end();
        }
    }
}
