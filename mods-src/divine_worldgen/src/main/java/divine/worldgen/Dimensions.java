package divine.worldgen;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Which dimension a chunk generator belongs to (structure placement only sees the generator). Each level has its own. */
public final class Dimensions {
    private static final Map<ChunkGenerator, ResourceKey<Level>> BY_GENERATOR = Collections.synchronizedMap(new IdentityHashMap<>());

    private Dimensions() { }

    static void register(ServerLevel level) { BY_GENERATOR.put(level.getChunkSource().getGenerator(), level.dimension()); }

    static void unregister(ServerLevel level) { BY_GENERATOR.remove(level.getChunkSource().getGenerator()); }

    /** The three vanilla dimensions, by id: with the overworld copies, what a catch-all rule reaches (reachedByCatchAll). */
    private static final Set<String> VANILLA = Set.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end");

    /**
     * Whether a catch-all rule ("*:*") that names no dimensions of its own reaches this dimension: the three vanilla
     * dimensions and our overworld copies, never another mod's dimension, which keeps its mod's own balance (the owner,
     * 2026-12-20: "this rule should only apply to the 3 vanilla dimensions and to our copies. dimensions from other mods
     * should not be affected", D-079). A rule naming dimensions reaches those, whatever they are. Null (not known): no.
     * Any thread: reads immutable sets.
     */
    public static boolean reachedByCatchAll(String dim) {
        return reachedByCatchAll(dim, Copies::isCopyName);
    }

    /** As above, told which ids are copies (the unit tests: a copy can't be made without the game's registries). */
    static boolean reachedByCatchAll(String dim, Predicate<String> isCopy) {
        return dim != null && (VANILLA.contains(dim) || isCopy.test(dim));
    }

    /** The generator's dimension; before its level has loaded, a copy is still recognised by its own settings. */
    public static ResourceKey<Level> of(ChunkGenerator generator) {
        ResourceKey<Level> d = BY_GENERATOR.get(generator);
        return d != null ? d : Copies.copyOf(generator);
    }
}
