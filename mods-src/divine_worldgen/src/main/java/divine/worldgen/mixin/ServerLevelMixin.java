package divine.worldgen.mixin;

import divine.worldgen.Copies;
import divine.worldgen.Rules;
import divine.worldgen.SpawnFilter;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.WorldOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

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

    /** While a level ticks (weather, freezing, mobs), this thread works for its dimension (WorkingFor). */
    @Inject(method = "tick", at = @At("HEAD"))
    private void divine$tickStarts(java.util.function.BooleanSupplier hasTime, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        divine.worldgen.Pairs.LEVEL_TICK.start();
        divine.worldgen.WorkingFor.enter(((ServerLevel) (Object) this).dimension(), divine.worldgen.WorkingFor.Doing.TICK);
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void divine$tickEnds(java.util.function.BooleanSupplier hasTime, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        divine.worldgen.Pairs.LEVEL_TICK.end();
        divine.worldgen.WorkingFor.exit();
    }

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/WorldOptions;seed()J"))
    private long divine$copyStructureCheckSeed(WorldOptions options) {
        return Copies.seedFor(((ServerLevel) (Object) this).dimension(), options.seed());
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
}
