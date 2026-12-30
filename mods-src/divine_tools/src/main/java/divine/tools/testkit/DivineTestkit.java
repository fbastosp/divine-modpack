package divine.tools.testkit;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import divine.tools.testkit.asynclocator.SearchHold;
import divine.tools.testkit.compasses.CompassSearches;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

import java.util.function.Function;

/**
 * Divine Testkit: dev-only test tools, never shipped (docs/guides/test-tools.md).
 * <ul>
 * <li><b>Test players</b> (TestPlayers): real players with nobody behind them, for the headless test server.
 * Commands (op level 2): /testkit player spawn NAME | remove NAME, and for a player (a test player's name, a person's
 * name, or "-" for whoever is online): kill PLAYER MOB | give PLAYER ITEM [COUNT] | tp PLAYER X Y Z [DIMENSION] |
 * advancements PLAYER PREFIX (earned) | look PLAYER LABEL [KEY=VALUE ...] (what its game shows of the advancements: AdvancementLook) |
 * earn PLAYER WHICH (every advancement of a mod) | waits LABEL (what divine_unlocks says each one waits for) | inventory PLAYER | open PLAYER X Y Z (right-clicks a block: a chest's screen) |
 * trade PLAYER X Y Z (right-clicks the nearest villager) | close PLAYER | use PLAYER (uses the held item).</li>
 * <li><b>Searches kept waiting</b> (asynclocator/SearchHold): holdsearches stopping | stopped | release (Async
 * Locator's search thread held until the server begins to stop, has stopped, or the test lets it go: the searches asked
 * for meanwhile wait behind it).</li>
 * <li><b>The server's ticks, watched</b> (TickWatch): ticks start NAME | ticks stop (how long each tick took, and what the
 * server thread was doing in the time over 50 ms: divine_testkit/ticks-NAME.json).</li>
 * <li><b>The compasses</b> (compasses/CompassSearches): compass search PLAYER explorer|nature ID [group] | next PLAYER
 * COMPASS | result PLAYER COMPASS | stop PLAYER COMPASS | hold PLAYER COMPASS | held PLAYER COMPASS | list PLAYER COMPASS LABEL (the test
 * player searches with Explorer's Compass or Nature's Compass as the server does on a client's choice; what the compass
 * it carries says, read from the item; what the compass would list). unsaved X Z: whether that block's chunk waits to
 * be saved (MapChecks).</li>
 * <li><b>What a player can get</b> (Absence, step 4 of the stages, in divine_unlocks): loot PLAYER ROLLS LABEL WHICH | kills PLAYER COUNT
 * LABEL WHICH | villagers PLAYER COUNT LABEL | merchants PLAYER MOB COUNT LABEL | enchanting PLAYER COUNT LABEL |
 * bench PLAYER ROUNDS. Each writes divine_testkit/LABEL-KIND.json.</li>
 * <li><b>The code audit's checks</b> (AuditChecks): brewwatch start BOTTLE INGREDIENT | brewwatch report (what a brewing
 * stand would brew, asked every tick); brewstand start BOTTLE INGREDIENT | brewstand report | brewstand bench BOTTLE
 * INGREDIENT ROUNDS (a real stand placed beside whoever gives the command: whether its arrow runs, and what its tick
 * costs); plant unended (notes left open on purpose, the negative control of
 * /divineworldgen pairs).</li>
 * <li><b>How strong creatures are</b> (StrengthChecks, step 5, divine_scaling): strength dump LABEL [DIMENSION] | keep | kept LABEL |
 * wither LABEL | raid LABEL | gear LABEL COUNT | sight PLAYER MOB DISTANCE LABEL | status; and
 * (StrengthFights) fight LABEL SECONDS [DIMENSION] | orphan LABEL MOB; (StrengthItems) items LABEL | wield PLAYER LABEL; (StrengthUses) uses LABEL; and for the
 * player's own power player PLAYER LABEL | dies PLAYER | hurt PLAYER HEALTH (left). Each writes divine_testkit/strength-LABEL-WHAT.json.</li>
 * <li><b>The client driver</b> (client/ClientDriver): on a game client started by tools\client-test.ps1, runs the
 * script in divine_testkit/script.json and writes divine_testkit/result.json.</li>
 * </ul>
 */
public final class DivineTestkit {
    /** the test kit's name: its folder in the game folder (scripts, results, counts) and its log lines */
    public static final String NAME = "divine_testkit";
    public static final Logger LOG = LogUtils.getLogger();

