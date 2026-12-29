package divine.scaling.mixin;

import net.minecraft.world.entity.raid.Raid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * A raid adds up its raiders' health before they join the world, for its bar. A raider given more health by the design
 * joins after that: the sum has to follow, or the bar stays full until the difference is gone (Spawned.give).
 */
@Mixin(Raid.class)
public interface RaidAccessor {
    @Accessor("totalHealth")
    void divine$totalHealth(float health);
}
