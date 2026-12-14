package divine.worldgen.compat.bclib;

import divine.worldgen.BiomeMap;
import divine.worldgen.BiomeValues;
import divine.worldgen.DivineWorldgen;
import divine.worldgen.HookCounts;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * BCLib (the library behind BetterNether and BetterEnd, Fabric mods run through Sinytra Connector): everything
 * divine_worldgen has for it is in this folder (D-050). It replaces the whole biome map of the Nether and of the End
 * with its own: cells, each drawing one biome by a chance per biome, from "pickers" it rebuilds whenever its biome
 * list changes. For biome values (D-058, D-061):
 * <ul>
 * <li>each biome's chance in a picker is the one the world's record of its biome values holds (BiomeValues): the pack's
 * times the design's number when the world was made (never and "only" 0; times its factor of its share of the draw;
 * land a factor found by measuring the map; the plan's step 3, D-061), and a biome that turns up after the world was
 * made weighs 0 there, so the map made so far stays whole. Done after every rebuild of the pickers
 * (mixin/BclibPickersMixin);</li>
 * <li>its cell sizes (the Nether's "biome size", the End's four) are the pack's times the design's patch size,
 * set when the dimension is loaded, before any of its land is made.</li>
 * </ul>
 * All by reflection, so the mod stays optional; if BCLib changes, its map is left as BCLib makes it and the log says so,
 * and the hook's counts show whether it applied (E-08). Declared
 * when BCLib is installed. Checked against BCLib 3.0.14.
 */
