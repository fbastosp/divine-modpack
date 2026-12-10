package divine.worldgen.compat.chaospersists.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.worldgen.ModScope;
import divine.worldgen.compat.chaospersists.Generator;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * While its generator runs in a copy, Chaos Persists queues chunks to relight by the dimension's name and looks the
 * level up by that name later. Here the name has to be the copy's real one, or the relight would go to the overworld
 * (D-028). (Its relight freezing a stopping world is a bug of its own, fixed in divine_patches: D-046.)
 */
@Pseudo
@Mixin(targets = "com.astryxion.chaospersists.core.ChaosPersists", remap = false)
public abstract class ChaosPersistsRelightMixin {
    /**
     * Around the whole of queueChunkRelight (Chaos Persists 0.9.2): the stretch with the real name ends whatever leaves
     * the method (C-06). The thread its generator runs on.
     */
    @WrapMethod(method = "queueChunkRelight", remap = false, require = 0, expect = 1)
    private static void divine$withRealName(ServerLevel level, Iterable<Long> chunkKeys, Operation<Void> original) {
        Generator.RELIGHT_NAME.start();
        ModScope.suspendScope();
        Generator.RELIGHT.count(null, 0);
        try {
            original.call(level, chunkKeys);
        } finally {
            ModScope.exitScope();
            Generator.RELIGHT_NAME.end();
        }
    }
}
