package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.worldgen.BiomeShare;
import divine.worldgen.Copies;
import divine.worldgen.Pairs;
import divine.worldgen.Rules;
import divine.worldgen.SpawnFilter;
import divine.worldgen.WorkingFor;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/**
 * Each overworld copy generates with its own seed. Terrain noise and structure placement read the seed through
 * getSeed() (when the level's chunk map is built), and the structure prediction /locate uses reads it once more,
 * directly, in the level's constructor. Both answer the copy's seed; other dimensions are untouched.
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {
    @Inject(method = "getSeed", at = @At("RETURN"), cancellable = true)
    private void divine$copySeed(CallbackInfoReturnable<Long> cir) {
        long world = cir.getReturnValueJ();
        long own = Copies.seedFor(((ServerLevel) (Object) this).dimension(), world);
        if (own != world) cir.setReturnValue(own);
    }

    /**
     * While a level ticks (weather, freezing, mobs), this thread works for its dimension (WorkingFor): around the whole
     * tick, so the note is closed whatever leaves the method (C-06). Server thread.
     */
    @WrapMethod(method = "tick")
    private void divine$whileTicking(BooleanSupplier hasTime, Operation<Void> original) {
        Pairs.LEVEL_TICK.start();
        WorkingFor.enter(((ServerLevel) (Object) this).dimension(), WorkingFor.Doing.TICK);
        try {
            original.call(hasTime);
        } finally {
            WorkingFor.exit();
            Pairs.LEVEL_TICK.end();
        }
    }

    /** The seed the constructor read, adjusted for a copy: another mod adjusting the same read chains with this (C-17). */
    @ModifyExpressionValue(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/WorldOptions;seed()J"))
    private long divine$copyStructureCheckSeed(long seed) {
        return Copies.seedFor(((ServerLevel) (Object) this).dimension(), seed);
    }

    /**
     * The entities a freshly generated chunk brings into the world: its animals, the mobs its structures spawned, and
     * whatever a structure's saved pieces hold (Illager Invasion's rewritten mansion rooms carry its illagers). A
     * locked or not-allowed mod's entities are left out here, whichever way they were placed.
     */
    @ModifyVariable(method = "addWorldGenChunkEntities", at = @At("HEAD"), argsOnly = true)
    private Stream<Entity> divine$generatedEntities(Stream<Entity> entities) {
        if (!Rules.active()) return entities;
        ResourceKey<Level> dim = ((ServerLevel) (Object) this).dimension();
        return entities.filter(e -> !SpawnFilter.blocked(e.getType(), dim, true));
    }

    /**
     * The biome of a place whose chunk isn't made yet is asked of the dimension's map: the answer the land will be made
     * from, by the dimension's biome shares (BiomeShare, D-060). A wrap of the one call; another mod's chains (C-17).
     */
    @WrapOperation(method = "getUncachedNoiseBiome",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/BiomeSource;getNoiseBiome(IIILnet/minecraft/world/level/biome/Climate$Sampler;)Lnet/minecraft/core/Holder;"))
    private Holder<Biome> divine$shares(BiomeSource map, int x, int y, int z, Climate.Sampler sampler, Operation<Holder<Biome>> original) {
        return BiomeShare.adjust(map, original.call(map, x, y, z, sampler), x, y, z, sampler);
    }
}
