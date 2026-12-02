package divine.core;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * Divine Core (D-015): the stage core. Step 1 of docs/proposals/divine-core.md: the world's stage list, saved with
 * the world, sent to clients, and changed by admin commands (op level 2):
 * /divine stage list | unlock NAME | lock NAME | reset.
 * Nothing here shows the player anything (D-031): the commands answer only whoever runs them.
 */
@Mod(DivineCore.MOD_ID)
public final class DivineCore {
    public static final String MOD_ID = "divine_core";
    static final Logger LOG = LogUtils.getLogger();

    public DivineCore() {
        MinecraftForge.EVENT_BUS.register(this);
        StageNetwork.register();
    }

    /** As early as the overworld exists, before a new world's spawn area generates: the stages are read. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLevelLoad(LevelEvent.Load e) {
        if (e.getLevel() instanceof ServerLevel l && l.dimension() == Level.OVERWORLD) Stages.load(l.getServer());
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent e) { Stages.forget(); }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) StageNetwork.sendTo(p);
    }

    @SubscribeEvent
    public void onCommands(RegisterCommandsEvent e) {
        SuggestionProvider<CommandSourceStack> openStages = (c, b) -> SharedSuggestionProvider.suggest(Stages.open(), b);
        e.getDispatcher().register(Commands.literal("divine").requires(s -> s.hasPermission(2))
                .then(Commands.literal("stage")
                        .then(Commands.literal("list").executes(c -> say(c, "open stages: " + shown())))
                        .then(Commands.literal("unlock").then(Commands.argument("name", StringArgumentType.word()).executes(c -> stage(c, true))))
                        .then(Commands.literal("lock").then(Commands.argument("name", StringArgumentType.word()).suggests(openStages).executes(c -> stage(c, false))))
                        .then(Commands.literal("reset").executes(c -> {
                            int n = Stages.reset(c.getSource().getServer());
                            return say(c, n == 0 ? "no stage was open" : "closed " + n + " stage(s)");
                        }))));
    }

    private static String shown() { return Stages.open().isEmpty() ? "none" : String.join(", ", Stages.open()); }

    private static int stage(CommandContext<CommandSourceStack> c, boolean open) {
        String name = StringArgumentType.getString(c, "name");
        if (!Stages.validName(name)) {
            c.getSource().sendFailure(Component.literal("divine: a stage name is lower-case letters, digits and underscores"));
            return 0;
        }
        boolean changed = Stages.set(c.getSource().getServer(), name, open);
        return say(c, (open ? "opened " : "closed ") + name + (changed ? "" : " (no change)") + "; open now: " + shown());
    }

    private static int say(CommandContext<CommandSourceStack> c, String msg) {
        c.getSource().sendSuccess(() -> Component.literal("divine: " + msg), false);
        return 1;
    }
}
