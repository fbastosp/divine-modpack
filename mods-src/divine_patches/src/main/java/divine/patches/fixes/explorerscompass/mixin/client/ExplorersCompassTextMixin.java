package divine.patches.fixes.explorerscompass.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import divine.patches.fixes.explorerscompass.ExplorersCompassFixes;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Explorer's Compass 1.4.0's text on the screen (explorerscompass_found_dimension): under "Found" it shows the
 * coordinates of what it found and the distance to them, when the item's shouldDisplayCoordinates says so; only the
 * mod's screen text asks that. For a compass whose find is in another dimension than the player's, the answer is no:
 * the numbers would be a place and a distance in the wrong dimension. "Found" and the structure's name stay. Client
 * only (listed under "client" in the folder's mixin config, C-01): it asks which dimension the player sees. An optional
 * hook into another mod (require = 0), counted by our test tools (expect = 1).
 * Threads: the client's render thread.
 */
@Pseudo
@Mixin(targets = "com.chaosthedude.explorerscompass.items.ExplorersCompassItem", remap = false)
public abstract class ExplorersCompassTextMixin {
    @ModifyReturnValue(method = "shouldDisplayCoordinates", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private boolean divine$noNumbersInAnotherDimension(boolean show, ItemStack stack) {
        return show && !ExplorersCompassFixes.foundElsewhere(stack, Minecraft.getInstance().level);
    }
}
