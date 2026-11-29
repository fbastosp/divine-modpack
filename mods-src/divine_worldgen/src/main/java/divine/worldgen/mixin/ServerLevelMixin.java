package divine.worldgen.mixin;

import divine.worldgen.Copies;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.WorldOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Each overworld copy generates with its own seed. Terrain noise and structure placement read the seed through
 * getSeed() (when the level's chunk map is built), and the structure prediction /locate uses reads it once more,
 * directly, in the level's constructor. Both answer the copy's seed; other dimensions are untouched.
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {
    @Inject(method = "getSeed", at = @At("RETURN"), cancellable = true)
    private void divine$copySeed(CallbackInfoReturnable<Long> cir) {
        long world = cir.getReturnValueJ();
        long own = Copies.seedFor(((ServerLevel) (Object) this).dimension(), world);
        if (own != world) cir.setReturnValue(own);
    }

    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/WorldOptions;seed()J"))
    private long divine$copyStructureCheckSeed(WorldOptions options) {
        return Copies.seedFor(((ServerLevel) (Object) this).dimension(), options.seed());
    }
}
