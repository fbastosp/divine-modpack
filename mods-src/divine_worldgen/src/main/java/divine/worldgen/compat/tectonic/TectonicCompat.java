package divine.worldgen.compat.tectonic;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import divine.worldgen.DivineWorldgen;
import divine.worldgen.HookCounts;
import divine.worldgen.LeftOut;
import divine.worldgen.WorkingFor;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;

import java.util.EnumSet;
import java.util.Set;

/**
 * Tectonic changes two things in code, in every dimension, to fit its taller mountains and deeper oceans: ocean
 * monuments sit lower (30 blocks by default) and the snow line starts higher (128 blocks by default). Where Tectonic
 * isn't allowed the terrain isn't its own, so both are undone there by applying the opposite shift; two shifts add up
 * to none in either order, so it doesn't matter whose code runs first (D-025).
 * <p>
 * Everything divine_worldgen has for Tectonic is in this folder (D-050): this class, its three hooks on vanilla code
 * (mixin/, config divine/worldgen/compat/tectonic/mixins.json) and its command. The snow line is part of vanilla's "how
 * cold is it at this block" calculation, which doesn't know its dimension: the dimension is the one the thread works
 * for (WorkingFor: ticking a level, decorating a chunk, building a structure, a command), and on a thread doing none
 * of these (the client drawing rain or snow), the player's, as the server last told the player's game (LeftOut). Declared when Tectonic is
 * installed. Checked against Tectonic 3.0.17.
 */
