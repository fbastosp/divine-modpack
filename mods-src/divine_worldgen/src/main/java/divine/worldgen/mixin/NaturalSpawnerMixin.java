package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import divine.worldgen.SpawnFilter;
import net.minecraft.core.Holder;
import net.minecraft.util.random.WeightedRandomList;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Animals placed with new land: Minecraft picks them straight from the biome's list here, without Forge's
 * potential-spawns event (which covers ordinary spawning). The pick is handed the filtered list instead.
 */
@Mixin(NaturalSpawner.class)
public abstract class NaturalSpawnerMixin {
    /**
     * The list the method asks the biome for, filtered for the dimension and biome the method was called with (its own
     * arguments: nothing is kept on the thread, C-06). It wraps the call, so another mod doing the same chains with it
     * (C-17). World generation threads.
     */
    @WrapOperation(method = "spawnMobsForChunkGeneration", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/biome/MobSpawnSettings;getMobs(Lnet/minecraft/world/entity/MobCategory;)Lnet/minecraft/util/random/WeightedRandomList;"))
    private static WeightedRandomList<MobSpawnSettings.SpawnerData> divine$filtered(MobSpawnSettings settings, MobCategory category,
            Operation<WeightedRandomList<MobSpawnSettings.SpawnerData>> original,
            @Local(argsOnly = true) ServerLevelAccessor level, @Local(argsOnly = true) Holder<Biome> biome) {
        return SpawnFilter.filtered(original.call(settings, category), level.getLevel().dimension(), biome, category);
    }
}
