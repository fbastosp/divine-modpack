package divine.unlocks;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.logging.LogUtils;
import divine.stage.Content;
import divine.stage.Stages;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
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
 * Divine Unlocks (D-040): what a player can make, find, trade and look up follows the stages, docs/systems/unlocks.md.
 * What belongs to each stage is divine_stage's; this mod asks it (Content) and follows its changes in order.
 * Step 3: recipes that don't exist yet (Recipes, Brewing, the quiet viewer: client/ViewerRecipes; the viewer's folder in compat/).
 * Step 4: loot, trades and enchantments by absence (Loot, Trades, Enchants, Holds, the villager rule in Villagers,
 * the safety nets in Nets).
 * Step 8: advancements that don't exist yet have nothing to show (Advancements, AdvancementTree), and the commands of a
 * mod that doesn't exist yet don't run (Functions).
 * Its settings: config/divine_unlocks.json (UnlocksConfig).
 * Admin commands (op level 2), under divine_stage's /divine: recipes, loot, trades [PROFESSION LEVEL], brewing, advancements,
 * functions, nets [reset], why ID. Nothing here shows the player anything (D-031): the commands answer only whoever runs them.
 */
@Mod(DivineUnlocks.MOD_ID)
public final class DivineUnlocks {
    public static final String MOD_ID = "divine_unlocks";
    public static final Logger LOG = LogUtils.getLogger();

