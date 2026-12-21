package divine.patches.fixes.explorerscompass.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.patches.fixes.explorerscompass.ExplorersCompassFixes;
import divine.patches.search.SearchThread;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.WorldWorkerManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Explorer's Compass 1.4.0's search workers (explorerscompass_search_off_thread): every search of a compass is one of
 * these (one per kind of structure placement: a grid, the stronghold's rings, any other), and start() hands it to
 * Forge's world workers, which run a slice of it on the server thread at the end of every tick. Here start() hands it to
 * our search thread instead (SearchThread), and stop() (the compass stopping its search: another one begun, or a
 * sneaking right-click) ends it there. What a worker reads is the game's own structure check, safe off the server thread
 * with minecraft_search_tables_lock, and the land it asks for at a likely spot; what it writes into the compass goes
 * back to the server thread (ExplorersCompassItemMixin). Optional hooks into another mod (require = 0, C-19), counted
 * by our test tools (expect = 1); with the switch off the worker goes to Forge as the mod wrote it.
 * Threads: start() and stop() on the server thread.
 */
@Pseudo
@Mixin(targets = "com.chaosthedude.explorerscompass.worker.StructureSearchWorker", remap = false)
public abstract class StructureSearchWorkerMixin {
    @Shadow protected ServerLevel level;
    @Shadow protected Player player;
    @Shadow protected ItemStack stack;

    /** The worker's own "nothing found, try the next kind of placement". */
    @Shadow protected abstract void fail();

    /** start(): the worker given to our search thread; to Forge's world workers, as the mod does, if it can't be taken. */
    @WrapOperation(method = "start", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/common/WorldWorkerManager;addWorker(Lnet/minecraftforge/common/WorldWorkerManager$IWorker;)V", remap = false),
            remap = false, require = 0, expect = 1)
    private void divine$offTheServerThread(WorldWorkerManager.IWorker worker, Operation<Void> original) {
        if (ExplorersCompassFixes.searchOffThread()
                && SearchThread.start(this.level.getServer(), worker, "Explorer's Compass", () -> !this.stack.isEmpty() && SearchThread.stillHere(this.player), () -> this.fail())) {
            ExplorersCompassFixes.handedOver();
            return;
        }
        original.call(worker);
    }

    /** stop(): the compass ends this search itself; on our thread it ends before its next step and writes nothing more. */
    @Inject(method = "stop", at = @At("HEAD"), remap = false, require = 0, expect = 1)
    private void divine$stopped(CallbackInfo ci) {
        SearchThread.cancel((WorldWorkerManager.IWorker) (Object) this);
    }
}
