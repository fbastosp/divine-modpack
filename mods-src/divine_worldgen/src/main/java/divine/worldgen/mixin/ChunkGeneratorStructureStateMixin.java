package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.worldgen.CopyTags;
import divine.worldgen.Pairs;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A world's structure layout: which structure types it can have (decided when the state is made) and where each may
 * go (worked out once, in ensureStructuresGenerated). Both read the structures' biomes; for a copy they read the copy's
 * view (CopyTags), or a mod that rewrote a vanilla tag (Biome Makeover empties the mansions') removes the structure
 * from copies. The hooks sit around the calls, not inside Structure.biomes(): Structurify wraps that method and caches
 * its answer, so a hook inside it would only ever run once. Around a call, another mod doing the same chains (C-17).
 */
@Mixin(ChunkGeneratorStructureState.class)
public abstract class ChunkGeneratorStructureStateMixin {
    /**
     * While the spots are worked out, the copy they are worked out for is noted on this thread; the note is closed
     * whatever leaves the method (C-06). Any thread that first asks a level for its structure spots.
     */
    @WrapMethod(method = "ensureStructuresGenerated")
    private void divine$whileWorkingOutSpots(Operation<Void> original) {
        Pairs.STATE_SPOTS.start();
        CopyTags.enterState(CopyTags.stateOf((ChunkGeneratorStructureState) (Object) this));
        try {
            original.call();
        } finally {
            CopyTags.exitState();
            Pairs.STATE_SPOTS.end();
        }
    }

    /*
     * The two calls sit in lambdas, which have no entry in the name mappings, so they're targeted by their names in the
     * game as it runs (Minecraft 1.20.1's SRG names, fixed for this version): m_255168_ is generatePositions' loop body
     * (lambda$generatePositions$4 in Mojang names), m_255018_ hasBiomesForStructureSet's (lambda$...$2), and
     * m_226559_ is Structure.biomes().
     */

    /** where each structure may go */
    @WrapOperation(method = "m_255168_", remap = false, require = 1, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/world/level/levelgen/structure/Structure;m_226559_()Lnet/minecraft/core/HolderSet;"))
    private HolderSet<Biome> divine$placementBiomes(Structure structure, Operation<HolderSet<Biome>> original) {
        return copyView(structure, original.call(structure));
    }

    /** which structure sets the world can have at all */
    @WrapOperation(method = "m_255018_", remap = false, require = 1, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/world/level/levelgen/structure/Structure;m_226559_()Lnet/minecraft/core/HolderSet;"))
    private static HolderSet<Biome> divine$setBiomes(Structure structure, Operation<HolderSet<Biome>> original) {
        return copyView(structure, original.call(structure));
    }

    /** What the game read, or the copy's view of it while a copy's layout is worked out on this thread. */
    private static HolderSet<Biome> copyView(Structure structure, HolderSet<Biome> loaded) {
        ResourceKey<Level> dim = CopyTags.stateDimension();
        return dim == null ? loaded : CopyTags.structureBiomes(dim, structure, loaded);
    }
}
