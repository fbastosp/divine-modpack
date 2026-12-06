package divine.core;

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
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.AdvancementEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * Divine Core (D-015): the stage core, docs/systems/core.md.
 * Step 1: the world's stage list, saved with the world and sent to clients. Step 2: what opens a stage (hidden
 * advancements written from config/divine_core.json, which tools\progression.ps1 generates from the design file).
 * Admin commands (op level 2):  /divine stage list | info NAME | unlock NAME | fire NAME | lock NAME | reset |
 * simulate kill MOB, /divine why ID, /divine recipes and /divine reload.
 * Step 3: recipes that don't exist yet (Content, Recipes, Brewing, the quiet viewer).
 * Step 4: loot, trades and enchantments by absence (Loot, Trades, Enchants, Holds, the safety nets in Nets), with
 * /divine loot, /divine trades [PROFESSION LEVEL] and /divine nets [reset].
 * Nothing here shows the player anything (D-031): the commands answer only whoever runs them.
 */
@Mod(DivineCore.MOD_ID)
public final class DivineCore {
    public static final String MOD_ID = "divine_core";
    public static final Logger LOG = LogUtils.getLogger();

    public DivineCore() {
        MinecraftForge.EVENT_BUS.register(this);
        StageNetwork.register();
        // first of all the parts that follow the stages: what exists now, then the recipe list built from it
        Stages.onChange(open -> {
            Content.setOpen(open);
            MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            Brewing.apply();
            if (server != null) {
                Recipes.apply(server, true);              // the usual way sends the game's recipe list here; the quiet way sends nothing
                StageNetwork.sendToAll(server, false);    // then the stages: a quiet client brings its own list up to date from this
                Recipes.restoreBooks(server);             // then what goes into each player's recipe book
                absence(server, "stages");                // step 4: loot, trades, enchantments
            }
        });
        // the stage triggers' datapack, offered whenever the server builds its datapack list (the config is read then)
        FMLJavaModLoadingContext.get().getModEventBus().addListener((AddPackFindersEvent e) -> {
            if (e.getPackType() == PackType.SERVER_DATA) e.addRepositorySource(StageConfig.packSource());
        });
        // step 4, E-10: loot entries mods build while they load record whose code built them; nothing after that
        FMLJavaModLoadingContext.get().getModEventBus().addListener((FMLLoadCompleteEvent e) -> Loot.stopRecording());
    }

    /** A datapack load starts (a world opening, /reload): loot entries built in code record whose code built them. */
    @SubscribeEvent
    public void onReloadStarts(AddReloadListenerEvent e) { Loot.startRecording(); }

