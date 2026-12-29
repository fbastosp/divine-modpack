package divine.unlocks.mixin;

import net.minecraft.advancements.AdvancementRewards;
import net.minecraft.commands.CommandFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The function an advancement runs when it is earned (Functions.waits); the game keeps it to itself. */
@Mixin(AdvancementRewards.class)
public interface AdvancementRewardsAccessor {
    @Accessor("function")
    CommandFunction.CacheableFunction divine$function();
}
