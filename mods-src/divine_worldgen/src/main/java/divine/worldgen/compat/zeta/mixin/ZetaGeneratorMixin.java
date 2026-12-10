package divine.worldgen.compat.zeta.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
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

    /**
     * Around the whole question: kept out, the answer is no; otherwise the scope is closed whatever leaves the method
     * (C-06). World generation threads.
     */
    @WrapMethod(method = "canGenerate", remap = false, require = 0, expect = 1)
    private boolean divine$whileAsked(ServerLevelAccessor world, Operation<Boolean> original) {
        if (!divine$enter(world.getLevel(), 0)) return false;
        try {
            return original.call(world);
        } finally {
            ModScope.exitScope();
            ZetaCompat.ASKED.end();
        }
    }

    /** Around the whole run: kept out, nothing runs (the seed moves on as if it had); otherwise as above. World generation threads. */
    @WrapMethod(method = "generate", remap = false, require = 0, expect = 1)
    private int divine$whileGenerating(int seedIncrement, long seed, GenerationStep.Decoration stage, WorldGenRegion region, ChunkGenerator generator,
                                       WorldgenRandom random, BlockPos pos, Operation<Integer> original) {
        if (!divine$enter(region.getLevel(), 1)) return seedIncrement + 1;
        try {
            return original.call(seedIncrement, seed, stage, region, generator, random, pos);
        } finally {
            ModScope.exitScope();
            ZetaCompat.RAN.end();
        }
    }
}
