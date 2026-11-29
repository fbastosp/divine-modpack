package divine.worldgen.mixin;

import divine.worldgen.Dimensions;
import divine.worldgen.Rules;
import divine.worldgen.SpawnFilter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.random.WeightedRandomList;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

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
        if (!Rules.active()) return;
        Holder<Structure> holder = entry.structure();
        Optional<ResourceKey<Structure>> key = holder.unwrapKey();
        if (key.isEmpty()) return;
        if (Rules.blocked(Rules.Kind.STRUCTURE, Dimensions.of((ChunkGenerator) (Object) this), key.get().location(),
                () -> holder.tags().map(t -> t.location().toString()).toList())) {
            cir.setReturnValue(false);
        }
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
        if (!Rules.active()) return;
        WeightedRandomList<MobSpawnSettings.SpawnerData> list = cir.getReturnValue();
        Holder<Biome> owner = list == biome.value().getMobSettings().getMobs(category) ? biome : null;
        WeightedRandomList<MobSpawnSettings.SpawnerData> out = SpawnFilter.filtered(list, Dimensions.of((ChunkGenerator) (Object) this), owner, category);
        if (out != list) cir.setReturnValue(out);
    }
}
