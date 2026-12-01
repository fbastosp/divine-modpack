package divine.worldgen;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraftforge.fml.ModList;

/**
 * Tectonic changes two things in code, in every dimension, to fit its taller mountains and deeper oceans: ocean
 * monuments sit lower (30 blocks by default) and the snow line starts higher (128 blocks by default). Where Tectonic
 * isn't allowed the terrain isn't its own, so both are undone there by applying the opposite shift; two shifts add up
 * to none in either order, so it doesn't matter whose code runs first.
 *
 * The snow line is part of vanilla's "how cold is it at this block" calculation, which doesn't know its dimension. The
 * dimension comes from what the thread is doing: ticking a level, decorating a chunk, or, on a thread doing neither
 * (the client drawing rain or snow), what the server last told this client about the dimension it is in.
 */
public final class TectonicCompat {
    public static final int CLIENT = 0, TICK = 1, DECORATION = 2, COMMAND = 3;
    private static final String[] SOURCES = { "client", "level ticks", "chunk decoration", "commands" };

    private static final class Climate {
        int depth;
        final boolean[] off = new boolean[8];
        final int[] source = new int[8];
    }

    private static final ThreadLocal<ResourceKey<Level>> PLACING = new ThreadLocal<>();
    private static final ThreadLocal<Climate> CLIMATE = ThreadLocal.withInitial(Climate::new);
    private static final long[] UNDONE = new long[4];
    private static volatile Boolean installed;
    private static volatile boolean failed;
    private static volatile int snowOffset;
    private static volatile long snowOffsetReadAt;

    /** Client side: the dimension this player is in leaves Tectonic out (told by the server, EraNetwork). */
    public static volatile boolean clientOff;

    private TectonicCompat() { }

    /** A structure is being placed in this dimension (ChunkGeneratorMixin). */
    public static void enter(ResourceKey<Level> dim) { PLACING.set(dim); }

    public static void exit() { PLACING.remove(); }

    /** An ocean monument's starting box, raised back where Tectonic isn't allowed. */
    public static BoundingBox monument(BoundingBox box) {
        ResourceKey<Level> dim = PLACING.get();
        if (dim == null || !leavesOut(dim)) return box;
        int offset = monumentOffset();
        return offset == 0 ? box : box.moved(0, -offset, 0);
    }

    /** Whether this dimension's rules leave Tectonic out, when Tectonic is installed. */
    public static boolean leavesOut(ResourceKey<Level> dim) {
        return dim != null && installed() && Rules.active() && Rules.dimensionExcludes(dim, "tectonic");
    }

    /** This thread now works for this dimension (a level's tick, a chunk's decoration, a command), until exitClimate. */
    public static void enterClimate(ResourceKey<Level> dim, int source) {
        Climate c = CLIMATE.get();
        if (c.depth < c.off.length) {
            c.off[c.depth] = leavesOut(dim);
            c.source[c.depth] = source;
        }
        c.depth++;
    }

    public static void exitClimate() {
        Climate c = CLIMATE.get();
        if (c.depth > 0) c.depth--;
    }

    /** How far to move the snow line back down here: Tectonic's offset where Tectonic is left out, else 0. */
    public static int snowShift() {
        if (!installed()) return 0;
        Climate c = CLIMATE.get();
        int at = Math.min(c.depth, c.off.length) - 1;
        boolean off = at >= 0 ? c.off[at] : clientOff;
        if (!off) return 0;
        int offset = snowOffset();
        if (offset != 0) UNDONE[at >= 0 ? c.source[at] : CLIENT]++;
        return offset;
    }

    /** For /divineworldgen snowline: how often the snow line was put back, by what the thread was doing. */
    public static String undone() {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < UNDONE.length; i++) out.append(i == 0 ? "" : ", ").append(SOURCES[i]).append(' ').append(UNDONE[i]);
        return out.toString();
    }

    private static boolean installed() {
        Boolean b = installed;
        if (b != null) return b;
        ModList mods = ModList.get();
        if (mods == null) return false; // too early to know
        return installed = mods.isLoaded("tectonic");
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

    /** Tectonic's monument offset as its config has it now, or 0 (not installed, switched off, or unreadable). */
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
        if (failed || !installed()) return null;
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
}
