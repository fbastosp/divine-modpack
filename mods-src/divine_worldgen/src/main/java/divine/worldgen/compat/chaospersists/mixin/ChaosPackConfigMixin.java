package divine.worldgen.compat.chaospersists.mixin;

import divine.worldgen.compat.chaospersists.Generator;
import divine.worldgen.compat.chaospersists.Generator.Kind;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Chaos Persists asks its own settings, inside generateOres, whether the overworld's egg ores and its ores may generate
 * (each section of that one method sits behind one of these two checks). While a pass of generateOres is under way and
 * a kind has fewer runs in this chunk than the pass (Generator), the answer is "no" for that kind; otherwise Chaos
 * Persists' own answer stands (never turned into "yes").
 */
@Pseudo
@Mixin(targets = "com.astryxion.chaospersists.config.ChaosPackConfig", remap = false)
public abstract class ChaosPackConfigMixin {
    @Inject(method = "allowOverworldDriedOre", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private static void divine$ores(CallbackInfoReturnable<Boolean> cir) {
        if (Generator.gateOff(Kind.ORES)) cir.setReturnValue(false);
    }

    @Inject(method = "allowOverworldDriedEggs", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private static void divine$eggOres(CallbackInfoReturnable<Boolean> cir) {
        if (Generator.gateOff(Kind.EGG_ORES)) cir.setReturnValue(false);
    }
}
