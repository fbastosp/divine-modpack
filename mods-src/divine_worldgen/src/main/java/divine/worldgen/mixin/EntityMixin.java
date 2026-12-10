package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.worldgen.ModScope;
import divine.worldgen.Pairs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.util.ITeleporter;
import org.spongepowered.asm.mixin.Mixin;

/** A creature arriving through a portal was brought, not spawned by a mod (ModScope's keep-out). */
@Mixin(Entity.class)
public abstract class EntityMixin {
    /** Around the whole trip, so "by hand" ends whatever leaves the method (C-06). Forge's own method: not renamed. Server thread. */
    @WrapMethod(method = "changeDimension(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraftforge/common/util/ITeleporter;)Lnet/minecraft/world/entity/Entity;", remap = false)
    private Entity divine$byHand(ServerLevel destination, ITeleporter teleporter, Operation<Entity> original) {
        Pairs.TRIP.start();
        ModScope.enterByHand();
        try {
            return original.call(destination, teleporter);
        } finally {
            ModScope.exitByHand();
            Pairs.TRIP.end();
        }
    }
}
