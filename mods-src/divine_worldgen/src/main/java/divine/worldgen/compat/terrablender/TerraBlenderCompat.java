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
 * <li>its draw (biome values, D-058, D-061): each region's weight and the size of its cells are answered from the world's
 * record of its biome values (BiomeValues) for the dimension being set up: the weights are the pack's as they were when
 * the world was made (a region that came later weighs 0), the cell size is the design's, per dimension; the regions go
 * through the draw in the order the record first saw them. For the measure of a dimension's map, it says which region a
 * point is in.</li>
 * <li>its lists (biome values, D-061; the plan's step 2): TerraBlender sets a dimension up at "about to start", last of
 * every handler, and copies the dimension's own list into a tree of its own for region 0, beside a tree per region built
 * from the region's own list. So this folder claims the dimensions it will set up (ListValues leaves them alone at its
 * own, earlier, moment) and, right after TerraBlender has built their trees, hands ListValues every list of the
 * dimension (region 0's is the dimension's own; each region's gathered again the way TerraBlender gathers it, and
 * checked entry for entry against the tree TerraBlender built), with TerraBlender's own cell map as "which list answers
 * here" and its placeholder biome ("the dimension's own list answers here") as an entry that never moves. The edited
 * lists go back in place: the dimension's own list object and region 0's tree, each region's tree in TerraBlender's
 * array (found by its type); the map's possible biomes then follow. A number for a whole mod is set in its biomes'
 * entries, the regions' weights staying the pack's (the plan's open choice, recorded with D-064). If anything doesn't
 * match (TerraBlender laid out otherwise, a tree that isn't what was gathered), the dimension is left as TerraBlender
 * made it and the log says so (C-28).</li>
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
        divine.worldgen.ListValues.addLaterSetUp(TerraBlenderCompat::claims);
    }

    // ------------------------------------------------------------------ biome values in its lists (D-061, step 2)
    /** The placeholder biome of its region lists: "the dimension's own list answers here". */
    private static final ResourceLocation PLACEHOLDER = new ResourceLocation(MOD, "deferred_placeholder");
    /** Its lists edited: a dimension set up, the lists edited and put back, left as TerraBlender made them (something didn't match). */
    static final HookCounts.Hook LISTS = HookCounts.hook(MOD + "|lists", "setUp", "edited", "leftAlone");
    /** The level stems claimed in this start (ListValues left them alone; they are edited after TerraBlender's set-up), and the server they were claimed for. */
    private static final Set<ResourceKey<LevelStem>> CLAIMED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static volatile Object claimedFor;

    /**
     * Whether TerraBlender will set this level stem's lists up later (ListValues asks, at its own moment): a noise
     * generator on a climate map, in a dimension type TerraBlender lays regions over, and our hook around its set-up
     * in place to hand the lists over afterwards. Without the hook the dimension isn't claimed: its own list is edited by
     * ListValues before TerraBlender copies it, and the regions keep theirs (the log says so).
     */
    private static boolean claims(net.minecraft.server.MinecraftServer server, ResourceKey<LevelStem> key, LevelStem stem) {
        if (claimedFor != server) { CLAIMED.clear(); claimedFor = server; }
        try {
            Class<?> utils = Class.forName("terrablender.util.LevelUtils");
            Object type = utils.getMethod("getRegionTypeForDimension", net.minecraft.core.Holder.class).invoke(null, stem.type());
            if (type == null || !(Boolean) utils.getMethod("shouldApplyToChunkGenerator", net.minecraft.world.level.chunk.ChunkGenerator.class).invoke(null, stem.generator())) return false;
            boolean hooked = false;
            for (Method m : utils.getDeclaredMethods()) if (m.getName().contains("whileLayingOut")) hooked = true;
            if (!hooked) {
                DivineWorldgen.LOG.warn("divine_worldgen: TerraBlender sets {} up, but our hook around its set-up isn't in place: its own list is edited before TerraBlender copies it, its regions keep their entries", key.location());
                return false;
            }
            CLAIMED.add(key);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            DivineWorldgen.LOG.warn("divine_worldgen: could not ask TerraBlender whether it sets {} up; its own list is edited at our moment", key.location(), ex);
            return false;
        }
    }

    /**
     * TerraBlender has built a claimed dimension's trees: every list goes to ListValues, and what comes back goes in
     * place. Server thread, before any level exists (called from our wrap of its initializeBiomes).
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void afterSetUp(net.minecraft.core.RegistryAccess access, net.minecraft.core.Holder<net.minecraft.world.level.dimension.DimensionType> type,
                                  ResourceKey<LevelStem> stem, net.minecraft.world.level.chunk.ChunkGenerator generator) {
        // claimed in this start only: with biome values off nothing is claimed, and a claim left from an earlier world of the same game isn't acted on
        if (!CLAIMED.contains(stem) || !divine.worldgen.BiomeValues.isOn(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer())) return;
        ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION, stem.location());
        LISTS.count(dim, 0);
        try {
            var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            var levelStem = server == null ? null : server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).get(stem);
            // the climate list, under any map that wraps it (Blueprint's, in the old instance)
            net.minecraft.world.level.biome.MultiNoiseBiomeSource map = levelStem == null ? null : divine.worldgen.ListValues.climateMap(generator.getBiomeSource());
            if (map == null) return;
            net.minecraft.world.level.biome.Climate.ParameterList<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> list = ((divine.worldgen.mixin.MultiNoiseBiomeSourceInvoker) map).divine$parameters();
            if (!(Boolean) list.getClass().getMethod("isInitialized").invoke(list)) {
                // claimed, but TerraBlender built no trees (a map wrapped before it looked): the dimension's own list is edited as any other
                leftAlone(dim, "TerraBlender built no trees for it; its own list is edited as any other");
                divine.worldgen.ListValues.editOwnList(server, stem, levelStem);
                return;
            }
            if (!divine.worldgen.ListValues.claim(list, stem)) return;
            java.lang.reflect.Field treesField = null;
            for (java.lang.reflect.Field f : net.minecraft.world.level.biome.Climate.ParameterList.class.getDeclaredFields())
                if (f.getType().isArray() && f.getType().getComponentType().getName().equals(net.minecraft.world.level.biome.Climate.class.getName() + "$RTree")) treesField = f;
            if (treesField == null) { leftAlone(dim, "its array of trees wasn't found on the dimension's list (TerraBlender laid out otherwise)"); return; }
            treesField.setAccessible(true);
            Object trees = treesField.get(list);
            Method uniqueness = list.getClass().getMethod("getUniqueness", int.class, int.class, int.class);
            Class<?> regionsClass = Class.forName("terrablender.api.Regions"), regionTypeClass = Class.forName("terrablender.api.RegionType");
            Object regionType = Class.forName("terrablender.util.LevelUtils").getMethod("getRegionTypeForDimension", net.minecraft.core.Holder.class).invoke(null, type);
            var biomes = access.registryOrThrow(Registries.BIOME);
            // the lists: the dimension's own (region 0's tree is a copy of it), then each region's, gathered as TerraBlender gathers it
            List<divine.worldgen.ListValues.NamedList> lists = new ArrayList<>();
            lists.add(new divine.worldgen.ListValues.NamedList("main", List.copyOf(list.values())));
            int count = java.lang.reflect.Array.getLength(trees);
            int[] listOf = new int[count];
            java.util.Arrays.fill(listOf, -1);
            listOf[0] = 0;
            int[] regionOf = new int[count + 1];
            Method regionName = regionMethod("getName"), regionBiomes = regionMethod("addBiomes", net.minecraft.core.Registry.class, java.util.function.Consumer.class);
            for (Object region : (List<?>) regionsClass.getMethod("get", regionTypeClass).invoke(null, regionType)) {
                ResourceLocation name = (ResourceLocation) regionName.invoke(region);
                int idx = (Integer) regionsClass.getMethod("getIndex", regionTypeClass, ResourceLocation.class).invoke(null, regionType, name);
                if (idx <= 0 || idx >= count) continue;
                List<com.mojang.datafixers.util.Pair<net.minecraft.world.level.biome.Climate.ParameterPoint, net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>>> values = new ArrayList<>();
                java.util.function.Consumer<com.mojang.datafixers.util.Pair<net.minecraft.world.level.biome.Climate.ParameterPoint, ResourceKey<net.minecraft.world.level.biome.Biome>>> into = pair ->
                        biomes.getHolder(pair.getSecond()).ifPresent(h -> values.add(com.mojang.datafixers.util.Pair.of(pair.getFirst(), h)));
                regionBiomes.invoke(region, biomes, into);
                Object tree = java.lang.reflect.Array.get(trees, idx);
                if (values.isEmpty() || tree == null) continue; // TerraBlender built no tree for it: its cells never come up
                String mismatch = sameEntries(tree, values);
                if (mismatch != null) { leftAlone(dim, "region " + name + ": the entries gathered again aren't the ones in TerraBlender's tree (" + mismatch + ")"); return; }
                lists.add(new divine.worldgen.ListValues.NamedList(name.toString(), List.copyOf(values)));
                listOf[idx] = lists.size() - 1;
                regionOf[lists.size() - 1] = idx;
            }
            String mismatch0 = sameEntries(java.lang.reflect.Array.get(trees, 0), lists.get(0).values());
            if (mismatch0 != null) { leftAlone(dim, "region 0's tree isn't the dimension's own list (" + mismatch0 + ")"); return; }
            final Object area = list;
            divine.worldgen.ListValues.Chooser chooser = (qx, qz) -> {
                try {
                    int u = (Integer) uniqueness.invoke(area, qx, 0, qz);
                    return u >= 0 && u < listOf.length && listOf[u] >= 0 ? listOf[u] : 0;
                } catch (ReflectiveOperationException ex) {
                    throw new IllegalStateException(ex);
                }
            };
            divine.worldgen.ListValues.Outcome o = divine.worldgen.ListValues.edit(server, stem, levelStem, lists, chooser, h -> h.is(PLACEHOLDER));
            if (!o.changed()) return;
            if (o.lists().get(0) != null) java.lang.reflect.Array.set(trees, 0, divine.worldgen.ListValues.replaceInPlace(list, o.lists().get(0)));
            for (int k = 1; k < lists.size(); k++) if (o.lists().get(k) != null) java.lang.reflect.Array.set(trees, regionOf[k], divine.worldgen.ListValues.treeOf(o.lists().get(k)));
            String said = divine.worldgen.ListValues.keepPossible(map, o.biomes());
            if (generator.getBiomeSource() != map) said += "; " + divine.worldgen.ListValues.recomputePossible(generator.getBiomeSource()); // a map wrapped around it works its biomes out again
            LISTS.count(dim, 1);
            DivineWorldgen.LOG.info("divine_worldgen: biome values in {} (TerraBlender's {} lists): {}; {}", stem.location(), lists.size(), o.said(), said);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            leftAlone(dim, ex.toString());
            DivineWorldgen.LOG.warn("divine_worldgen: the biome values of {} could not be put into TerraBlender's lists", stem.location(), ex);
        }
    }

    private static void leftAlone(ResourceKey<Level> dim, String why) {
        LISTS.count(dim, 2);
        DivineWorldgen.LOG.warn("divine_worldgen: biome values in {}: TerraBlender's lists are left as it made them: {}", dim.location(), why);
    }

    /**
     * Null when a tree TerraBlender built holds exactly these entries (each biome with its seven ranges, counted), else
     * what differs. Its tree is walked by reflection, its parts found by their types (C-28).
     */
    private static String sameEntries(Object tree, List<com.mojang.datafixers.util.Pair<net.minecraft.world.level.biome.Climate.ParameterPoint, net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>>> values)
            throws ReflectiveOperationException {
        if (tree == null) return "no tree";
        Map<String, Integer> want = new java.util.HashMap<>(), got = new java.util.HashMap<>();
        for (var p : values) {
            var q = p.getFirst(); // the seven ranges a leaf of the game's tree keeps (ParameterPoint.parameterSpace, which isn't public)
            var space = new net.minecraft.world.level.biome.Climate.Parameter[]{q.temperature(), q.humidity(), q.continentalness(), q.erosion(), q.depth(), q.weirdness(),
                    new net.minecraft.world.level.biome.Climate.Parameter(q.offset(), q.offset())};
            want.merge(leafKey(space, p.getSecond()), 1, Integer::sum);
        }
        String rtree = net.minecraft.world.level.biome.Climate.class.getName() + "$RTree";
        Object root = null;
        for (java.lang.reflect.Field f : tree.getClass().getDeclaredFields())
            if (f.getType().getName().equals(rtree + "$Node")) { f.setAccessible(true); root = f.get(tree); }
        if (root == null) return "its root wasn't found";
        java.util.ArrayDeque<Object> todo = new java.util.ArrayDeque<>();
        todo.add(root);
        while (!todo.isEmpty()) {
            Object node = todo.poll();
            Object children = null, value = null;
            net.minecraft.world.level.biome.Climate.Parameter[] space = null;
            for (Class<?> c = node.getClass(); c != null && c != Object.class; c = c.getSuperclass())
                for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    if (f.getType().isArray() && f.getType().getComponentType().getName().equals(rtree + "$Node")) children = f.get(node);
                    else if (f.getType() == net.minecraft.world.level.biome.Climate.Parameter[].class) space = (net.minecraft.world.level.biome.Climate.Parameter[]) f.get(node);
                    else if (f.getType() == Object.class) value = f.get(node);
                }
            if (children != null) { for (int i = 0; i < java.lang.reflect.Array.getLength(children); i++) todo.add(java.lang.reflect.Array.get(children, i)); continue; }
            if (space == null || !(value instanceof net.minecraft.core.Holder<?> h)) return "a leaf without its ranges or its biome";
            got.merge(leafKey(space, (net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>) h), 1, Integer::sum);
        }
        if (want.equals(got)) return null;
        int a = 0, b = 0;
        for (var e : want.entrySet()) if (!e.getValue().equals(got.get(e.getKey()))) a++;
        for (var e : got.entrySet()) if (!e.getValue().equals(want.get(e.getKey()))) b++;
        return a + " gathered entries not in the tree, " + b + " of the tree's not gathered (" + values.size() + " gathered)";
    }

    private static String leafKey(net.minecraft.world.level.biome.Climate.Parameter[] space, net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome) {
        StringBuilder sb = new StringBuilder(biome.unwrapKey().map(k -> k.location().toString()).orElse("?"));
        for (var p : space) sb.append(',').append(p.min()).append(':').append(p.max());
        return sb.toString();
    }

    /** TerraBlender starts setting up this level stem's biomes: a copy keeps its allowed mods, the main overworld and the normal Nether drop their blacklists. */
    public static void enter(ResourceKey<LevelStem> stem) {
        BIOMES.start();
        ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION, stem.location());
        Predicate<String> keep = null;
        Set<String> allowed = Copies.allowedNamespaces(dim);
        if (allowed != null) keep = allowed::contains;
        else if (dim == Level.OVERWORLD) {
            Set<String> out = Copies.mainOverworldBlacklist();
            if (!out.isEmpty()) keep = ns -> !out.contains(ns);
        } else if (dim == Level.NETHER) {
            Set<String> out = Copies.netherLeavesOut();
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

    /**
     * A method of TerraBlender's own {@code Region} class, to be called on any region: a region's own class may not be
     * public (Quark's is an anonymous one in its module), and Java refuses a call made through a class it can't reach.
     * The call still goes to the region's own code. (2026-12-15, the old instance: asked through Quark's region's class,
     * every overworld list was left unedited.)
     */
    private static Method regionMethod(String name, Class<?>... types) throws ReflectiveOperationException {
        return Class.forName("terrablender.api.Region").getMethod(name, types);
    }

    private static ResourceLocation name(Object region) {
        try {
            Method m = getName;
            if (m == null) getName = m = regionMethod("getName");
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
            Method regionName = regionMethod("getName");
            for (Object region : all) {
                ResourceLocation name = (ResourceLocation) regionName.invoke(region);
                int i = (Integer) regions.getMethod("getIndex", regionType, ResourceLocation.class).invoke(null, type, name);
                if (i >= 0 && i < out.length) out[i] = name.toString();
            }
            return out;
        }
    }

    private static String namespace(Object region) {
        try {
            Method m = getName;
            if (m == null) getName = m = regionMethod("getName");
            return ((ResourceLocation) m.invoke(region)).getNamespace();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return null; // unknown shape: keep the region rather than guess
        }
    }

    /** The copies' data: a copy that allows one of TerraBlender's biome mods joins its "overworld_regions" tag, or for a copy of the Nether "nether_regions". */
    static void writeCopiesData(Path root, List<Copies.Copy> copies, Map<String, Set<String>> copyMods, Set<String> mainOut) throws IOException {
        writeRegions(root, copies, "OVERWORLD", "overworld_regions", true);
        writeRegions(root, copies, "NETHER", "nether_regions", false);
    }

    private static void writeRegions(Path root, List<Copies.Copy> copies, String region, String tagName, boolean ofOverworld) throws IOException {
        if (copies.stream().noneMatch(c -> c.ofOverworld() == ofOverworld)) return;
        Set<String> biomeMods = biomeMods(region);
        List<String> withIt = new ArrayList<>();
        for (Copies.Copy c : copies)
            if (c.ofOverworld() == ofOverworld && c.allow().stream().map(Copies::namespaceOf).anyMatch(biomeMods::contains)) withIt.add(DivineWorldgen.MOD_ID + ":" + c.id());
        if (withIt.isEmpty()) return;
        // TerraBlender adds its mods' biomes to the dimension types in this tag (by default the overworld's, or the Nether's)
        JsonObject tag = new JsonObject();
        tag.addProperty("replace", false);
        JsonArray values = new JsonArray();
        withIt.forEach(values::add);
        tag.add("values", values);
        Copies.writeJson(root.resolve("data/terrablender/tags/dimension_type/" + tagName + ".json"), tag);
        DivineWorldgen.LOG.info("divine_worldgen: TerraBlender biome mods ({}) {}; their biomes go to the copies {}", tagName, biomeMods, withIt);
    }

    /** The mods that add biomes through TerraBlender to one of its regions, the overworld's (BWG, for one) or the Nether's, asked of TerraBlender itself (by reflection: it stays optional). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Set<String> biomeMods(String region) {
        try {
            Class<?> regions = Class.forName("terrablender.api.Regions");
            Class<? extends Enum> regionType = (Class<? extends Enum>) Class.forName("terrablender.api.RegionType");
            Object wanted = Enum.valueOf(regionType, region);
            Set<String> out = new TreeSet<>();
            Method regionName = regionMethod("getName");
            for (Object one : (Iterable<?>) regions.getMethod("get", regionType).invoke(null, wanted)) {
                ResourceLocation name = (ResourceLocation) regionName.invoke(one);
                if (!"minecraft".equals(name.getNamespace())) out.add(name.getNamespace()); // not TerraBlender's vanilla region
            }
            return Set.copyOf(out);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            DivineWorldgen.LOG.warn("divine_worldgen: could not ask TerraBlender for its biome mods; copies get none of their biomes", ex);
            return Set.of();
        }
    }
}
