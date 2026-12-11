package divine.worldgen.compat.terrablender.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import divine.worldgen.compat.terrablender.TerraBlenderCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A region's weight in TerraBlender's draw of cells: while a dimension is being set up, the world's record of its biome
 * values answers (biome rates, D-058, D-059), so each mod's share is the design's, per dimension, and stays what it was
 * when the world was made. Outside a set-up the region's own weight is returned untouched. The value is adjusted, not
 * replaced: another mod's hook here chains (D-052). Server thread, while the levels are made. Checked against
 * TerraBlender 3.0.1.10.
 */
@Pseudo
@Mixin(targets = "terrablender.api.Region", remap = false)
public abstract class TerraBlenderRegionWeightMixin {
    @ModifyReturnValue(method = "getWeight", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private int divine$recordedWeight(int pack) {
        return TerraBlenderCompat.weight(this, pack);
    }
}
