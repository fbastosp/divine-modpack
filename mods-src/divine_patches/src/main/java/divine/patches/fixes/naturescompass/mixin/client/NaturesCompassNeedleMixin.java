package divine.patches.fixes.naturescompass.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.patches.fixes.naturescompass.NaturesCompassFixes;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Nature's Compass 1.12.0's needle (naturescompass_found_dimension): the direction it turns to is worked out by
 * getAngle, in the item property the mod registers (the class inside NaturesCompassClient): the place it found, by x
 * and z, in whatever dimension the player is. For a compass whose find is in another dimension the direction is a
 * random one each time instead, which the mod's own smoothing turns into a needle that wanders, as the game's lodestone
 * compass does away from its lodestone's dimension. Client only (listed under "client" in the folder's mixin config,
 * C-01). An optional hook into another mod (require = 0), counted by our test tools (expect = 1).
 * Threads: the client's render thread.
 */
@Pseudo
@Mixin(targets = "com.chaosthedude.naturescompass.client.NaturesCompassClient$1", remap = false)
public abstract class NaturesCompassNeedleMixin {
    @WrapMethod(method = "getAngle", remap = false, require = 0, expect = 1)
    private double divine$nowhereInAnotherDimension(ClientLevel level, Entity holder, ItemStack stack, Operation<Double> original) {
        if (level != null && NaturesCompassFixes.foundElsewhere(stack, level)) return Math.random() * Math.PI * 2;
        return original.call(level, holder, stack);
    }
}
