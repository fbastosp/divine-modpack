package divine.unlocks.mixin;

import net.minecraft.commands.CommandFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The commands of a function, set again in the game's own object when the stages change (Functions): none while its stage
 * is closed. The object stays the one everybody holds (the game's list of what runs on every tick, the advancements that
 * run it). Server thread.
 */
@Mixin(CommandFunction.class)
public interface CommandFunctionAccessor {
    @Mutable @Accessor("entries")
    void divine$setEntries(CommandFunction.Entry[] entries);
}
