package divine.worldgen.compat.terrablender;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import divine.worldgen.Copies;
import divine.worldgen.DivineWorldgen;
import divine.worldgen.HookCounts;
import divine.worldgen.VanillaLayout;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * TerraBlender (the biome library of BWG, Quark and others): everything divine_worldgen has for it is in this folder
 * (D-050), so the overworld copies get only their allowed mods' biomes (D-025):
 * <ul>
 * <li>the copies' data: TerraBlender adds its mods' biomes to the dimension types in its tag "overworld_regions"; a copy
 * that allows one of its biome mods joins that tag (written into the copies' datapack, through Copies' list of helpers);</li>
 * <li>its layout: TerraBlender builds a dimension's whole region layout in one call, from one list; while it sets up a
 * copy (or the main overworld with a blacklist), the list holds only the allowed mods' regions, and vanilla's own layout,
 * which it rebuilds and mods add biomes to in code, keeps only their biomes (VanillaLayout); its placeholder biome
 * ("the vanilla region's biome here") always stays.</li>
 * </ul>
 * Its hooks are in mixin/ (config divine/worldgen/compat/terrablender/mixins.json). If TerraBlender changes, the hooks
 * just don't apply (the copy gets every region); their counts show they applied (E-08). Declared when TerraBlender is
 * installed. Checked against TerraBlender 3.0.1.10.
 */
@Mod.EventBusSubscriber(modid = DivineWorldgen.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TerraBlenderCompat {
    static final String MOD = "terrablender";

    /** Which region namespaces may stay, for the level stem being set up on this thread. */
    private static final ThreadLocal<Predicate<String>> KEEP = new ThreadLocal<>();
    /** The note its hook opens when TerraBlender starts on a level stem and closes when it is done, counted (Pairs). */
    private static final divine.worldgen.Pairs.Pair BIOMES = divine.worldgen.Pairs.of("terrablender biomes set up (initializeBiomes)");
    private static volatile Method getName;

    /** Its layout of a dimension: laid out, and laid out with only some mods' biomes. */
    static final HookCounts.Hook LAYOUT = HookCounts.hook(MOD + "|initializeBiomes", "laidOut", "narrowed");
    /** Its region list: asked while a dimension keeps only some mods, and regions left out. */
    static final HookCounts.Hook REGIONS = HookCounts.hook(MOD + "|regions", "narrowed", "leftOut");

    private TerraBlenderCompat() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        if (!ModList.get().isLoaded(MOD)) return;
        VanillaLayout.alwaysKeep(MOD); // its placeholder biome means "the vanilla region's biome here": it has to stay
        Copies.addDataHelper(TerraBlenderCompat::writeCopiesData);
    }

    /** TerraBlender starts setting up this level stem's biomes: a copy keeps its allowed mods, the main overworld drops its blacklist. */
    public static void enter(ResourceKey<LevelStem> stem) {
        BIOMES.start();
        ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION, stem.location());
        Predicate<String> keep = null;
        Set<String> allowed = Copies.allowedNamespaces(dim);
        if (allowed != null) keep = allowed::contains;
        else if (dim == Level.OVERWORLD) {
            Set<String> out = Copies.mainOverworldBlacklist();
            if (!out.isEmpty()) keep = ns -> !out.contains(ns);
        }
        LAYOUT.count(dim, 0);
        if (keep == null) return;
        LAYOUT.count(dim, 1);
        KEEP.set(keep);
        VanillaLayout.restrict(keep);
    }

    public static void exit() {
        BIOMES.end();
        if (KEEP.get() == null) return;
        KEEP.remove();
        VanillaLayout.clear();
    }

    /** The regions to use, or null to leave TerraBlender's list as it is. */
    public static List<Object> filter(List<?> regions) {
        Predicate<String> keep = KEEP.get();
        if (keep == null || regions == null) return null;
        List<Object> out = new ArrayList<>();
        for (Object r : regions) {
            String ns = namespace(r);
            if (ns == null || "minecraft".equals(ns) || keep.test(ns)) out.add(r);
        }
        REGIONS.count(null, 0);
        REGIONS.add(null, 1, regions.size() - out.size());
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

    /** The copies' data: a copy that allows one of TerraBlender's biome mods joins its "overworld_regions" tag. */
    static void writeCopiesData(Path root, List<Copies.Copy> copies, Map<String, Set<String>> copyMods, Set<String> mainOut) throws IOException {
        Set<String> biomeMods = biomeMods();
        List<String> withIt = new ArrayList<>();
        for (Copies.Copy c : copies)
            if (c.allow().stream().map(Copies::namespaceOf).anyMatch(biomeMods::contains)) withIt.add(DivineWorldgen.MOD_ID + ":" + c.id());
        if (withIt.isEmpty()) return;
        // TerraBlender adds its mods' biomes to the dimension types in this tag (minecraft:overworld by default)
        JsonObject tag = new JsonObject();
        tag.addProperty("replace", false);
        JsonArray values = new JsonArray();
        withIt.forEach(values::add);
        tag.add("values", values);
        Copies.writeJson(root.resolve("data/terrablender/tags/dimension_type/overworld_regions.json"), tag);
        DivineWorldgen.LOG.info("divine_worldgen: TerraBlender biome mods {}; their biomes go to the copies {}", biomeMods, withIt);
    }

    /** The mods that add overworld biomes through TerraBlender (BWG, for one), asked of TerraBlender itself (by reflection: it stays optional). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Set<String> biomeMods() {
        try {
            Class<?> regions = Class.forName("terrablender.api.Regions");
            Class<? extends Enum> regionType = (Class<? extends Enum>) Class.forName("terrablender.api.RegionType");
            Object overworld = Enum.valueOf(regionType, "OVERWORLD");
            Set<String> out = new TreeSet<>();
            for (Object region : (Iterable<?>) regions.getMethod("get", regionType).invoke(null, overworld)) {
                ResourceLocation name = (ResourceLocation) region.getClass().getMethod("getName").invoke(region);
                if (!"minecraft".equals(name.getNamespace())) out.add(name.getNamespace()); // not TerraBlender's vanilla region
            }
            return Set.copyOf(out);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            DivineWorldgen.LOG.warn("divine_worldgen: could not ask TerraBlender for its biome mods; copies get none of their biomes", ex);
            return Set.of();
        }
    }
}
