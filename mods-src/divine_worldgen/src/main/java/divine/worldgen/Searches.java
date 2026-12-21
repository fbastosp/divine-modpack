package divine.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.Optional;
import java.util.Set;

/**
 * What a structure search leaves out (D-081): a structure that can't exist in the dimension right now. The search then
 * answers "not found" at once, as the game does for a structure none of whose biomes the dimension can have, instead of
 * walking every spot of its grid (2 to 3 minutes for 100 rings). It is asked afresh at every search, so the search after
 * a stage opens finds what the stage brings in. Can't exist:
 * - locked by a stage (D-031, as before);
 * - at rate 0 there with none of it ever placed there (Placed); at 0 after some were placed under an earlier stage, the
 *   search runs and finds those;
 * - a vanilla structure an installed mod switches off in code there (VanillaStructures); where that mod is left out (a
 *   copy) it is put back, so it is searched there.
 * Threads: the server thread for the game's searches, a search mod's own threads; it reads finished tables only (C-04).
 */
public final class Searches {
    private Searches() { }

    /** Whether a search in this dimension leaves this structure out. */
    public static boolean leaveOut(ResourceKey<Level> dim, Holder<Structure> structure) {
        Optional<ResourceKey<Structure>> key = structure.unwrapKey();
        if (key.isEmpty()) return false;
        ResourceLocation id = key.get().location();
        boolean locked = Rules.active() && Rules.blocked(Rules.Kind.STRUCTURE, dim, id,
                () -> structure.tags().map(t -> t.location().toString()).toList(), false);
        return cantExist(locked, Rates.noneHere(dim, structure.value()), Placed.never(dim, id), VanillaStructures.switchedOffHere(dim, structure.value()));
    }

    /**
     * Whether a structure can exist in this dimension right now, for what a finder lists and searches for (D-083): the
     * dimension places it at all (its set has a place there: the game gives it one when some structure of the set has a
     * biome the dimension can hold), its own biomes are among those the dimension can hold (in a copy, as the copy
     * reads them), and a search wouldn't leave it out (locked, at 0 and never placed, switched off here). The server
     * thread or a search's own (finished tables only).
     */
    public static boolean canExistHere(ServerLevel level, Holder<Structure> structure) {
        if (leaveOut(level.dimension(), structure)) return false;
        if (level.getChunkSource().getGeneratorState().getPlacementsForStructure(structure).isEmpty()) return false;
        Set<Holder<Biome>> possible = level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes();
        for (Holder<Biome> biome : CopyTags.structureBiomes(level.dimension(), structure.value(), structure.value().biomes())) {
            if (possible.contains(biome)) return true;
        }
        return false;
    }

    /** The rule, apart from the game: locked, or at 0 with none ever placed, or switched off by a mod here. */
    static boolean cantExist(boolean locked, boolean rateZero, boolean nonePlaced, boolean switchedOff) {
        return locked || (rateZero && nonePlaced) || switchedOff;
    }

    /** "None of it was ever placed here": only a record that began with the dimension's land (complete) can say so. */
    static boolean nonePlaced(boolean complete, java.util.Set<String> placed, String id) { return complete && !placed.contains(id); }
}
