package divine.worldgen.compat.bclib;

import divine.worldgen.BiomeMap;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import divine.worldgen.BiomeValues;
import divine.worldgen.Copies;
import divine.worldgen.DataStacks;
import divine.worldgen.DivineWorldgen;
import divine.worldgen.HookCounts;
import divine.worldgen.LeftOut;
import divine.worldgen.Rules;
import divine.worldgen.WorkingFor;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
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
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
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
 * And for the dimensions' own lists (D-112): a copy of the Nether whose mods bring biomes for BCLib gets BCLib's map
 * ({@link #mapOf}), and in any dimension the biomes of mods it leaves out are taken out of the draw before it draws.
 * Where all its mods are left out, decorations land where they do without BCLib ({@link #decorationSeed}).
 * <p>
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
    /** Its ground rules: a copy of the Nether treated as the Nether. */
    static final HookCounts.Hook GROUND = HookCounts.hook(MOD + "|ground", "copies");
    /** Its turned decoration seeds: given back as the game's own. */
    static final HookCounts.Hook SEEDS = HookCounts.hook(MOD + "|seeds", "givenBack");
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
        Copies.addMapHelper(new Copies.MapHelper() {
            @Override public void begin() { LAID_OUT.clear(); }

            @Override public JsonObject map(Copies.Copy copy, Set<String> mods, JsonObject generator) { return mapOf(copy, mods, generator); }
        });
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, BclibCompat::onLevelLoad);
        MinecraftForge.EVENT_BUS.addListener(BclibCompat::findItsMods);
    }

    /**
     * A copy of the Nether whose mods bring Nether biomes for BCLib gets BCLib's own map, as its world preset gives the
     * Nether; the terrain stays the copy's. The map takes its seed from the level, which answers the copy's. While the
     * copies' datapack is written (the game's start and a world's).
     */
    static JsonObject mapOf(Copies.Copy copy, Set<String> mods, JsonObject generator) {
        if (copy.of() != Level.NETHER) return null;
        Set<String> with = new java.util.TreeSet<>();
        for (String mod : mods) if (!MOD.equals(mod) && hasNetherBiomes(mod)) with.add(mod);
        if (with.isEmpty()) return null;
        JsonElement preset = null;
        for (PackResources pack : DataStacks.packsOf(MOD)) if (preset == null) preset = DataStacks.json(pack, new ResourceLocation(MOD, "worldgen/world_preset/normal.json"));
        try {
            JsonObject theirs = preset.getAsJsonObject().getAsJsonObject("dimensions").getAsJsonObject("minecraft:the_nether").getAsJsonObject("generator");
            JsonObject out = generator.deepCopy();
            remember(generator, mods);
            out.add("type", theirs.get("type"));
            out.add("biome_source", theirs.get("biome_source").deepCopy());
            DivineWorldgen.LOG.info("divine_worldgen: copy '{}': BCLib's own biome map, for {}", copy.id(), with);
            return out;
        } catch (RuntimeException ex) {
            DivineWorldgen.LOG.warn("divine_worldgen: copy '{}': could not read how BCLib lays the Nether out; it gets vanilla's biome map, without the biomes of {}", copy.id(), with, ex);
            return null;
        }
    }

    /** Biomes other mods of a copy had laid out before BCLib's map took the place of theirs (Incendium's), by id; those of the copies as last written. */
    private static final Set<ResourceLocation> LAID_OUT = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static void remember(JsonObject generator, Set<String> mods) {
        if (!(generator.get("biome_source") instanceof JsonObject source) || !(source.get("biomes") instanceof com.google.gson.JsonArray biomes)) return;
        for (JsonElement e : biomes) {
            ResourceLocation id = ResourceLocation.tryParse(e.getAsJsonObject().get("biome").getAsString());
            if (id != null && mods.contains(id.getNamespace())) LAID_OUT.add(id);
        }
    }

    /**
     * Before BCLib lists the biomes a map may draw (mixin/BclibPickersMixin): those a copy's other mods had laid out are made
     * known to it as the Nether's. It does so itself where it replaces another map, but a copy has its map from the start.
     * A dimension that leaves their mod out doesn't draw them (leftOut).
     */
    public static void beforeListing() {
        if (LAID_OUT.isEmpty() || broken) return;
        try {
            Class<?> registry = Class.forName("org.betterx.bclib.api.v2.levelgen.biomes.BCLBiomeRegistry"), type = Class.forName("org.betterx.bclib.api.v2.levelgen.biomes.BiomeAPI$BiomeType");
            if (Class.forName("org.betterx.worlds.together.world.event.WorldBootstrap").getMethod("getLastRegistryAccess").invoke(null) == null) return; // too early: asked again
            Method add = registry.getMethod("registerIfUnknown", ResourceKey.class, type);
            Object nether = type.getField("NETHER").get(null);
            for (ResourceLocation id : LAID_OUT) add.invoke(null, ResourceKey.create(net.minecraft.core.registries.Registries.BIOME, id), nether);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            LAID_OUT.clear();
            DivineWorldgen.LOG.warn("divine_worldgen: could not tell BCLib about the Nether biomes of other mods; copies with its map go without them", ex);
        }
    }

    /**
     * Whether BCLib may put its own map in the normal Nether (mixin/BclibEnforceMixin): not once that Nether leaves out
     * every mod whose Nether biomes the map is for. It then stays on vanilla's.
     */
    public static boolean mayTakeOver(ResourceKey<?> stem) {
        if (stem != net.minecraft.world.level.dimension.LevelStem.NETHER || Copies.netherLeavesOut().isEmpty()) return true;
        boolean wanted = false;
        for (var mod : ModList.get().getMods()) wanted |= !MOD.equals(mod.getModId()) && !Copies.netherLeavesOut().contains(mod.getModId()) && hasNetherBiomes(mod.getModId());
        if (!wanted) DivineWorldgen.LOG.info("divine_worldgen: the normal Nether keeps vanilla's biome map: it leaves out every mod with Nether biomes for BCLib");
        return wanted;
    }

    /** What {@link #brings} found, by mod: the mods and their files stay the same while the game runs. */
    private static final Map<String, String> BRINGS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The dimensions a mod's biomes for BCLib are meant for, as its files name them, in one text; empty: it has none. */
    private static String brings(String mod) {
        String known = BRINGS.get(mod);
        if (known != null) return known;
        Set<String> kinds = new java.util.TreeSet<>();
        for (PackResources pack : DataStacks.packsOf(mod))
            for (String ns : pack.getNamespaces(PackType.SERVER_DATA))
                pack.listResources(PackType.SERVER_DATA, ns, "worldgen/betterx/biome", (id, in) -> {
                    JsonElement biome = DataStacks.json(pack, id);
                    kinds.add(biome != null && biome.isJsonObject() && biome.getAsJsonObject().get("intended_for") instanceof com.google.gson.JsonPrimitive p ? p.getAsString() : "?");
                });
        String all = String.join(" ", kinds);
        BRINGS.put(mod, all);
        return all;
    }

    /** Whether a mod's files give BCLib a biome meant for the Nether. */
    private static boolean hasNetherBiomes(String mod) { return brings(mod).contains("NETHER"); }

    /** The installed mods built on BCLib: those that bring biomes for it. Found as the server starts, before any land is made; the same for every world. */
    private static volatile List<String> itsMods = List.of();
    private static final Set<WorkingFor.Doing> DECORATING = java.util.EnumSet.of(WorkingFor.Doing.DECORATION);

    private static void findItsMods(ServerAboutToStartEvent e) {
        List<String> found = new ArrayList<>();
        for (var mod : ModList.get().getMods()) if (!MOD.equals(mod.getModId()) && !brings(mod.getModId()).isEmpty()) found.add(mod.getModId());
        found.forEach(LeftOut::watch);
        itsMods = List.copyOf(found);
    }

    /**
     * The seed a decoration is placed by (mixin/BclibSeedMixin): BCLib turns it in every dimension; where every mod built on
     * it is left out, it is the game's own, so the land is as without BCLib. Whether a mod is left out is worked out once per
     * chunk (WorkingFor). World generation threads.
     */
    public static long decorationSeed(long turned, long own) {
        List<String> mods = itsMods;
        if (mods.isEmpty()) return turned;
        WorkingFor.Entry at = WorkingFor.current(DECORATING);
        if (at == null) return turned;
        for (String mod : mods) if (!at.leavesOut(mod)) return turned;
        SEEDS.count(at.dimension(), 0);
        return own;
    }

    /** For BCLib's ground rules (mixin/BclibSurfaceMixin): a copy of the Nether is the Nether; any other level stem is itself. */
    public static ResourceKey<?> asOriginal(ResourceKey<?> stem) {
        ResourceKey<Level> of = stem == null ? null : Copies.originalOf(ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, stem.location()));
        if (of != Level.NETHER) return stem;
        GROUND.count(ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, stem.location()), 0);
        return net.minecraft.world.level.dimension.LevelStem.NETHER;
    }

    /** Whether this dimension leaves out the mod of any biome its BCLib map could draw. */
    private static boolean leavesSomeOut(BiomeSource source, ResourceKey<Level> dim) {
        for (Holder<Biome> h : source.possibleBiomes()) if (h.unwrapKey().filter(k -> leftOut(dim, k.location().getNamespace())).isPresent()) return true;
        return false;
    }

    private static boolean leftOut(ResourceKey<Level> dim, String mod) { return dim != null && !"minecraft".equals(mod) && Rules.dimensionExcludes(dim, mod); }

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
            if (draw == null) { // no biome values: only the biomes of mods this dimension leaves out go, before its map is ever asked
                if (!leavesSomeOut(source, dim)) return;
                DIMENSION.put(source, dim);
                source.getClass().getMethod("reloadBiomes").invoke(source);
                return;
            }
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
            DivineWorldgen.LOG.warn("divine_worldgen: could not set BCLib's biome chances and cell sizes in {} as this world has them; its map is left as BCLib makes it, with the biomes of mods this dimension leaves out", dim.location(), ex);
        }
    }

    /** BCLib has just rebuilt a map's pickers: each biome's chance is this world's (called from mixin/BclibPickersMixin). */
    public static void rebuilt(Object source, Map<?, ?> pickers) {
        if (broken || pickers == null) return;
        ResourceKey<Level> dim = DIMENSION.get(source); // null before its dimension is loaded: its chances as BCLib makes them; done again at load
        // biome values off (D-066) and no mod left out here: BCLib's map exactly as it makes it, nothing read
        if (dim == null && !BiomeValues.isOn(ServerLifecycleHooks.getCurrentServer())) return;
        try {
            BiomeValues.Draw draw = dim == null ? null : BiomeValues.draw(ServerLifecycleHooks.getCurrentServer(), dim, MOD);
            if (draw != null) PICKERS.count(dim, 0);
            // its pickers in a fixed order (by the kind of land each is for): a biome in two of them belongs to the first
            List<Map.Entry<String, Object>> ordered = new ArrayList<>();
            for (Map.Entry<?, ?> e : pickers.entrySet()) ordered.add(Map.entry(String.valueOf(e.getKey()), e.getValue()));
            ordered.sort(Map.Entry.comparingByKey());
            Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            Map<String, Double> factors = FACTORS.get(source);
            Set<String> drawn = new HashSet<>(), zero = new HashSet<>();
            for (Map.Entry<String, Object> e : ordered) if (seen.add(e.getValue())) reweigh(e.getValue(), draw, dim, factors, drawn, zero);
            if (dim != null && factors != null) // a number for a biome BCLib draws inside another (a sub-biome, an edge): not in its draws, so not set
                for (Map.Entry<String, Double> f : factors.entrySet())
                    if (!drawn.contains(f.getKey()) && !zero.contains(f.getKey()) && NOTED.add(dim.location() + " " + f.getKey()))
                        DivineWorldgen.LOG.warn("divine_worldgen: biome values in {}: {} is drawn inside another biome (a sub-biome or an edge), not by BCLib's own draw: its number ({}) can't be set; left as it is",
                                dim.location(), f.getKey(), f.getValue());
            if (dim != null) for (Object picker : seen) leaveOutInside(picker, dim);
            // a biome every draw now gives no chance (never, only, or one that came after the world was made) is out of the map's
            // possible biomes too, so a search for it answers at once (the End's took 11.6 s to say "not found" with it still listed)
            zero.removeAll(drawn);
            if (dim != null) {
                Field possible = field(source, "dynamicPossibleBiomes");
                @SuppressWarnings("unchecked") Set<Holder<Biome>> had = (Set<Holder<Biome>>) possible.get(source);
                Set<Holder<Biome>> kept = new LinkedHashSet<>();
                for (Holder<Biome> h : had) {
                    ResourceLocation id = h.unwrapKey().map(ResourceKey::location).orElse(null);
                    if (id == null || !zero.contains(id.toString()) && !leftOut(dim, id.getNamespace())) kept.add(h);
                }
                if (kept.size() < had.size()) possible.set(source, Collections.unmodifiableSet(kept)); // in BCLib's own order (Set.copyOf draws one afresh in every process)
            }
            if (draw != null) draw.done();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            broken = true;
            DivineWorldgen.LOG.warn("divine_worldgen: could not read BCLib's biome pickers{}; its map is left as BCLib makes it",
                    dim == null ? "" : " in " + dim.location(), ex);
        }
    }

    /** The numbers already said to be for biomes drawn inside others (said once per dimension and biome). */
    private static final Set<String> NOTED = Collections.synchronizedSet(new HashSet<>());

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
    private static void reweigh(Object picker, BiomeValues.Draw draw, ResourceKey<Level> dim, Map<String, Double> factors, Set<String> drawn, Set<String> zero) throws ReflectiveOperationException {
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
            float chance = leftOut(dim, id.getNamespace()) ? 0 : draw == null ? pack : (float) draw.chance(id.toString(), id.getNamespace(), pack, own.getOrDefault(id.toString(), 1.0));
            if (chance != pack) changed++;
            if (!(chance > 0)) { out++; zero.add(id.toString()); continue; }
            drawn.add(id.toString());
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

    /**
     * BCLib draws some biomes inside others (a sub-biome, an edge), and a mod may hang its own on vanilla's (BetterNether's
     * glowing woods in the crimson forest): those of mods this dimension leaves out are taken off the biomes that stay.
     */
    private static void leaveOutInside(Object picker, ResourceKey<Level> dim) throws ReflectiveOperationException {
        for (Object actual : ((Map<?, ?>) field(picker, "all").get(picker)).values()) {
            Object edge = field(actual, "edge").get(actual);
            if (edge != null && leftOut(dim, namespaceOf(edge))) field(actual, "edge").set(actual, null);
            Object list = field(actual, "subbiomes").get(actual);
            List<?> values = (List<?>) field(list, "values").get(list), sums = (List<?>) field(list, "weights").get(list);
            List<Object> kept = new ArrayList<>();
            List<Float> weights = new ArrayList<>();
            float before = 0; // the list keeps running sums
            for (int i = 0; i < values.size(); i++) {
                float sum = (Float) sums.get(i);
                if (!leftOut(dim, namespaceOf(values.get(i)))) { kept.add(values.get(i)); weights.add(sum - before); }
                before = sum;
            }
            if (kept.size() == values.size() || kept.isEmpty()) continue;
            Object fresh = list.getClass().getConstructor().newInstance();
            Method add = list.getClass().getMethod("add", Object.class, float.class);
            for (int i = 0; i < kept.size(); i++) add.invoke(fresh, kept.get(i), weights.get(i));
            field(actual, "subbiomes").set(actual, fresh);
        }
    }

    private static String namespaceOf(Object actual) throws ReflectiveOperationException {
        Object bcl = field(actual, "bclBiome").get(actual);
        return ((ResourceLocation) bcl.getClass().getMethod("getID").invoke(bcl)).getNamespace();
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
