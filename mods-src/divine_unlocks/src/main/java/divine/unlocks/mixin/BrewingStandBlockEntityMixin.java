package divine.unlocks.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import divine.unlocks.Nets;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A brewing stand never starts on a potion that doesn't exist yet (D-055). The recipes that don't exist are out of
 * the game's lists, so the stand's own question already says no; this hook is for the moments the lists hold them all
 * the same (in single player while the recipe viewer builds itself, and a recipe a mod adds in code after the lists
 * were judged): the stand's answer to "can I brew?" is adjusted, not replaced (C-17), so that its arrow doesn't start
 * and no fuel is used. Only a stand that isn't brewing is asked again (Nets.startable); one already brewing costs a
 * comparison, and the net at the end of a brew (Nets.brewing) stays behind it. Server thread, every tick of a loaded
 * stand.
 */
@Mixin(BrewingStandBlockEntity.class)
public abstract class BrewingStandBlockEntityMixin {
    @Shadow int brewTime;
    @Shadow private NonNullList<ItemStack> items;

    @ModifyExpressionValue(method = "serverTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/BrewingStandBlockEntity;isBrewable(Lnet/minecraft/core/NonNullList;)Z"))
    private static boolean divine$startsOnlyOnWhatExists(boolean brewable, @Local(argsOnly = true) BrewingStandBlockEntity stand) {
        if (!brewable) return false;
        BrewingStandBlockEntityMixin self = (BrewingStandBlockEntityMixin) (Object) stand;
        return self.brewTime > 0 || Nets.startable(self.items);
    }
}
