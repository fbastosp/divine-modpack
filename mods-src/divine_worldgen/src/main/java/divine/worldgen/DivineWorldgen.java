package divine.worldgen;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.level.levelgen.Heightmap;
import divine.worldgen.portal.Trips;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Divine Worldgen (D-022, prototype): structures, features and natural spawns gated by stage and dimension at
 * generation time. Rules: config/divine_worldgen.json. Commands (op level 2): /divineworldgen reload | status |
 * stage list | stage unlock NAME | stage lock NAME | era | tp COPY | spawns CATEGORY | survey NAME (X Z | here) RADIUS.
 * Overworld copies: see Copies.
 */
@Mod(DivineWorldgen.MOD_ID)
public final class DivineWorldgen {
    public static final String MOD_ID = "divine_worldgen";
    public static final Logger LOG = LogUtils.getLogger();
    private static final List<Survey> SURVEYS = new ArrayList<>();

    public DivineWorldgen() {
        MinecraftForge.EVENT_BUS.register(this);
        // the stages live in divine_stage (D-015, D-040): every change there, of the open stages or of what belongs to
        // each, redoes what the rules remember; so does a datapack reload (a rule on a tag may cover other things now)
        divine.stage.Stages.onChange(change -> {
            if (!change.stages()) LOG.info("divine_worldgen: {}", Rules.load(configFile())); // /divine reload reads this mod's settings again too
            Rules.setUnlocked(change.open());
        });
        divine.stage.Stages.onDatapackReload(server -> {
            Rules.clearCache();
            Rates.recompute("datapack reload"); // a rule on a tag may name other things now
        });
        // the overworld copies' datapack, offered whenever the server builds its datapack list (see Copies)
        FMLJavaModLoadingContext.get().getModEventBus().addListener((AddPackFindersEvent e) -> {
            if (e.getPackType() == PackType.SERVER_DATA) e.addRepositorySource(Copies.packSource());
        });
        EraNetwork.register();
        // biome values in the dimensions' lists (D-061 to D-063): at "about to start", after every mod's usual handlers (mods add their
        // entries to the lists then) and before TerraBlender's, at the lowest priority, copies a list into its own trees (its folder edits those)
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOW, ListValues::onAboutToStart);
        // the copies' portals (D-023, D-092): their block, and which portals there are, at mod setup on both sides
        divine.worldgen.portal.CopyPortalBlock.BLOCKS.register(FMLJavaModLoadingContext.get().getModEventBus());
        FMLJavaModLoadingContext.get().getModEventBus().addListener((net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent e) -> e.enqueueWork(Portals::register));
    }

    static Path configFile() { return FMLPaths.CONFIGDIR.get().resolve("divine_worldgen.json"); }

    /*
     * Timing matters: a new world's spawn area generates while the server starts, between "about to start" and
     * "starting". So the rules load at "about to start" (Forge has just applied the biome modifiers), and the saved
     * stages when the overworld loads, which is also before the spawn search and the spawn area.
     */
    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent e) {
        BiomeValues.forget(); // C-08: the stopped server and its world's record of biome values aren't held until the next world
        Trips.forgetAll();
    }

    @SubscribeEvent
    public void onServerAboutToStart(ServerAboutToStartEvent e) {
        BiomeValues.summary(e.getServer()); // the world's record of its biome values is read (or begun) before any dimension's map is set up
        Rules.setUnlocked(Set.of()); // nothing carried over from a previous world in this game session
        Copies.newRun();
        CopyTags.newRun();
        Shadows.newRun();
        StructureSpots.newRun();
        LOG.info("divine_worldgen: {}", Rules.load(configFile()));
        LOG.info("divine_worldgen: {} indexed", BiomeRebuild.index(e.getServer()));
    }

    @SubscribeEvent
    public void onLevelLoad(LevelEvent.Load e) {
        if (!(e.getLevel() instanceof ServerLevel l)) return;
        Dimensions.register(l);
        if (l.dimension() == Level.OVERWORLD) { // the world's stages, read by divine_stage, before the spawn area generates
            divine.stage.Stages.load(l.getServer());
            Rules.setUnlocked(divine.stage.Stages.open());
        }
        ClimateScale.apply(l); // this world's climate zones, wider or narrower (biome rates, D-058); before any chunk generates
        Copies.patchGenerator(l); // a copy decorates from pristine vanilla plus its allowed mods; before any chunk generates
        Eras.attach(l);
        AsOverworld.attach(l); // a copy's own phantoms, patrols, cats, sieges and trader (D-094)
        Placed.attach(l); // the record of what was ever placed here, read by searches (D-081); before any chunk generates
    }

    @SubscribeEvent
    public void onLevelUnload(LevelEvent.Unload e) {
        if (!(e.getLevel() instanceof ServerLevel l)) return;
        Dimensions.unregister(l);
        Copies.forgetGenerator(l);
        Eras.detach(l);
        Placed.detach(l);
        AsOverworld.detach(l);
    }

    /** A night slept through in a copy is over everywhere (D-094): last in line, so another mod's say on the time counts. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onSlept(net.minecraftforge.event.level.SleepFinishedTimeEvent e) { AsOverworld.slept(e); }

    /** The F3 era line: the client hears about the era of the chunk its player is in, when that changes. And the player's trip through a copy's portal. */
    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p)) return;
        Trips.tick(p);
        EraNetwork.update(p);
    }

    @SubscribeEvent
    public void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) {
        EraNetwork.forget(e.getEntity().getUUID());
        Trips.forget(e.getEntity().getUUID());
    }

    /** A player joined: their game is told the server's portal settings, to compare with its own (C-13). */
    @SubscribeEvent
    public void onLogin(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) EraNetwork.joined(p);
    }

    /**
     * A copy's igniter item used on a block lights the portal frame around the space next to the clicked face. If it
     * does, the click ends there (flint and steel places no fire); if not, the item does what it usually does.
     */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.HIGH)
    public void onUseItemOnBlock(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) {
        var stack = e.getItemStack();
        if (e.getLevel().isClientSide() || e.getFace() == null || !Portals.isIgniter(stack.getItem())) return;
        if (!Portals.light(e.getLevel(), e.getPos().relative(e.getFace()), stack.getItem())) return;
        if (stack.isDamageableItem()) stack.hurtAndBreak(1, e.getEntity(), p -> p.broadcastBreakEvent(e.getHand()));
        e.setCanceled(true);
        e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
    }

    /*
     * Spawn lists are filtered before the game picks a mob, in two places (see SpawnFilter): ChunkGeneratorMixin for
     * ordinary spawning, NaturalSpawnerMixin for animals placed with new land.
     */

    /**
     * Safety net after the pick, for spawning paths that skip those lists (a mob added through Forge's spawn event by
     * another mod, a mod's own spawner). With filtering on, locked mobs rarely get this far; with spawnMode "check"
     * this is the whole mechanism (the old way, kept for comparison). Spawners, summons, eggs and scripts are never
     * touched.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onSpawnCheck(MobSpawnEvent.SpawnPlacementCheck e) {
        if (!Rules.active()) return;
        MobSpawnType t = e.getSpawnType();
        if (t != MobSpawnType.NATURAL && t != MobSpawnType.CHUNK_GENERATION) return;
        if (SpawnFilter.blocked(e.getEntityType(), e.getLevel().getLevel().dimension(), true)) e.setResult(Event.Result.DENY);
    }

    /**
     * Mobs placed by structures as they generate: a locked mod's mobs stay out even when another mod's (or vanilla's)
     * structure places them, e.g. Illager Invasion's illagers in its rewritten woodland mansion rooms. Spawners and
     * summons aren't touched (they aren't "structure" spawns).
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onStructureMob(MobSpawnEvent.FinalizeSpawn e) {
        if (!Rules.active() || e.getSpawnType() != MobSpawnType.STRUCTURE) return;
        if (SpawnFilter.blocked(e.getEntity().getType(), e.getLevel().getLevel().dimension(), true)) e.setSpawnCancelled(true);
    }

    /**
     * Mods can add mobs to a spawn list at the last moment, after the rules filtered it. A left-out or locked mod's
     * entries are taken out again here, still before the pick, so no spawn slot is spent on a mob that would be refused.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLateSpawnList(net.minecraftforge.event.level.LevelEvent.PotentialSpawns e) {
        if (!Rules.active() || !(e.getLevel() instanceof ServerLevel level)) return;
        for (var entry : List.copyOf(e.getSpawnerDataList()))
            if (SpawnFilter.blocked(entry.type, level.dimension(), false)) e.removeSpawnerData(entry);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onJoin(EntityJoinLevelEvent e) {
        // a left-out mod's creature appearing on its own, however its mod spawned it
        if (!e.getLevel().isClientSide() && !ModScope.mayJoin(e.getLevel(), e.getEntity(), e.loadedFromDisk())) { e.setCanceled(true); return; }
        if (!SURVEYS.isEmpty() && !e.loadedFromDisk()) SURVEYS.get(0).onJoin(e.getEntity());
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase == TickEvent.Phase.START) ModScope.newTick();
        else Trips.serverTick(e.getServer());
        if (e.phase != TickEvent.Phase.END || SURVEYS.isEmpty()) return;
        Survey s = SURVEYS.get(0);
        s.tick();
        if (s.done) SURVEYS.remove(0);
    }

    // ------------------------------------------------------------------ commands
    @SubscribeEvent
    public void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("divineworldgen").requires(s -> s.hasPermission(2))
                .then(Commands.literal("reload").executes(c -> say(c, "rules: " + Rules.load(configFile()))))
                .then(Commands.literal("status").executes(c -> say(c, "unlocked stages: " + Rules.unlocked()
                        + "; surveys queued: " + SURVEYS.size() + (SURVEYS.isEmpty() ? "" : " (" + SURVEYS.get(0).progress() + ")"))))
                .then(Commands.literal("stage")
                        .then(Commands.literal("list").executes(c -> say(c, "unlocked: " + divine.stage.Stages.open())))
                        .then(Commands.literal("unlock").then(Commands.argument("name", StringArgumentType.word()).executes(c -> stage(c, true))))
                        .then(Commands.literal("lock").then(Commands.argument("name", StringArgumentType.word()).executes(c -> stage(c, false)))))
                .then(Commands.literal("structure").then(Commands.argument("id", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                        .executes(DivineWorldgen::structureInfo)))
                .then(Commands.literal("testportal").then(Commands.argument("copy", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Copies.ids(), b))
                        .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).executes(c -> {
                            String name = StringArgumentType.getString(c, "copy");
                            var copy = Copies.all().stream().filter(x -> x.id().equals(name)).findFirst();
                            if (copy.isEmpty()) return say(c, "no copy named " + name);
                            return say(c, "portal to " + name + ": " + Portals.test(c.getSource().getLevel(), copy.get(),
                                    net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "pos")));
                        }))))
                .then(Commands.literal("portals").executes(c -> say(c, Trips.summary(c.getSource().getServer()))))
                .then(Commands.literal("copies").executes(c -> say(c, AsOverworld.describe(c.getSource().getServer()))))
                .then(Commands.literal("terrain").executes(DivineWorldgen::terrainInfo))
                .then(Commands.literal("pairs").executes(c -> say(c, Pairs.summary(true))))
                .then(Commands.literal("cost").executes(c -> say(c, ModScope.cost() + "; " + ModScope.benchmark(c.getSource().getLevel().getChunkAt(BlockPos.containing(c.getSource().getPosition())), BlockPos.containing(c.getSource().getPosition()))
                        + "; " + HookCounts.summary())))
                .then(Commands.literal("spawncheck").then(Commands.argument("mod", StringArgumentType.word()).executes(DivineWorldgen::spawnCheck)))
                .then(Commands.literal("compare").then(Commands.argument("with", net.minecraft.commands.arguments.DimensionArgument.dimension())
                        .then(Commands.argument("radius", IntegerArgumentType.integer(0, 8))
                                .executes(c -> compare(c, net.minecraft.commands.arguments.DimensionArgument.getDimension(c, "with"), IntegerArgumentType.getInteger(c, "radius"))))))
                .then(Commands.literal("snapshot").then(Commands.argument("name", StringArgumentType.word())
                        .then(Commands.argument("radius", IntegerArgumentType.integer(0, 8))
                                .executes(c -> snapshot(c, StringArgumentType.getString(c, "name"), IntegerArgumentType.getInteger(c, "radius"))))))
                .then(Commands.literal("blocks").then(Commands.argument("radius", IntegerArgumentType.integer(0, 8))
                        .executes(c -> blocks(c, IntegerArgumentType.getInteger(c, "radius")))))
                .then(Commands.literal("ores").then(Commands.argument("radius", IntegerArgumentType.integer(0, 6))
                        .executes(c -> ores(c, IntegerArgumentType.getInteger(c, "radius")))))
                .then(Commands.literal("decorations").then(Commands.argument("biome", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                        .executes(c -> decorations(c, net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "biome")))))
                .then(Commands.literal("starts").then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                        .executes(c -> starts(c, IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "z"))))))
                .then(Commands.literal("find").then(Commands.argument("structure", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                        .executes(c -> find(c, net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "structure")))))
                .then(Commands.literal("era").executes(c -> {
                    BlockPos pos = BlockPos.containing(c.getSource().getPosition());
                    return say(c, "chunk " + (pos.getX() >> 4) + ", " + (pos.getZ() >> 4) + " in " + c.getSource().getLevel().dimension().location()
                            + ": " + Eras.describe(Eras.at(c.getSource().getLevel().dimension(), new net.minecraft.world.level.ChunkPos(pos))));
                }))
                .then(Commands.literal("tp").then(Commands.argument("copy", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.stream.Stream.concat(Copies.ids().stream(), java.util.stream.Stream.of("overworld")), b))
                        .executes(DivineWorldgen::tp)))
                .then(Commands.literal("spawns").then(Commands.argument("category", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(MobCategory.values()).map(MobCategory::getName), b))
                        .executes(DivineWorldgen::spawns)))
                .then(Commands.literal("survey").then(Commands.argument("name", StringArgumentType.word())
                        // "here": around where the command runs (from the server console or RCON: the world spawn)
                        .then(Commands.literal("here").then(Commands.argument("radius", IntegerArgumentType.integer(0, 128))
                                .executes(c -> { BlockPos p = BlockPos.containing(c.getSource().getPosition()); return survey(c, p.getX(), p.getZ(), false); })
                                .then(Commands.literal("starts").executes(c -> { BlockPos p = BlockPos.containing(c.getSource().getPosition()); return survey(c, p.getX(), p.getZ(), true); }))))
                        .then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                                .then(Commands.argument("radius", IntegerArgumentType.integer(0, 128))
                                        .executes(c -> survey(c, IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "z"), false))
                                        // "starts": only as far as structure starts, a large square cheaply (counting structures)
                                        .then(Commands.literal("starts").executes(c -> survey(c, IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "z"), true)))
                                        // "settle S": the land generated first, counted S seconds later (mods that decorate a chunk after it is made)
                                        .then(Commands.literal("settle").then(Commands.argument("seconds", IntegerArgumentType.integer(0, 600))
                                                .executes(c -> survey(c, IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "z"), false,
                                                        IntegerArgumentType.getInteger(c, "seconds"))))))))))
                // biome values (D-058, D-061 to D-063): the world's record, the measure of a dimension's biome map, the land against it,
                // what the list edit did here (and where), and where entries tie on the map and in the land
                .then(Commands.literal("biomes")
                        .then(Commands.literal("values").executes(c -> say(c, "Biome values: " + BiomeValues.summary(c.getSource().getServer()),
                                "biome values: " + BiomeValues.summary(c.getSource().getServer()) + "; " + BiomeValues.describe(c.getSource().getServer()))))
                        .then(Commands.literal("plan").then(Commands.argument("name", StringArgumentType.word())
                                .executes(c -> say(c, ListValues.plan(c.getSource().getLevel(), StringArgumentType.getString(c, "name"), msg -> LOG.info("divine_worldgen: {}", msg))))))
                        // the biome the land holds at a place (its chunk made if it isn't), and at the surface of that column: where /locate pointed
                        .then(Commands.literal("at").then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos()).executes(c -> {
                            ServerLevel level = c.getSource().getLevel();
                            BlockPos p = net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "pos");
                            var chunk = level.getChunk(p.getX() >> 4, p.getZ() >> 4);
                            int y = Math.max(level.getMinBuildHeight(), Math.min(level.getMaxBuildHeight() - 1, p.getY()));
                            int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, p.getX() & 15, p.getZ() & 15);
                            var qx = net.minecraft.core.QuartPos.fromBlock(p.getX());
                            var qz = net.minecraft.core.QuartPos.fromBlock(p.getZ());
                            String here = chunk.getNoiseBiome(qx, net.minecraft.core.QuartPos.fromBlock(y), qz).unwrapKey().map(k -> k.location().toString()).orElse("?");
                            String ground = chunk.getNoiseBiome(qx, net.minecraft.core.QuartPos.fromBlock(top), qz).unwrapKey().map(k -> k.location().toString()).orElse("?");
                            return say(c, "the land at " + p.getX() + " " + y + " " + p.getZ() + " in " + level.dimension().location() + ": " + here + "; at its surface (y " + top + "): " + ground);
                        })))
                        .then(Commands.literal("land").then(Commands.argument("name", StringArgumentType.word())
                                .then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                                        .then(Commands.argument("radius", IntegerArgumentType.integer(0, 16))
                                                .executes(c -> {
                                                    try {
                                                        return say(c, BiomeLand.check(c.getSource().getLevel(), StringArgumentType.getString(c, "name"), IntegerArgumentType.getInteger(c, "x"),
                                                                IntegerArgumentType.getInteger(c, "z"), IntegerArgumentType.getInteger(c, "radius")));
                                                    } catch (Exception ex) {
                                                        LOG.error("divine_worldgen: the biome land check failed", ex);
                                                        return say(c, "biome land check failed: " + ex);
                                                    }
                                                }))))))
                        .then(Commands.literal("map").then(Commands.argument("name", StringArgumentType.word())
                                .then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                                        .then(Commands.argument("half", IntegerArgumentType.integer(64, 200000)).then(Commands.argument("step", IntegerArgumentType.integer(4, 4096))
                                                .executes(c -> say(c, BiomeMap.start(c.getSource().getLevel(), StringArgumentType.getString(c, "name"),
                                                        IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "z"),
                                                        IntegerArgumentType.getInteger(c, "half"), IntegerArgumentType.getInteger(c, "step"),
                                                        msg -> LOG.info("divine_worldgen: {}", msg))))))))))
                        .then(Commands.literal("ties").then(Commands.argument("name", StringArgumentType.word())
                                .then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                                        .then(Commands.argument("half", IntegerArgumentType.integer(64, 200000)).then(Commands.argument("step", IntegerArgumentType.integer(4, 4096))
                                                .executes(c -> say(c, ListValues.ties(c.getSource().getLevel(), StringArgumentType.getString(c, "name"),
                                                        IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "z"),
                                                        IntegerArgumentType.getInteger(c, "half"), IntegerArgumentType.getInteger(c, "step"),
                                                        msg -> LOG.info("divine_worldgen: {}", msg))))))))))
                        .then(Commands.literal("landties").then(Commands.argument("name", StringArgumentType.word())
                                .then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                                        .then(Commands.argument("radius", IntegerArgumentType.integer(0, 16))
                                                .executes(c -> {
                                                    try {
                                                        return say(c, ListValues.landTies(c.getSource().getLevel(), StringArgumentType.getString(c, "name"), IntegerArgumentType.getInteger(c, "x"),
                                                                IntegerArgumentType.getInteger(c, "z"), IntegerArgumentType.getInteger(c, "radius")));
                                                    } catch (Exception ex) {
                                                        LOG.error("divine_worldgen: the land ties check failed", ex);
                                                        return say(c, "land ties check failed: " + ex);
                                                    }
                                                })))))))
                // the values by stage (step 6): what is in force, and everything the rates test reads
                .then(Commands.literal("rates").executes(DivineWorldgen::rates)
                        .then(Commands.literal("dump").then(Commands.argument("name", StringArgumentType.word())
                                .executes(c -> RatesDump.write(c.getSource().getServer(), StringArgumentType.getString(c, "name"), msg -> say(c, msg)))))));
    }

    private static int survey(CommandContext<CommandSourceStack> c, int x, int z, boolean startsOnly) { return survey(c, x, z, startsOnly, 0); }

    private static int survey(CommandContext<CommandSourceStack> c, int x, int z, boolean startsOnly, int settleSeconds) {
        ServerLevel level = c.getSource().getLevel();
        int radius = IntegerArgumentType.getInteger(c, "radius");
        if (!startsOnly && radius > 64) return say(c, "a full survey goes up to radius 64 (\"starts\" up to 128)");
        Survey s = new Survey(StringArgumentType.getString(c, "name"), level, x, z, radius, startsOnly, settleSeconds);
        SURVEYS.add(s);
        return say(c, "survey queued: " + s.progress() + (startsOnly ? " (structure starts only)" : settleSeconds > 0 ? " (counted " + settleSeconds + " s after it is made)" : "")
                + " in " + level.dimension().location() + " around " + x + ", " + z);
    }

    /** "/divineworldgen rates": the values by stage in force, and in this dimension the structures and features whose rate isn't 1. */
    private static int rates(CommandContext<CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        com.google.gson.JsonObject here = Rates.describe(level.dimension());
        int s = here.getAsJsonObject("structures").size(), f = here.getAsJsonObject("features").size(), k = here.getAsJsonObject("kinds").size();
        String own = StructureSpots.summary();
        String kinds = Rates.kindsRun(level.dimension());
        return say(c, "Rates: " + Rates.summary() + ". Here: " + s + " structure(s), " + f + " feature(s) and " + k + " kind(s) of mods' own generators not at 1"
                        + (kinds.isEmpty() ? "" : "; since the world loaded (or the last survey) " + kinds) + (own == null ? "" : ". All dimensions, since the world loaded (or the last survey): " + own),
                "rates: " + Rates.summary() + "; in " + level.dimension().location() + ": " + here + (kinds.isEmpty() ? "" : "; " + kinds) + (own == null ? "" : "; " + own));
    }

    /**
     * The nearest generated structure of this id (the search /locate makes, without commands that mods redirect, as
     * YUNG's do for the vanilla structures they replace), with where its box lies.
     */
    private static int find(CommandContext<CommandSourceStack> c, net.minecraft.resources.ResourceLocation id) {
        ServerLevel level = c.getSource().getLevel();
        var registry = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
        var holder = registry.getHolder(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.STRUCTURE, id));
        if (holder.isEmpty()) return say(c, "no structure " + id);
        BlockPos from = BlockPos.containing(c.getSource().getPosition());
        var found = level.getChunkSource().getGenerator().findNearestMapStructure(level, net.minecraft.core.HolderSet.direct(holder.get()), from, 100, false);
        if (found == null) return say(c, level.dimension().location() + ": no " + id + " near " + from.getX() + " " + from.getZ());
        BlockPos p = found.getFirst();
        var start = level.getChunk(p.getX() >> 4, p.getZ() >> 4, net.minecraft.world.level.chunk.ChunkStatus.STRUCTURE_STARTS).getStartForStructure(holder.get().value());
        String box = start == null || !start.isValid() ? "unknown" : "x " + start.getBoundingBox().minX() + ".." + start.getBoundingBox().maxX()
                + " y " + start.getBoundingBox().minY() + ".." + start.getBoundingBox().maxY() + " z " + start.getBoundingBox().minZ() + ".." + start.getBoundingBox().maxZ();
        return say(c, id.getPath() + ": " + (int) Math.sqrt(p.distSqr(new BlockPos(from.getX(), p.getY(), from.getZ()))) + " blocks away, at " + p.getX() + " " + p.getZ(), level.dimension().location() + ": " + id + " at " + p.getX() + " " + p.getZ() + " ("
                + (int) Math.sqrt(p.distSqr(new BlockPos(from.getX(), p.getY(), from.getZ()))) + " blocks), box " + box);
    }

    /**
     * What this dimension plants in a biome: the features its generator uses for it, counted by mod, with the ones
     * that aren't vanilla's by name, and how many of them are the dimension's own versions (Shadows).
     */
    private static int decorations(CommandContext<CommandSourceStack> c, net.minecraft.resources.ResourceLocation id) {
        ServerLevel level = c.getSource().getLevel();
        var biomes = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        var holder = biomes.getHolder(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BIOME, id));
        if (holder.isEmpty()) return say(c, "no biome " + id);
        var placed = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.PLACED_FEATURE);
        var settings = level.getChunkSource().getGenerator().getBiomeGenerationSettings(holder.get());
        java.util.Map<String, Integer> byMod = new java.util.TreeMap<>();
        java.util.Set<String> modded = new java.util.TreeSet<>();
        int total = 0, own = 0;
        for (var step : settings.features())
            for (var f : step) {
                total++;
                net.minecraft.resources.ResourceLocation fid = placed.getKey(f.value());
                if (fid == null) { fid = Shadows.idOf(f.value()); if (fid != null) own++; }
                String ns = fid == null ? "(unnamed)" : fid.getNamespace();
                byMod.merge(ns, 1, Integer::sum);
                if (fid != null && !"minecraft".equals(ns)) modded.add(fid.toString());
            }
        return say(c, id.getPath() + " here: " + total + " decorations (" + counts(byMod) + ")", level.dimension().location() + ": " + id + " has " + total + " features, by mod " + byMod + "; own versions: " + own + "; not vanilla's: " + modded);
    }

    /** The structures that start in the chunk at this block position, with where their boxes lie (generates the chunk's structure starts). */
    private static int starts(CommandContext<CommandSourceStack> c, int x, int z) {
        ServerLevel level = c.getSource().getLevel();
        var chunk = level.getChunk(x >> 4, z >> 4, net.minecraft.world.level.chunk.ChunkStatus.STRUCTURE_STARTS);
        var registry = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
        StringBuilder out = new StringBuilder();
        chunk.getAllStarts().forEach((structure, start) -> {
            if (!start.isValid()) return;
            var box = start.getBoundingBox();
            if (out.length() > 0) out.append("; ");
            out.append(registry.getKey(structure)).append(" x ").append(box.minX()).append("..").append(box.maxX())
                    .append(" y ").append(box.minY()).append("..").append(box.maxY()).append(" z ").append(box.minZ()).append("..").append(box.maxZ());
        });
        return say(c, level.dimension().location() + " chunk " + (x >> 4) + "," + (z >> 4) + ": " + (out.length() == 0 ? "no structure starts" : out));
    }

    /**
     * Where this dimension's terrain comes from: its terrain settings as the game uses them, followed through every
     * density function they reach, and the mods those mention (functions, noises, blocks, biomes), counting each
     * distinct id once. A copy's renamed files (divine_worldgen:COPY/NS/PATH) count as "NS (copied)". Vanilla terrain
     * mentions only minecraft; Tectonic's reaches tectonic, Terralith's terralith.
     */
    private static int terrainInfo(CommandContext<CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        if (!(level.getChunkSource().getGenerator() instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator n))
            return say(c, level.dimension().location() + " doesn't use noise terrain");
        var settings = n.generatorSettings();
        var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, level.registryAccess());
        var functions = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DENSITY_FUNCTION);
        var id = java.util.regex.Pattern.compile("\"([a-z0-9_.\\-]+):([a-z0-9_./\\-]+)\"");
        java.util.Set<String> seen = new java.util.HashSet<>();
        java.util.ArrayDeque<String> todo = new java.util.ArrayDeque<>();
        todo.add(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.DIRECT_CODEC.encodeStart(ops, settings.value()).result().map(Object::toString).orElse(""));
        java.util.Map<String, Integer> mentions = new java.util.TreeMap<>();
        while (!todo.isEmpty()) {
            var m = id.matcher(todo.poll());
            while (m.find()) {
                String full = m.group(1) + ":" + m.group(2);
                if (!seen.add(full)) continue;
                String ns = m.group(1);
                String[] parts = m.group(2).split("/");
                if (MOD_ID.equals(ns) && parts.length >= 3) ns = parts[1] + " (copied)"; // a copy's renamed file
                mentions.merge(ns, 1, Integer::sum);
                // a density function: follow it
                var rl = net.minecraft.resources.ResourceLocation.tryParse(full);
                var fn = rl == null ? null : functions.get(rl);
                if (fn != null) net.minecraft.world.level.levelgen.DensityFunction.DIRECT_CODEC.encodeStart(ops, fn).result().ifPresent(j -> todo.add(j.toString()));
            }
        }
        // the biomes the dimension can have (after TerraBlender and Blueprint), by mod, with one of each mod's as an example
        java.util.Map<String, Integer> biomes = new java.util.TreeMap<>();
        java.util.Map<String, String> examples = new java.util.TreeMap<>();
        for (var b : n.getBiomeSource().possibleBiomes())
            b.unwrapKey().ifPresent(k -> {
                biomes.merge(k.location().getNamespace(), 1, Integer::sum);
                examples.merge(k.location().getNamespace(), k.location().toString(), (a, x) -> a.compareTo(x) <= 0 ? a : x);
            });
        var type = level.dimensionType();
        return say(c, "Terrain here: " + shapers(mentions) + ". Biomes: " + counts(biomes), level.dimension().location() + ": terrain settings " + settings.unwrapKey().map(k -> k.location().toString()).orElse("(inline)")
                + ", height " + type.minY() + " to " + (type.minY() + type.height()) + ", sea level " + settings.value().seaLevel()
                + "; they mention " + mentions + "; biomes by mod " + biomes + "; for example " + examples);
    }

    /**
     * Why a structure does or doesn't show up in this dimension: its biome tag, the biomes this dimension sees for it
     * (a copy: vanilla's own tag plus its allowed mods), how many of those this world can have, and its placements.
     */
    private static int structureInfo(CommandContext<CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        net.minecraft.resources.ResourceLocation id = net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "id");
        var holder = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE)
                .getHolder(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.STRUCTURE, id));
        if (holder.isEmpty()) return say(c, "no structure " + id);
        var structure = holder.get().value();
        var raw = structure.biomes();
        var seen = CopyTags.structureBiomes(level.dimension(), structure);
        var possible = level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes();
        List<String> here = seen.stream().filter(possible::contains).map(h -> h.unwrapKey().map(k -> k.location().toString()).orElse("?")).toList();
        int placements = level.getChunkSource().getGeneratorState().getPlacementsForStructure(holder.get()).size();
        return say(c, id.getPath() + ": " + (Rules.blocked(Rules.Kind.STRUCTURE, level.dimension(), id, List::of, false) ? "locked or not allowed here" : here.isEmpty() ? "can't generate here (none of its biomes)" : "can generate here, in " + here.size() + " biome" + (here.size() == 1 ? "" : "s")), id + " in " + level.dimension().location() + ": biomes as loaded " + raw.unwrapKey().map(k -> "#" + k.location()).orElse("(a fixed list)")
                + ", " + raw.size() + " as loaded, " + seen.size() + " seen here; possible in this world: " + here.size()
                + (here.isEmpty() ? "" : " " + here.subList(0, Math.min(5, here.size()))) + "; placements: " + placements
                + (Rules.blocked(Rules.Kind.STRUCTURE, level.dimension(), id, List::of, false) ? "; blocked by the rules" : "")
                + "; layout state known as: " + CopyTags.stateOf(level.getChunkSource().getGeneratorState()) + ", generator recognised as: " + Copies.copyOf(level.getChunkSource().getGenerator()));
    }

    /** For testing until the portals exist: "/divineworldgen tp NAME" to a copy, "tp overworld" back; same x and z, on the surface. */
    private static int tp(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        String name = StringArgumentType.getString(c, "copy");
        ServerPlayer p = c.getSource().getPlayerOrException();
        ServerLevel target = c.getSource().getServer().getLevel(name.equals("overworld") ? Level.OVERWORLD : Copies.key(name));
        if (target == null) return say(c, "no copy named " + name + "; copies: " + Copies.ids());
        BlockPos at = p.blockPosition();
        target.getChunk(at.getX() >> 4, at.getZ() >> 4); // generate it, so the surface height is real
        int y = target.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
        p.teleportTo(target, at.getX() + 0.5, y, at.getZ() + 0.5, p.getYRot(), p.getXRot());
        return say(c, "to " + target.dimension().location() + " at " + at.getX() + ", " + y + ", " + at.getZ());
    }

    /** What ordinary spawning picks from where the command runs, after the rules: "/divineworldgen spawns creature". */
    private static int spawns(CommandContext<CommandSourceStack> c) {
        MobCategory cat = MobCategory.byName(StringArgumentType.getString(c, "category"));
        if (cat == null) return say(c, "unknown category; one of: " + Arrays.stream(MobCategory.values()).map(MobCategory::getName).toList());
        ServerLevel level = c.getSource().getLevel();
        BlockPos pos = BlockPos.containing(c.getSource().getPosition());
        Holder<Biome> biome = level.getBiome(pos);
        String where = biome.unwrapKey().map(k -> k.location().toString()).orElse("?");
        return say(c, cat.getName() + " at " + pos.toShortString() + " (" + where + "): "
                + SpawnFilter.describe(SpawnFilter.effectiveAt(level, pos, cat), biome, cat, level.dimension()));
    }

    private static int stage(CommandContext<CommandSourceStack> c, boolean open) {
        String name = StringArgumentType.getString(c, "name");
        boolean changed = divine.stage.Stages.set(c.getSource().getServer(), name, open); // the same as /divine stage
        return say(c, (open ? "unlocked " : "locked ") + name + (changed ? "" : " (no change)") + "; unlocked now: " + Rules.unlocked());
    }

    /**
     * What the land around the command is made of: every block from y 40 up to the surface in the chunks within the
     * radius (generated if need be), counted by block, and the biomes by column. For comparing the same land in two
     * dimensions or two setups.
     */
    private static int blocks(CommandContext<CommandSourceStack> c, int radius) {
        ServerLevel level = c.getSource().getLevel();
        BlockPos from = BlockPos.containing(c.getSource().getPosition());
        java.util.Map<String, Integer> blocks = new java.util.TreeMap<>(), biomes = new java.util.TreeMap<>();
        long heights = 0;
        int columns = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int cx = (from.getX() >> 4) - radius; cx <= (from.getX() >> 4) + radius; cx++)
            for (int cz = (from.getZ() >> 4) - radius; cz <= (from.getZ() >> 4) + radius; cz++) {
                var chunk = level.getChunk(cx, cz);
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                    int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                    heights += top;
                    columns++;
                    biomes.merge(level.getBiome(at.set(cx * 16 + x, top, cz * 16 + z)).unwrapKey().map(k -> k.location().toString()).orElse("?"), 1, Integer::sum);
                    for (int y = 40; y <= top; y++) {
                        var state = chunk.getBlockState(at.set(cx * 16 + x, y, cz * 16 + z));
                        if (!state.isAir()) blocks.merge(net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(state.getBlock()).toString(), 1, Integer::sum);
                    }
                }
            }
        return say(c, level.dimension().location() + " around " + from.getX() + " " + from.getZ() + ": average surface y " + heights / Math.max(1, columns)
                + "; biomes " + biomes + "; blocks " + blocks);
    }

    /**
     * The ores in the chunks around the command, at every height (generated if need be), per chunk, with the era of the
     * land at the centre: to compare land made before a stage with land made after it (rates by stage, step 6).
     */
    private static int ores(CommandContext<CommandSourceStack> c, int radius) {
        ServerLevel level = c.getSource().getLevel();
        BlockPos from = BlockPos.containing(c.getSource().getPosition());
        java.util.Map<String, Integer> ores = new java.util.TreeMap<>();
        int chunks = 0;
        for (int cx = (from.getX() >> 4) - radius; cx <= (from.getX() >> 4) + radius; cx++)
            for (int cz = (from.getZ() >> 4) - radius; cz <= (from.getZ() >> 4) + radius; cz++) {
                chunks++;
                for (var section : level.getChunk(cx, cz).getSections()) {
                    if (section.hasOnlyAir()) continue;
                    for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                        var block = section.getBlockState(x, y, z).getBlock();
                        var key = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(block);
                        if (key != null && (key.getPath().endsWith("_ore") || key.getPath().equals("ancient_debris")))
                            ores.merge(key.getPath().replace("deepslate_", "").replace("_ore", ""), 1, Integer::sum);
                    }
                }
            }
        final int n = chunks;
        StringBuilder sb = new StringBuilder();
        ores.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue())
                .forEach(e -> sb.append(sb.length() == 0 ? "" : ", ").append(e.getKey()).append(' ').append(String.format(java.util.Locale.ROOT, "%.1f", e.getValue() / (double) n)));
        String era = Eras.describe(Eras.at(level.dimension(), new net.minecraft.world.level.ChunkPos(from)));
        return say(c, "Ore blocks per chunk in the " + chunks + " chunks around you (land " + era + "): " + (sb.length() == 0 ? "none" : sb),
                level.dimension().location() + " around " + from.getX() + " " + from.getZ() + ", " + chunks + " chunks, land " + era + ": ore blocks per chunk " + sb);
    }

    /**
     * The same land in two dimensions, block by block: every block and every column's biome in the chunks within the
     * radius (generated if need be), here against the other dimension at the same coordinates. For checking that a
     * copy on the same seed is the same world as the mod's own overworld.
     */
    private static int compare(CommandContext<CommandSourceStack> c, ServerLevel other, int radius) {
        ServerLevel level = c.getSource().getLevel();
        BlockPos from = BlockPos.containing(c.getSource().getPosition());
        java.util.Map<String, Integer> pairs = new java.util.HashMap<>(), biomePairs = new java.util.HashMap<>();
        long total = 0, different = 0;
        int columns = 0, biomeDifferent = 0, heightDifferent = 0, chunksDifferent = 0, chunks = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        var names = net.minecraftforge.registries.ForgeRegistries.BLOCKS;
        for (int cx = (from.getX() >> 4) - radius; cx <= (from.getX() >> 4) + radius; cx++)
            for (int cz = (from.getZ() >> 4) - radius; cz <= (from.getZ() >> 4) + radius; cz++) {
                var a = level.getChunk(cx, cz);
                var b = other.getChunk(cx, cz);
                long before = different;
                chunks++;
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                    columns++;
                    int top = Math.max(a.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), b.getHeight(Heightmap.Types.WORLD_SURFACE, x, z));
                    if (a.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) != b.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z)) heightDifferent++;
                    at.set(cx * 16 + x, top, cz * 16 + z);
                    var ba = level.getBiome(at).unwrapKey().map(k -> k.location().toString()).orElse("?");
                    var bb = other.getBiome(at).unwrapKey().map(k -> k.location().toString()).orElse("?");
                    if (!ba.equals(bb)) { biomeDifferent++; biomePairs.merge(ba + " / " + bb, 1, Integer::sum); }
                    for (int y = level.getMinBuildHeight(); y <= top; y++) {
                        at.setY(y);
                        var sa = a.getBlockState(at);
                        var sb = b.getBlockState(at);
                        total++;
                        if (sa.getBlock() != sb.getBlock()) {
                            different++;
                            pairs.merge(names.getKey(sa.getBlock()).getPath() + " / " + names.getKey(sb.getBlock()).getPath(), 1, Integer::sum);
                        }
                    }
                }
                if (different != before) chunksDifferent++;
            }
        java.util.function.Function<java.util.Map<String, Integer>, String> top = m -> m.entrySet().stream()
                .sorted((x, y) -> y.getValue() - x.getValue()).limit(12).map(e -> e.getKey() + " " + e.getValue()).toList().toString();
        return say(c, level.dimension().location() + " against " + other.dimension().location() + " around " + from.getX() + " " + from.getZ()
                + ": blocks " + total + ", different " + different + "; chunks " + chunks + ", with a difference " + chunksDifferent
                + "; columns " + columns + ", biome different " + biomeDifferent + ", ground height different " + heightDifferent
                + "; most common (here / there): " + top.apply(pairs) + "; biomes: " + top.apply(biomePairs));
    }

    /**
     * The land around the command against a saved snapshot of the same coordinates: the first call with a name saves
     * every block and every column's biome (divine_worldgen/snapshot-NAME.bin); later calls, in any dimension or after
     * a restart with a fresh world, compare with it. For "is this the same world, block for block".
     */
    private static int snapshot(CommandContext<CommandSourceStack> c, String name, int radius) {
        ServerLevel level = c.getSource().getLevel();
        BlockPos from = BlockPos.containing(c.getSource().getPosition());
        int n = 2 * radius + 1, minY = level.getMinBuildHeight(), height = level.getMaxBuildHeight() - minY;
        java.util.List<String> palette = new java.util.ArrayList<>();
        java.util.Map<Object, Integer> ids = new java.util.IdentityHashMap<>();
        java.util.Map<String, Integer> biomeIds = new java.util.HashMap<>();
        int[] blocks = new int[n * n * 256 * height], biomes = new int[n * n * 256];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int i = 0, j = 0;
        for (int cx = (from.getX() >> 4) - radius; cx <= (from.getX() >> 4) + radius; cx++)
            for (int cz = (from.getZ() >> 4) - radius; cz <= (from.getZ() >> 4) + radius; cz++) {
                var chunk = level.getChunk(cx, cz);
                for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
                    int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                    String biome = level.getBiome(at.set(cx * 16 + x, 64, cz * 16 + z)).unwrapKey().map(k -> k.location().toString()).orElse("?");
                    biomes[j++] = biomeIds.computeIfAbsent("b:" + biome, k -> { palette.add(k); return palette.size() - 1; });
                    for (int y = 0; y < height; y++) {
                        var block = chunk.getBlockState(at.set(cx * 16 + x, minY + y, cz * 16 + z)).getBlock();
                        Integer id = ids.get(block);
                        if (id == null) {
                            var key = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(block);
                            palette.add("minecraft".equals(key.getNamespace()) ? key.getPath() : key.toString()); // a mod's block keeps its mod's name
                            id = palette.size() - 1;
                            ids.put(block, id);
                        }
                        blocks[i++] = id;
                    }
                }
            }
        java.util.Map<String, Integer> modded = new java.util.TreeMap<>(); // blocks of mods in this land, by mod
        int[] perId = new int[palette.size()];
        for (int v : blocks) perId[v]++;
        for (int k = 0; k < perId.length; k++) { String s = palette.get(k); if (perId[k] > 0 && !s.startsWith("b:") && s.contains(":")) modded.merge(s.substring(0, s.indexOf(':')), perId[k], Integer::sum); }
        java.nio.file.Path file = net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get().resolve(MOD_ID).resolve("snapshot-" + name + ".bin");
        try {
            if (!java.nio.file.Files.exists(file)) {
                java.nio.file.Files.createDirectories(file.getParent());
                try (var out = new java.io.DataOutputStream(new java.util.zip.GZIPOutputStream(java.nio.file.Files.newOutputStream(file)))) {
                    out.writeInt(from.getX() >> 4); out.writeInt(from.getZ() >> 4); out.writeInt(radius); out.writeInt(height);
                    out.writeInt(palette.size());
                    for (String s : palette) out.writeUTF(s);
                    for (int v : biomes) out.writeShort(v);
                    for (int v : blocks) out.writeShort(v);
                }
                return say(c, "snapshot " + name + " saved from " + level.dimension().location() + ": " + blocks.length + " blocks; mods' blocks here " + modded);
            }
            try (var in = new java.io.DataInputStream(new java.util.zip.GZIPInputStream(java.nio.file.Files.newInputStream(file)))) {
                if (in.readInt() != from.getX() >> 4 || in.readInt() != from.getZ() >> 4 || in.readInt() != radius || in.readInt() != height)
                    return say(c, "snapshot " + name + " was taken somewhere else or with another radius");
                String[] theirs = new String[in.readInt()];
                for (int k = 0; k < theirs.length; k++) theirs[k] = in.readUTF();
                java.util.Map<String, Integer> pairs = new java.util.HashMap<>();
                int biomeDifferent = 0, chunksDifferent = 0;
                long different = 0, solidDifferent = 0;
                for (int k = 0; k < biomes.length; k++) if (!theirs[in.readUnsignedShort()].equals(palette.get(biomes[k]))) biomeDifferent++;
                boolean[] chunkDiffers = new boolean[n * n];
                for (int k = 0; k < blocks.length; k++) {
                    String a = palette.get(blocks[k]), b = theirs[in.readUnsignedShort()];
                    if (a.equals(b)) continue;
                    different++;
                    chunkDiffers[k / (256 * height)] = true;
                    pairs.merge(a + " / " + b, 1, Integer::sum);
                }
                for (boolean d : chunkDiffers) if (d) chunksDifferent++;
                String top = pairs.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(10).map(e -> e.getKey() + " " + e.getValue()).toList().toString();
                return say(c, level.dimension().location() + " against snapshot " + name + ": blocks " + blocks.length + ", different " + different
                        + "; chunks " + n * n + ", with a difference " + chunksDifferent + "; columns " + biomes.length + ", biome different " + biomeDifferent
                        + "; most common (here / snapshot): " + top + "; mods' blocks here " + modded);
            }
        } catch (java.io.IOException ex) {
            return say(c, "snapshot " + name + ": " + ex);
        }
    }

    /**
     * Asks every mob of a mod whether its own spawn rules would let it spawn where the command runs (as a natural
     * spawn), and says how many agree. For comparing a copy with the overworld: mods often ask "is this the overworld?"
     * in those rules.
     */
    private static int spawnCheck(CommandContext<CommandSourceStack> c) {
        String mod = StringArgumentType.getString(c, "mod");
        ServerLevel level = c.getSource().getLevel();
        BlockPos pos = BlockPos.containing(c.getSource().getPosition());
        int types = 0;
        java.util.List<String> yes = new java.util.ArrayList<>();
        for (var e : net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getEntries()) {
            if (!e.getKey().location().getNamespace().equals(mod)) continue;
            types++;
            try {
                if (net.minecraft.world.entity.SpawnPlacements.checkSpawnRules(e.getValue(), level, MobSpawnType.NATURAL, pos, level.getRandom())) yes.add(e.getKey().location().getPath());
            } catch (RuntimeException ex) { /* a rule that needs more than a position: not counted */ }
        }
        java.util.Collections.sort(yes);
        return say(c, level.dimension().location() + " at " + pos.toShortString() + ": " + yes.size() + " of " + types + " " + mod + " mobs may spawn: " + yes);
    }

    /** A player gets the short answer; the console (tests, logs) gets the full one. */
    private static int say(CommandContext<CommandSourceStack> c, String brief, String full) {
        if (c.getSource().getEntity() == null) return say(c, full);
        c.getSource().sendSuccess(() -> Component.literal(brief), false);
        return Command.SINGLE_SUCCESS;
    }

    /** "45 vanilla, 4 terralith" from counts by mod. */
    private static String counts(java.util.Map<String, Integer> byMod) {
        StringBuilder out = new StringBuilder();
        byMod.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue())
                .forEach(e -> out.append(out.length() == 0 ? "" : ", ").append(e.getValue()).append(' ').append("minecraft".equals(e.getKey()) ? "vanilla" : e.getKey()));
        return out.toString();
    }

    /** The mods a dimension's terrain mentions, vanilla aside: "terralith", or "vanilla" when there are none. */
    private static String shapers(java.util.Map<String, Integer> mentions) {
        java.util.Set<String> mods = new java.util.TreeSet<>();
        for (String k : mentions.keySet()) { String m = k.replace(" (copied)", ""); if (!"minecraft".equals(m)) mods.add(m); }
        return mods.isEmpty() ? "vanilla" : String.join(", ", mods);
    }

    private static int say(CommandContext<CommandSourceStack> c, String msg) {
        c.getSource().sendSuccess(() -> Component.literal("divine_worldgen: " + msg), true);
        return Command.SINGLE_SUCCESS;
    }
}
