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
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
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
 * stage list | stage unlock NAME | stage lock NAME | spawns CATEGORY | survey NAME (X Z | here) RADIUS.
 */
@Mod(DivineWorldgen.MOD_ID)
public final class DivineWorldgen {
    public static final String MOD_ID = "divine_worldgen";
    static final Logger LOG = LogUtils.getLogger();
    private static final List<Survey> SURVEYS = new ArrayList<>();

    public DivineWorldgen() {
        MinecraftForge.EVENT_BUS.register(this);
    }

    static Path configFile() { return FMLPaths.CONFIGDIR.get().resolve("divine_worldgen.json"); }

    /*
     * Timing matters: a new world's spawn area generates while the server starts, between "about to start" and
     * "starting". So the rules load at "about to start" (Forge has just applied the biome modifiers), and the saved
     * stages when the overworld loads, which is also before the spawn search and the spawn area.
     */
    @SubscribeEvent
    public void onServerAboutToStart(ServerAboutToStartEvent e) {
        Rules.setUnlocked(Set.of()); // nothing carried over from a previous world in this game session
        LOG.info("divine_worldgen: {}", Rules.load(configFile()));
        LOG.info("divine_worldgen: {} indexed", SpawnFilter.indexModifiers(e.getServer()));
    }

    @SubscribeEvent
    public void onLevelLoad(LevelEvent.Load e) {
        if (!(e.getLevel() instanceof ServerLevel l)) return;
        Dimensions.register(l);
        if (l.dimension() == Level.OVERWORLD) Rules.setUnlocked(StageStore.get(l.getServer()).unlocked());
    }

    @SubscribeEvent
    public void onLevelUnload(LevelEvent.Unload e) { if (e.getLevel() instanceof ServerLevel l) Dimensions.unregister(l); }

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

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onJoin(EntityJoinLevelEvent e) {
        if (!SURVEYS.isEmpty() && !e.loadedFromDisk()) SURVEYS.get(0).onJoin(e.getEntity());
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent e) {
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
                        .then(Commands.literal("list").executes(c -> say(c, "unlocked: " + StageStore.get(c.getSource().getServer()).unlocked())))
                        .then(Commands.literal("unlock").then(Commands.argument("name", StringArgumentType.word()).executes(c -> stage(c, true))))
                        .then(Commands.literal("lock").then(Commands.argument("name", StringArgumentType.word()).executes(c -> stage(c, false)))))
                .then(Commands.literal("spawns").then(Commands.argument("category", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(MobCategory.values()).map(MobCategory::getName), b))
                        .executes(DivineWorldgen::spawns)))
                .then(Commands.literal("survey").then(Commands.argument("name", StringArgumentType.word())
                        // "here": around where the command runs (from the server console or RCON: the world spawn)
                        .then(Commands.literal("here").then(Commands.argument("radius", IntegerArgumentType.integer(0, 64))
                                .executes(c -> { BlockPos p = BlockPos.containing(c.getSource().getPosition()); return survey(c, p.getX(), p.getZ()); })))
                        .then(Commands.argument("x", IntegerArgumentType.integer()).then(Commands.argument("z", IntegerArgumentType.integer())
                                .then(Commands.argument("radius", IntegerArgumentType.integer(0, 64))
                                        .executes(c -> survey(c, IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "z")))))))));
    }

    private static int survey(CommandContext<CommandSourceStack> c, int x, int z) {
        ServerLevel level = c.getSource().getLevel();
        Survey s = new Survey(StringArgumentType.getString(c, "name"), level, x, z, IntegerArgumentType.getInteger(c, "radius"));
        SURVEYS.add(s);
        return say(c, "survey queued: " + s.progress() + " in " + level.dimension().location() + " around " + x + ", " + z);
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
        boolean changed = StageStore.get(c.getSource().getServer()).set(name, open);
        return say(c, (open ? "unlocked " : "locked ") + name + (changed ? "" : " (no change)") + "; unlocked now: " + Rules.unlocked());
    }

    private static int say(CommandContext<CommandSourceStack> c, String msg) {
        c.getSource().sendSuccess(() -> Component.literal("divine_worldgen: " + msg), true);
        return Command.SINGLE_SUCCESS;
    }
}
