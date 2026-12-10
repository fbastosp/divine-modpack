package divine.worldgen.mixin;

import divine.worldgen.SpawnFilter;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.WeightedRandomList;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Animals placed with new land: Minecraft picks them straight from the biome's list here, without Forge's
 * potential-spawns event (which covers ordinary spawning). Hand the pick the filtered list instead. Chunks
 * generate on worker threads, so the dimension and biome travel in thread-locals for the duration of the call.
 */
@Mixin(NaturalSpawner.class)
public abstract class NaturalSpawnerMixin {
    @Unique private static final ThreadLocal<ResourceKey<Level>> divine$dimension = new ThreadLocal<>();
    @Unique private static final ThreadLocal<Holder<Biome>> divine$biome = new ThreadLocal<>();

    @Inject(method = "spawnMobsForChunkGeneration", at = @At("HEAD"))
    private static void divine$enter(ServerLevelAccessor level, Holder<Biome> biome, ChunkPos pos, RandomSource random, CallbackInfo ci) {
        divine.worldgen.Pairs.CHUNK_MOBS.start();
        divine$dimension.set(level.getLevel().dimension());
        divine$biome.set(biome);
    }

    @Inject(method = "spawnMobsForChunkGeneration", at = @At("RETURN"))
    private static void divine$exit(ServerLevelAccessor level, Holder<Biome> biome, ChunkPos pos, RandomSource random, CallbackInfo ci) {
        divine.worldgen.Pairs.CHUNK_MOBS.end();
        divine$dimension.remove();
        divine$biome.remove();
    }

    @Redirect(method = "spawnMobsForChunkGeneration", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/MobSpawnSettings;getMobs(Lnet/minecraft/world/entity/MobCategory;)Lnet/minecraft/util/random/WeightedRandomList;"))
    private static WeightedRandomList<MobSpawnSettings.SpawnerData> divine$filtered(MobSpawnSettings settings, MobCategory category) {
        return SpawnFilter.filtered(settings.getMobs(category), divine$dimension.get(), divine$biome.get(), category);
    }
}
