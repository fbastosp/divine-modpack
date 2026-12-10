package divine.stage;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.AdvancementEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * Divine Stage (D-015, D-040): the stages, docs/systems/stage.md. The world's open stages, saved with the world and
 * sent to clients; what opens each stage (hidden advancements written from config/divine_stage.json, which
 * tools\progression.ps1 generates from the design file); what belongs to each stage (Content). It changes nothing in
 * the game itself: the mods that follow it ask it (Stages, Content) and are told when something changes, in order
 * (Stages.beforeTelling, Stages.onChange, Stages.onDatapackReload, StageNetwork.addPart).
 * Admin commands (op level 2): /divine stage list | sides | info NAME | unlock NAME | fire NAME | lock NAME | reset |
 * simulate kill MOB, and /divine reload. Nothing here shows the player anything (D-031): the commands answer only
 * whoever runs them.
 */
@Mod(DivineStage.MOD_ID)
public final class DivineStage {
    public static final String MOD_ID = "divine_stage";
    public static final Logger LOG = LogUtils.getLogger();

    public DivineStage() {
        MinecraftForge.EVENT_BUS.register(this);
        StageNetwork.register();
        // the stage triggers' datapack, offered whenever the server builds its datapack list (the config is read then)
        FMLJavaModLoadingContext.get().getModEventBus().addListener((AddPackFindersEvent e) -> {
            if (e.getPackType() == PackType.SERVER_DATA) e.addRepositorySource(StageConfig.packSource());
        });
    }

