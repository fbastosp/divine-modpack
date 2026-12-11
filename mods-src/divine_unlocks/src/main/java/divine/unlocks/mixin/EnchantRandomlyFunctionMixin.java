package divine.unlocks.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import divine.unlocks.Enchants;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.functions.EnchantRandomlyFunction;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.stream.Stream;

/**
 * Step 4 (Enchants): loot that gets one random enchantment picks from the enchantments that exist, both when it may
 * be any enchantment and when the loot table names a list (a locked one is left out of the list). Both hooks adjust
 * what the game read rather than replace the read (C-17). Any thread that rolls loot.
 */
@Mixin(EnchantRandomlyFunction.class)
public abstract class EnchantRandomlyFunctionMixin {
    @ModifyExpressionValue(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Registry;stream()Ljava/util/stream/Stream;"))
    private Stream<?> divine$open(Stream<?> all) {
        return Enchants.open(all);
    }

    @ModifyExpressionValue(method = "run", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/storage/loot/functions/EnchantRandomlyFunction;enchantments:Ljava/util/List;", opcode = Opcodes.GETFIELD))
    private List<Enchantment> divine$openList(List<Enchantment> named) {
        return Enchants.list(named);
    }
}
