package divine.scaling.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.scaling.Change;
import divine.scaling.Turn;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;

/** What a carried or worn thing does by itself, 20 times a second each, is that item's doing (ItemDoingMixin). The busiest of these places: a look at the table, and nothing more for an item the design says nothing of. */
@Mixin(Inventory.class)
public abstract class InventoryMixin {
    @WrapOperation(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;onInventoryTick(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;II)V", remap = false))
    private void divine$carried(ItemStack stack, Level level, Player player, int slot, int selected, Operation<Void> original) {
        Map<String, Change> before = Turn.itemBegins(stack, level);
        try { original.call(stack, level, player, slot, selected); } finally { Turn.itemEnds(before, level); }
    }
}
