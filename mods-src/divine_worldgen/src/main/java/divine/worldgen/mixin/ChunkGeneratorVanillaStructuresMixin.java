package divine.worldgen.mixin;

import divine.worldgen.CopyTags;
import divine.worldgen.Dimensions;
import divine.worldgen.Placed;
import divine.worldgen.Rates;
import divine.worldgen.Rules;
import divine.worldgen.WorkingFor;
import divine.worldgen.VanillaStructures;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Set;

/**
 * Where a mod that switches a vanilla structure off in code is left out (VanillaStructures), the structure is placed
 * here as vanilla's own method places it, and searches for it run as vanilla's do; both return before that mod's
 * switch runs. Priority 900 puts these ahead of other mods' callbacks at the start of the methods (Mixin runs them in
 * priority order), and ahead of ChunkGeneratorMixin's own: so the rules' stage locks and the rates (Rates.takesSpot)
 * are applied here too (D-079).
 */
@Mixin(value = ChunkGenerator.class, priority = 900)
public abstract class ChunkGeneratorVanillaStructuresMixin {
    @Shadow
    private static int fetchReferences(StructureManager structureManager, ChunkAccess chunk, SectionPos sectionPos, Structure structure) {
        throw new AssertionError();
    }

    @Shadow
    private static Pair<BlockPos, Holder<Structure>> getStructureGeneratingAt(Set<Holder<Structure>> structures, LevelReader level, StructureManager structureManager,
                                                                             boolean skipKnown, StructurePlacement placement, ChunkPos chunkPos) {
        throw new AssertionError();
    }

    /**
     * Searches for ring-placed structures (strongholds: eyes of ender, /locate, maps), as vanilla makes them, where the
     * structure is one restored here: Better Strongholds answers every search for vanilla strongholds with the world's
     * edge, which in a dimension that has vanilla strongholds again would send eyes of ender away from them.
     */
    @Inject(method = "getNearestGeneratedStructure(Ljava/util/Set;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/level/levelgen/structure/placement/ConcentricRingsStructurePlacement;)Lcom/mojang/datafixers/util/Pair;",
            at = @At("HEAD"), cancellable = true)
    private void divine$vanillaRingSearch(Set<Holder<Structure>> structures, ServerLevel level, StructureManager structureManager, BlockPos pos, boolean skipKnown,
                                          ConcentricRingsStructurePlacement placement, CallbackInfoReturnable<Pair<BlockPos, Holder<Structure>>> cir) {
        ResourceKey<Level> dim = level.dimension();
        if (structures.stream().noneMatch(h -> VanillaStructures.restoreHere(dim, h.value()))) return;
        List<ChunkPos> rings = level.getChunkSource().getGeneratorState().getRingPositionsFor(placement);
        if (rings == null) return; // vanilla's method reports that itself
        Pair<BlockPos, Holder<Structure>> best = null;
        double bestDistance = Double.MAX_VALUE;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (ChunkPos ring : rings) {
            at.set(SectionPos.sectionToBlockCoord(ring.x, 8), 32, SectionPos.sectionToBlockCoord(ring.z, 8));
            double distance = at.distSqr(pos);
            if (best != null && distance >= bestDistance) continue;
            Pair<BlockPos, Holder<Structure>> found = getStructureGeneratingAt(structures, level, structureManager, skipKnown, placement, ring);
            if (found != null) { best = found; bestDistance = distance; }
        }
        cir.setReturnValue(best);
    }

    @Inject(method = "tryGenerateStructure", at = @At("HEAD"), cancellable = true)
    private void divine$vanillaWhereItsReplacerIsOut(StructureSet.StructureSelectionEntry entry, StructureManager structureManager, RegistryAccess registryAccess,
                                                     RandomState randomState, StructureTemplateManager templateManager, long seed, ChunkAccess chunk,
                                                     ChunkPos chunkPos, SectionPos sectionPos, CallbackInfoReturnable<Boolean> cir) {
        ChunkGenerator self = (ChunkGenerator) (Object) this;
        ResourceKey<Level> dim = Dimensions.of(self);
        Structure structure = entry.structure().value();
        if (!VanillaStructures.restoreHere(dim, structure)) return;
        var key = entry.structure().unwrapKey();
        if (key.isPresent() && Rules.blocked(Rules.Kind.STRUCTURE, dim, key.get().location(),
                () -> entry.structure().tags().map(t -> t.location().toString()).toList())) {
            cir.setReturnValue(false);
            return;
        }
        // the rates hold here as for any structure (D-079): this callback returns before ChunkGeneratorMixin's would run
        if (!Rates.takesSpot(dim, structure, self, registryAccess, randomState, templateManager, seed, chunk, chunkPos)) {
            cir.setReturnValue(false);
            return;
        }
        int references = fetchReferences(structureManager, chunk, sectionPos, structure);
        HolderSet<Biome> biomes = CopyTags.structureBiomes(dim, structure);
        WorkingFor.enter(dim, WorkingFor.Doing.PLACING);
        try {
            StructureStart start = structure.generate(registryAccess, self, self.getBiomeSource(), randomState, templateManager, seed, chunkPos,
                    references, chunk, biomes::contains);
            if (start.isValid()) {
                structureManager.setStartForStructure(sectionPos, structure, start, chunk);
                Placed.note(dim, entry.structure()); // this callback returns before ChunkGeneratorMixin's record would run (D-081)
                Rates.placedHere(dim, structure);
            }
            cir.setReturnValue(start.isValid());
        } finally {
            WorkingFor.exit();
        }
    }
}