@Mod.EventBusSubscriber(modid = DivineWorldgen.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BclibCompat {
    static final String MOD = "bclib";
    private static final String SOURCE = "org.betterx.bclib.api.v2.generator.BCLBiomeSource";

    /** Its pickers: rebuilt for a dimension we know, biomes whose chance isn't the pack's, biomes taken out. */
    static final HookCounts.Hook PICKERS = HookCounts.hook(MOD + "|pickers", "rebuilt", "changed", "takenOut");
    /** Its cell sizes: set for a dimension, and changed from the pack's. */
    static final HookCounts.Hook SIZES = HookCounts.hook(MOD + "|cellSizes", "set", "changed");

    /** The dimension each of its maps serves, known once the dimension is loaded (its pickers know no dimension). */
    private static final Map<Object, ResourceKey<Level>> DIMENSION = Collections.synchronizedMap(new WeakHashMap<>());
    private static Class<?> sourceClass;
    private static boolean broken;

    private BclibCompat() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        if (!ModList.get().isLoaded(MOD)) return;
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, BclibCompat::onLevelLoad);
    }

    private static boolean isBclib(BiomeSource source) {
        try {
            if (sourceClass == null) sourceClass = Class.forName(SOURCE, false, source.getClass().getClassLoader());
            return sourceClass.isInstance(source);
        } catch (ClassNotFoundException | LinkageError ex) {
            return false;
        }
    }

    /** A dimension is loaded, none of its land made yet: its BCLib map gets this world's cell sizes and chances. */
    private static void onLevelLoad(LevelEvent.Load e) {
        if (broken || !(e.getLevel() instanceof ServerLevel level)) return;
        // its map may sit under another library's (one that wraps every dimension's map in its own): looked for in every layer
        BiomeSource found = null;
        for (BiomeSource layer : BiomeMap.layers(level.getChunkSource().getGenerator().getBiomeSource())) if (isBclib(layer)) { found = layer; break; }
        if (found == null) return;
        final BiomeSource source = found;
        ResourceKey<Level> dim = level.dimension();
        try {
            BiomeValues.Draw draw = BiomeValues.draw(level.getServer(), dim, MOD);
            if (draw == null) return;
            DIMENSION.put(source, dim);
            // the cell sizes: a settings object with whole-number widths, replaced by one with this world's
            Object config = source.getClass().getMethod("getTogetherConfig").invoke(source);
            Constructor<?> ctor = null;
            for (Constructor<?> c : config.getClass().getConstructors()) if (ctor == null || c.getParameterCount() > ctor.getParameterCount()) ctor = c;
            String[] names = ctor.getParameterCount() == 5
                    ? new String[]{"mapVersion", "biomeSize", "biomeSizeVertical", "useVerticalBiomes", "amplified"}
                    : new String[]{"mapVersion", "generatorVersion", "withVoidBiomes", "innerVoidRadiusSquared", "centerBiomesSize", "voidBiomesSize", "landBiomesSize", "barrensBiomesSize"};
            Object[] args = new Object[names.length];
            boolean changed = false;
            for (int i = 0; i < names.length; i++) {
                Object v = config.getClass().getField(names[i]).get(config);
                String kind = switch (names[i]) {
                    case "biomeSize" -> "cells";
                    case "centerBiomesSize" -> "cells_center";
                    case "voidBiomesSize" -> "cells_void";
                    case "landBiomesSize" -> "cells_land";
                    case "barrensBiomesSize" -> "cells_barrens";
                    default -> null;
                };
                if (kind != null) {
                    int size = draw.width(kind, (Integer) v, 1, 8192);
                    if (size != (Integer) v) changed = true;
                    v = size;
                }
                args[i] = v;
            }
            SIZES.count(dim, 0);
            if (changed) {
                SIZES.count(dim, 1);
                Method set = null;
                for (Method m : source.getClass().getMethods()) if (m.getName().equals("setTogetherConfig") && m.getParameterCount() == 1 && m.getParameterTypes()[0].isInstance(config)) set = m;
                if (set == null) throw new NoSuchMethodException("setTogetherConfig on " + source.getClass().getName());
                set.invoke(source, ctor.newInstance(args));
            }
            // the design's numbers for this dimension (when it is decided now): the map measured as the pack draws it, the
            // numbers turned into a factor per biome; then its pickers rebuilt now that the dimension is known (the hook
            // answers, with those factors), and its map laid out again
            if (!draw.recorded() && !draw.wishes().isEmpty()) FACTORS.put(source, factors(level, source, draw.wishes()));
            source.getClass().getMethod("reloadBiomes").invoke(source);
            draw.done();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            broken = true;
            DivineWorldgen.LOG.warn("divine_worldgen: could not set BCLib's biome chances and cell sizes in {} from the world's biome values; its map is left as BCLib makes it", dim.location(), ex);
        }
    }

    /** BCLib has just rebuilt a map's pickers: each biome's chance is this world's (called from mixin/BclibPickersMixin). */
    public static void rebuilt(Object source, Map<?, ?> pickers) {
        if (broken || pickers == null) return;
        ResourceKey<Level> dim = DIMENSION.get(source); // null before its dimension is loaded: its chances as BCLib makes them; done again at load
        try {
            BiomeValues.Draw draw = dim == null ? null : BiomeValues.draw(ServerLifecycleHooks.getCurrentServer(), dim, MOD);
            if (draw != null) PICKERS.count(dim, 0);
            // its pickers in a fixed order (by the kind of land each is for): a biome in two of them belongs to the first
            List<Map.Entry<String, Object>> ordered = new ArrayList<>();
            for (Map.Entry<?, ?> e : pickers.entrySet()) ordered.add(Map.entry(String.valueOf(e.getKey()), e.getValue()));
            ordered.sort(Map.Entry.comparingByKey());
            Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            Map<String, Double> factors = FACTORS.get(source);
            for (Map.Entry<String, Object> e : ordered) if (seen.add(e.getValue())) reweigh(e.getValue(), draw, dim, factors);
            if (draw != null) draw.done();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            broken = true;
            DivineWorldgen.LOG.warn("divine_worldgen: could not read BCLib's biome pickers{}; its map is left as BCLib makes it",
                    dim == null ? "" : " in " + dim.location(), ex);
        }
    }

    /** The design's numbers turned into a factor on each biome's chance, for a map decided now (null: none), by the map it is for. */
    private static final Map<Object, Map<String, Double>> FACTORS = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * What the design asks of this dimension, as a factor per biome: never, and every biome "only" doesn't keep, 0;
     * times, its factor (the name naming a biome most precisely wins: an id, a pattern, a tag, a whole mod); land (a
     * share of the ground), that share over what the map gives the biome now, measured: the map read as the pack draws
     * it, a point every 64 blocks over 24 km at its middle height, no land made (a share of the ground found by
     * measuring, the plan's step 3). Server thread, as the dimension loads.
     */
    private static Map<String, Double> factors(ServerLevel level, BiomeSource source, BiomeValues.Wishes w) {
        Map<String, Integer> count = new java.util.HashMap<>();
        var sampler = level.getChunkSource().randomState().sampler();
        int qy = net.minecraft.core.QuartPos.fromBlock(level.dimensionType().minY() + level.dimensionType().logicalHeight() / 2), points = 0;
        for (int x = -12000; x <= 12000; x += 64) for (int z = -12000; z <= 12000; z += 64) {
            var b = source.getNoiseBiome(net.minecraft.core.QuartPos.fromBlock(x), qy, net.minecraft.core.QuartPos.fromBlock(z), sampler);
            count.merge(b.unwrapKey().map(k -> k.location().toString()).orElse("?"), 1, Integer::sum);
            points++;
        }
        Map<String, Double> f = new java.util.HashMap<>();
        Map<String, Integer> precision = new java.util.HashMap<>();
        for (var h : source.possibleBiomes()) {
            String id = h.unwrapKey().map(k -> k.location().toString()).orElse(null);
            if (id == null) continue;
            if (!w.only().isEmpty() && w.only().stream().noneMatch(n -> divine.worldgen.ListValues.matches(n, h, id))) f.put(id, 0.0);
            for (String n : w.never()) if (divine.worldgen.ListValues.matches(n, h, id)) f.put(id, 0.0);
            if (f.containsKey(id) && f.get(id) == 0) continue;
            for (var t : w.times().entrySet()) {
                if (!divine.worldgen.ListValues.matches(t.getKey(), h, id)) continue;
                int p = t.getKey().startsWith("#") ? 1 : !t.getKey().contains(":") ? 0 : t.getKey().contains("*") ? 2 : 3;
                if (precision.getOrDefault(id, -1) < p) { f.put(id, t.getValue()); precision.put(id, p); }
            }
            Double share = w.land().get(id);
            if (share != null) {
                double now = count.getOrDefault(id, 0) / (double) points;
                if (now > 0) f.put(id, share / 100 / now);
                else DivineWorldgen.LOG.warn("divine_worldgen: biome values in {}: land {}: it has no land on the map to scale; left as it is", level.dimension().location(), id);
            }
        }
        DivineWorldgen.LOG.info("divine_worldgen: biome values in {} (BCLib's map, measured at {} points): factors {}", level.dimension().location(), points, f);
        return f;
    }

    /**
     * One picker: its weighted tree built again as BCLib builds it (BiomePicker.rebuild) where this world's chances
     * aren't the pack's (a biome that came late weighs 0). With the design's factors (a dimension decided now), each
     * biome named gets its factor of its share of the draw, and the biomes not named share what is left in their own
     * proportions, so the draw's total stays the pack's: "twice" is twice the land, never half the others' (the same
     * meaning as in a climate list).
     */
    private static void reweigh(Object picker, BiomeValues.Draw draw, ResourceKey<Level> dim, Map<String, Double> factors) throws ReflectiveOperationException {
        ClassLoader loader = picker.getClass().getClassLoader();
        Class<?> listClass = Class.forName("org.betterx.bclib.util.WeightedList", false, loader), treeClass = Class.forName("org.betterx.bclib.util.WeighTree", false, loader);
        Method add = listClass.getMethod("add", Object.class, float.class);
        Object list = listClass.getConstructor().newInstance();
        List<?> biomes = (List<?>) field(picker, "biomes").get(picker);
        int changed = 0, out = 0;
        List<Object> kept = new ArrayList<>();
        List<Float> chances = new ArrayList<>();
        // the factors this picker's biomes get: named ones their own, the rest what keeps the draw's total
        Map<String, Double> own = new java.util.HashMap<>();
        if (factors != null && !factors.isEmpty()) {
            double total = 0, named = 0, target = 0;
            for (Object actual : biomes) {
                if (!(Boolean) field(actual, "isValid").get(actual)) continue;
                Object bcl = field(actual, "bclBiome").get(actual);
                String id = String.valueOf(bcl.getClass().getMethod("getID").invoke(bcl));
                float c = (Float) field(bcl, "settings").get(bcl).getClass().getMethod("getGenChance").invoke(field(bcl, "settings").get(bcl));
                total += c;
                Double fct = factors.get(id);
                if (fct != null) { named += c; target += fct * c; }
            }
            if (total > 0 && named > 0) {
                double scaleNamed = target >= 0.98 * total ? 0.98 * total / target : 1;
                double rest = total - named > 0 ? (total - target * scaleNamed) / (total - named) : 1;
                for (Object actual : biomes) {
                    if (!(Boolean) field(actual, "isValid").get(actual)) continue;
                    Object bcl = field(actual, "bclBiome").get(actual);
                    String id = String.valueOf(bcl.getClass().getMethod("getID").invoke(bcl));
                    Double fct = factors.get(id);
                    own.put(id, fct != null ? fct * scaleNamed : Math.max(0, rest));
                }
            }
        }
        for (Object actual : biomes) {
            if (!(Boolean) field(actual, "isValid").get(actual)) continue;
            Object bcl = field(actual, "bclBiome").get(actual);
            ResourceLocation id = (ResourceLocation) bcl.getClass().getMethod("getID").invoke(bcl);
            Object settings = field(bcl, "settings").get(bcl);
            float pack = (Float) settings.getClass().getMethod("getGenChance").invoke(settings);
            float chance = draw == null ? pack : (float) draw.chance(id.toString(), id.getNamespace(), pack, own.getOrDefault(id.toString(), 1.0));
            if (chance != pack) changed++;
            if (!(chance > 0)) { out++; continue; }
            add.invoke(list, actual, chance);
            kept.add(actual);
            chances.add(chance);
        }
        if (dim == null) return;
        PICKERS.add(dim, 1, changed);
        PICKERS.add(dim, 2, out);
        if (kept.isEmpty()) return; // nothing left to draw: BCLib's own tree stays (its fallback biome, or every biome at the pack's chance)
        if (changed == 0 && out == 0) return; // the pack's own chances: its tree is already that
        if (kept.size() == 1) { // as BCLib does: a lone biome shares its cells with its edge biome
            Object only = kept.get(0);
            Object edge = only.getClass().getMethod("getEdge").invoke(only);
            if (edge != null) {
                Object bcl = field(only, "bclBiome").get(only);
                Object settings = field(bcl, "settings").get(bcl);
                int edgeSize = (Integer) settings.getClass().getMethod("getEdgeSize").invoke(settings);
                add.invoke(list, edge, edgeSize * chances.get(0) / 128.0F);
            }
        }
        field(picker, "tree").set(picker, treeClass.getConstructor(listClass).newInstance(list));
    }

    private static Field field(Object o, String name) throws NoSuchFieldException {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ex) { /* further up */ }
        }
        throw new NoSuchFieldException(name + " on " + o.getClass().getName());
    }
}
