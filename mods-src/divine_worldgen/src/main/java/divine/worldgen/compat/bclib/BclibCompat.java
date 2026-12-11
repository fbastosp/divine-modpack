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
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * BCLib (the library behind BetterNether and BetterEnd, Fabric mods run through Sinytra Connector): everything
 * divine_worldgen has for it is in this folder (D-050). It replaces the whole biome map of the Nether and of the End
 * with its own: cells, each drawing one biome by a chance per biome, from "pickers" it rebuilds whenever its biome
 * list changes. For biome rates (D-058, D-059):
 * <ul>
 * <li>each biome's chance in a picker is the pack's times the design's factor for its mod and for the biome itself,
 * as the world's record of its biome values holds it (BiomeValues): here a single biome can go up as well as down,
 * and 0 takes it out of the draw. Done after every rebuild of the pickers (mixin/BclibPickersMixin);</li>
 * <li>its cell sizes (the Nether's "biome size", the End's four) are the pack's times the design's patch size,
 * set when the dimension is loaded, before any of its land is made.</li>
 * </ul>
 * All by reflection, so the mod stays optional; if BCLib changes, its map is left as BCLib makes it and the log says so,
 * and the hook's counts show whether it applied (E-08). Not reached: the chances of "sub-biomes" inside a biome's cell,
 * which BCLib keeps apart. Declared when BCLib is installed. Checked against BCLib 3.0.14.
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
            // the chances: its pickers rebuilt now that the dimension is known (the hook answers), and its map laid out again
            source.getClass().getMethod("reloadBiomes").invoke(source);
            draw.done();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            broken = true;
            DivineWorldgen.LOG.warn("divine_worldgen: could not set BCLib's biome chances and cell sizes in {} from the world's biome values; its map is left as BCLib makes it", dim.location(), ex);
        }
    }

    /** BCLib has just rebuilt a map's pickers: each biome's chance is this world's (called from mixin/BclibPickersMixin). */
    public static void rebuilt(Object source, Map<?, ?> pickers) {
        ResourceKey<Level> dim = DIMENSION.get(source);
        if (dim == null || broken || pickers == null) return; // before its dimension is loaded: as BCLib makes them; done again at load
        try {
            BiomeValues.Draw draw = BiomeValues.draw(ServerLifecycleHooks.getCurrentServer(), dim, MOD);
            if (draw == null) return;
            PICKERS.count(dim, 0);
            for (Object picker : new java.util.LinkedHashSet<>(pickers.values())) reweigh(picker, draw, dim);
            draw.done();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            broken = true;
            DivineWorldgen.LOG.warn("divine_worldgen: could not set BCLib's biome chances in {} from the world's biome values; its map is left as BCLib makes it", dim.location(), ex);
        }
    }

    /** One picker's weighted tree built again as BCLib builds it (BiomePicker.rebuild), with this world's chances. */
    private static void reweigh(Object picker, BiomeValues.Draw draw, ResourceKey<Level> dim) throws ReflectiveOperationException {
        ClassLoader loader = picker.getClass().getClassLoader();
        Class<?> listClass = Class.forName("org.betterx.bclib.util.WeightedList", false, loader), treeClass = Class.forName("org.betterx.bclib.util.WeighTree", false, loader);
        Method add = listClass.getMethod("add", Object.class, float.class);
        Object list = listClass.getConstructor().newInstance();
        List<?> biomes = (List<?>) field(picker, "biomes").get(picker);
        int changed = 0, out = 0, kept = 0;
        Object only = null;
        float onlyWeight = 0;
        for (Object actual : biomes) {
            if (!(Boolean) field(actual, "isValid").get(actual)) continue;
            Object bcl = field(actual, "bclBiome").get(actual);
            ResourceLocation id = (ResourceLocation) bcl.getClass().getMethod("getID").invoke(bcl);
            Object settings = field(bcl, "settings").get(bcl);
            float pack = (Float) settings.getClass().getMethod("getGenChance").invoke(settings);
            float chance = (float) draw.chance(id.toString(), id.getNamespace(), pack);
            if (chance != pack) changed++;
            if (!(chance > 0)) { out++; continue; }
            add.invoke(list, actual, chance);
            kept++;
            only = actual;
            onlyWeight = chance;
        }
        PICKERS.add(dim, 1, changed);
        PICKERS.add(dim, 2, out);
        if (kept == 0) return; // nothing left to draw: BCLib's own tree stays (its fallback biome, or every biome at the pack's chance)
        if (changed == 0 && out == 0) return; // the pack's own chances: its tree is already that
        if (kept == 1) { // as BCLib does: a lone biome shares its cells with its edge biome
            Object edge = only.getClass().getMethod("getEdge").invoke(only);
            if (edge != null) {
                Object bcl = field(only, "bclBiome").get(only);
                Object settings = field(bcl, "settings").get(bcl);
                int edgeSize = (Integer) settings.getClass().getMethod("getEdgeSize").invoke(settings);
                add.invoke(list, edge, edgeSize * onlyWeight / 128.0F);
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
