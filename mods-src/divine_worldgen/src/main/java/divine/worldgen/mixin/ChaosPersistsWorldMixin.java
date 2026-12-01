package divine.worldgen.mixin;

import divine.worldgen.ModScope;
import divine.worldgen.Rules;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Random;

/**
 * Chaos Persists generates the old OreSpawn way (D-028): after a chunk loads, its own code places its ores, nests,
 * dungeons and crops, and that code only knows the overworld by name. This is the one place it all goes through.
 * Where the rules keep Chaos Persists out (a dimension that leaves it out, or a stage lock), the generator doesn't
 * run at all, so not even the vanilla blocks it places appear. In a copy that allows it, the copy answers "the
 * overworld" to Chaos Persists' code for as long as the generator runs (ModScope), so it generates there as it does
 * in the overworld.
 */
@Pseudo
@Mixin(targets = "com.astryxion.chaospersists.core.ChaosWorld", remap = false)
public abstract class ChaosPersistsWorldMixin {

    @Inject(method = "generate", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void divine$generatorStarts(Random random, int chunkX, int chunkZ, Level level, LevelChunk chunk, Object chunkGenerator, Object chunkProvider, CallbackInfo ci) {
        ResourceKey<Level> dim = level.dimension(); // the real one: no scope is open yet
        if (!level.isClientSide() && Rules.active() && Rules.blocked(Rules.Kind.FEATURE, dim, new ResourceLocation("chaospersists", "world_generator"), List::of, false)) {
            ci.cancel();
            return;
        }
        ModScope.enterScope(dim, "chaospersists");
    }

    @Inject(method = "generate", at = @At("RETURN"), remap = false, require = 0)
    private void divine$generatorEnds(Random random, int chunkX, int chunkZ, Level level, LevelChunk chunk, Object chunkGenerator, Object chunkProvider, CallbackInfo ci) {
        ModScope.exitScope();
    }
}
