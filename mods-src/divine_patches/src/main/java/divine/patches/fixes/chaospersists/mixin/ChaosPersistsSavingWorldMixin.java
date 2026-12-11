package divine.patches.fixes.chaospersists.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.patches.DivinePatches;
import divine.patches.fixes.chaospersists.ChaosPersistsFixes;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Chaos Persists relights the chunks its generator changed. When the light engine has relit one, it hands the rest
 * (marking the chunk, sending it to players) to the server with execute(). While the server stops, execute() runs that
 * at once, on the light engine's own thread, and it asks for the chunk, which needs that same thread: the server, or a
 * single-player world, waits forever at "Saving world(s)" (3 of 4 test servers with Chaos Persists alone, stopped right
 * after starting, 2026-12-07; a thread dump showed it). While the server stops, that last step is left out: no player
 * is left to send the chunk to, and the chunk is saved as it is. Switch: chaospersists_saving_world_freeze (D-046).
 */
@Pseudo
@Mixin(targets = "com.astryxion.chaospersists.core.ChaosPersists", remap = false)
public abstract class ChaosPersistsSavingWorldMixin {
    /**
     * In relightLoadedChunk's callback, called when the light engine is done (Chaos Persists 0.9.2). The callback is a
     * lambda, so its name is one Chaos Persists' compiler made up (the number is its place among the mod's lambdas):
     * any rebuild of Chaos Persists can renumber it, and this hook then stops applying (C-18). It is optional, so the
     * game still starts; our test tools start the game with Mixin's injection count on, where a hook that expected to
     * apply and didn't is an error (expect, D-053): the fix is re-tested with every version of Chaos Persists.
     */
    @WrapOperation(method = "lambda$relightLoadedChunk$804", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/MinecraftServer;execute(Ljava/lang/Runnable;)V", remap = false), remap = false, require = 0, expect = 1)
    private static void divine$notWhileStopping(MinecraftServer server, Runnable task, Operation<Void> original) {
        if (!server.isRunning() && !server.isSameThread()) { // stopping: execute() would run it here, on the light engine's thread
            if (DivinePatches.on(ChaosPersistsFixes.SAVING_WORLD)) {
                DivinePatches.LOG.info("divine_patches: the server is stopping: Chaos Persists' last relight step for a chunk left out (chaospersists_saving_world_freeze)");
                return;
            }
            DivinePatches.LOG.info("divine_patches: the server is stopping and Chaos Persists runs its last relight step on the light thread (chaospersists_saving_world_freeze is off)");
        }
        original.call(server, task); // the call as Chaos Persists made it, and whatever another mod wrapped around it (C-17)
    }
}
