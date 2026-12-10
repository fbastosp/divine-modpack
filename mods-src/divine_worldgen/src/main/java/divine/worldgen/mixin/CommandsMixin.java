package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.brigadier.ParseResults;
import divine.worldgen.ModScope;
import divine.worldgen.Pairs;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;

/** What a command places or summons is its sender's doing, not a mod's (ModScope's keep-out). */
@Mixin(Commands.class)
public abstract class CommandsMixin {
    /** Around the whole command, so "by hand" ends whatever leaves the method (C-06). Server thread. */
    @WrapMethod(method = "performCommand")
    private int divine$byHand(ParseResults<CommandSourceStack> parse, String command, Operation<Integer> original) {
        Pairs.COMMAND.start();
        ModScope.enterByHand();
        try {
            return original.call(parse, command);
        } finally {
            ModScope.exitByHand();
            Pairs.COMMAND.end();
        }
    }
}