    /** As early as the overworld exists, before a new world's spawn area generates: the stages are read. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLevelLoad(LevelEvent.Load e) {
        if (e.getLevel() instanceof ServerLevel l && l.dimension() == Level.OVERWORLD) Stages.load(l.getServer());
    }

    /**
     * A datapack reload (/reload) gives the game new tags: what a rule on a tag covers may have changed. The game
     * sends the new data to the players right after this event; the followers rebuild what depends on it in between.
     * (At server start the stages aren't read yet; the followers catch up when they are.)
     */
    @SubscribeEvent
    public void onTagsUpdated(net.minecraftforge.event.TagsUpdatedEvent e) {
        if (e.getUpdateCause() != net.minecraftforge.event.TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
            if (e.shouldUpdateStaticData()) Content.tagsChanged(false); // a player on a server: the tags it sent
            return;
        }
        Content.tagsChanged(true);
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server != null && Stages.loaded(server)) Stages.datapackReloaded(server);
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent e) { Stages.forget(); }

    /**
     * The game's own data (recipes, tags) just went out to a player (joining) or to everyone (a datapack reload): the
     * stages and rules follow it, with the followers' parts.
     */
    @SubscribeEvent
    public void onDatapackSync(net.minecraftforge.event.OnDatapackSyncEvent e) {
        if (e.getPlayer() != null) StageNetwork.sendTo(e.getPlayer(), true);
        else StageNetwork.sendToAll(e.getPlayerList().getServer(), true);
    }

    /** Any player earning a stage's hidden advancement fires that stage for the whole world. */
    @SubscribeEvent
    public void onAdvancement(AdvancementEvent.AdvancementEarnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) Triggers.earned(p, e.getAdvancement().getId());
    }

    @SubscribeEvent
    public void onCommands(RegisterCommandsEvent e) {
        SuggestionProvider<CommandSourceStack> openStages = (c, b) -> SharedSuggestionProvider.suggest(Stages.open(), b);
        SuggestionProvider<CommandSourceStack> designed = (c, b) -> SharedSuggestionProvider.suggest(StageConfig.stages().keySet(), b);
        // divine_unlocks adds its own commands under /divine (recipes, loot, trades, nets, why)
        e.getDispatcher().register(Commands.literal("divine").requires(s -> s.hasPermission(2))
                .then(Commands.literal("reload").executes(c -> {
                    String summary = StageConfig.load();
                    StageConfig.writePack();
                    Stages.tell(new Stages.Change(Stages.open(), "/divine reload"), true);
                    return say(c, "design: " + summary + ". Changed triggers need /reload to take effect");
                }))
                .then(Commands.literal("stage")
                        .then(Commands.literal("sides").executes(c -> say(c, Content.sides())))
                        .then(Commands.literal("list").executes(c -> say(c, "open stages: " + shown()
                                + (Stages.order().size() > 1 ? " (in the order they opened: " + String.join(", ", Stages.order()) + ")" : ""))))
                        .then(Commands.literal("info").then(Commands.argument("name", StringArgumentType.word()).suggests(designed).executes(DivineStage::info)))
                        .then(Commands.literal("unlock").then(Commands.argument("name", StringArgumentType.word()).suggests(designed).executes(c -> stage(c, true))))
                        .then(Commands.literal("fire").then(Commands.argument("name", StringArgumentType.word()).suggests(designed).executes(c -> {
                            String name = name(c);
                            return name == null ? 0 : say(c, name + ": " + Triggers.fired(c.getSource().getServer(), name) + "; open now: " + shown());
                        })))
                        .then(Commands.literal("lock").then(Commands.argument("name", StringArgumentType.word()).suggests(openStages).executes(c -> stage(c, false))))
                        .then(Commands.literal("reset").executes(c -> {
                            int n = Stages.reset(c.getSource().getServer());
                            return say(c, n == 0 ? "no stage was open" : "closed " + n + " stage(s)");
                        }))
                        .then(Commands.literal("simulate").then(Commands.literal("kill")
                                .then(Commands.argument("mob", ResourceArgument.resource(e.getBuildContext(), Registries.ENTITY_TYPE)).executes(c -> {
                                    EntityType<?> type = ResourceArgument.getEntityType(c, "mob").value();
                                    return say(c, "as if a player killed " + EntityType.getKey(type) + ": " + Triggers.simulateKill(c.getSource().getLevel(), type)
                                            + "; open now: " + shown());
                                }))))));
    }

    private static String shown() { return Stages.open().isEmpty() ? "none" : String.join(", ", Stages.open()); }

    /** The stage name argument, or null after telling why it can't be one. */
    private static String name(CommandContext<CommandSourceStack> c) {
        String name = StringArgumentType.getString(c, "name");
        if (Stages.validName(name)) return name;
        c.getSource().sendFailure(Component.literal("divine: a stage name is lower-case letters, digits and underscores"));
        return null;
    }

    private static int stage(CommandContext<CommandSourceStack> c, boolean open) {
        String name = name(c);
        if (name == null) return 0;
        boolean changed = Stages.set(c.getSource().getServer(), name, open);
        return say(c, (open ? "opened " : "closed ") + name + (changed ? "" : " (no change)") + "; open now: " + shown());
    }

    /** Everything about one stage: open or not, what it waits for, and whether its trigger is loaded. */
    private static int info(CommandContext<CommandSourceStack> c) {
        String name = name(c);
        if (name == null) return 0;
        MinecraftServer server = c.getSource().getServer();
        StageConfig.Stage s = StageConfig.get(name);
        List<String> parts = new ArrayList<>();
        parts.add(Stages.isOpen(name) ? "open" : "closed");
        if (s == null) parts.add("not in the design (a command can still open it)");
        else {
            if (!s.requires().isEmpty()) {
                List<String> missing = Triggers.missing(name);
                parts.add("requires " + String.join(", ", s.requires()) + (missing.isEmpty() ? " (all open)" : " (still closed: " + String.join(", ", missing) + ")"));
            }
            if (s.criteria() == null && s.advancements().isEmpty()) parts.add("no trigger: only a command opens it");
            if (s.criteria() != null) {
                boolean loaded = server.getAdvancements().getAdvancement(StageConfig.trigger(name)) != null;
                parts.add("trigger: " + s.criteria().getAsJsonObject("criteria").keySet() + (loaded ? " (loaded)" : " (NOT loaded: see the log, or run /reload)"));
            }
            for (var adv : s.advancements())
                parts.add("also fired by " + adv + (server.getAdvancements().getAdvancement(adv) != null ? "" : " (NOT found)"));
            if (!s.commands().isEmpty()) parts.add(s.commands().size() + " command(s) when it opens");
        }
        if (!Stages.isOpen(name) && Stages.data(server).fired.contains(name)) parts.add("its trigger has fired; waiting for what it requires");
        if (StageConfig.problem() != null) parts.add("the config has a problem: " + StageConfig.problem());
        return say(c, name + ": " + String.join("; ", parts));
    }

    private static int say(CommandContext<CommandSourceStack> c, String msg) {
        c.getSource().sendSuccess(() -> Component.literal("divine: " + msg), false);
        return 1;
    }
}
