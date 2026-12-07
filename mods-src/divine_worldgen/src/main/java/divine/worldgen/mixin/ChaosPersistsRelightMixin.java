package divine.worldgen.mixin;

import divine.worldgen.ModScope;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Chaos Persists relights the chunks its generator changed (D-028).
 *
 * While its generator runs in a copy, it queues chunks to relight by the dimension's name and looks the level up by
 * that name later. Here the name has to be the copy's real one, or the relight would go to the overworld.
 *
 * When the light engine has relit a chunk, it hands the rest (marking the chunk, sending it to players) to the server
 * with execute(). While the server shuts down, execute() runs that at once on the light engine's own thread, and it
 * asks for the chunk, which needs that same thread: the server waits forever at "Saving worlds" (3 of 4 servers with
 * Chaos Persists alone, stopped right after starting, 2026-12-07; a single-player world would hang on "Saving world").
 * While the server stops, that last step is left out: no player is left to send the chunk to, and it is saved as is.
 */
@Pseudo
@Mixin(targets = "com.astryxion.chaospersists.core.ChaosPersists", remap = false)
public abstract class ChaosPersistsRelightMixin {
    @Inject(method = "queueChunkRelight", at = @At("HEAD"), remap = false, require = 0)
    private static void divine$realNameStarts(ServerLevel level, Iterable<Long> chunkKeys, CallbackInfo ci) { ModScope.suspendScope(); }

    @Inject(method = "queueChunkRelight", at = @At("RETURN"), remap = false, require = 0)
    private static void divine$realNameEnds(ServerLevel level, Iterable<Long> chunkKeys, CallbackInfo ci) { ModScope.exitScope(); }

    /** In relightLoadedChunk's callback, called when the light engine is done (Chaos Persists 0.9.2). */
    @Redirect(method = "lambda$relightLoadedChunk$804", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/MinecraftServer;execute(Ljava/lang/Runnable;)V", remap = false), remap = false, require = 0)
    private static void divine$notWhileStopping(MinecraftServer server, Runnable task) {
        if (!server.isRunning() && !server.isSameThread()) return; // stopping: execute() would run it here, on the light thread
        server.execute(task);
    }
}
