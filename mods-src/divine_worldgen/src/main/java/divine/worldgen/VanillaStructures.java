package divine.worldgen;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraftforge.fml.ModList;

import java.util.List;
import java.util.Map;

/**
 * Some mods switch vanilla structures off in code, in every dimension, to place their own versions instead: each of
 * YUNG's "Better ..." mods cancels vanilla's placement of its structure type. In a dimension that leaves such a mod
 * out (a copy that doesn't allow it, or the main overworld when its blacklist names it), the vanilla structure is
 * placed as vanilla places it (ChunkGeneratorVanillaStructuresMixin), so a vanilla copy has its strongholds,
 * mineshafts, monuments, temples and witch huts.
 */
public final class VanillaStructures {
    /** mod id -> the structure types it switches off everywhere */
    private static final Map<String, List<StructureType<?>>> SWITCHED_OFF = Map.of(
            "betteroceanmonuments", List.of(StructureType.OCEAN_MONUMENT),
            "betterstrongholds", List.of(StructureType.STRONGHOLD),
            "bettermineshafts", List.of(StructureType.MINESHAFT),
            "betterdeserttemples", List.of(StructureType.DESERT_PYRAMID),
            "betterjungletemples", List.of(StructureType.JUNGLE_TEMPLE),
            "betterwitchhuts", List.of(StructureType.SWAMP_HUT),
            "betterfortresses", List.of(StructureType.FORTRESS));

    private VanillaStructures() { }

    /** Whether this structure is one an installed mod switches off, in a dimension that leaves that mod out. */
    public static boolean restoreHere(ResourceKey<Level> dim, Structure structure) {
        if (dim == null || !Rules.active()) return false;
        StructureType<?> type = structure.type();
        for (Map.Entry<String, List<StructureType<?>>> e : SWITCHED_OFF.entrySet())
            if (e.getValue().contains(type) && ModList.get().isLoaded(e.getKey()) && Rules.dimensionExcludes(dim, e.getKey())) return true;
        return false;
    }
}
