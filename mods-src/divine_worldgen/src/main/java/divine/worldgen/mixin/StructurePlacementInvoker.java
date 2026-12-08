package divine.worldgen.mixin;

import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** A set's grid alone, without the game's other checks or ours: what StructureSpots' cost measurement compares against. */
@Mixin(StructurePlacement.class)
public interface StructurePlacementInvoker {
    @Invoker("isPlacementChunk")
    boolean divine$isPlacementChunk(ChunkGeneratorStructureState state, int x, int z);
}
