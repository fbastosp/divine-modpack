package divine.worldgen.compat.naturescompass;

import divine.worldgen.DivineWorldgen;
import divine.worldgen.HookCounts;
import divine.worldgen.Reach;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Nature's Compass (a compass that finds biomes): everything divine_worldgen has for it is in this folder (D-050,
 * D-083). The compass lists every biome of the game, whatever dimension the player is in, and searches by asking the
 * dimension's biome map point by point out to its own limit. Biomes aren't locked by stage (D-035), so nothing here
 * follows the stages; with our rules:
 * <ul>
 * <li><b>its list</b> holds the biomes the player's dimension can hold (the biomes its biome map can give), sent by the
 * compass at every right-click as before;</li>
 * <li><b>a search</b> for a biome the dimension can't hold has nothing to walk: the compass answers "not found" at once
 * (by itself it walks out to its limit: about 24,500 points, each asked at five or six heights);</li>
 * <li><b>the reach</b> the design sets for a biome (Reach) stands in for the compass's own radius and number of points,
 * and such a search ends after the design's time (the safety stop), as "not found".</li>
 * </ul>
 * Its hooks are in mixin/ (config divine/worldgen/compat/naturescompass/mixins.json); they do nothing when it isn't
 * installed. (Its search moved off the server thread is a fix of the mod's own, in divine_patches: D-050.) Checked
 * against Nature's Compass 1.12.0 (1.20.1-1.12.0-forge). Threads: the list on the server thread; a search's questions
 * from the thread it runs on (the server thread, or divine_patches' search thread): finished tables only (C-04).
 */
public final class NaturesCompassCompat {
    /** Its list: asked for, and how many biomes were left out of it. */
    public static final HookCounts.Hook LIST = HookCounts.hook("naturescompass|list", "asked", "leftOut");
    /** Its searches: begun, and those for a biome the dimension can't hold (answered at once). */
    public static final HookCounts.Hook SEARCH = HookCounts.hook("naturescompass|search", "begun", "cantBeHere");
    /** Its searches whose reach the design sets, and those that ran out of time. */
    public static final HookCounts.Hook REACH = HookCounts.hook("naturescompass|reach", "set", "timeUp");

    private NaturesCompassCompat() { }

    /** The compass's list for a player in this dimension: of the ids it gathered, the biomes this dimension can hold. */
    public static List<ResourceLocation> listed(ServerLevel level, List<ResourceLocation> gathered) {
        Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        Set<Holder<Biome>> possible = level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes();
        List<ResourceLocation> kept = new ArrayList<>(gathered.size());
        for (ResourceLocation id : gathered) {
            Optional<Holder.Reference<Biome>> holder = id == null ? Optional.empty() : biomes.getHolder(ResourceKey.create(Registries.BIOME, id));
            if (holder.isEmpty() || possible.contains(holder.get())) kept.add(id);
        }
        LIST.count(level.dimension(), 0);
        LIST.add(level.dimension(), 1, gathered.size() - kept.size());
        return kept;
    }

    /**
     * What a search for this biome may do, worked out once as it begins: [0] 1 when the dimension can hold the biome
     * (0: nothing to search for), [1] its reach from the design in blocks (Reach.UNLIMITED: no limit; -1: none set, the
     * compass's own limits stand). Asked on the thread the search runs on: on the server thread (the compass by itself,
     * its search not moved off it) the compass's own limits stand, as for every finder (Reach).
     */
    public static int[] search(ServerLevel level, ResourceLocation biome) {
        SEARCH.count(level.dimension(), 0);
        Optional<Holder.Reference<Biome>> holder = biome == null ? Optional.empty()
                : level.registryAccess().registryOrThrow(Registries.BIOME).getHolder(ResourceKey.create(Registries.BIOME, biome));
        if (holder.isEmpty()) return new int[]{1, -1}; // not a biome we know: the compass's own business
        if (!level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes().contains(holder.get())) {
            SEARCH.count(level.dimension(), 1);
            return new int[]{0, -1};
        }
        int reach = level.getServer().isSameThread() ? Reach.OWN : Reach.ofBiome(holder.get());
        if (reach == Reach.OWN) return new int[]{1, -1};
        REACH.count(level.dimension(), 0);
        return new int[]{1, reach};
    }

    /** A search whose reach is set ran out of time: said, and it ends as "not found". */
    public static void timeUp(ServerLevel level, ResourceLocation biome, long startedNanos) {
        REACH.count(level.dimension(), 1);
        DivineWorldgen.LOG.info(String.format(Locale.ROOT, "divine_worldgen: Nature's Compass's search for %s in %s ended after %.0f s without finding it (the safety stop of a search whose reach the design sets): \"not found\"",
                biome, level.dimension().location(), (System.nanoTime() - startedNanos) / 1e9));
    }
}
