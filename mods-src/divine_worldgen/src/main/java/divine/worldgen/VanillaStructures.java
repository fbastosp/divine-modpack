package divine.worldgen;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Some mods switch vanilla structures off in code, in every dimension, to place their own versions instead (YUNG's
 * "Better ..." mods each cancel vanilla's placement of their structure type). In a dimension that leaves such a mod
 * out (a copy that doesn't allow it, or the main overworld when its blacklist names it), the vanilla structure is
 * placed as vanilla places it (ChunkGeneratorVanillaStructuresMixin), so a vanilla copy has its strongholds,
 * mineshafts, monuments, temples and witch huts. Which mod switches off what is declared by each mod's folder
 * (compat/, D-050) when the mod is installed; this class names no mod.
 */
public final class VanillaStructures {
    /** mod id -> the structure types it switches off everywhere, as its folder declared them */
    private static final Map<String, List<StructureType<?>>> SWITCHED_OFF = new ConcurrentHashMap<>();

    private VanillaStructures() { }

    /** A mod's folder: this installed mod switches these vanilla structure types off in code, in every dimension. */
    public static void switchedOff(String mod, StructureType<?>... types) {
        SWITCHED_OFF.put(mod, List.of(types));
        DivineWorldgen.LOG.info("divine_worldgen: {} switches vanilla's {} off in code; placed as vanilla places them where {} is left out",
                mod, java.util.Arrays.stream(types).map(t -> String.valueOf(net.minecraft.core.registries.BuiltInRegistries.STRUCTURE_TYPE.getKey(t))).toList(), mod);
    }

    /**
     * Whether an installed mod switches this vanilla structure off in code in this dimension (the dimension doesn't
     * leave that mod out): it never generates here, so a search leaves it out (Searches, D-081). Threads: searches (the
     * server thread, a search mod's own); the map is filled once, at mod construction.
     */
    public static boolean switchedOffHere(ResourceKey<Level> dim, Structure structure) {
        if (dim == null || SWITCHED_OFF.isEmpty()) return false;
        StructureType<?> type = structure.type();
        for (Map.Entry<String, List<StructureType<?>>> e : SWITCHED_OFF.entrySet())
            if (e.getValue().contains(type) && !(Rules.active() && Rules.dimensionExcludes(dim, e.getKey()))) return true;
        return false;
    }

    /** Whether this structure is one an installed mod switches off, in a dimension that leaves that mod out. */
    public static boolean restoreHere(ResourceKey<Level> dim, Structure structure) {
        if (dim == null || SWITCHED_OFF.isEmpty() || !Rules.active()) return false;
        StructureType<?> type = structure.type();
        for (Map.Entry<String, List<StructureType<?>>> e : SWITCHED_OFF.entrySet())
            if (e.getValue().contains(type) && Rules.dimensionExcludes(dim, e.getKey())) return true;
        return false;
    }
}
