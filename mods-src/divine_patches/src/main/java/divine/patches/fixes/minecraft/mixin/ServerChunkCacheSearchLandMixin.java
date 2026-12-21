package divine.patches.fixes.minecraft.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.datafixers.util.Either;
import divine.patches.fixes.minecraft.SearchLand;
import divine.patches.fixes.minecraft.SearchesOffThread;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * A structure search off the server thread asks for a chunk (minecraft_search_land_without_waiting; why and how:
 * SearchLand). The hook is on the one call the game makes only for a caller off the server thread, where it hands the
 * request over (CompletableFuture.supplyAsync in getChunk): the server thread's own getChunk, among the busiest methods
 * of the game, never runs a line of ours (C-23). For a thread running a structure search the request becomes the game's
 * own short step on the server thread (getChunkFuture) and a wait on the search's thread; for any other thread, and with
 * the switch off, the game's call as it is. It wraps the call, so another mod's hook on it chains (C-17).
 * <p>
 * <b>Where that call is.</b> In the game it sits in getChunk itself. Lithium's ports to Forge (Radium, in the old
 * instance; Canary) replace the whole of getChunk and keep the same call, unchanged, in a method of their own that
 * they add to this class, getChunkOffThread (read in Radium 0.12.4; found by the overlap scan, 2026-12-21: with
 * getChunk alone named, the hook would have found nothing there and stopped the start). So the hook names both
 * methods and must land in one of them: Mixin asks for one target in all, not one per name (read in Mixin 0.8.5:
 * a name that matches no method is no error). Any other mod that moves the call again shows the same way: the start
 * stops in our boot test (C-19), and the scan lists whoever replaces getChunk. Listed for the Lithium ports in
 * docs/systems/README.md, section 6.
 * <p>
 * <b>Its priority, 1500.</b> Mixin lets a hook into a method that another mod's mixin wrote into the class (a replaced
 * getChunk, an added getChunkOffThread) only from a mixin of higher priority than that one; at the same priority it
 * stops the start ("cannot inject into ... merged by", seen 2026-12-21 with Radium, whose mixins have the usual
 * 1000). The priority changes nothing else here: this mixin replaces no method, and its one hook wraps a call.
 * Threads: any thread but the server thread.
 */
@Mixin(value = ServerChunkCache.class, priority = 1500)
public abstract class ServerChunkCacheSearchLandMixin {
    @Shadow
    public abstract CompletableFuture<Either<ChunkAccess, ChunkHolder.ChunkLoadingFailure>> getChunkFuture(int x, int z, ChunkStatus status, boolean load);

    @WrapOperation(method = {"getChunk(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;", "getChunkOffThread"},
            at = @At(value = "INVOKE", remap = false,
                    target = "Ljava/util/concurrent/CompletableFuture;supplyAsync(Ljava/util/function/Supplier;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<ChunkAccess> divine$theSearchWaitsNotTheServer(Supplier<ChunkAccess> request, Executor serverThread, Operation<CompletableFuture<ChunkAccess>> original,
                                                                            @Local(argsOnly = true, ordinal = 0) int x, @Local(argsOnly = true, ordinal = 1) int z,
                                                                            @Local(argsOnly = true) ChunkStatus status, @Local(argsOnly = true) boolean load) {
        MinecraftServer server = SearchLand.on() ? SearchesOffThread.isSearch() : null;
        if (server == null) return original.call(request, serverThread);
        return SearchLand.ask(server, this.getChunkFuture(x, z, status, load), load, () -> original.call(request, serverThread));
    }
}
