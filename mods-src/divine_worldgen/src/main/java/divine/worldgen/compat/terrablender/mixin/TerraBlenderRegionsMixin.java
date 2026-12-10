package divine.worldgen.compat.terrablender.mixin;

import divine.worldgen.compat.terrablender.TerraBlenderCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** While a copy is being set up, TerraBlender's region list holds only the copy's allowed mods' regions (TerraBlenderCompat). */
@Pseudo
@Mixin(targets = "terrablender.api.Regions", remap = false)
public abstract class TerraBlenderRegionsMixin {
    @Inject(method = "get", at = @At("RETURN"), cancellable = true, remap = false, require = 0, expect = 1)
    private static void divine$onlyAllowed(@Coerce Object type, CallbackInfoReturnable<List<Object>> cir) {
        List<Object> filtered = TerraBlenderCompat.filter(cir.getReturnValue());
        if (filtered != null) cir.setReturnValue(filtered);
    }
}
