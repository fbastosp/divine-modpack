package divine.scaling.mixin;

import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The distance a hunting behaviour means to look, by its own rule (some answer less than the creature's stat). For Spawned.look. */
@Mixin(TargetGoal.class)
public interface TargetGoalInvoker {
    @Invoker("getFollowDistance")
    double divine$followDistance();
}
