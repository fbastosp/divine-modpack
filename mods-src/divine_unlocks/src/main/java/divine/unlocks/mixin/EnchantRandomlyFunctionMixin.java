package divine.unlocks.mixin;

import divine.unlocks.Enchants;
import net.minecraft.core.Registry;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.functions.EnchantRandomlyFunction;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;
import java.util.stream.Stream;

/**
 * Step 4 (Enchants): loot that gets one random enchantment picks from the enchantments that exist, both when it may
 * be any enchantment and when the loot table names a list (a locked one is left out of the list).
 */
@Mixin(EnchantRandomlyFunction.class)
public abstract class EnchantRandomlyFunctionMixin {
    @Shadow @Final List<Enchantment> enchantments;

    @Redirect(method = "run", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Registry;stream()Ljava/util/stream/Stream;"))
    private Stream<Enchantment> divine$open(Registry<?> registry) {
        return Enchants.stream(registry);
    }

    @Redirect(method = "run", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/storage/loot/functions/EnchantRandomlyFunction;enchantments:Ljava/util/List;", opcode = Opcodes.GETFIELD))
    private List<Enchantment> divine$openList(EnchantRandomlyFunction self) {
        return Enchants.list(this.enchantments);
    }
}
