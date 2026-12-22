package divine.patches.fixes.explorerscompass.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.patches.fixes.explorerscompass.ExplorersCompassFixes;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Explorer's Compass 1.4.0's needle (explorerscompass_found_dimension): the direction it turns to is worked out by
 * getAngle, in the item property the mod registers (the class inside ExplorersCompassClient): the place it found, by x
 * and z, in whatever dimension the player is. For a compass whose find is in another dimension the direction is a
 * random one each time instead, which the mod's own smoothing turns into a needle that wanders, as the game's lodestone
 * compass does away from its lodestone's dimension. Client only (listed under "client" in the folder's mixin config,
 * C-01). An optional hook into another mod (require = 0), counted by our test tools (expect = 1).
 * Threads: the client's render thread.
 */
@Pseudo
@Mixin(targets = "com.chaosthedude.explorerscompass.client.ExplorersCompassClient$1", remap = false)
public abstract class ExplorersCompassNeedleMixin {
    @WrapMethod(method = "getAngle", remap = false, require = 0, expect = 1)
    private double divine$nowhereInAnotherDimension(ClientLevel level, Entity holder, ItemStack stack, Operation<Double> original) {
        if (level != null && ExplorersCompassFixes.foundElsewhere(stack, level)) return Math.random() * Math.PI * 2;
        return original.call(level, holder, stack);
    }
}
