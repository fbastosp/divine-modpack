package divine.scaling.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.scaling.Turn;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Notes whose doing it is while the game runs an item's own code (Turn.item), at each place where it asks a stack to do
 * something: used, used on a block or a creature, held in use, let go, eaten, hit with, broken a block with. Its tick in a
 * pocket: InventoryMixin; a left click and a swing: ForgeHooksMixin, LivingEntityMixin. One note written and put back,
 * whatever happens in between. Both sides call these; only the server's is noted.
 */
@Mixin(ItemStack.class)
public abstract class ItemDoingMixin {
    @Unique
    private ItemStack divine$self() { return (ItemStack) (Object) this; }

    @WrapMethod(method = "use")
    private InteractionResultHolder<ItemStack> divine$use(Level level, Player player, InteractionHand hand, Operation<InteractionResultHolder<ItemStack>> original) {
        return Turn.item(divine$self(), level, player, original, level, player, hand);
    }

    @WrapMethod(method = "useOn")
    private InteractionResult divine$useOn(UseOnContext on, Operation<InteractionResult> original) {
        return Turn.item(divine$self(), on.getLevel(), on.getPlayer(), original, on);
    }

    @WrapMethod(method = "onItemUseFirst", remap = false)
    private InteractionResult divine$useFirst(UseOnContext on, Operation<InteractionResult> original) {
        return Turn.item(divine$self(), on.getLevel(), on.getPlayer(), original, on);
    }

    @WrapMethod(method = "interactLivingEntity")
    private InteractionResult divine$useOnCreature(Player player, LivingEntity on, InteractionHand hand, Operation<InteractionResult> original) {
        return Turn.item(divine$self(), player.level(), player, original, player, on, hand);
    }

    @WrapMethod(method = "onUseTick")
    private void divine$inUse(Level level, LivingEntity user, int left, Operation<Void> original) {
        Turn.item(divine$self(), level, user, original, level, user, left);
    }

    @WrapMethod(method = "releaseUsing")
    private void divine$letGo(Level level, LivingEntity user, int left, Operation<Void> original) {
        Turn.item(divine$self(), level, user, original, level, user, left);
    }

    @WrapMethod(method = "finishUsingItem")
    private ItemStack divine$usedUp(Level level, LivingEntity user, Operation<ItemStack> original) {
        return Turn.item(divine$self(), level, user, original, level, user);
    }

    @WrapMethod(method = "hurtEnemy")
    private void divine$hitWith(LivingEntity hit, Player by, Operation<Void> original) {
        Turn.item(divine$self(), by.level(), by, original, hit, by);
    }

    @WrapMethod(method = "mineBlock")
    private void divine$minedWith(Level level, BlockState state, BlockPos pos, Player by, Operation<Void> original) {
        Turn.item(divine$self(), level, by, original, level, state, pos, by);
    }
}