    public DivineUnlocks() {
        MinecraftForge.EVENT_BUS.register(this);
        UnlocksNetwork.register();
        // a change of the stages or the design's rules: what players' games ask for first (the recipe list) is ready
        // before divine_stage tells them; the rest follows right after
        Stages.beforeTelling(change -> {
            MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (!change.stages()) LOG.info("divine_unlocks: {}", UnlocksConfig.load()); // /divine reload reads this mod's settings again too
            Brewing.apply();
            if (server != null) Recipes.apply(server, true); // the usual way sends the game's recipe list here; the quiet way sends nothing
        });
        Stages.onChange(change -> {
            MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server == null) return;
            if (change.stages()) Recipes.restoreBooks(server); // what goes into each player's recipe book
            absence(server, change.why());                     // step 4: loot, trades, enchantments
            commands(server, change.why());                    // before the advancements, which some of them run by
            advancements(server, change.why(), true);          // step 8
        });
        // a datapack reload: a new recipe list with everything in it, sent to the players right after; ours is rebuilt
        // in between. New loot tables and modifiers; what each thing waits for may have changed with the tags
        Stages.onDatapackReload(server -> {
            Recipes.apply(server, false);
            absence(server, "datapack reload");
            commands(server, "datapack reload");
            advancements(server, "datapack reload", false);     // the game tells the players itself, right after
        });
        // step 4, E-10: loot entries mods build while they load record whose code built them; nothing after that
        FMLJavaModLoadingContext.get().getModEventBus().addListener((FMLLoadCompleteEvent e) -> Loot.stopRecording());
    }

    /** This mod's settings, before anything of a new world is worked out. */
    @SubscribeEvent
    public void onServerAboutToStart(ServerAboutToStartEvent e) { LOG.info("divine_unlocks: {}", UnlocksConfig.load()); }

    /** A datapack load starts (a world opening, /reload): loot entries built in code record whose code built them. */
    @SubscribeEvent
    public void onReloadStarts(AddReloadListenerEvent e) { Loot.startRecording(); }

    /** By now the world's loot is worked out (the stages were read when the overworld loaded): nothing to record. */
    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent e) { Loot.stopRecording(); }

    /**
     * Step 4 (D-036): locked things are not among what loot, villagers and the enchanting table pick from. Worked out
     * here, when the stages are read or change and after a datapack reload; never while a player plays.
     */
    static void absence(MinecraftServer server, String why) {
        long t0 = System.nanoTime();
        try { Enchants.apply(); } catch (RuntimeException ex) { LOG.error("divine_unlocks: enchantments could not follow the stages", ex); }
        try { Loot.apply(server, why); } catch (RuntimeException | LinkageError ex) { LOG.error("divine_unlocks: loot could not follow the stages (the net after the roll stays)", ex); }
        try { Trades.apply(server, why); } catch (RuntimeException | LinkageError ex) { LOG.error("divine_unlocks: trades could not follow the stages (the net at the trading screen stays)", ex); }
        LOG.info("divine_unlocks: step 4 (loot, trades, enchantments) followed the stages in {} ms ({})", (System.nanoTime() - t0) / 1_000_000, why);
    }

    /** Step 8: what of the advancements is there. If it fails, a locked mod's show as they would without us; nothing else is touched. */
    private static void advancements(MinecraftServer server, String why, boolean tell) {
        try { Advancements.apply(server, why, tell); }
        catch (RuntimeException | LinkageError ex) { LOG.error("divine_unlocks: advancements could not follow the stages (a locked mod's may show)", ex); }
    }

    /** What a mod does by commands. If it fails, a locked datapack's may run as they would without us; nothing else is touched. */
    private static void commands(MinecraftServer server, String why) {
        try { Functions.apply(server, why); }
        catch (RuntimeException | LinkageError ex) { LOG.error("divine_unlocks: commands could not follow the stages (a locked mod's may run)", ex); }
    }

    /** Before anything of the tick, the game's own functions included: what a stage just brought loads first. A look at an empty set in every other tick. */
    @SubscribeEvent
    public void onServerTick(net.minecraftforge.event.TickEvent.ServerTickEvent e) {
        if (e.phase == net.minecraftforge.event.TickEvent.Phase.START) Functions.tickStarts(e.getServer());
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent e) { Loot.forget(); Trades.forget(); Nets.reset(); Advancements.forget(); Functions.forget(); }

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
     * The net at the brewing stand (Nets.brewing, D-055): a brew whose time ends and that would give something that
     * doesn't exist yet. Last among the listeners, so a mod that does the brew itself is left to it.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBrew(net.minecraftforge.event.brewing.PotionBrewEvent.Pre e) {
        if (Nets.brewing(e)) e.setCanceled(true);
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

    @SubscribeEvent
    public void onCommands(RegisterCommandsEvent e) {
        // under divine_stage's /divine (Brigadier joins the two)
        e.getDispatcher().register(Commands.literal("divine").requires(s -> s.hasPermission(2))
                .then(Commands.literal("recipes").executes(c -> say(c, Recipes.summary())))
                .then(Commands.literal("loot").executes(c -> say(c, "loot: " + Loot.summary() + ". " + Enchants.summary())))
                .then(Commands.literal("trades").executes(c -> say(c, "trades: " + Trades.summary() + "; " + Villagers.summary()))
                        .then(Commands.argument("profession", StringArgumentType.string()).then(Commands.argument("level", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 5))
                                .executes(c -> say(c, "trades of " + StringArgumentType.getString(c, "profession") + " at level " + com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "level") + ": "
                                        + Trades.detail(StringArgumentType.getString(c, "profession"), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "level")))))))
                .then(Commands.literal("brewing").executes(c -> say(c, "brewing: " + Brewing.summary())))
                .then(Commands.literal("advancements").executes(c -> say(c, "advancements: " + Advancements.summary())))
                .then(Commands.literal("functions").executes(c -> say(c, "functions: " + Functions.summary())))
                .then(Commands.literal("nets").executes(c -> say(c, "nets: " + Nets.summary()))
                        .then(Commands.literal("reset").executes(c -> { Nets.reset(); return say(c, "nets: the record is empty"); })))
                .then(Commands.literal("why").then(Commands.argument("id", net.minecraft.commands.arguments.ResourceLocationArgument.id()).executes(DivineUnlocks::why))));
    }

    /** Which stage an id belongs to, by which rule, and whether it exists now: as an item, as a recipe, and as an advancement. */
    private static int why(CommandContext<CommandSourceStack> c) {
        net.minecraft.resources.ResourceLocation id = net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "id");
        List<String> parts = new ArrayList<>();
        String advancement = Advancements.why(id); // whether one is there follows from what it asks for, not from the rule on its id alone
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(id);
        if (item.isPresent()) {
            var holder = item.get().builtInRegistryHolder();
            Content.Rule r = Content.ruleFor(id, tag -> holder.tags().anyMatch(t -> t.location().toString().equals(tag)));
            parts.add("item: " + belongs(r) + (Content.locked(item.get()) ? "; doesn't exist yet" : "; exists"));
        } else {
            parts.add("as an id: " + belongs(Content.ruleFor(id, null)) + (advancement != null ? "" : Content.locked(id) ? "; doesn't exist yet" : "; exists"));
        }
        String recipe = Recipes.status(c.getSource().getServer(), id);
        if (!recipe.equals("no such recipe")) parts.add("recipe " + id + ": " + recipe);
        if (advancement != null) parts.add("advancement " + id + ": " + advancement);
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
