package divine.scaling.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.scaling.Change;
import divine.scaling.Turn;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ForgeHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;

/** What an item does as its holder left-clicks something, before the plain hit, is that item's doing (ItemDoingMixin). */
@Mixin(value = ForgeHooks.class, remap = false)
public abstract class ForgeHooksMixin {
    @WrapOperation(method = "onPlayerAttackTarget", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/Item;onLeftClickEntity(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;)Z"))
    private static boolean divine$leftClick(Item item, ItemStack stack, Player player, Entity target, Operation<Boolean> original) {
        Map<String, Change> before = Turn.itemBegins(stack, player.level());
        try { return original.call(item, stack, player, target); } finally { Turn.itemEnds(before, player.level()); }
    }
}