@Mod.EventBusSubscriber(modid = DivineWorldgen.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TectonicCompat {
    static final String MOD = "tectonic";
    /** The moments whose dimension the snow line follows: a level's tick, a chunk's decoration, a structure being built (a ruined portal asks whether its spot is cold), a command. */
    private static final Set<WorkingFor.Doing> CLIMATE = EnumSet.of(WorkingFor.Doing.TICK, WorkingFor.Doing.DECORATION, WorkingFor.Doing.PLACING, WorkingFor.Doing.COMMAND);
    private static final Set<WorkingFor.Doing> PLACING = EnumSet.of(WorkingFor.Doing.PLACING);
    private static final String[] SOURCES = { "client", "level ticks", "chunk decoration", "commands", "structure placement" };
    private static final long[] UNDONE = new long[5];

    /** The snow line put back, by what the thread was doing (client, level ticks, chunk decoration, commands). */
    static final HookCounts.Hook SNOW_LINE = HookCounts.hook(MOD + "|snowLine", "client", "levelTicks", "chunkDecoration", "commands", "structurePlacement");
    /** Ocean monuments raised back to vanilla's depth. */
    static final HookCounts.Hook MONUMENT = HookCounts.hook(MOD + "|monument", "raised");

    private static volatile boolean installed;
    private static volatile boolean failed;
    private static volatile int snowOffset;
    private static volatile long snowOffsetReadAt;

    private TectonicCompat() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        if (!ModList.get().isLoaded(MOD)) return;
        installed = true;
        LeftOut.watch(MOD); // the player's game is told whether its dimension leaves Tectonic out
    }

    /** An ocean monument's starting box (StructurePieceMixin), raised back where Tectonic isn't allowed. */
    public static BoundingBox monument(BoundingBox box) {
        if (!installed) return box;
        WorkingFor.Entry e = WorkingFor.current(PLACING);
        if (e == null || !e.leavesOut(MOD)) return box;
        int offset = monumentOffset();
        if (offset == 0) return box;
        MONUMENT.count(e.dimension(), 0);
        return box.moved(0, -offset, 0);
    }

    /** How far to move the snow line back down here (BiomeMixin, FrozenTemperatureMixin): Tectonic's offset where Tectonic is left out, else 0. */
    public static int snowShift() {
        if (!installed) return 0;
        WorkingFor.Entry e = WorkingFor.current(CLIMATE);
        boolean off = e != null ? e.leavesOut(MOD) : LeftOut.byPlayersDimension(MOD);
        if (!off) return 0;
        int offset = snowOffset();
        if (offset != 0) {
            int source = e == null ? 0 : switch (e.doing()) { case TICK -> 1; case DECORATION -> 2; case COMMAND -> 3; case PLACING -> 4; };
            UNDONE[source]++;
            SNOW_LINE.count(e == null ? null : e.dimension(), source);
        }
        return offset;
    }

    /** For /divineworldgen snowline: how often the snow line was put back, by what the thread was doing. */
    static String undone() {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < UNDONE.length; i++) out.append(i == 0 ? "" : ", ").append(SOURCES[i]).append(' ').append(UNDONE[i]);
        return out.toString();
    }

    /** Tectonic's snow offset as its config has it, re-read once a second (it can change in its config screen). */
    private static int snowOffset() {
        long now = System.nanoTime();
        if (snowOffsetReadAt != 0 && now - snowOffsetReadAt < 1_000_000_000L) return snowOffset;
        snowOffsetReadAt = now == 0 ? 1 : now;
        Object general = section("general");
        try {
            return snowOffset = general == null ? 0 : general.getClass().getField("snowStartOffset").getInt(general);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return snowOffset = fail(ex);
        }
    }

    /** Tectonic's monument offset as its config has it now, or 0 (switched off, or unreadable). */
    private static int monumentOffset() {
        Object general = section("general"), oceans = section("oceans");
        try {
            if (general == null || oceans == null || !general.getClass().getField("modEnabled").getBoolean(general)) return 0;
            return oceans.getClass().getField("monumentOffset").getInt(oceans);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return fail(ex);
        }
    }

    private static Object section(String name) {
        if (failed || !installed) return null;
        try {
            Object state = Class.forName("dev.worldgen.tectonic.config.ConfigHandler").getMethod("getState").invoke(null);
            return state.getClass().getField(name).get(state);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            fail(ex);
            return null;
        }
    }

    private static int fail(Exception ex) {
        if (!failed) DivineWorldgen.LOG.warn("divine_worldgen: could not read Tectonic's config; its monument depth and snow line stay as Tectonic sets them", ex);
        failed = true;
        return 0;
    }

    /** Its command, /divineworldgen snowline, added to our command while Tectonic is installed. */
    @Mod.EventBusSubscriber(modid = DivineWorldgen.MOD_ID)
    public static final class CommandRegistration {
        private CommandRegistration() { }

        @SubscribeEvent
        public static void register(RegisterCommandsEvent e) {
            if (!installed) return;
            // joins the general /divineworldgen (same name: the game merges the two), with the same permission
            e.getDispatcher().register(Commands.literal("divineworldgen").requires(s -> s.hasPermission(2))
                    .then(Commands.literal("snowline").executes(TectonicCompat::snowLine)));
        }
    }

    /**
     * Where snow starts in this dimension, in a biome that is the same everywhere (windswept hills: vanilla's line is
     * near y 120), at the command's column; and how often Tectonic's higher snow line was put back so far, by what
     * the thread was doing.
     */
    private static int snowLine(CommandContext<CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        Biome biome = level.registryAccess().registryOrThrow(Registries.BIOME).get(Biomes.WINDSWEPT_HILLS);
        if (biome == null) { c.getSource().sendSuccess(() -> Component.literal("divine_worldgen: no windswept hills biome"), true); return Command.SINGLE_SUCCESS; }
        BlockPos from = BlockPos.containing(c.getSource().getPosition());
        int line = line(level, biome, from, WorkingFor.Doing.COMMAND);
        int built = line(level, biome, from, WorkingFor.Doing.PLACING); // what a structure being built here asks (a ruined portal: is it cold?)
        return say(c, (line < 0 ? "No snow at any height here (in windswept hills)" : "Snow starts at y " + line + " here (in windswept hills)")
                        + "; a structure being built here sees " + (built < 0 ? "none" : "y " + built),
                level.dimension().location() + ": snow from y " + (line < 0 ? "none up to 448" : String.valueOf(line)) + " in windswept hills at " + from.getX() + " " + from.getZ()
                        + "; as a structure being built here sees it: snow from y " + (built < 0 ? "none up to 448" : String.valueOf(built))
                        + "; Tectonic's snow line put back: " + undone());
    }

    /** Where snow starts in windswept hills at this column, asked while the thread works for this dimension doing this. */
    private static int line(ServerLevel level, Biome biome, BlockPos from, WorkingFor.Doing doing) {
        WorkingFor.enter(level.dimension(), doing);
        try {
            for (int y = 64; y <= 448; y++) if (biome.coldEnoughToSnow(new BlockPos(from.getX(), y, from.getZ()))) return y;
            return -1;
        } finally {
            WorkingFor.exit();
        }
    }

    /** A player gets the short answer; the console (tests, logs) gets the full one (as the rest of /divineworldgen). */
    private static int say(CommandContext<CommandSourceStack> c, String brief, String full) {
        boolean player = c.getSource().getEntity() != null;
        String text = player ? brief : "divine_worldgen: " + full;
        c.getSource().sendSuccess(() -> Component.literal(text), !player);
        return Command.SINGLE_SUCCESS;
    }
}
