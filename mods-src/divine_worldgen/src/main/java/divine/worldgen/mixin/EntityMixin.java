package divine.worldgen.mixin;

import divine.worldgen.ModScope;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A creature arriving through a portal was brought, not spawned by a mod (ModScope's keep-out). */
@Mixin(Entity.class)
public abstract class EntityMixin {
    @Inject(method = "changeDimension(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraftforge/common/util/ITeleporter;)Lnet/minecraft/world/entity/Entity;", at = @At("HEAD"), remap = false)
    private void divine$tripStarts(CallbackInfoReturnable<Entity> cir) { ModScope.enterByHand(); }

    @Inject(method = "changeDimension(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraftforge/common/util/ITeleporter;)Lnet/minecraft/world/entity/Entity;", at = @At("RETURN"), remap = false)
    private void divine$tripEnds(CallbackInfoReturnable<Entity> cir) { ModScope.exitByHand(); }
}
