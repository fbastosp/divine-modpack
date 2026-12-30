package divine.scaling.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.scaling.Change;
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

import java.util.Map;

/**
 * Notes whose doing it is while the game runs an item's own code (Turn.itemBegins), at each place where it asks a stack to do
 * something: used, used on a block or a creature, held in use, let go, eaten, hit with, broken a block with. Its tick in a
 * pocket: InventoryMixin; a left click and a swing: ForgeHooksMixin, LivingEntityMixin. One note written and put back,
 * whatever happens in between. Both sides call these; only the server's is noted.
 */
@Mixin(ItemStack.class)
public abstract class ItemDoingMixin {
    private ItemStack divine$self() { return (ItemStack) (Object) this; }

    @WrapMethod(method = "use")
    private InteractionResultHolder<ItemStack> divine$use(Level level, Player player, InteractionHand hand, Operation<InteractionResultHolder<ItemStack>> original) {
        Map<String, Change> before = Turn.itemBegins(divine$self(), level);
        try { return original.call(level, player, hand); } finally { Turn.itemEnds(before, level); }
    }

    @WrapMethod(method = "useOn")
    private InteractionResult divine$useOn(UseOnContext on, Operation<InteractionResult> original) {
        Map<String, Change> before = Turn.itemBegins(divine$self(), on.getLevel());
        try { return original.call(on); } finally { Turn.itemEnds(before, on.getLevel()); }
    }

    @WrapMethod(method = "onItemUseFirst", remap = false)
    private InteractionResult divine$useFirst(UseOnContext on, Operation<InteractionResult> original) {
        Map<String, Change> before = Turn.itemBegins(divine$self(), on.getLevel());
        try { return original.call(on); } finally { Turn.itemEnds(before, on.getLevel()); }
    }

    @WrapMethod(method = "interactLivingEntity")
    private InteractionResult divine$useOnCreature(Player player, LivingEntity on, InteractionHand hand, Operation<InteractionResult> original) {
        Map<String, Change> before = Turn.itemBegins(divine$self(), player.level());
        try { return original.call(player, on, hand); } finally { Turn.itemEnds(before, player.level()); }
    }

    @WrapMethod(method = "onUseTick")
    private void divine$inUse(Level level, LivingEntity user, int left, Operation<Void> original) {
        Map<String, Change> before = Turn.itemBegins(divine$self(), level);
        try { original.call(level, user, left); } finally { Turn.itemEnds(before, level); }
    }

    @WrapMethod(method = "releaseUsing")
    private void divine$letGo(Level level, LivingEntity user, int left, Operation<Void> original) {
        Map<String, Change> before = Turn.itemBegins(divine$self(), level);
        try { original.call(level, user, left); } finally { Turn.itemEnds(before, level); }
    }

    @WrapMethod(method = "finishUsingItem")
    private ItemStack divine$usedUp(Level level, LivingEntity user, Operation<ItemStack> original) {
        Map<String, Change> before = Turn.itemBegins(divine$self(), level);
        try { return original.call(level, user); } finally { Turn.itemEnds(before, level); }
    }

    @WrapMethod(method = "hurtEnemy")
    private void divine$hitWith(LivingEntity hit, Player by, Operation<Void> original) {
        Map<String, Change> before = Turn.itemBegins(divine$self(), by.level());
        try { original.call(hit, by); } finally { Turn.itemEnds(before, by.level()); }
    }

    @WrapMethod(method = "mineBlock")
    private void divine$minedWith(Level level, BlockState state, BlockPos pos, Player by, Operation<Void> original) {
        Map<String, Change> before = Turn.itemBegins(divine$self(), level);
        try { original.call(level, state, pos, by); } finally { Turn.itemEnds(before, level); }
    }
}
