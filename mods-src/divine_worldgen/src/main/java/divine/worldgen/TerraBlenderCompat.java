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
    private static final ThreadLocal<Set<String>> ALLOWED = new ThreadLocal<>();
    private static volatile Method getName;

    private TerraBlenderCompat() { }

    /** TerraBlender starts setting up this level stem's biomes. */
    public static void enter(ResourceKey<LevelStem> stem) {
        Set<String> allowed = Copies.allowedNamespaces(ResourceKey.create(Registries.DIMENSION, stem.location()));
        if (allowed != null) ALLOWED.set(allowed);
    }

    public static void exit() { ALLOWED.remove(); }

    /** The regions to use, or null to leave TerraBlender's list as it is. */
    public static List<Object> filter(List<?> regions) {
        Set<String> allowed = ALLOWED.get();
        if (allowed == null || regions == null) return null;
        List<Object> out = new ArrayList<>();
        for (Object r : regions) {
            String ns = namespace(r);
            if (ns == null || "minecraft".equals(ns) || allowed.contains(ns)) out.add(r);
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
