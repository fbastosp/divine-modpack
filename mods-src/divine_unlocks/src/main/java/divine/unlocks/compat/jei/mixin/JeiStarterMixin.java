package divine.unlocks.compat.jei.mixin;

import divine.unlocks.client.ViewerRecipes;
import divine.unlocks.compat.jei.JeiCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * JEI builds everything it knows in one call, and tears it down in another. For the quiet viewer (option D of
 * docs/archive/core-recipe-viewer-options.md) three things happen around them, decided in ViewerRecipes:
 * the build can be held back until the server has sent what it needs; the full recipe list is in place exactly while
 * JEI builds, so only JEI ever sees it; and during our own quiet update JEI is neither torn down nor rebuilt.
 * <p>
 * This is the one place tied to JEI's inner code (its folder, D-050). Checked against JEI 15.20.0.118; any other JEI
 * version has to be checked again (with other names here, nothing is patched and the viewer is kept up to date the
 * usual way). Each part logs the first time it applies (JeiCompat.applied).
 */
@Pseudo
@Mixin(targets = "mezz.jei.library.startup.JeiStarter", remap = false)
public abstract class JeiStarterMixin {
    @Shadow(remap = false) public abstract void start();

    @Inject(method = "start", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$beforeStart(CallbackInfo ci) {
        JeiCompat.applied("start");
        if (!ViewerRecipes.beforeViewerStart(this::start)) ci.cancel();
    }

    @Inject(method = "start", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$afterStart(CallbackInfo ci) { ViewerRecipes.afterViewerStart(); }

    @Inject(method = "stop", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$beforeStop(CallbackInfo ci) {
        JeiCompat.applied("stop");
        if (!ViewerRecipes.beforeViewerStop()) ci.cancel();
    }
}
