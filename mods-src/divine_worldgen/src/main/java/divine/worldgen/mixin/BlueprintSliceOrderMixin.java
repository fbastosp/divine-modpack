package divine.worldgen.mixin;

import com.mojang.datafixers.util.Pair;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;
import java.util.Comparator;

/**
 * Blueprint (the library behind Atmospheric, Environmental and the other Abnormals biome mods) picks a dimension's
 * biome slice by walking its slices in list order, and builds that list in a hash order that changes every time the
 * game starts. So the same world got a different slice layout after each restart, and new land could meet old land
 * at a seam. The slices are put in a fixed order (by id) as soon as the biome source is made; nothing before that
 * depends on their order.
 */
@Pseudo
@Mixin(targets = "com.teamabnormals.blueprint.common.world.modification.ModdedBiomeSource", remap = false)
public abstract class BlueprintSliceOrderMixin {
    private static volatile boolean divine$logged;

    @Shadow(remap = false) @Final private Pair[] slices;

    @Inject(method = "<init>", at = @At("RETURN"), remap = false, require = 0)
    private void divine$fixedSliceOrder(CallbackInfo ci) {
        Arrays.sort(this.slices, Comparator.comparing(p -> String.valueOf(((Pair<?, ?>) p).getFirst())));
        if (!divine$logged) {
            divine$logged = true;
            com.mojang.logging.LogUtils.getLogger().info("divine_worldgen: Blueprint's biome slices put in a fixed order (by id), so their layout no longer changes between restarts");
        }
    }
}
