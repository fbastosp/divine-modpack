package divine.scaling.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.scaling.Deeds;
import divine.scaling.Turn;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * A creature about to be set on fire burns as long as the number of whoever does it makes it, or not at all (Deeds.fire). And what a
 * creature does to whoever it carries is its own doing (Turn.carries). Both sides call these; only the server's count.
 */
@Mixin(Entity.class)
public abstract class EntityMixin {
    @WrapMethod(method = "setSecondsOnFire")
    private void divine$burning(int seconds, Operation<Void> original) {
        int now = Deeds.fire((Entity) (Object) this, seconds);
        if (now > 0 || seconds <= 0) original.call(now);
    }

    @WrapMethod(method = "positionRider(Lnet/minecraft/world/entity/Entity;)V")
    private void divine$carries(Entity rider, Operation<Void> original) { Turn.carries((Entity) (Object) this, rider, original); }
}
