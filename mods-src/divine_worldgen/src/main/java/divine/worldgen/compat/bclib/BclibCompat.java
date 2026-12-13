package divine.worldgen.compat.bclib;

import divine.worldgen.BiomeMap;
import divine.worldgen.BiomeShare;
import divine.worldgen.BiomeValues;
import divine.worldgen.DivineWorldgen;
import divine.worldgen.HookCounts;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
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
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * BCLib (the library behind BetterNether and BetterEnd, Fabric mods run through Sinytra Connector): everything
 * divine_worldgen has for it is in this folder (D-050). It replaces the whole biome map of the Nether and of the End
 * with its own: cells, each drawing one biome by a chance per biome, from "pickers" it rebuilds whenever its biome
 * list changes. For biome values (D-058 to D-060):
 * <ul>
 * <li>each biome's chance in a picker is the pack's, as the world's record of its biome values holds it (BiomeValues):
 * a biome that turns up after the world was made weighs 0 there, so the map made so far stays whole. Done after every
 * rebuild of the pickers (mixin/BclibPickersMixin). (Until D-060 a design's factors went through these chances; a
 * share is now set on the map's answer, for every kind of map: BiomeShare);</li>
 * <li>its pickers are handed to biome shares as pools (BiomeShare.Pools): where a share refuses a biome at a place,
 * another biome of the picker it was drawn from takes its place, so land stays land and void stays void;</li>
 * <li>its cell sizes (the Nether's "biome size", the End's four) are the pack's times the design's patch size,
 * set when the dimension is loaded, before any of its land is made.</li>
 * </ul>
 * All by reflection, so the mod stays optional; if BCLib changes, its map is left as BCLib makes it and the log says so
 * (a share is then filled from a place's neighbours), and the hook's counts show whether it applied (E-08). Declared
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
    /** Each of its maps' pools (which picker a biome is drawn from), as last rebuilt: a snapshot swapped in one write, gone with the map (C-04, C-26). */
    private static final Map<Object, AtomicReference<Map<Holder<Biome>, BiomeShare.Pool>>> POOLS = new WeakHashMap<>();
    private static Class<?> sourceClass;
    private static boolean broken;

    private BclibCompat() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        if (!ModList.get().isLoaded(MOD)) return;
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, BclibCompat::onLevelLoad);
        BiomeShare.addPools(BclibCompat::pools);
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

    /** BCLib has just rebuilt a map's pickers: each biome's chance is this world's, and its pools are read (called from mixin/BclibPickersMixin). */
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
            Map<Holder<Biome>, BiomeShare.Pool> pools = new HashMap<>();
            Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            for (Map.Entry<String, Object> e : ordered) if (seen.add(e.getValue())) reweigh(e.getValue(), draw, dim, pools);
            synchronized (POOLS) { POOLS.computeIfAbsent(source, k -> new AtomicReference<>(Map.of())).set(Map.copyOf(pools)); }
            if (draw != null) draw.done();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            broken = true;
            DivineWorldgen.LOG.warn("divine_worldgen: could not read BCLib's biome pickers{}; its map is left as BCLib makes it, and a biome share there is filled from a place's neighbours",
                    dim == null ? "" : " in " + dim.location(), ex);
        }
    }

    /**
     * The pools of one of its maps, for biome shares (BiomeShare, D-060): a biome refused at a place is replaced by
     * another of the picker it was drawn from (land stays land, void stays void); a biome that is a part of another (a
     * "sub-biome", an edge) by that other first. Null for a map that isn't BCLib's. What is handed over reads a
     * snapshot swapped in one write whenever BCLib rebuilds its pickers (C-04): asked from world-generation threads.
     */
    private static BiomeShare.Pools pools(BiomeSource source) {
        if (broken || !isBclib(source)) return null;
        AtomicReference<Map<Holder<Biome>, BiomeShare.Pool>> ref;
        synchronized (POOLS) { ref = POOLS.computeIfAbsent(source, k -> new AtomicReference<>(Map.of())); }
        return biome -> ref.get().get(biome);
    }

    /**
     * One picker: its weighted tree built again as BCLib builds it (BiomePicker.rebuild) where this world's chances
     * aren't the pack's (a biome that came late weighs 0), and its biomes with their chances added to the pools.
     */
    @SuppressWarnings("unchecked")
    private static void reweigh(Object picker, BiomeValues.Draw draw, ResourceKey<Level> dim, Map<Holder<Biome>, BiomeShare.Pool> pools) throws ReflectiveOperationException {
        ClassLoader loader = picker.getClass().getClassLoader();
        Class<?> listClass = Class.forName("org.betterx.bclib.util.WeightedList", false, loader), treeClass = Class.forName("org.betterx.bclib.util.WeighTree", false, loader);
        Method add = listClass.getMethod("add", Object.class, float.class);
        Object list = listClass.getConstructor().newInstance();
        List<?> biomes = (List<?>) field(picker, "biomes").get(picker);
        int changed = 0, out = 0;
        List<Object> kept = new ArrayList<>();
        List<Float> chances = new ArrayList<>();
        for (Object actual : biomes) {
            if (!(Boolean) field(actual, "isValid").get(actual)) continue;
            Object bcl = field(actual, "bclBiome").get(actual);
            ResourceLocation id = (ResourceLocation) bcl.getClass().getMethod("getID").invoke(bcl);
            Object settings = field(bcl, "settings").get(bcl);
            float pack = (Float) settings.getClass().getMethod("getGenChance").invoke(settings);
            float chance = draw == null ? pack : (float) draw.chance(id.toString(), id.getNamespace(), pack);
            if (chance != pack) changed++;
            if (!(chance > 0)) { out++; continue; }
            add.invoke(list, actual, chance);
            kept.add(actual);
            chances.add(chance);
        }
        // the pool: this picker's biomes with their chances; each biome, its sub-biomes and its edge point to it
        Holder<Biome>[] holders = new Holder[kept.size()];
        float[] weights = new float[kept.size()];
        for (int i = 0; i < holders.length; i++) { holders[i] = (Holder<Biome>) field(kept.get(i), "biome").get(kept.get(i)); weights[i] = chances.get(i); }
        BiomeShare.Pool pool = new BiomeShare.Pool(null, holders, weights);
        for (int i = 0; i < holders.length; i++) {
            pools.putIfAbsent(holders[i], pool);
            BiomeShare.Pool inside = new BiomeShare.Pool(holders[i], holders, weights);
            Object subs = field(kept.get(i), "subbiomes").get(kept.get(i));
            int n = (Integer) listClass.getMethod("size").invoke(subs);
            for (int k = 0; k < n; k++) part(listClass.getMethod("get", int.class).invoke(subs, k), inside, pools);
            part(kept.get(i).getClass().getMethod("getEdge").invoke(kept.get(i)), inside, pools);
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

    /** A biome that is a part of another (a sub-biome, an edge): refused, it turns into the biome it is a part of first. */
    @SuppressWarnings("unchecked")
    private static void part(Object actual, BiomeShare.Pool inside, Map<Holder<Biome>, BiomeShare.Pool> pools) throws ReflectiveOperationException {
        if (actual == null) return;
        Object holder = field(actual, "biome").get(actual);
        if (holder != null) pools.putIfAbsent((Holder<Biome>) holder, inside);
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
