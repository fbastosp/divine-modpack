package divine.patches.fixes.asynclocator.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.util.Pair;
import divine.patches.fixes.asynclocator.StandIns;
import divine.patches.fixes.minecraft.SearchesOffThread;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Async Locator 1.3.0's search, on its own thread (asynclocator_stand_ins): a search that throws used to vanish without
 * a word (the thread pool keeps the error and nobody asks for it), and its map stayed a stand-in. Around the game's
 * search in each of its two kinds (AsyncLocator.doLocateLevel, doLocateChunkGenerator): an error is logged with its
 * cause and the search answers "nothing found", which Async Locator then gives as the game does (an empty map, no
 * trade). A search stopped because the server is stopping (minecraft_search_stops_with_server) goes on through: it
 * gives no answer, so its stand-in stays as it is and is searched again after the restart. Optional hooks into another
 * mod (require = 0, C-19), counted by our test tools (expect = 1); the game's method they wrap is named with its
 * runtime name through our name table (remap on the @At only).
 */
@Pseudo
@Mixin(targets = "brightspark.asynclocator.AsyncLocator", remap = false)
public abstract class AsyncLocatorMixin {
    @WrapOperation(method = "doLocateLevel", at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/server/level/ServerLevel;findNearestMapStructure(Lnet/minecraft/tags/TagKey;Lnet/minecraft/core/BlockPos;IZ)Lnet/minecraft/core/BlockPos;"),
            remap = false, require = 0, expect = 1)
    private static BlockPos divine$searchByTag(ServerLevel level, TagKey<Structure> structures, BlockPos from, int radius, boolean skipKnown,
                                               Operation<BlockPos> original) {
        try {
            return original.call(level, structures, from, radius, skipKnown);
        } catch (SearchesOffThread.Stopped stopped) {
            StandIns.searchStopped(structures.location());
            throw stopped;
        } catch (RuntimeException | LinkageError error) {
            if (!StandIns.on()) throw error;
            StandIns.searchFailed(structures.location(), from, error);
            return null;
        }
    }

    @WrapOperation(method = "doLocateChunkGenerator", at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/world/level/chunk/ChunkGenerator;findNearestMapStructure(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/HolderSet;Lnet/minecraft/core/BlockPos;IZ)Lcom/mojang/datafixers/util/Pair;"),
            remap = false, require = 0, expect = 1)
    private static Pair<BlockPos, Holder<Structure>> divine$searchBySet(ChunkGenerator generator, ServerLevel level, HolderSet<Structure> structures, BlockPos from,
                                                                      int radius, boolean skipKnown, Operation<Pair<BlockPos, Holder<Structure>>> original) {
        try {
            return original.call(generator, level, structures, from, radius, skipKnown);
        } catch (SearchesOffThread.Stopped stopped) {
            StandIns.searchStopped(structures);
            throw stopped;
        } catch (RuntimeException | LinkageError error) {
            if (!StandIns.on()) throw error;
            StandIns.searchFailed(structures, from, error);
            return null;
        }
    }
}
