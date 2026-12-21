package divine.patches.fixes.minecraft.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.datafixers.util.Pair;
import divine.patches.fixes.minecraft.SearchesOffThread;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

/**
 * A structure search off the server thread stops with its server (minecraft_search_stops_with_server; why and how:
 * SearchesOffThread). Every structure search the game makes (/locate, maps, eyes of ender, dolphins, and a mod running it
 * on a thread of its own) goes through findNearestMapStructure, and checks each spot that could hold the structure in
 * getStructureGeneratingAt, before it reads the disk or asks the server thread for the spot's chunk.
 * Threads: the server thread (nothing changes there) and any thread a search runs on.
 */
@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorSearchStopMixin {
    /** The whole search, so a search off the server thread is counted from start to end, however it ends (C-06). */
    @WrapMethod(method = "findNearestMapStructure")
    private Pair<BlockPos, Holder<Structure>> divine$countedOffThread(ServerLevel level, HolderSet<Structure> structures, BlockPos from, int radius,
                                                                     boolean skipKnown, Operation<Pair<BlockPos, Holder<Structure>>> original) {
        if (!SearchesOffThread.started(level.getServer())) return original.call(level, structures, from, radius, skipKnown);
        try {
            return original.call(level, structures, from, radius, skipKnown);
        } finally {
            SearchesOffThread.ended();
        }
    }

    /** Each spot a search checks, before anything is read or asked for it. */
    @Inject(method = "getStructureGeneratingAt", at = @At("HEAD"))
    private static void divine$stopWithServer(Set<Holder<Structure>> structures, LevelReader level, StructureManager manager, boolean skipKnown,
                                             StructurePlacement placement, ChunkPos spot, CallbackInfoReturnable<Pair<BlockPos, Holder<Structure>>> cir) {
        if (level instanceof ServerLevel serverLevel) SearchesOffThread.checkStopping(serverLevel.getServer());
    }
}
