package divine.worldgen;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraftforge.fml.ModList;

/**
 * Tectonic lowers ocean monuments in code (30 blocks by default, to sit on its deeper ocean floor), in every
 * dimension. Where Tectonic isn't allowed, the terrain is vanilla's and that buries them under the sea floor, so there
 * the monument is raised back by the same amount as it is placed. The two shifts add up to none in either order.
 * (Its other code-side tweak that reaches every dimension, a higher snow line, is left to its config.)
 */
public final class TectonicCompat {
    private static final ThreadLocal<ResourceKey<Level>> PLACING = new ThreadLocal<>();
    private static volatile boolean failed;

    private TectonicCompat() { }

    /** A structure is being placed in this dimension (ChunkGeneratorMixin). */
    public static void enter(ResourceKey<Level> dim) { PLACING.set(dim); }

    public static void exit() { PLACING.remove(); }

    /** An ocean monument's starting box, raised back where Tectonic isn't allowed. */
    public static BoundingBox monument(BoundingBox box) {
        ResourceKey<Level> dim = PLACING.get();
        if (dim == null || !Rules.active() || !Rules.dimensionExcludes(dim, "tectonic")) return box;
        int offset = monumentOffset();
        return offset == 0 ? box : box.moved(0, -offset, 0);
    }

    /** Tectonic's monument offset as its config has it now, or 0 (not installed, switched off, or unreadable). */
    private static int monumentOffset() {
        if (failed || !ModList.get().isLoaded("tectonic")) return 0;
        try {
            Object state = Class.forName("dev.worldgen.tectonic.config.ConfigHandler").getMethod("getState").invoke(null);
            Object general = state.getClass().getField("general").get(state);
            if (!general.getClass().getField("modEnabled").getBoolean(general)) return 0;
            Object oceans = state.getClass().getField("oceans").get(state);
            return oceans.getClass().getField("monumentOffset").getInt(oceans);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            failed = true;
            DivineWorldgen.LOG.warn("divine_worldgen: could not read Tectonic's monument offset; monuments stay where Tectonic puts them", ex);
            return 0;
        }
    }
}
