package divine.scaling.mixin;

import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * How far a creature's hunting behaviour looks. The game copies the distance into it while the creature is made, before
 * anything can change its stats, so one given `sight` by the design has to be told again (Spawned.look).
 */
@Mixin(NearestAttackableTargetGoal.class)
public interface NearestAttackableTargetGoalAccessor {
    @Accessor("targetConditions")
    TargetingConditions divine$conditions();
}
