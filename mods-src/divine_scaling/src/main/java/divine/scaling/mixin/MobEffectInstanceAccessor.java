package divine.scaling.mixin;

import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How long an effect lasts, in ticks (Deeds.effect): the game's own copy of one keeps everything but gives no way to change this. */
@Mixin(MobEffectInstance.class)
public interface MobEffectInstanceAccessor {
    @Accessor("duration")
    void divine$duration(int ticks);
}
