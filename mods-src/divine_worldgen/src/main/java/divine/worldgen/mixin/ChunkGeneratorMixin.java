package divine.worldgen.mixin;

import divine.worldgen.Copies;
import divine.worldgen.CopyTags;
import divine.worldgen.Dimensions;
import divine.worldgen.Eras;
import divine.worldgen.Rules;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import divine.worldgen.SpawnFilter;
import divine.worldgen.WorkingFor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.random.WeightedRandomList;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Structures: every structure start (jigsaw, template or code-built) is decided here while a chunk generates.
 * A blocked start never exists, so no half-built pieces appear in neighbouring chunks either.
 */
@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorMixin {
    @Inject(method = "tryGenerateStructure", at = @At("HEAD"), cancellable = true)
    private void divine$gateStructure(StructureSet.StructureSelectionEntry entry, StructureManager structureManager, RegistryAccess registryAccess,
                                      RandomState randomState, StructureTemplateManager templateManager, long seed, ChunkAccess chunk,
                                      ChunkPos chunkPos, SectionPos sectionPos, CallbackInfoReturnable<Boolean> cir) {
        Holder<Structure> holder = entry.structure();
        Optional<ResourceKey<Structure>> key = holder.unwrapKey();
        ResourceKey<Level> dim = Rules.active() || divine.worldgen.Rates.hasStructureRules() ? Dimensions.of((ChunkGenerator) (Object) this) : null;
        if (dim != null && key.isPresent() && Rules.active() && Rules.blocked(Rules.Kind.STRUCTURE, dim, key.get().location(),
                () -> holder.tags().map(t -> t.location().toString()).toList())) {
            cir.setReturnValue(false);
            return;
        }
        // Rarity by stage (step 6): a structure takes its share of its spots, chosen evenly over its set's grid (or by a
        // fixed draw where there is no grid). A spot it gives up goes to the rest of its set (the game's own loop tries
        // them, as when this one's biome isn't there); the set's spots don't move, so searches still find what old land holds.
        divine.worldgen.Rates.StructureRate rate = divine.worldgen.Rates.structure(dim, holder.value());
        if (rate != null) {
            long t0 = System.nanoTime();
            rate.tried();
            boolean takes = divine.worldgen.Rates.available(rate, seed, chunkPos);
            if (!takes) rate.givenUp();
            // the rate's own time; the test's question below is the test's, not the game's
            divine.worldgen.Rates.NANOS.add(System.nanoTime() - t0);
            if (!takes) {
                // test surveys only: could it have been here? (the check the game's own search makes)
                if (divine.worldgen.Rates.recording()) {
                    Structure s = holder.value();
                    ChunkGenerator gen = (ChunkGenerator) (Object) this;
                    HolderSet<Biome> biomes = CopyTags.structureBiomes(dim, s);
                    try {
                        if (s.findValidGenerationPoint(new Structure.GenerationContext(registryAccess, gen, gen.getBiomeSource(), randomState,
                                templateManager, seed, chunkPos, chunk, biomes::contains)).isPresent()) rate.givenUpWhereValid();
                    } catch (RuntimeException ignored) { /* a structure whose check needs more than a context: not counted */ }
                }
                cir.setReturnValue(false);
                return;
            }
        }
        divine.worldgen.Pairs.STRUCTURE.start();
        WorkingFor.enter(dim, WorkingFor.Doing.PLACING); // which dimension this thread places a structure for (read where the game doesn't say it)
        divine.worldgen.ModScope.enterLayout(dim); // pools are read without the pieces of mods kept out of this dimension
        // while a mod's structure is laid out in a copy that allows the mod, the copy answers as the overworld to that mod's code
        divine.worldgen.ModScope.enterScope(dim, key.map(k -> k.location().getNamespace()).orElse(null));
    }

    @Inject(method = "tryGenerateStructure", at = @At("RETURN"))
    private void divine$structurePlaced(StructureSet.StructureSelectionEntry entry, StructureManager structureManager, RegistryAccess registryAccess,
                                        RandomState randomState, StructureTemplateManager templateManager, long seed, ChunkAccess chunk,
                                        ChunkPos chunkPos, SectionPos sectionPos, CallbackInfoReturnable<Boolean> cir) {
        divine.worldgen.Pairs.STRUCTURE.end();
        WorkingFor.exit();
        divine.worldgen.ModScope.exitLayout();
        divine.worldgen.ModScope.exitScope();
        if (cir.getReturnValueZ() && divine.worldgen.Rates.hasStructureRules()) { // counted for /divineworldgen rates and the test
            divine.worldgen.Rates.StructureRate rate = divine.worldgen.Rates.structure(Dimensions.of((ChunkGenerator) (Object) this), entry.structure().value());
            if (rate != null) rate.placed();
        }
    }

    /** A chunk's ores, plants and structure pieces are placed now: its era is the stages unlocked at this moment. */
    @Inject(method = "applyBiomeDecoration", at = @At("HEAD"))
    private void divine$recordEra(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager, CallbackInfo ci) {
        if (level instanceof WorldGenRegion region) Eras.record(region.getLevel().dimension(), chunk.getPos(), Rules.unlocked());
        divine.worldgen.Pairs.DECORATION.start();
        // snow and ice are laid now: this thread works for the chunk's dimension (WorkingFor)
        WorkingFor.enter(level instanceof WorldGenRegion region ? region.getLevel().dimension() : null, WorkingFor.Doing.DECORATION);
    }

    @Inject(method = "applyBiomeDecoration", at = @At("RETURN"))
    private void divine$decorated(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager, CallbackInfo ci) {
        divine.worldgen.Pairs.DECORATION.end();
        WorkingFor.exit();
    }

    /** In a copy, a structure placed by a vanilla biome tag uses vanilla's own list for it (CopyTags). */
    @Redirect(method = "tryGenerateStructure", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/Structure;biomes()Lnet/minecraft/core/HolderSet;"))
    private HolderSet<Biome> divine$copyBiomes(Structure structure) {
        return CopyTags.structureBiomes(Dimensions.of((ChunkGenerator) (Object) this), structure);
    }

    /** Which structure types a world can have is decided while this runs (ChunkGeneratorStructureStateMixin). */
    @Inject(method = "createState", at = @At("HEAD"))
    private void divine$stateFor(HolderLookup<StructureSet> sets, RandomState randomState, long seed, CallbackInfoReturnable<ChunkGeneratorStructureState> cir) {
        divine.worldgen.Pairs.STATE.start();
        CopyTags.enterState(Copies.copyOf((ChunkGenerator) (Object) this));
    }

    @Inject(method = "createState", at = @At("RETURN"))
    private void divine$stateDone(HolderLookup<StructureSet> sets, RandomState randomState, long seed, CallbackInfoReturnable<ChunkGeneratorStructureState> cir) {
        divine.worldgen.Pairs.STATE.end();
        CopyTags.rememberState(cir.getReturnValue(), Copies.copyOf((ChunkGenerator) (Object) this));
        CopyTags.exitState();
        divine.worldgen.StructureSpots.stateMade(cir.getReturnValue(), (ChunkGenerator) (Object) this); // which dimension a spot question is about
    }

    /**
     * The game's own structure step for a chunk. It applies our structure rules itself, one structure at a time
     * (tryGenerateStructure, above), so the game's spot question steps aside for it; other code asking that question
     * gets our rules' answer (StructureSpots, D-047).
     */
    @Inject(method = "createStructures", at = @At("HEAD"))
    private void divine$gameStepStarts(RegistryAccess registryAccess, ChunkGeneratorStructureState structureState, StructureManager structureManager,
                                       ChunkAccess chunk, StructureTemplateManager templateManager, CallbackInfo ci) {
        divine.worldgen.Pairs.GAME_STEP.start();
        divine.worldgen.StructureSpots.gameStepStarts();
    }

    @Inject(method = "createStructures", at = @At("RETURN"))
    private void divine$gameStepEnds(RegistryAccess registryAccess, ChunkGeneratorStructureState structureState, StructureManager structureManager,
                                     ChunkAccess chunk, StructureTemplateManager templateManager, CallbackInfo ci) {
        divine.worldgen.Pairs.GAME_STEP.end();
        divine.worldgen.StructureSpots.gameStepEnds();
    }

    /**
     * /locate, explorer maps, eyes of ender and dolphins all search through here. To answer, Minecraft generates each
     * candidate chunk's structure starts, so a search for a locked structure would decide every spot it looks at as
     * "no structure", for good, and point nowhere. Locked structures are left out of the search instead (History
     * Stages does the same); after the unlock they're found again, in land not yet decided.
     */
    @ModifyVariable(method = "findNearestMapStructure", at = @At("HEAD"), argsOnly = true)
    private HolderSet<Structure> divine$hideLocked(HolderSet<Structure> requested) {
        if (requested == null || !Rules.active()) return requested;
        ResourceKey<Level> dim = Dimensions.of((ChunkGenerator) (Object) this);
        List<Holder<Structure>> allowed = new ArrayList<>();
        boolean removed = false;
        for (Holder<Structure> h : requested) {
            Optional<ResourceKey<Structure>> key = h.unwrapKey();
            if (key.isPresent() && Rules.blocked(Rules.Kind.STRUCTURE, dim, key.get().location(),
                    () -> h.tags().map(t -> t.location().toString()).toList(), false)) removed = true;
            else allowed.add(h);
        }
        return removed ? HolderSet.direct(allowed) : requested;
    }

    /**
     * Ordinary spawning asks the generator which mobs may spawn at a spot: the biome's list, or a structure's own list
     * (witch hut, monument...). Locked mobs leave either list before the game picks one, and the biome's list also
     * gets back what locked mods removed from it. The same answer serves the later "is this mob allowed here" check.
     * Mobs placed with new land take another path: NaturalSpawnerMixin.
     */
    @Inject(method = "getMobsAt", at = @At("RETURN"), cancellable = true)
    private void divine$filterMobsAt(Holder<Biome> biome, StructureManager structureManager, MobCategory category, BlockPos pos,
                                     CallbackInfoReturnable<WeightedRandomList<MobSpawnSettings.SpawnerData>> cir) {
        if (!Rules.active() && !divine.worldgen.Rates.hasSpawnRules()) return;
        WeightedRandomList<MobSpawnSettings.SpawnerData> list = cir.getReturnValue();
        Holder<Biome> owner = list == biome.value().getMobSettings().getMobs(category) ? biome : null;
        WeightedRandomList<MobSpawnSettings.SpawnerData> out = SpawnFilter.filtered(list, Dimensions.of((ChunkGenerator) (Object) this), owner, category);
        if (out != list) cir.setReturnValue(out);
    }
}
