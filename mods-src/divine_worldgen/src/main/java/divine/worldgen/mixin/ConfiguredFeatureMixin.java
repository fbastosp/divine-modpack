package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.worldgen.ModScope;
import divine.worldgen.Pairs;
import divine.worldgen.Rules;
import divine.worldgen.Shadows;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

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

    /**
     * Around the whole of place (C-06): a feature the rules keep out of this dimension isn't placed at all; any other
     * runs inside a scope, so that in a copy that allows its mod the copy answers as the overworld to that mod's code,
     * and the scope is closed whatever leaves the method. One wrapper where a start hook and an end hook used to be:
     * an end skipped by another mod's hook left the scope open on its thread for good. World generation threads (and
     * the server thread for features placed during play, which pass straight through). It allocates the call's
     * arguments once per feature placed (MixinExtras' Operation), against microseconds for the placement itself.
     */
    @WrapMethod(method = "place")
    private boolean divine$gateAndScope(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos, Operation<Boolean> original) {
        ResourceKey<Level> dim = null;
        if (Rules.active() && level instanceof WorldGenRegion region) {
            if (!divine$resolved) { // features are registry singletons: resolve the id once
                divine$id = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getKey((ConfiguredFeature<?, ?>) (Object) this);
                if (divine$id == null) divine$id = Shadows.idOf(this); // a copy's own version of a feature
                divine$resolved = true;
            }
            dim = region.getLevel().dimension();
            if (divine$id != null && Rules.blocked(Rules.Kind.FEATURE, dim, divine$id, List::of)) return false;
        }
        Pairs.FEATURE.start();
        ModScope.enterScope(dim, divine$id == null ? null : divine$id.getNamespace());
        try {
            return original.call(level, generator, random, pos);
        } finally {
            ModScope.exitScope();
            Pairs.FEATURE.end();
        }
    }
}
