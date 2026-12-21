package divine.patches.fixes.explorerscompass.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.patches.search.SearchThread;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

import java.util.List;

/**
 * What an Explorer's Compass 1.4.0 search writes into the compass (explorerscompass_search_off_thread): found (with the
 * place), not found or the next kind of placement to try (fail), and how far it has looked (the radius on the player's
 * screen). The search workers call these three methods of the compass's item; a search on our thread must not change an
 * item the server thread may be saving or sending at that moment, so there each call is sent to the server thread
 * (SearchThread.onServerThread: dropped once the search was stopped or the server stops). Called on the server thread
 * (the mod searching its own way, the switch off) they run at once, as the mod wrote them. Each wraps the whole method,
 * so another mod's hook on it chains (C-17). Optional hooks into another mod (require = 0), counted by our test tools
 * (expect = 1).
 * Threads: a search thread, or the server thread.
 */
@Pseudo
@Mixin(targets = "com.chaosthedude.explorerscompass.items.ExplorersCompassItem", remap = false)
public abstract class ExplorersCompassItemMixin {
    @WrapMethod(method = "succeed", remap = false, require = 0, expect = 1)
    private void divine$foundOnServerThread(ItemStack stack, ResourceLocation structure, boolean group, int x, int z, List<BlockPos> found, int samples,
                                            boolean showCoordinates, Operation<Void> original) {
        SearchThread.onServerThread(() -> original.call(stack, structure, group, x, z, found, samples, showCoordinates));
    }

    @WrapMethod(method = "fail", remap = false, require = 0, expect = 1)
    private void divine$notFoundOnServerThread(ItemStack stack, ResourceLocation structure, int radius, int samples, Operation<Void> original) {
        SearchThread.onServerThread(() -> original.call(stack, structure, radius, samples));
    }

    @WrapMethod(method = "setSearchRadius", remap = false, require = 0, expect = 1)
    private void divine$radiusOnServerThread(ItemStack stack, int radius, Player player, Operation<Void> original) {
        SearchThread.onServerThread(() -> original.call(stack, radius, player));
    }
}
