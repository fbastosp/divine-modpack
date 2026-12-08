package divine.worldgen;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Vanilla's overworld biome layout as Minecraft's code builds it (OverworldBiomeBuilder), which mods add biomes to in
 * code (Galosphere's caves). On a thread where some code lays a dimension out that keeps only some mods' biomes (a biome
 * library setting up a copy), or while Minecraft's own definitions are built (vanillaOnly), the points of the biomes left
 * out are dropped as the builder hands them out (OverworldBiomeBuilderMixin). A folder for a biome library can name a
 * namespace whose biomes always stay there (the library's own placeholder). Names no mod (D-050).
 */
public final class VanillaLayout {
    private static final ThreadLocal<Predicate<String>> KEEP = new ThreadLocal<>();
    private static final Set<String> ALWAYS = ConcurrentHashMap.newKeySet();

    private VanillaLayout() { }

    /** A folder for a biome library: biomes of this namespace always stay in vanilla's layout (the library's placeholder). */
    public static void alwaysKeep(String namespace) { ALWAYS.add(namespace); }

    /** While this thread lays a dimension out: the namespaces whose biomes may stay (vanilla's always do). */
    public static void restrict(Predicate<String> keep) { KEEP.set(keep); }

    public static void clear() { KEEP.remove(); }

    /** For OverworldBiomeBuilderMixin: which biomes (by namespace) stay on this thread, or null when nothing is left out. */
    public static Predicate<String> filter() {
        Predicate<String> keep = KEEP.get();
        return keep == null ? null : ns -> "minecraft".equals(ns) || ALWAYS.contains(ns) || keep.test(ns);
    }

    /** Runs this with vanilla's layout as Minecraft's code alone builds it: without the biomes mods add to it in code. */
    static <T> T vanillaOnly(Supplier<T> work) {
        Predicate<String> before = KEEP.get();
        KEEP.set(ns -> false);
        try { return work.get(); } finally { if (before == null) KEEP.remove(); else KEEP.set(before); }
    }
}