    public DivineTestkit() {
        MinecraftForge.EVENT_BUS.register(this);
        if (FMLEnvironment.dist == Dist.CLIENT) divine.tools.testkit.client.ClientDriver.start();
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase == TickEvent.Phase.END) {
            TestPlayers.tick();
            AuditChecks.tick();
            CompassSearches.tick();
            LandReady.tick();
            TripChecks.tick();
            StrengthChecks.tick(e.getServer());
            StrengthFights.tick();
            StrengthItems.tick();
            StrengthUses.tick();
        }
    }

    /** Each tick's start, before any other mod's work in it, for the watch of the server's ticks (TickWatch). */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onServerTickStarts(TickEvent.ServerTickEvent e) {
        if (e.phase == TickEvent.Phase.START) {
            TickWatch.tickStarts();
            TripChecks.tickStarts();
            MapChecks.tickStarts();
            SpawnerChecks.tickStarts(e.getServer());
        }
    }

    /**
     * What is read once every other mod has had its say. Mods are made side by side, on several threads, and among listeners
     * of one priority the first to come is asked first: in whose constructor that is, is chance, whatever the mods' order says
     * (2026-12-30: every healing was read before the mod under test had changed it, in the same game where every hit was read
     * after). So these come in as the first world starts, after what other mods do once all are there.
     */
    public static final class LastInLine {
        private static boolean there;

        static void comesIn() {
            if (there) return;
            there = true;
            MinecraftForge.EVENT_BUS.register(new LastInLine());
        }

        /** Who is asked last of a creature joining, a hit and a healing: the last three of each, for a look at the order itself. */
        static String order() {
            StringBuilder out = new StringBuilder();
            int bus;
            try {
                var id = net.minecraftforge.eventbus.EventBus.class.getDeclaredField("busID");
                id.setAccessible(true);
                bus = id.getInt(MinecraftForge.EVENT_BUS);
            } catch (ReflectiveOperationException | RuntimeException ex) { return "the bus has no number that can be read: " + ex; }
            for (var list : java.util.List.of(new net.minecraftforge.event.entity.EntityJoinLevelEvent(null, null).getListenerList(), new net.minecraftforge.event.entity.living.LivingHurtEvent(null, null, 0).getListenerList(), new net.minecraftforge.event.entity.living.LivingHealEvent(null, 0).getListenerList())) {
                var all = list.getListeners(bus);
                for (int i = Math.max(0, all.length - 3); i < all.length; i++) out.append(String.valueOf(all[i]).replaceAll("ASM: |@[0-9a-f]+", "")).append(i < all.length - 1 ? " > " : "\n");
            }
            return out.toString();
        }

        /** What another mod keeps out isn't counted. */
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onJoin(net.minecraftforge.event.entity.EntityJoinLevelEvent e) {
            SpawnerChecks.joined(e);
            StrengthChecks.joined(e.getEntity());
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onHurtAfter(net.minecraftforge.event.entity.living.LivingHurtEvent e) { StrengthFights.after(e); StrengthUses.after(e); }

        @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
        public void onHealAfter(net.minecraftforge.event.entity.living.LivingHealEvent e) { StrengthPowers.healsAfter(e); }
    }

    /** A hit and a healing before the last of the listeners (the mod under test is one); after them all: LastInLine. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public void onHurtBefore(net.minecraftforge.event.entity.living.LivingHurtEvent e) { StrengthFights.before(e); StrengthUses.before(e); }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onHealBefore(net.minecraftforge.event.entity.living.LivingHealEvent e) { StrengthPowers.healsBefore(e); }

    @SubscribeEvent
    public void onExplosion(net.minecraftforge.event.level.ExplosionEvent.Start e) { StrengthPowers.explodes(e); }

    @SubscribeEvent
    public void onThingJoins(net.minecraftforge.event.entity.EntityJoinLevelEvent e) { StrengthUses.joins(e); }

    @SubscribeEvent
    public void onServerAboutToStart(net.minecraftforge.event.server.ServerAboutToStartEvent e) { LastInLine.comesIn(); }

    @SubscribeEvent
    public void onServerStarted(net.minecraftforge.event.server.ServerStartedEvent e) { if (net.minecraftforge.fml.ModList.get().isLoaded("divine_scaling")) StrengthCases.started(e.getServer()); }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent e) {
        SearchHold.release(SearchHold.Until.STOPPING);
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent e) {
        TestPlayers.forgetAll();
        AdvancementLook.forget();
        AuditChecks.forget();
        SearchHold.release(SearchHold.Until.STOPPED);
        CompassSearches.forget();
        LandReady.forget();
        TripChecks.forget();
        SpawnerChecks.forget();
        StrengthChecks.forget();
        StrengthFights.forget();
        StrengthPowers.forget();
        StrengthItems.forget();
        StrengthUses.forget();
        TickWatch.forget();
        MapChecks.releaseWorkers();
        MapChecks.forget();
    }

    @SubscribeEvent
    public void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("testkit").requires(s -> s.hasPermission(2))
                .then(Commands.literal("player")
                        .then(Commands.literal("spawn").then(Commands.argument("name", StringArgumentType.word())
                                .executes(c -> say(c, TestPlayers.spawn(c.getSource().getServer(), StringArgumentType.getString(c, "name"))))))
                        .then(Commands.literal("remove").then(Commands.argument("name", StringArgumentType.word())
                                .executes(c -> say(c, TestPlayers.remove(c.getSource().getServer(), StringArgumentType.getString(c, "name")))))))
                .then(Commands.literal("kill").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.argument("mob", ResourceArgument.resource(e.getBuildContext(), Registries.ENTITY_TYPE)).executes(c -> {
                            EntityType<?> type = ResourceArgument.getEntityType(c, "mob").value();
                            return with(c, p -> TestPlayers.kill(p, type));
                        }))))
                .then(Commands.literal("give").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.argument("item", ItemArgument.item(e.getBuildContext()))
                                .executes(c -> with(c, p -> give(c, p, 1)))
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 6400)).executes(c -> with(c, p -> give(c, p, IntegerArgumentType.getInteger(c, "count"))))))))
                .then(Commands.literal("tp").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.argument("x", DoubleArgumentType.doubleArg()).then(Commands.argument("y", DoubleArgumentType.doubleArg()).then(Commands.argument("z", DoubleArgumentType.doubleArg())
                                .executes(c -> with(c, p -> TestPlayers.teleport(p, p.serverLevel(), DoubleArgumentType.getDouble(c, "x"), DoubleArgumentType.getDouble(c, "y"), DoubleArgumentType.getDouble(c, "z"))))
                                .then(Commands.argument("dimension", DimensionArgument.dimension()).executes(c -> {
                                    ServerLevel level = DimensionArgument.getDimension(c, "dimension");
                                    return with(c, p -> TestPlayers.teleport(p, level, DoubleArgumentType.getDouble(c, "x"), DoubleArgumentType.getDouble(c, "y"), DoubleArgumentType.getDouble(c, "z")));
                                })))))))
                .then(Commands.literal("advancements").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.argument("prefix", StringArgumentType.greedyString()).executes(c -> with(c, p -> TestPlayers.advancements(p, StringArgumentType.getString(c, "prefix")))))))
                // what the test player's game shows of the advancements, and every advancement of a mod earned at once (AdvancementLook, step 8)
                .then(Commands.literal("look").then(Commands.argument("player", StringArgumentType.word()).then(Commands.argument("label", StringArgumentType.word())
                        .executes(c -> with(c, p -> AdvancementLook.look(p, StringArgumentType.getString(c, "label"), "")))
                        .then(Commands.argument("expected", StringArgumentType.greedyString())
                                .executes(c -> with(c, p -> AdvancementLook.look(p, StringArgumentType.getString(c, "label"), StringArgumentType.getString(c, "expected"))))))))
                .then(Commands.literal("waits").then(Commands.argument("label", StringArgumentType.word())
                        .executes(c -> say(c, AdvancementLook.waits(c.getSource().getServer(), StringArgumentType.getString(c, "label"))))))
                .then(Commands.literal("heard").then(Commands.argument("player", StringArgumentType.word()).executes(c -> with(c, AdvancementLook::heard))))
                .then(Commands.literal("earn").then(Commands.argument("player", StringArgumentType.word()).then(Commands.argument("which", StringArgumentType.greedyString())
                        .executes(c -> with(c, p -> AdvancementLook.earn(p, StringArgumentType.getString(c, "which")))))))
                .then(Commands.literal("inventory").then(Commands.argument("player", StringArgumentType.word()).executes(c -> with(c, TestPlayers::inventory))))
                // a container or a trader opened the way a player does (the background search test: Async Locator's stand-in maps)
                .then(Commands.literal("open").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("y", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                                .executes(c -> with(c, p -> TestPlayers.open(p, new net.minecraft.core.BlockPos(IntegerArgumentType.getInteger(c, "x"),
                                        IntegerArgumentType.getInteger(c, "y"), IntegerArgumentType.getInteger(c, "z"))))))))))
                .then(Commands.literal("trade").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.argument("x", DoubleArgumentType.doubleArg()).then(Commands.argument("y", DoubleArgumentType.doubleArg()).then(Commands.argument("z", DoubleArgumentType.doubleArg())
                                .executes(c -> with(c, p -> TestPlayers.trade(p, DoubleArgumentType.getDouble(c, "x"), DoubleArgumentType.getDouble(c, "y"), DoubleArgumentType.getDouble(c, "z")))))))))
                .then(Commands.literal("close").then(Commands.argument("player", StringArgumentType.word()).executes(c -> with(c, TestPlayers::close))))
                .then(Commands.literal("use").then(Commands.argument("player", StringArgumentType.word()).executes(c -> with(c, TestPlayers::use))))
                // Async Locator's search thread held, so the searches asked for meanwhile still wait when the server stops (SearchHold)
                .then(Commands.literal("holdsearches")
                        .then(Commands.literal("stopping").executes(c -> say(c, SearchHold.hold(SearchHold.Until.STOPPING))))
                        .then(Commands.literal("stopped").executes(c -> say(c, SearchHold.hold(SearchHold.Until.STOPPED))))
                        .then(Commands.literal("release").executes(c -> say(c, SearchHold.releaseNow()))))
                // the mobs that come by themselves, their waiting cut (SpawnerChecks); how tired a player is; the clock and the weather
                .then(Commands.literal("spawners")
                        .then(Commands.literal("hurry").then(Commands.argument("ticks", IntegerArgumentType.integer(0, 24000))
                                .executes(c -> say(c, SpawnerChecks.hurry(IntegerArgumentType.getInteger(c, "ticks"))))))
                        .then(Commands.literal("counts").executes(c -> say(c, SpawnerChecks.counts())))
                        .then(Commands.literal("cost").executes(c -> say(c, SpawnerChecks.cost(c.getSource().getServer())))))
                .then(Commands.literal("tired").then(Commands.argument("player", StringArgumentType.word()).then(Commands.argument("ticks", IntegerArgumentType.integer(0))
                        .executes(c -> with(c, p -> SpawnerChecks.tired(p, IntegerArgumentType.getInteger(c, "ticks")))))))
                .then(Commands.literal("sky").executes(c -> say(c, SpawnerChecks.sky(c.getSource().getServer()))))
                // how far dry land is from a place at sea in this dimension, and what finding it costs, with no land made (LandSearch)
                .then(Commands.literal("landsearch").then(Commands.argument("name", StringArgumentType.word())
                        .then(Commands.argument("places", IntegerArgumentType.integer(1, 5000)).then(Commands.argument("reach", IntegerArgumentType.integer(16, 20000))
                                .then(Commands.argument("step", IntegerArgumentType.integer(4, 512)).then(Commands.argument("width", IntegerArgumentType.integer(4, 23))
                                        .executes(c -> say(c, LandSearch.measure(c.getSource().getLevel(), StringArgumentType.getString(c, "name"), IntegerArgumentType.getInteger(c, "places"),
                                                IntegerArgumentType.getInteger(c, "reach"), IntegerArgumentType.getInteger(c, "step"), IntegerArgumentType.getInteger(c, "width"))))))))))
                // how long that land takes to be made while the game goes on (LandReady)
                .then(Commands.literal("landready")
                        .then(Commands.literal("start").then(Commands.argument("places", IntegerArgumentType.integer(1, 500))
                                .executes(c -> say(c, LandReady.start(c.getSource().getLevel(), IntegerArgumentType.getInteger(c, "places"))))))
                        .then(Commands.literal("result").executes(c -> say(c, LandReady.result()))))
                // trips through portals there and back, by a test player: where they come out, whether they lead back (TripChecks)
                .then(Commands.literal("trips")
                        .then(Commands.literal("start").then(Commands.argument("player", StringArgumentType.word())
                                .then(Commands.argument("frame", ResourceLocationArgument.id()).then(Commands.argument("igniter", ItemArgument.item(e.getBuildContext()))
                                        .then(Commands.argument("places", IntegerArgumentType.integer(1, 500)).then(Commands.argument("name", StringArgumentType.word())
                                                .executes(c -> {
                                                    var igniter = ItemArgument.getItem(c, "igniter").createItemStack(1, false);
                                                    var frame = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(ResourceLocationArgument.getId(c, "frame"));
                                                    return with(c, p -> TripChecks.start(p, frame, igniter, IntegerArgumentType.getInteger(c, "places"), StringArgumentType.getString(c, "name")));
                                                })))))))
                        .then(Commands.literal("result").executes(c -> say(c, TripChecks.result()))))
                // the server's ticks watched: how long each took, and what the server thread did in the time over 50 ms (TickWatch)
                .then(Commands.literal("threads").then(Commands.argument("prefix", StringArgumentType.word())
                        .executes(c -> say(c, ThreadChecks.named(StringArgumentType.getString(c, "prefix"))))))
                .then(Commands.literal("map").then(Commands.argument("id", IntegerArgumentType.integer(0))
                        .executes(c -> say(c, MapChecks.picture(c.getSource().getServer(), IntegerArgumentType.getInteger(c, "id"))))))
                // whether the chunk holding a block waits to be saved (a chest told that it changed, or not)
                .then(Commands.literal("unsaved").then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                        .executes(c -> say(c, MapChecks.unsaved(c.getSource().getLevel(), IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "z"))))
                        .then(Commands.literal("watch")
                                .executes(c -> say(c, MapChecks.watchUnsaved(c.getSource().getLevel(), IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "z"))))))))
                .then(Commands.literal("holdworkers")
                        .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 300))
                                .executes(c -> say(c, MapChecks.holdWorkers(IntegerArgumentType.getInteger(c, "seconds")))))
                        .then(Commands.literal("release").executes(c -> say(c, MapChecks.releaseWorkers()))))
                .then(Commands.literal("ticks")
                        .then(Commands.literal("start").then(Commands.argument("name", StringArgumentType.word())
                                .executes(c -> say(c, TickWatch.start(c.getSource().getServer(), StringArgumentType.getString(c, "name"))))))
                        .then(Commands.literal("stop").executes(c -> say(c, TickWatch.stop()))))
                // the test player searches with Explorer's Compass or Nature's Compass, as the server does on a client's choice (CompassSearches)
                .then(Commands.literal("compass")
                        .then(Commands.literal("search").then(Commands.argument("player", StringArgumentType.word())
                                .then(Commands.argument("compass", StringArgumentType.word())
                                        .then(Commands.argument("what", ResourceLocationArgument.id())
                                                .executes(c -> with(c, p -> CompassSearches.search(p, CompassSearches.Kind.of(StringArgumentType.getString(c, "compass")),
                                                        ResourceLocationArgument.getId(c, "what"), false)))
                                                .then(Commands.literal("group")
                                                        .executes(c -> with(c, p -> CompassSearches.search(p, CompassSearches.Kind.of(StringArgumentType.getString(c, "compass")),
                                                                ResourceLocationArgument.getId(c, "what"), true))))))))
                        .then(Commands.literal("next").then(Commands.argument("player", StringArgumentType.word())
                                .then(Commands.argument("compass", StringArgumentType.word())
                                        .executes(c -> with(c, p -> CompassSearches.next(p, CompassSearches.Kind.of(StringArgumentType.getString(c, "compass"))))))))
                        .then(Commands.literal("result").then(Commands.argument("player", StringArgumentType.word())
                                .then(Commands.argument("compass", StringArgumentType.word())
                                        .executes(c -> with(c, p -> CompassSearches.result(p, CompassSearches.Kind.of(StringArgumentType.getString(c, "compass"))))))))
                        .then(Commands.literal("stop").then(Commands.argument("player", StringArgumentType.word())
                                .then(Commands.argument("compass", StringArgumentType.word())
                                        .executes(c -> with(c, p -> CompassSearches.stop(p, CompassSearches.Kind.of(StringArgumentType.getString(c, "compass"))))))))
                        .then(Commands.literal("hold").then(Commands.argument("player", StringArgumentType.word())
                                .then(Commands.argument("compass", StringArgumentType.word())
                                        .executes(c -> with(c, p -> CompassSearches.hold(p, CompassSearches.Kind.of(StringArgumentType.getString(c, "compass"))))))))
                        .then(Commands.literal("held").then(Commands.argument("player", StringArgumentType.word())
                                .then(Commands.argument("compass", StringArgumentType.word())
                                        .executes(c -> with(c, p -> CompassSearches.held(p, CompassSearches.Kind.of(StringArgumentType.getString(c, "compass"))))))))
                        .then(Commands.literal("list").then(Commands.argument("player", StringArgumentType.word())
                                .then(Commands.argument("compass", StringArgumentType.word())
                                        .then(Commands.argument("label", StringArgumentType.word())
                                                .executes(c -> with(c, p -> CompassSearches.list(p, CompassSearches.Kind.of(StringArgumentType.getString(c, "compass")),
                                                        StringArgumentType.getString(c, "label")))))))))
                // step 4 of the stages (divine_unlocks): what a player can get from loot, mobs, merchants and the enchanting table (Absence)
                // what item tags hold now, for a test of a rule written with a #tag (loot by stage)
                .then(Commands.literal("tags").then(Commands.argument("label", StringArgumentType.word())
                        .then(Commands.argument("tags", StringArgumentType.greedyString())
                                .executes(c -> say(c, Absence.tags(c.getSource().getServer(), StringArgumentType.getString(c, "label"), StringArgumentType.getString(c, "tags")))))))
                .then(Commands.literal("loot").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.argument("rolls", IntegerArgumentType.integer(1, 100000)).then(Commands.argument("label", StringArgumentType.word())
                                .then(Commands.argument("which", StringArgumentType.greedyString()).executes(c -> with(c, p -> Absence.loot(p,
                                        StringArgumentType.getString(c, "which"), IntegerArgumentType.getInteger(c, "rolls"), StringArgumentType.getString(c, "label")))))))))
                .then(Commands.literal("kills").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 10000)).then(Commands.argument("label", StringArgumentType.word())
                                .then(Commands.argument("which", StringArgumentType.greedyString()).executes(c -> with(c, p -> Absence.kills(p,
                                        StringArgumentType.getString(c, "which"), IntegerArgumentType.getInteger(c, "count"), StringArgumentType.getString(c, "label")))))))))
                .then(Commands.literal("villagers").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 10000)).then(Commands.argument("label", StringArgumentType.word())
                                .executes(c -> with(c, p -> Absence.villagers(p, IntegerArgumentType.getInteger(c, "count"), StringArgumentType.getString(c, "label"), false)))
                                // "maps": also the levels whose trades make maps (a world where the map search is quick)
                                .then(Commands.literal("maps")
                                        .executes(c -> with(c, p -> Absence.villagers(p, IntegerArgumentType.getInteger(c, "count"), StringArgumentType.getString(c, "label"), true))))))))
                .then(Commands.literal("merchants").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.argument("mob", ResourceArgument.resource(e.getBuildContext(), Registries.ENTITY_TYPE))
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 10000)).then(Commands.argument("label", StringArgumentType.word())
                                        .executes(c -> {
                                            EntityType<?> type = ResourceArgument.getEntityType(c, "mob").value();
                                            return with(c, p -> Absence.merchants(p, type, IntegerArgumentType.getInteger(c, "count"), StringArgumentType.getString(c, "label")));
                                        }))))))
                .then(Commands.literal("enchanting").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 10000)).then(Commands.argument("label", StringArgumentType.word())
                                .executes(c -> with(c, p -> Absence.enchanting(p, IntegerArgumentType.getInteger(c, "count"), StringArgumentType.getString(c, "label"))))))))
                // D-038: villagers whose trades no player has seen pick again after a stage opens; the others keep theirs
                .then(Commands.literal("repick").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.literal("make").then(Commands.argument("count", IntegerArgumentType.integer(1, 100))
                                .executes(c -> with(c, p -> Repick.make(p, IntegerArgumentType.getInteger(c, "count"))))))
                        .then(Commands.literal("check")
                                .then(Commands.literal("before").executes(c -> with(c, p -> Repick.check(p, "before"))))
                                .then(Commands.literal("after").executes(c -> with(c, p -> Repick.check(p, "after")))))))
                // the code audit's checks (AuditChecks): what a brewing stand would brew, tick by tick; notes left open on purpose
                .then(Commands.literal("brewwatch")
                        .then(Commands.literal("start").then(Commands.argument("bottle", ItemArgument.item(e.getBuildContext()))
                                .then(Commands.argument("ingredient", ItemArgument.item(e.getBuildContext())).executes(c -> {
                                    try {
                                        return say(c, AuditChecks.brewWatchStart(ItemArgument.getItem(c, "bottle").createItemStack(1, false),
                                                ItemArgument.getItem(c, "ingredient").createItemStack(1, false)));
                                    } catch (com.mojang.brigadier.exceptions.CommandSyntaxException ex) { return say(c, "can't make that item: " + ex.getMessage()); }
                                }))))
                        .then(Commands.literal("report").executes(c -> say(c, AuditChecks.brewWatchReport()))))
                .then(Commands.literal("brewstand")
                        .then(Commands.literal("start").then(Commands.argument("bottle", ItemArgument.item(e.getBuildContext()))
                                .then(Commands.argument("ingredient", ItemArgument.item(e.getBuildContext())).executes(c -> {
                                    try {
                                        return say(c, AuditChecks.brewStandStart(c.getSource().getLevel(), standPlace(c),
                                                ItemArgument.getItem(c, "bottle").createItemStack(1, false), ItemArgument.getItem(c, "ingredient").createItemStack(1, false)));
                                    } catch (com.mojang.brigadier.exceptions.CommandSyntaxException ex) { return say(c, "can't make that item: " + ex.getMessage()); }
                                }))))
                        .then(Commands.literal("report").executes(c -> say(c, AuditChecks.brewStandReport())))
                        .then(Commands.literal("bench").then(Commands.argument("bottle", ItemArgument.item(e.getBuildContext()))
                                .then(Commands.argument("ingredient", ItemArgument.item(e.getBuildContext()))
                                        .then(Commands.argument("rounds", IntegerArgumentType.integer(1, 10000000)).executes(c -> {
                                            try {
                                                return say(c, AuditChecks.brewStandBench(c.getSource().getLevel(), standPlace(c),
                                                        ItemArgument.getItem(c, "bottle").createItemStack(1, false), ItemArgument.getItem(c, "ingredient").createItemStack(1, false),
                                                        IntegerArgumentType.getInteger(c, "rounds")));
                                            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException ex) { return say(c, "can't make that item: " + ex.getMessage()); }
                                        }))))))
                // how strong creatures are as the game has them (StrengthChecks; step 5, divine_scaling)
                .then(Commands.literal("strength")
                        .then(Commands.literal("dump").then(Commands.argument("label", StringArgumentType.word())
                                .executes(c -> say(c, StrengthChecks.dump(c.getSource().getServer().overworld(), StringArgumentType.getString(c, "label"))))
                                .then(Commands.argument("dimension", DimensionArgument.dimension())
                                        .executes(c -> say(c, StrengthChecks.dump(DimensionArgument.getDimension(c, "dimension"), StringArgumentType.getString(c, "label")))))))
                        .then(Commands.literal("keep").executes(c -> say(c, StrengthChecks.keep(c.getSource().getServer().overworld()))))
                        .then(Commands.literal("kept").then(Commands.argument("label", StringArgumentType.word())
                                .executes(c -> say(c, StrengthChecks.kept(c.getSource().getServer(), StringArgumentType.getString(c, "label"))))))
                        .then(Commands.literal("wither").then(Commands.argument("label", StringArgumentType.word())
                                .executes(c -> say(c, StrengthChecks.wither(c.getSource().getServer().overworld(), StringArgumentType.getString(c, "label"))))))
                        .then(Commands.literal("fight").then(Commands.argument("label", StringArgumentType.word()).then(Commands.argument("seconds", IntegerArgumentType.integer(1, 120))
                                .executes(c -> say(c, StrengthFights.start(c.getSource().getServer().overworld(), StringArgumentType.getString(c, "label"), IntegerArgumentType.getInteger(c, "seconds"))))
                                .then(Commands.literal("only").then(Commands.argument("pattern", StringArgumentType.greedyString()).executes(c -> say(c, StrengthFights.start(c.getSource().getServer().overworld(),
                                        StringArgumentType.getString(c, "label"), IntegerArgumentType.getInteger(c, "seconds"), StringArgumentType.getString(c, "pattern"))))))
                                .then(Commands.argument("dimension", DimensionArgument.dimension()).executes(c -> say(c, StrengthFights.start(DimensionArgument.getDimension(c, "dimension"),
                                        StringArgumentType.getString(c, "label"), IntegerArgumentType.getInteger(c, "seconds"))))))))
                        .then(Commands.literal("player").then(Commands.argument("player", StringArgumentType.word()).then(Commands.argument("label", StringArgumentType.word())
                                .executes(c -> with(c, p -> StrengthChecks.player(p, StringArgumentType.getString(c, "label")))))))
                        .then(Commands.literal("dies").then(Commands.argument("player", StringArgumentType.word()).executes(c -> with(c, TestPlayers::dies))))
                        .then(Commands.literal("leavestheend").then(Commands.argument("player", StringArgumentType.word()).executes(c -> with(c, TestPlayers::leavesTheEnd))))
                        .then(Commands.literal("hurt").then(Commands.argument("player", StringArgumentType.word()).then(Commands.argument("health", DoubleArgumentType.doubleArg(0.5))
                                .executes(c -> with(c, p -> { p.setHealth((float) DoubleArgumentType.getDouble(c, "health")); return p.getHealth() + " of " + p.getMaxHealth() + " health left"; })))))
                        .then(Commands.literal("items").then(Commands.argument("label", StringArgumentType.word())
                                .executes(c -> say(c, StrengthItems.dump(StringArgumentType.getString(c, "label"))))))
                        .then(Commands.literal("last").executes(c -> say(c, LastInLine.order())))
                        .then(Commands.literal("cases").then(Commands.argument("player", StringArgumentType.word()).executes(c -> with(c, StrengthCases::all))))
                        .then(Commands.literal("ready").executes(c -> say(c, StrengthCases.ready())))
                        .then(Commands.literal("uses").then(Commands.argument("label", StringArgumentType.word())
                                .executes(c -> say(c, StrengthUses.start(c.getSource().getServer().overworld(), StringArgumentType.getString(c, "label"), null)))
                                .then(Commands.argument("pattern", StringArgumentType.greedyString()).executes(c -> say(c, StrengthUses.start(c.getSource().getServer().overworld(), StringArgumentType.getString(c, "label"), StringArgumentType.getString(c, "pattern")))))))
                        .then(Commands.literal("wield").then(Commands.argument("player", StringArgumentType.word()).then(Commands.argument("label", StringArgumentType.word())
                                .executes(c -> with(c, p -> StrengthItems.wield(p, StringArgumentType.getString(c, "label")))))))
                        .then(Commands.literal("bench").then(Commands.argument("rounds", IntegerArgumentType.integer(1, 1000))
                                .executes(c -> say(c, StrengthChecks.bench(c.getSource().getServer().overworld(), IntegerArgumentType.getInteger(c, "rounds"))))))
                        .then(Commands.literal("orphan").then(Commands.argument("label", StringArgumentType.word()).then(Commands.argument("mob", ResourceArgument.resource(e.getBuildContext(), Registries.ENTITY_TYPE))
                                .executes(c -> say(c, StrengthFights.orphan(c.getSource().getServer().overworld(), StringArgumentType.getString(c, "label"), ResourceArgument.getEntityType(c, "mob").value()))))))
                        .then(Commands.literal("gear").then(Commands.argument("label", StringArgumentType.word()).then(Commands.argument("count", IntegerArgumentType.integer(1, 100000))
                                .executes(c -> say(c, StrengthChecks.gear(c.getSource().getServer().overworld(), StringArgumentType.getString(c, "label"), IntegerArgumentType.getInteger(c, "count")))))))
                        .then(Commands.literal("raid").then(Commands.argument("label", StringArgumentType.word())
                                .executes(c -> say(c, StrengthChecks.raid(c.getSource().getServer().overworld(), StringArgumentType.getString(c, "label"))))))
                        .then(Commands.literal("sight").then(Commands.argument("player", StringArgumentType.word())
                                .then(Commands.argument("mob", ResourceArgument.resource(e.getBuildContext(), Registries.ENTITY_TYPE))
                                        .then(Commands.argument("distance", IntegerArgumentType.integer(1, 120)).then(Commands.argument("label", StringArgumentType.word())
                                                .executes(c -> {
                                                    EntityType<?> type = ResourceArgument.getEntityType(c, "mob").value();
                                                    return with(c, p -> StrengthChecks.sight(p, type, IntegerArgumentType.getInteger(c, "distance"), StringArgumentType.getString(c, "label")));
                                                }))))))
                        .then(Commands.literal("status").executes(c -> say(c, StrengthChecks.status()))))
                .then(Commands.literal("plant").then(Commands.literal("unended").executes(c -> say(c, AuditChecks.plantUnended()))))
                .then(Commands.literal("bench").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.argument("rounds", IntegerArgumentType.integer(1, 10000))
                                .executes(c -> with(c, p -> Absence.bench(p, IntegerArgumentType.getInteger(c, "rounds"))))))));
    }

    /** Where the test's brewing stand goes: in the air beside whoever gave the command, out of the way. */
    private static net.minecraft.core.BlockPos standPlace(CommandContext<CommandSourceStack> c) {
        return net.minecraft.core.BlockPos.containing(c.getSource().getPosition()).offset(2, 3, 0);
    }

    private static String give(CommandContext<CommandSourceStack> c, ServerPlayer p, int count) {
        try { return TestPlayers.give(p, ItemArgument.getItem(c, "item").createItemStack(count, false)); }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException ex) { return "can't make that item: " + ex.getMessage(); }
    }

    /** Runs something for the player the command names ("-": whoever is online). */
    private static int with(CommandContext<CommandSourceStack> c, Function<ServerPlayer, String> action) {
        String name = StringArgumentType.getString(c, "player");
        ServerPlayer p = TestPlayers.resolve(c.getSource().getServer(), name.equals("-") ? null : name);
        if (p == null) {
            c.getSource().sendFailure(Component.literal("testkit: no player " + (name.equals("-") ? "online" : "called " + name) + " (make one with /testkit player spawn NAME)"));
            return 0;
        }
        return say(c, action.apply(p));
    }

    private static int say(CommandContext<CommandSourceStack> c, String msg) {
        c.getSource().sendSuccess(() -> Component.literal("testkit: " + msg), false);
        return 1;
    }
}
