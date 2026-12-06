package divine.unlocks.mixin;

import divine.unlocks.Villagers;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** D-038: when a villager picks trades (its first offers, or a new level), it remembers the stages open then. */
@Mixin(Villager.class)
public abstract class VillagerMixin {
    @Inject(method = "updateTrades", at = @At("RETURN"))
    private void divine$picked(CallbackInfo ci) {
        Villagers.picked((Villager) (Object) this);
    }
}
