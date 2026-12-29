package divine.scaling.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.scaling.Turn;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Notes whose turn it is (Turn): around the turn of everything that ticks in a world, and of what rides it. The busiest
 * place this mod touches, every thing 20 times a second: one field written and put back. Server thread.
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {
    @WrapMethod(method = "tickNonPassenger")
    private void divine$turn(Entity entity, Operation<Void> original) {
        Entity before = Turn.begins(entity);
        try { original.call(entity); } finally { Turn.ends(before); }
    }

    @WrapMethod(method = "tickPassenger")
    private void divine$ridersTurn(Entity mount, Entity rider, Operation<Void> original) {
        Entity before = Turn.begins(rider);
        try { original.call(mount, rider); } finally { Turn.ends(before); }
    }
}
