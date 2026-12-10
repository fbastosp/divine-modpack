package divine.worldgen.compat.zeta.mixin;

import divine.worldgen.Copies;
import divine.worldgen.ModScope;
import divine.worldgen.Rules;
import divine.worldgen.compat.zeta.ZetaCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Zeta's generators (D-029): each belongs to the mod whose jar holds its class. Where the rules keep that mod out (a
 * dimension leaving it out, a stage lock), its generators don't run, including the vanilla blocks they place. In a copy
 * that allows the mod, the copy answers "the overworld" while its generator is asked and runs, so Zeta's per-dimension
 * setting ("overworld only") lets it through. Counted in ZetaCompat.GENERATORS (E-08).
 */
@Pseudo
@Mixin(targets = "org.violetmoon.zeta.world.generator.Generator", remap = false)
public abstract class ZetaGeneratorMixin {

    /** False when the rules keep this generator's mod out; otherwise a scope is open and must be closed. */
    @Unique
    private boolean divine$enter(Level level, int what) {
        ResourceKey<Level> dim = level.dimension(); // the real one: no scope of this mod is open yet
        String mod = ModScope.modOfClass(getClass());
        boolean server = !level.isClientSide();
        if (mod != null && server && Rules.active()
                && Rules.blocked(Rules.Kind.FEATURE, dim, new ResourceLocation(mod, "zeta_generator"), List::of, false)) {
            ZetaCompat.GENERATORS.count(dim, 2);
            return false;
        }
        if (server) {
            ZetaCompat.GENERATORS.count(dim, what);
            if (what == 1 && Copies.isCopy(dim)) ZetaCompat.GENERATORS.count(dim, 3);
        }
        (what == 0 ? ZetaCompat.ASKED : ZetaCompat.RAN).start();
        ModScope.enterScope(dim, mod);
        return true;
    }

    @Inject(method = "canGenerate", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$askStarts(ServerLevelAccessor world, CallbackInfoReturnable<Boolean> cir) {
        if (!divine$enter(world.getLevel(), 0)) cir.setReturnValue(false);
    }

    @Inject(method = "canGenerate", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$askEnds(ServerLevelAccessor world, CallbackInfoReturnable<Boolean> cir) { ZetaCompat.ASKED.end(); ModScope.exitScope(); }

    @Inject(method = "generate", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$generatorStarts(int seedIncrement, long seed, GenerationStep.Decoration stage, WorldGenRegion region, ChunkGenerator generator,
                                        WorldgenRandom random, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        if (!divine$enter(region.getLevel(), 1)) cir.setReturnValue(seedIncrement + 1);
    }

    @Inject(method = "generate", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$generatorEnds(int seedIncrement, long seed, GenerationStep.Decoration stage, WorldGenRegion region, ChunkGenerator generator,
                                      WorldgenRandom random, BlockPos pos, CallbackInfoReturnable<Integer> cir) { ZetaCompat.RAN.end(); ModScope.exitScope(); }
}
