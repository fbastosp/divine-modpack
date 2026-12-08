package divine.worldgen.mixin;

import divine.worldgen.StructureSpots;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The game's question "is this chunk a spot for this structure set?", answered with our structure rules for any code
 * but the game's own structure step (StructureSpots, D-047): a mod that builds structures from its own code at the
 * game's spots, or a search, finds a spot only where a structure of the set can still be. Our check runs only where the
 * set's grid already said yes.
 */
@Mixin(StructurePlacement.class)
public abstract class StructurePlacementMixin {
    @Inject(method = "isStructureChunk", at = @At("RETURN"), cancellable = true)
    private void divine$rulesForOthers(ChunkGeneratorStructureState state, int x, int z, CallbackInfoReturnable<Boolean> cir) {
        boolean spot = cir.getReturnValueZ();
        if (StructureSpots.counting()) StructureSpots.counted(spot); // test surveys only
        if (spot && StructureSpots.refusedForOthers(state, (StructurePlacement) (Object) this, x, z)) cir.setReturnValue(false);
    }
}
