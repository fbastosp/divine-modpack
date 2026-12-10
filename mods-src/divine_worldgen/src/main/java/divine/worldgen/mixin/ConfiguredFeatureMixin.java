package divine.worldgen.mixin;

import divine.worldgen.Rules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Features: ores, trees, plants and mod decorations (including MCreator mods that build structures as features)
 * all go through ConfiguredFeature.place. Only world generation is gated (a WorldGenRegion): saplings, bonemeal
 * and mod code placing features at runtime are left alone. Inline sub-features have no id and follow their parent.
 */
@Mixin(ConfiguredFeature.class)
public abstract class ConfiguredFeatureMixin {
    @Unique private ResourceLocation divine$id;
    @Unique private boolean divine$resolved;

    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void divine$gateFeature(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim = null;
        if (Rules.active() && level instanceof WorldGenRegion region) {
        if (!divine$resolved) { // features are registry singletons: resolve the id once
            divine$id = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getKey((ConfiguredFeature<?, ?>) (Object) this);
            if (divine$id == null) divine$id = divine.worldgen.Shadows.idOf(this); // a copy's own version of a feature
            divine$resolved = true;
        }
            dim = region.getLevel().dimension();
            if (divine$id != null && Rules.blocked(Rules.Kind.FEATURE, dim, divine$id, List::of)) {
                cir.setReturnValue(false);
                return;
            }
        }
        divine.worldgen.Pairs.FEATURE.start();
        // while a mod's feature runs in a copy that allows the mod, the copy answers as the overworld to that mod's code
        divine.worldgen.ModScope.enterScope(dim, divine$id == null ? null : divine$id.getNamespace());
    }

    @Inject(method = "place", at = @At("RETURN"))
    private void divine$featureDone(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        divine.worldgen.Pairs.FEATURE.end();
        divine.worldgen.ModScope.exitScope();
    }
}
