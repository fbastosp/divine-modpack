package divine.worldgen.compat.chaospersists.mixin;

import divine.worldgen.ModScope;
import divine.worldgen.compat.chaospersists.Generator;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While its generator runs in a copy, Chaos Persists queues chunks to relight by the dimension's name and looks the
 * level up by that name later. Here the name has to be the copy's real one, or the relight would go to the overworld
 * (D-028). (Its relight freezing a stopping world is a bug of its own, fixed in divine_patches: D-046.)
 */
@Pseudo
@Mixin(targets = "com.astryxion.chaospersists.core.ChaosPersists", remap = false)
public abstract class ChaosPersistsRelightMixin {
    @Inject(method = "queueChunkRelight", at = @At("HEAD"), remap = false, require = 0, expect = 1)
    private static void divine$realNameStarts(ServerLevel level, Iterable<Long> chunkKeys, CallbackInfo ci) {
        Generator.RELIGHT_NAME.start();
        ModScope.suspendScope();
        Generator.RELIGHT.count(null, 0);
    }

    @Inject(method = "queueChunkRelight", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private static void divine$realNameEnds(ServerLevel level, Iterable<Long> chunkKeys, CallbackInfo ci) { Generator.RELIGHT_NAME.end(); ModScope.exitScope(); }
}
