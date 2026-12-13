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
 * <li>its draw (biome values, D-058 to D-060): each region's weight and the size of its cells are answered from the world's
 * record of its biome values (BiomeValues) for the dimension being set up: the weights are the pack's as they were when
 * the world was made (a region that came later weighs 0; how common a mod's biomes are is no longer set here but on the
 * map's answer, BiomeShare), the cell size is the design's, per dimension; the regions go through the draw in the order
 * the record first saw them. For the measure of a dimension's map, it says which region a point is in.</li>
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
    /** The world's record of this dimension's region draw (BiomeValues), while TerraBlender sets the dimension up on this thread. */
    private static final ThreadLocal<divine.worldgen.BiomeValues.Draw> DRAW = new ThreadLocal<>();
    private static final ThreadLocal<ResourceKey<Level>> DIM = new ThreadLocal<>();

    /** Its layout of a dimension: laid out, and laid out with only some mods' biomes. */
    static final HookCounts.Hook LAYOUT = HookCounts.hook(MOD + "|initializeBiomes", "laidOut", "narrowed");
    /** Its region list: asked while a dimension keeps only some mods, and regions left out. */
    static final HookCounts.Hook REGIONS = HookCounts.hook(MOD + "|regions", "narrowed", "leftOut");
    /** Its regions' weights and its region size: asked while a dimension is set up, and answered otherwise than the pack's own. */
    static final HookCounts.Hook WEIGHTS = HookCounts.hook(MOD + "|regionWeights", "asked", "changed");
    static final HookCounts.Hook SIZE = HookCounts.hook(MOD + "|regionSize", "asked", "changed");

    private TerraBlenderCompat() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        if (!ModList.get().isLoaded(MOD)) return;
        VanillaLayout.alwaysKeep(MOD); // its placeholder biome means "the vanilla region's biome here": it has to stay
        Copies.addDataHelper(TerraBlenderCompat::writeCopiesData);
        divine.worldgen.BiomeMap.addCellReader(MOD, new Cells());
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
        DIM.set(dim);
        divine.worldgen.BiomeValues.Draw draw = divine.worldgen.BiomeValues.draw(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer(), dim, MOD);
        if (draw != null) DRAW.set(draw);
        LAYOUT.count(dim, 0);
        if (keep == null) return;
        LAYOUT.count(dim, 1);
        KEEP.set(keep);
        VanillaLayout.restrict(keep);
    }

    public static void exit() {
        BIOMES.end();
        divine.worldgen.BiomeValues.Draw draw = DRAW.get();
        if (draw != null) { DRAW.remove(); draw.done(); }
        DIM.remove();
        if (KEEP.get() == null) return;
        KEEP.remove();
        VanillaLayout.clear();
    }

    /** The regions to use, or null to leave TerraBlender's list as it is. */
    public static List<Object> filter(List<?> regions) {
        Predicate<String> keep = KEEP.get();
        divine.worldgen.BiomeValues.Draw draw = DRAW.get();
        if (regions == null || keep == null && draw == null) return null;
        List<Object> out = new ArrayList<>();
        for (Object r : regions) {
            String ns = namespace(r);
            if (keep == null || ns == null || "minecraft".equals(ns) || keep.test(ns)) out.add(r);
        }
        if (keep != null) {
            REGIONS.count(null, 0);
            REGIONS.add(null, 1, regions.size() - out.size());
        }
        // the draw goes through the regions in their order: the world's record keeps the order it was made with, so a
        // mod list that registers them in another order later doesn't redraw the map (regions it doesn't know come last)
        if (draw != null) {
            List<String> order = draw.order();
            if (order.size() > 1) {
                List<Object> known = new ArrayList<>(), rest = new ArrayList<>();
                Object[] slots = new Object[order.size()];
                for (Object r : out) {
                    ResourceLocation name = name(r);
                    int i = name == null ? -1 : order.indexOf(name.toString());
                    if (i < 0 || slots[i] != null) rest.add(r); else slots[i] = r;
                }
                for (Object s : slots) if (s != null) known.add(s);
                known.addAll(rest);
                out = known;
            }
        }
        return out;
    }

    /** A region's weight in the draw of the dimension being set up: the world's record answers (the pack's own, outside a set-up). */
    public static int weight(Object region, int pack) {
        divine.worldgen.BiomeValues.Draw draw = DRAW.get();
        ResourceLocation name = draw == null ? null : name(region);
        if (name == null) return pack;
        int w = draw.weight(name.toString(), "minecraft".equals(name.getNamespace()) ? null : name.getNamespace(), pack);
        WEIGHTS.count(DIM.get(), 0);
        if (w != pack) WEIGHTS.count(DIM.get(), 1);
        return w;
    }

    /** How many times TerraBlender doubles its region cells in the dimension being set up (its "region size"). */
    public static int regionSize(int pack) {
        divine.worldgen.BiomeValues.Draw draw = DRAW.get();
        if (draw == null) return pack;
        int s = draw.doublings("regions", pack, 0, 8);
        SIZE.count(DIM.get(), 0);
        if (s != pack) SIZE.count(DIM.get(), 1);
        return s;
    }

    private static ResourceLocation name(Object region) {
        try {
            Method m = getName;
            if (m == null) getName = m = region.getClass().getMethod("getName");
            return (ResourceLocation) m.invoke(region);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return null;
        }
    }

    /**
     * Whose region a point of a dimension's map is in (for the measure, BiomeMap): TerraBlender's own cell map, asked by
     * reflection of the list it extends. Null where the dimension isn't laid out by TerraBlender.
     */
    private static final class Cells implements divine.worldgen.BiomeMap.CellReader {
        private final Map<Object, String[]> names = new java.util.IdentityHashMap<>();
        private Method uniqueness, initialized;
        private boolean broken;

        @Override
        public synchronized String owner(net.minecraft.server.level.ServerLevel level, net.minecraft.world.level.biome.BiomeSource source, int qx, int qy, int qz) {
            if (broken || !(source instanceof net.minecraft.world.level.biome.MultiNoiseBiomeSource multi)) return null;
            try {
                Object list = ((divine.worldgen.mixin.MultiNoiseBiomeSourceInvoker) multi).divine$parameters();
                if (uniqueness == null) {
                    uniqueness = list.getClass().getMethod("getUniqueness", int.class, int.class, int.class);
                    initialized = list.getClass().getMethod("isInitialized");
                }
                if (!(Boolean) initialized.invoke(list)) return null;
                String[] byIndex = names.get(list);
                if (byIndex == null) names.put(list, byIndex = regionNames(level));
                int i = (Integer) uniqueness.invoke(list, qx, qy, qz);
                return i >= 0 && i < byIndex.length && byIndex[i] != null ? byIndex[i] : "region " + i;
            } catch (ReflectiveOperationException | RuntimeException ex) {
                broken = true;
                DivineWorldgen.LOG.warn("divine_worldgen: could not read TerraBlender's region map; the measure goes on without it", ex);
                return null;
            }
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        private static String[] regionNames(net.minecraft.server.level.ServerLevel level) throws ReflectiveOperationException {
            Class<?> regions = Class.forName("terrablender.api.Regions");
            Class<?> regionType = Class.forName("terrablender.api.RegionType");
            Object type = Class.forName("terrablender.util.LevelUtils").getMethod("getRegionTypeForDimension", net.minecraft.core.Holder.class).invoke(null, level.dimensionTypeRegistration());
            if (type == null) return new String[0];
            List<?> all = (List<?>) regions.getMethod("get", regionType).invoke(null, type);
            String[] out = new String[all.size() + 8];
            for (Object region : all) {
                ResourceLocation name = (ResourceLocation) region.getClass().getMethod("getName").invoke(region);
                int i = (Integer) regions.getMethod("getIndex", regionType, ResourceLocation.class).invoke(null, type, name);
                if (i >= 0 && i < out.length) out[i] = name.toString();
            }
            return out;
        }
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
