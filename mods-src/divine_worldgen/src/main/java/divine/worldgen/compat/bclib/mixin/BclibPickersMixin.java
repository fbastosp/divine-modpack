package divine.worldgen.compat.bclib.mixin;

import divine.worldgen.compat.bclib.BclibCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * BCLib rebuilds a map's pickers (the weighted draw each of its cells takes a biome from) whenever its biome list
 * changes, from each biome's chance as the mod's code set it. Right after, each chance is set to this world's
 * (BclibCompat.rebuilt: biome rates, D-058, D-059). A hook at the end of its own method: nothing of BCLib's is
 * replaced, and another mod's hook there chains (D-052). Whichever thread rebuilds (the server's, while the levels
 * load or the data reloads). Checked against BCLib 3.0.14 (BCLBiomeSource.onFinishBiomeRebuild).
 */
@Pseudo
@Mixin(targets = "org.betterx.bclib.api.v2.generator.BCLBiomeSource", remap = false)
public abstract class BclibPickersMixin {
    /** Just before the list is made: the biomes only a copy's other mods know of (D-112). */
    @Inject(method = "rebuildBiomes", at = @At("HEAD"), remap = false, require = 0, expect = 1)
    private void divine$otherModsBiomes(boolean force, CallbackInfo ci) { BclibCompat.beforeListing(); }

    @Inject(method = "onFinishBiomeRebuild", at = @At("TAIL"), remap = false, require = 0, expect = 1)
    private void divine$worldChances(Map<?, ?> pickers, CallbackInfo ci) {
        BclibCompat.rebuilt(this, pickers);
    }
}