    /** By now the world's loot is worked out (the stages were read when the overworld loaded): nothing to record. */
    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent e) { Loot.stopRecording(); }

    /** As early as the overworld exists, before a new world's spawn area generates: the stages are read. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLevelLoad(LevelEvent.Load e) {
        if (e.getLevel() instanceof ServerLevel l && l.dimension() == Level.OVERWORLD) Stages.load(l.getServer());
    }

    /**
     * A datapack reload (/reload) gives the game a new recipe list with everything in it, and sends it to the players
     * right after this event: ours is rebuilt here, in between. (At server start the stages aren't read yet; the
     * list is built when they are.)
     */
    @SubscribeEvent
    public void onTagsUpdated(net.minecraftforge.event.TagsUpdatedEvent e) {
        if (e.getUpdateCause() != net.minecraftforge.event.TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
            if (e.shouldUpdateStaticData()) Content.tagsChanged(false); // a player on a server: the tags it sent
            return;
        }
        Content.tagsChanged(true);
        MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server != null && Stages.loaded(server)) {
            Recipes.apply(server, false);
            absence(server, "datapack reload"); // new loot tables and modifiers; what each thing waits for may have changed with the tags
        }
    }

    /**
     * Step 4 (D-036): locked things are not among what loot, villagers and the enchanting table pick from. Worked out
     * here, when the stages are read or change and after a datapack reload; never while a player plays.
     */
    static void absence(MinecraftServer server, String why) {
        long t0 = System.nanoTime();
        try { Enchants.apply(); } catch (RuntimeException ex) { LOG.error("divine_core: enchantments could not follow the stages", ex); }
        try { Loot.apply(server, why); } catch (RuntimeException | LinkageError ex) { LOG.error("divine_core: loot could not follow the stages (the net after the roll stays)", ex); }
        try { Trades.apply(server, why); } catch (RuntimeException | LinkageError ex) { LOG.error("divine_core: trades could not follow the stages (the net at the trading screen stays)", ex); }
        LOG.info("divine_core: step 4 (loot, trades, enchantments) followed the stages in {} ms ({})", (System.nanoTime() - t0) / 1_000_000, why);
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent e) { Stages.forget(); Loot.forget(); Trades.forget(); Nets.reset(); }

    /** Step 4's net for drops added in code when a mob dies: last of all, just before they land. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDrops(net.minecraftforge.event.entity.living.LivingDropsEvent e) {
        if (!e.getEntity().level().isClientSide) Nets.drops(e.getEntity(), e.getDrops());
    }

    /**
     * Step 4's nets when something comes into the world: equipment given in code when a mob spawns (the owner's answer
     * 3: it spawns without it), and an item a mod's code puts into the world itself while a mob dies.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onJoin(net.minecraftforge.event.entity.EntityJoinLevelEvent e) {
        if (e.loadedFromDisk() || e.getLevel().isClientSide()) return;
        if (e.getEntity() instanceof net.minecraft.world.entity.Mob mob) Nets.equipment(mob);
        else if (e.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity item && Nets.deathItem(item)) e.setCanceled(true);
    }

    /**
     * D-038: a player is about to trade with a villager (Forge asks this before the villager answers the click): one
     * whose trades no player has seen picks again if the stages changed since it picked.
     */
    @SubscribeEvent
    public void onInteract(net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteract e) {
        if (!e.getLevel().isClientSide() && e.getTarget() instanceof net.minecraft.world.entity.npc.Villager v) Villagers.beforeTrading(v);
    }

    /** A mob's death is handed out between these two: items mods' code puts into the world meanwhile are its drops. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onDeathStarts(net.minecraftforge.event.entity.living.LivingDeathEvent e) {
        if (!e.getEntity().level().isClientSide) Nets.deathStarts(e.getEntity());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void onDeathEnds(net.minecraftforge.event.entity.living.LivingDeathEvent e) { Nets.deathEnds(); }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) Recipes.restoreBook(p);
    }

    /**
     * The game's own recipe list just went out to a player (joining) or to everyone (a datapack reload): our part
     * follows it. The stages and rules, and in quiet-viewer mode the recipes that don't exist yet, for the viewer.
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
        e.getDispatcher().register(Commands.literal("divine").requires(s -> s.hasPermission(2))
                .then(Commands.literal("reload").executes(c -> {
                    String summary = StageConfig.load();
                    StageConfig.writePack();
                    Brewing.apply();
                    Recipes.apply(c.getSource().getServer(), true);
                    StageNetwork.sendToAll(c.getSource().getServer(), true);
                    absence(c.getSource().getServer(), "/divine reload");
                    return say(c, "design: " + summary + "; " + Recipes.summary() + ". Changed triggers need /reload to take effect");
                }))
                .then(Commands.literal("recipes").executes(c -> say(c, Recipes.summary())))
                .then(Commands.literal("loot").executes(c -> say(c, "loot: " + Loot.summary() + ". " + Enchants.summary())))
                .then(Commands.literal("trades").executes(c -> say(c, "trades: " + Trades.summary() + "; " + Villagers.summary()))
                        .then(Commands.argument("profession", StringArgumentType.string()).then(Commands.argument("level", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 5))
                                .executes(c -> say(c, "trades of " + StringArgumentType.getString(c, "profession") + " at level " + com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "level") + ": "
                                        + Trades.detail(StringArgumentType.getString(c, "profession"), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "level")))))))
                .then(Commands.literal("nets").executes(c -> say(c, "nets: " + Nets.summary()))
                        .then(Commands.literal("reset").executes(c -> { Nets.reset(); return say(c, "nets: the record is empty"); })))
                .then(Commands.literal("why").then(Commands.argument("id", net.minecraft.commands.arguments.ResourceLocationArgument.id()).executes(DivineCore::why)))
                .then(Commands.literal("stage")
                        .then(Commands.literal("list").executes(c -> say(c, "open stages: " + shown())))
                        .then(Commands.literal("info").then(Commands.argument("name", StringArgumentType.word()).suggests(designed).executes(DivineCore::info)))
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

    /** Which stage an id belongs to, by which rule, and whether it exists now: as an item, and as a recipe. */
    private static int why(CommandContext<CommandSourceStack> c) {
        net.minecraft.resources.ResourceLocation id = net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "id");
        List<String> parts = new ArrayList<>();
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(id);
        if (item.isPresent()) {
            var holder = item.get().builtInRegistryHolder();
            Content.Rule r = Content.ruleFor(id, tag -> holder.tags().anyMatch(t -> t.location().toString().equals(tag)));
            parts.add("item: " + belongs(r) + (Content.locked(item.get()) ? "; doesn't exist yet" : "; exists"));
        } else {
            parts.add("as an id: " + belongs(Content.ruleFor(id, null)) + (Content.locked(id) ? "; doesn't exist yet" : "; exists"));
        }
        String recipe = Recipes.status(c.getSource().getServer(), id);
        if (!recipe.equals("no such recipe")) parts.add("recipe " + id + ": " + recipe);
        return say(c, id + ": " + String.join(". ", parts));
    }

    private static String belongs(Content.Rule r) {
        if (r == null) return "no rule names it, always available";
        return r.stage() == null ? "always available (rule \"" + r.text() + "\")"
                : "belongs to " + r.stage() + " (rule \"" + r.text() + "\"), which is " + (Stages.isOpen(r.stage()) ? "open" : "closed");
    }

    private static int say(CommandContext<CommandSourceStack> c, String msg) {
        c.getSource().sendSuccess(() -> Component.literal("divine: " + msg), false);
        return 1;
    }
}
