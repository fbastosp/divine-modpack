package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.worldgen.Copies;
import divine.worldgen.CopyTags;
import divine.worldgen.Dimensions;
import divine.worldgen.Eras;
import divine.worldgen.ModScope;
import divine.worldgen.Pairs;
import divine.worldgen.Placed;
import divine.worldgen.Rates;
import divine.worldgen.Reach;
import divine.worldgen.Rules;
import divine.worldgen.Searches;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;
import divine.worldgen.SpawnFilter;
import divine.worldgen.StructureSpots;
import divine.worldgen.WorkingFor;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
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
        ResourceKey<Level> dim = Rules.active() || Rates.hasStructureRules() ? Dimensions.of((ChunkGenerator) (Object) this) : null;
        if (dim != null && key.isPresent() && Rules.active() && Rules.blocked(Rules.Kind.STRUCTURE, dim, key.get().location(),
                () -> holder.tags().map(t -> t.location().toString()).toList())) {
            cir.setReturnValue(false);
            return;
        }
        // Rarity by stage (step 6): a structure takes its share of its spots, chosen evenly over its set's grid (or by a
        // fixed draw where there is no grid). A spot it gives up goes to the rest of its set (the game's own loop tries
        // them, as when this one's biome isn't there); the set's spots don't move, so searches still find what old land
        // holds. Decided in Rates.takesSpot, which a restored vanilla structure goes through too (D-079).
        if (!Rates.takesSpot(dim, holder.value(), (ChunkGenerator) (Object) this, registryAccess, randomState, templateManager, seed, chunk, chunkPos))
            cir.setReturnValue(false);
    }

    /**
     * While a structure is tried, this thread carries three notes: which dimension it places a structure for (read
     * where the game doesn't say it), whose pools are read (without the pieces of mods kept out of this dimension), and,
     * in a copy that allows the structure's mod, that the copy answers as the overworld to that mod's code. They are
     * opened and closed around the whole method (C-06): whatever leaves it, another mod's hook cancelling it at its
     * start included, closes them. World generation threads, and the server thread (searches).
     */
    @WrapMethod(method = "tryGenerateStructure")
    private boolean divine$whilePlacing(StructureSet.StructureSelectionEntry entry, StructureManager structureManager, RegistryAccess registryAccess,
                                        RandomState randomState, StructureTemplateManager templateManager, long seed, ChunkAccess chunk,
                                        ChunkPos chunkPos, SectionPos sectionPos, Operation<Boolean> original) {
        ResourceKey<Level> dim = Rules.active() || Rates.hasStructureRules() ? Dimensions.of((ChunkGenerator) (Object) this) : null;
        Optional<ResourceKey<Structure>> key = entry.structure().unwrapKey();
        Pairs.STRUCTURE.start();
        WorkingFor.enter(dim, WorkingFor.Doing.PLACING);
        ModScope.enterLayout(dim);
        ModScope.enterScope(dim, key.isPresent() ? key.get().location().getNamespace() : null);
        try {
            return original.call(entry, structureManager, registryAccess, randomState, templateManager, seed, chunk, chunkPos, sectionPos);
        } finally {
            ModScope.exitScope();
            ModScope.exitLayout();
            WorkingFor.exit();
            Pairs.STRUCTURE.end();
        }
    }

    /**
     * A structure the game's own code placed here: noted in the world's record of what was ever placed in this
     * dimension (Placed, read by searches, D-081), and counted for /divineworldgen rates and the test. World generation
     * threads.
     */
    @Inject(method = "tryGenerateStructure", at = @At("RETURN"))
    private void divine$structurePlaced(StructureSet.StructureSelectionEntry entry, StructureManager structureManager, RegistryAccess registryAccess,
                                        RandomState randomState, StructureTemplateManager templateManager, long seed, ChunkAccess chunk,
                                        ChunkPos chunkPos, SectionPos sectionPos, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()) return;
        ResourceKey<Level> dim = Dimensions.of((ChunkGenerator) (Object) this);
        Placed.note(dim, entry.structure());
        if (Rates.hasStructureRules()) Rates.placedHere(dim, entry.structure().value());
    }

    /**
     * A chunk's ores, plants and structure pieces are placed now: its era is the stages unlocked at this moment, and
     * while snow and ice are laid this thread works for the chunk's dimension (WorkingFor), a note closed whatever
     * leaves the method (C-06). World generation threads.
     */
    @WrapMethod(method = "applyBiomeDecoration")
    private void divine$whileDecorating(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager, Operation<Void> original) {
        ResourceKey<Level> dim = level instanceof WorldGenRegion region ? region.getLevel().dimension() : null;
        if (dim != null) Eras.record(dim, chunk.getPos(), Rules.unlocked());
        Pairs.DECORATION.start();
        WorkingFor.enter(dim, WorkingFor.Doing.DECORATION);
        try {
            original.call(level, chunk, structureManager);
        } finally {
            WorkingFor.exit();
            Pairs.DECORATION.end();
        }
    }

    /**
     * In a copy, a structure placed by a vanilla biome tag uses vanilla's own list for it (CopyTags). Around the game's
     * read of the structure's biomes, so another mod wrapping the same read chains with it (C-17).
     */
    @WrapOperation(method = "tryGenerateStructure", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/Structure;biomes()Lnet/minecraft/core/HolderSet;"))
    private HolderSet<Biome> divine$copyBiomes(Structure structure, Operation<HolderSet<Biome>> original) {
        return CopyTags.structureBiomes(Dimensions.of((ChunkGenerator) (Object) this), structure, original.call(structure));
    }

    /**
     * Which structure types a world can have is decided while this runs (ChunkGeneratorStructureStateMixin): the copy
     * it is decided for is noted on this thread for that long, and the note is closed whatever leaves the method
     * (C-06). The state made is remembered with its dimension. Server thread, while a level is made.
     */
    @WrapMethod(method = "createState")
    private ChunkGeneratorStructureState divine$whileMakingState(HolderLookup<StructureSet> sets, RandomState randomState, long seed,
                                                                 Operation<ChunkGeneratorStructureState> original) {
        ResourceKey<Level> copy = Copies.copyOf((ChunkGenerator) (Object) this);
        ChunkGeneratorStructureState state;
        Pairs.STATE.start();
        CopyTags.enterState(copy);
        try {
            state = original.call(sets, randomState, seed);
        } finally {
            CopyTags.exitState();
            Pairs.STATE.end();
        }
        CopyTags.rememberState(state, copy);
        StructureSpots.stateMade(state, (ChunkGenerator) (Object) this); // which dimension a spot question is about
        return state;
    }

    /**
     * The game's own structure step for a chunk. It applies our structure rules itself, one structure at a time
     * (tryGenerateStructure, above), so the game's spot question steps aside for it; other code asking that question
     * gets our rules' answer (StructureSpots, D-047). The note "the game's step runs on this thread" is closed whatever
     * leaves the method (C-06). World generation threads.
     */
    @WrapMethod(method = "createStructures")
    private void divine$whileGameStep(RegistryAccess registryAccess, ChunkGeneratorStructureState structureState, StructureManager structureManager,
                                      ChunkAccess chunk, StructureTemplateManager templateManager, Operation<Void> original) {
        Pairs.GAME_STEP.start();
        StructureSpots.gameStepStarts();
        try {
            original.call(registryAccess, structureState, structureManager, chunk, templateManager);
        } finally {
            StructureSpots.gameStepEnds();
            Pairs.GAME_STEP.end();
        }
    }

    /**
     * /locate, explorer maps, eyes of ender, dolphins and compass mods all search through here. A structure that can't
     * exist in this dimension right now is left out of the search (Searches, D-081), so the search answers "not found"
     * at once, as the game does for a structure none of whose biomes the dimension can have, instead of walking every
     * spot of its grid. A locked one, too: to answer, Minecraft generates each candidate chunk's structure starts, so a
     * search for it would decide every spot it looks at as "no structure", for good (History Stages leaves locked
     * structures out the same way). Asked afresh at every search: the search after a stage opens finds what it brings, in
     * land not yet decided. (A structure with no biome left in a dimension, by its biome values, is left out by the game
     * itself: it gets no placement there, ListValues.) The server thread for the game's searches, a search mod's own.
     */
    /**
     * The reach of a search (Reach, D-083). Off the server thread, a search for something whose reach the design sets
     * walks as many rings of its grid as that reach asks, in place of the caller's own number (100 for a map or /locate,
     * 50 for a treasure map), and ends after its time, answering "not found" as the game does when it finds nothing.
     * One wrapper around the whole search opens the search's note on its thread and closes it whatever leaves the method
     * (C-06); the time is looked at at each spot the search checks (StructureCheckMixin). A search on the server thread,
     * and one for things the design names no reach for, runs as the game wrote it.
     */
    @WrapMethod(method = "findNearestMapStructure")
    private Pair<BlockPos, Holder<Structure>> divine$withinItsReach(ServerLevel level, HolderSet<Structure> structures, BlockPos from, int rings, boolean skipKnown,
                                                                   Operation<Pair<BlockPos, Holder<Structure>>> original) {
        Reach.Search search = Reach.begin(level, structures, from, rings);
        if (search == null) return original.call(level, structures, from, rings, skipKnown);
        Pairs.SEARCH_REACH.start();
        try {
            return original.call(level, structures, from, search.rings(), skipKnown);
        } catch (Reach.TimeUp up) {
            Reach.timeWasUp(search);
            return null;
        } finally {
            Reach.end(search);
            Pairs.SEARCH_REACH.end();
        }
    }

    @ModifyVariable(method = "findNearestMapStructure", at = @At("HEAD"), argsOnly = true)
    private HolderSet<Structure> divine$leaveOutWhatCantExist(HolderSet<Structure> requested) {
        if (requested == null) return null;
        ResourceKey<Level> dim = Dimensions.of((ChunkGenerator) (Object) this);
        List<Holder<Structure>> kept = new ArrayList<>();
        boolean removed = false;
        for (Holder<Structure> h : requested) {
            if (Searches.leaveOut(dim, h)) removed = true;
            else kept.add(h);
        }
        return removed ? HolderSet.direct(kept) : requested;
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
        if (!Rules.active() && !Rates.hasSpawnRules()) return;
        WeightedRandomList<MobSpawnSettings.SpawnerData> list = cir.getReturnValue();
        Holder<Biome> owner = list == biome.value().getMobSettings().getMobs(category) ? biome : null;
        WeightedRandomList<MobSpawnSettings.SpawnerData> out = SpawnFilter.filtered(list, Dimensions.of((ChunkGenerator) (Object) this), owner, category);
        if (out != list) cir.setReturnValue(out);
    }
}
