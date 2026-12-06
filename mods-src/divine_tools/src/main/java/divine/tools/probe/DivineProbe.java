package divine.tools.probe;

import com.mojang.brigadier.Command;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;

/**
 * Divine Probe: a dev-only mod for the headless test server (never shipped in the pack).
 * {@code /divineprobe dump} exports, as JSON under {@code <server>/divine_probe/}: every entity's stats
 * (registry defaults and as spawned), every item's combat stats, all loot tables, simulated mob drops with a
 * player kill, recipes, and real boss kills with their drops. Driven by tools\balance.ps1.
 */
public final class DivineProbe {
    /** the probe's name: its folder in the game folder and its log lines */
    public static final String NAME = "divine_probe";
    static final Logger LOG = LogUtils.getLogger();
    private static DumpJob job;

    public DivineProbe() {
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("divineprobe")
                .requires(s -> s.hasPermission(4))
                .then(Commands.literal("dump").executes(ctx -> {
                    if (job != null && !job.finished()) {
                        ctx.getSource().sendFailure(Component.literal("divine_probe: a dump is already running"));
                        return 0;
                    }
                    job = new DumpJob(ctx.getSource().getServer());
                    String where = job.outDir().toString();
                    ctx.getSource().sendSuccess(() -> Component.literal("divine_probe: dump started -> " + where), false);
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("status").executes(ctx -> {
                    String line = job == null ? "idle" : job.statusLine();
                    ctx.getSource().sendSuccess(() -> Component.literal(line), false);
                    return Command.SINGLE_SUCCESS;
                })));
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && job != null && !job.finished()) job.tick();
    }

    // LOWEST: see the final drop list after every other mod has changed it (cancelled events never drop)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDrops(LivingDropsEvent event) {
        if (job != null && !job.finished()) job.onDrops(event);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onJoin(EntityJoinLevelEvent event) {
        if (job != null && !job.finished()) job.onJoin(event);
    }

    // LOWEST: the damage after every other mod's adjustments, before armor (arena trials)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onHurt(LivingHurtEvent event) {
        if (job != null && !job.finished()) job.onHurt(event);
    }
}
