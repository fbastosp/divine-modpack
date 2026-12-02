package divine.worldgen;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.LevelStem;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * TerraBlender adds every biome mod's regions to a dimension it sets up. For an overworld copy, only the regions of
 * the copy's allowed mods (and vanilla's own region) are kept, so "allow BWG" doesn't also bring Quark's biome.
 * TerraBlender builds a dimension's whole region layout in one call, from one list; the mixins narrow that list
 * while a copy is being set up. If TerraBlender changes, the hooks just don't apply (the copy gets every region).
 */
public final class TerraBlenderCompat {
    /** which region namespaces may stay, for the level stem being set up on this thread */
    private static final ThreadLocal<java.util.function.Predicate<String>> KEEP = new ThreadLocal<>();
    private static volatile Method getName;

    private TerraBlenderCompat() { }

    /** TerraBlender starts setting up this level stem's biomes: a copy keeps its allowed mods, the main overworld drops its blacklist. */
    public static void enter(ResourceKey<LevelStem> stem) {
        ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION, stem.location());
        Set<String> allowed = Copies.allowedNamespaces(dim);
        if (allowed != null) { KEEP.set(allowed::contains); return; }
        if (dim == Level.OVERWORLD) {
            Set<String> out = Copies.mainOverworldBlacklist();
            if (!out.isEmpty()) KEEP.set(ns -> !out.contains(ns));
        }
    }

    public static void exit() { KEEP.remove(); }

    /** Runs this with vanilla's biome layout as Minecraft's code alone builds it: without the biomes mods add to it in code. */
    static <T> T vanillaOnly(java.util.function.Supplier<T> work) {
        java.util.function.Predicate<String> before = KEEP.get();
        KEEP.set(ns -> false);
        try { return work.get(); } finally { if (before == null) KEEP.remove(); else KEEP.set(before); }
    }

    /**
     * While TerraBlender lays out a dimension that keeps only some mods: which biomes (by namespace) its regions may
     * place there (vanilla's always), or null outside that. OverworldBiomeBuilderMixin applies it to vanilla's layout
     * as TerraBlender rebuilds it, which carries the biomes mods add in code.
     */
    public static java.util.function.Predicate<String> biomeFilter() {
        java.util.function.Predicate<String> keep = KEEP.get();
        // TerraBlender's own placeholder biome means "the vanilla region's biome here": it has to stay
        return keep == null ? null : ns -> "minecraft".equals(ns) || "terrablender".equals(ns) || keep.test(ns);
    }

    /** The regions to use, or null to leave TerraBlender's list as it is. */
    public static List<Object> filter(List<?> regions) {
        java.util.function.Predicate<String> keep = KEEP.get();
        if (keep == null || regions == null) return null;
        List<Object> out = new ArrayList<>();
        for (Object r : regions) {
            String ns = namespace(r);
            if (ns == null || "minecraft".equals(ns) || keep.test(ns)) out.add(r);
        }
        return out;
    }

    private static String namespace(Object region) {
        try {
            Method m = getName;
            if (m == null) getName = m = region.getClass().getMethod("getName");
            return ((ResourceLocation) m.invoke(region)).getNamespace();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return null; // unknown shape: keep the region rather than guess
        }
    }

    /** For copies' dimension keys: what TerraBlender would call a level stem. */
    static ResourceKey<Level> dimensionOf(ResourceKey<LevelStem> stem) { return ResourceKey.create(Registries.DIMENSION, stem.location()); }
}
