package divine.worldgen.mixin;

import divine.worldgen.Dimensions;
import divine.worldgen.Rates;
import divine.worldgen.Rules;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Chaos Persists builds its structures from its own generator after a chunk loads (D-028), not as the game's
 * structures: each is registered only as a marker that places nothing (so /locate finds it), and the generator builds
 * wherever the marker's set has a spot, asking the set's placement itself. Our structure rules decide the marker when
 * the game creates structure starts, which the generator never looks at. So here, where it asks "is this chunk a spot
 * for this structure?", the same rules answer: a structure a stage locks has no spot, and one with a rate below 1
 * keeps the same spots its marker and /locate keep (the same draw), so a search still finds the buildings there.
 */
@Pseudo
@Mixin(targets = "com.astryxion.chaospersists.world.dimension.structure.ChaosLocateStructures", remap = false)
public abstract class ChaosPersistsStructureMixin {

    @Inject(method = "isChunk", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private static void divine$structureRules(Level level, int chunkX, int chunkZ, ResourceKey<Structure> key, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() || key == null || !(level instanceof ServerLevel server)) return;
        boolean locks = Rules.active(), rates = Rates.hasStructureRules();
        if (!locks && !rates) return;
        // the real dimension, from its generator: while Chaos Persists' generator runs, a copy answers "the overworld" to its code
        ResourceKey<Level> dim = Dimensions.of(server.getChunkSource().getGenerator());
        if (dim == null) return;
        Holder<Structure> holder = server.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolder(key).orElse(null);
        if (holder == null) return;
        // the marker's refusal is the one counted among refusals (ChunkGeneratorMixin); this asks again for the same spot
        if (locks && Rules.blocked(Rules.Kind.STRUCTURE, dim, key.location(),
                () -> holder.tags().map(t -> t.location().toString()).toList(), false)) {
            Rates.ownGeneratorSpot(dim, key.location(), Rates.OwnSpot.LOCKED);
            cir.setReturnValue(false);
            return;
        }
        Rates.StructureRate rate = rates ? Rates.structure(dim, holder.value()) : null;
        if (rate != null && !Rates.available(rate, server.getChunkSource().getGeneratorState().getLevelSeed(), new ChunkPos(chunkX, chunkZ))) {
            Rates.ownGeneratorSpot(dim, key.location(), Rates.OwnSpot.RATED_OUT);
            cir.setReturnValue(false);
            return;
        }
        Rates.ownGeneratorSpot(dim, key.location(), Rates.OwnSpot.KEPT);
    }
}
