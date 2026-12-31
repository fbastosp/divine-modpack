package divine.worldgen.compat.blueprint;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import divine.worldgen.Copies;
import divine.worldgen.DataStacks;
import divine.worldgen.DivineWorldgen;
import divine.worldgen.HookCounts;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Blueprint (the library behind Atmospheric, Environmental and the other Abnormals biome mods): everything
 * divine_worldgen has for it is in this folder (D-050), so the overworld copies get only their allowed mods' biomes
 * (D-025, D-030):
 * <ul>
 * <li>the copies' data: Blueprint's biome slices are data files that list the dimensions they apply to. A copy that
 * allows such a mod gets its slices, and Blueprint's "original" slice beside them (the copy's own layout wherever the
 * mod's slices don't fall); the main overworld's blacklist takes a mod's slices away from it. The changed slice files go
 * into the copies' datapack, above the mods' own (through Copies' list of helpers);</li>
 * <li>its layout: a copy's slices laid out from the copy's seed and the overworld's name (mixin/BlueprintCopySlicesMixin);</li>
 * <li>its draw (biome rates, D-058, D-059): each slice's weight and the slice size of a dimension come from the world's
 * record of its biome values (BiomeValues), set when Blueprint builds the dimension's map (mixin/BlueprintSliceValuesMixin);
 * for the measure of a dimension's map, it says which slice a cell was drawn for.</li>
 * </ul>
 * (Its slices in an order that changes between restarts is a bug of Blueprint's own, fixed in divine_patches.) Declared
 * when Blueprint is installed. Checked against Blueprint 7.1.3.
 */
@Mod.EventBusSubscriber(modid = DivineWorldgen.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BlueprintCompat {
    static final String MOD = "blueprint";
    private static final String DIR = "blueprint/modded_biome_slices";
    private static final String OVERWORLD = "minecraft:overworld";

    /** Its biome source in a copy: laid out from the copy's seed and the overworld's name. */
    public static final HookCounts.Hook COPY_SLICES = HookCounts.hook(MOD + "|copySlices", "laidOut");
    /** Its map of a dimension, as built: its slices' weights and its slice size answered from the world's record, and changed from the pack's. */
    public static final HookCounts.Hook VALUES = HookCounts.hook(MOD + "|sliceValues", "built", "weightsChanged", "sizeChanged");

    private BlueprintCompat() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        if (!ModList.get().isLoaded(MOD)) return;
        Copies.addDataHelper(BlueprintCompat::writeSlices);
        // the measure of a dimension's biome map: which slice each cell was drawn for
        divine.worldgen.BiomeMap.addCellReader(MOD, (level, source, qx, qy, qz) -> source instanceof BlueprintSlices s ? s.divine$drawnSlice(qx, qz) : null);
        divine.worldgen.BiomeMap.addUnwrapper(source -> source instanceof BlueprintSlices s ? s.divine$original() : null);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.HIGH, BlueprintCompat::onLevelLoad);
    }

    // ------------------------------------------------------------------ biome values in its slices (D-061, the plan's step 3)
    /** Its slices' weights from the design: a dimension decided now, measured, weights tried, slices set. */
    static final HookCounts.Hook DESIGN = HookCounts.hook(MOD + "|sliceDesign", "decided", "weightsSet");

    /**
     * A dimension is loaded, none of its land made yet, and decided now with the design's wishes: each slice's weight is
     * found by trying weights on sampled places. At a point every 128 blocks over 32 km, the cell's random number and
     * what each slice answers there (its biome, or "doesn't fit") are read once; Blueprint's own draw is then replayed for
     * any set of weights (a slice drawn where it doesn't fit is drawn again among the others, as Blueprint does), so each
     * biome's land under those weights is known without making the map again. never, and slices holding no biome "only"
     * keeps: weight 0; times and land: the weight whose slice lands its named biomes nearest the goal (a factor of what
     * they have now, or a share of the ground), found by halving the range, two passes over the slices since they share
     * one draw. A slice holding other biomes than the one named moves them too (Blueprint's own grouping; the log says
     * so). The weights go into its map and the world's record (BiomeValues). Server thread.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void onLevelLoad(net.minecraftforge.event.level.LevelEvent.Load e) {
        if (!(e.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) return;
        BlueprintSlices map = null;
        for (var layer : divine.worldgen.BiomeMap.layers(level.getChunkSource().getGenerator().getBiomeSource())) if (layer instanceof BlueprintSlices s) { map = s; break; }
        if (map == null) return;
        var dim = level.dimension();
        divine.worldgen.BiomeValues.Draw draw = divine.worldgen.BiomeValues.draw(level.getServer(), dim, MOD);
        if (draw == null) return; // biome values off (D-066), or no server: the map as Blueprint makes it
        prune(map, dim); // slices at weight 0 from the world's record (one that came later): their biomes leave the possible ones
        if (draw.recorded() || draw.wishes().isEmpty()) return;
        try {
            var w = draw.wishes();
            com.mojang.datafixers.util.Pair<ResourceLocation, ?>[] slices = map.divine$slices();
            int n = slices.length;
            var biomes = map.divine$biomes();
            var marker = map.divine$marker();
            var original = map.divine$original();
            Object[] providers = new Object[n];
            java.lang.reflect.Method getBiome = null, possible = null;
            int[] weights = new int[n], pack = new int[n];
            for (int i = 0; i < n; i++) {
                Object slice = slices[i].getSecond();
                providers[i] = slice.getClass().getMethod("provider").invoke(slice);
                pack[i] = weights[i] = (Integer) slice.getClass().getMethod("weight").invoke(slice);
            }
            // each slice's biomes, and the factor or share the design names for them
            List<Set<String>> sliceBiomes = new java.util.ArrayList<>();
            Map<String, Double> times = new java.util.HashMap<>(), land = new java.util.HashMap<>();
            Set<String> out = new java.util.HashSet<>();
            boolean[] zero = new boolean[n], named = new boolean[n];
            for (int i = 0; i < n; i++) {
                Set<String> ids = new java.util.TreeSet<>();
                for (java.lang.reflect.Method m : providers[i].getClass().getMethods()) if (m.getName().equals("getAdditionalPossibleBiomes") && m.getParameterCount() == 1) possible = m;
                if (possible == null) throw new NoSuchMethodException("getAdditionalPossibleBiomes on " + providers[i].getClass().getName());
                Set<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> hs = (Set) possible.invoke(providers[i], biomes);
                boolean anyKept = w.only().isEmpty();
                for (var h : hs) {
                    if (h.value() == marker) continue;
                    String id = h.unwrapKey().map(k -> k.location().toString()).orElse("?");
                    ids.add(id);
                    for (String nm : w.never()) if (divine.worldgen.ListValues.matches(nm, h, id)) { out.add(id); zero[i] = true; named[i] = true; }
                    if (!w.only().isEmpty() && w.only().stream().anyMatch(nm -> divine.worldgen.ListValues.matches(nm, h, id))) anyKept = true;
                    for (var t : w.times().entrySet()) if (divine.worldgen.ListValues.matches(t.getKey(), h, id)) { times.merge(id, t.getValue(), (a, b) -> b); named[i] = true; }
                    Double share = w.land().get(id);
                    if (share != null) { land.put(id, share / 100); named[i] = true; }
                }
                boolean original0 = providers[i].getClass().getSimpleName().contains("Original");
                if (!anyKept && !original0) { zero[i] = true; named[i] = true; }
                sliceBiomes.add(ids);
            }
            for (int i = 0; i < n; i++) if (zero[i]) weights[i] = 0;
            boolean any = false;
            for (int i = 0; i < n; i++) if (named[i] && !zero[i]) any = true;
            int[] chosen = null;
            String[][] biomeAt = null;
            long[] random = null;
            if (any) {
                // the sampled places: each cell's random number, and what each slice answers there
                var sampler = level.getChunkSource().randomState().sampler();
                int qy = net.minecraft.core.QuartPos.fromBlock(level.dimensionType().minY() + level.dimensionType().height() - 1);
                java.lang.reflect.Method[] getters = new java.lang.reflect.Method[n];
                for (int i = 0; i < n; i++) for (java.lang.reflect.Method m : providers[i].getClass().getMethods()) if (m.getName().equals("getNoiseBiome") && m.getParameterCount() == 6) { m.setAccessible(true); getters[i] = m; }
                int side = 251, half = 16000, step = 128, pts = side * side;
                random = new long[pts];
                biomeAt = new String[pts][n];
                for (int r = 0; r < side; r++) for (int c = 0; c < side; c++) {
                    int qx = net.minecraft.core.QuartPos.fromBlock(-half + c * step), qz = net.minecraft.core.QuartPos.fromBlock(-half + r * step), p = r * side + c;
                    random[p] = map.divine$random(qx, qz);
                    for (int i = 0; i < n; i++) {
                        var h = (net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>) getters[i].invoke(providers[i], qx, qy, qz, sampler, original, biomes);
                        biomeAt[p][i] = h.value() == marker ? null : h.unwrapKey().map(k -> k.location().toString()).orElse("?");
                    }
                }
                Map<String, Double> before = replay(pack, random, biomeAt);
                // the goal of each slice: the land its named biomes should hold
                for (int pass = 0; pass < 2; pass++)
                    for (int i = 0; i < n; i++) {
                        if (!named[i] || zero[i]) continue;
                        // the goal is the named biomes' own land; the slice's other biomes follow them (one weight for the slice)
                        double goal = 0, has0 = 0;
                        Set<String> aimed = new java.util.TreeSet<>();
                        for (String id : sliceBiomes.get(i)) {
                            double b0 = before.getOrDefault(id, 0.0);
                            if (land.containsKey(id)) { goal += land.get(id); aimed.add(id); has0 += b0; }
                            else if (times.containsKey(id)) { goal += times.get(id) * b0; aimed.add(id); has0 += b0; }
                        }
                        int lo = 0, hi = Math.max(1, pack[i]) * 64;
                        for (int it = 0; it < 18 && hi - lo > 1; it++) {
                            int mid = (lo + hi) >>> 1;
                            weights[i] = mid;
                            double got = 0;
                            Map<String, Double> l = replay(weights, random, biomeAt);
                            for (String id : aimed) got += l.getOrDefault(id, 0.0);
                            if (got < goal) lo = mid; else hi = mid;
                        }
                        weights[i] = hi;
                        if (has0 <= 0 && goal > 0) DivineWorldgen.LOG.warn("divine_worldgen: biome values in {}: slice {} has no land now; its weight is a guess", dim.location(), slices[i].getFirst());
                    }
            }
            // the slices with their weights, into the map and the record
            com.mojang.datafixers.util.Pair[] newSlices = new com.mojang.datafixers.util.Pair[n];
            int total = 0;
            StringBuilder said = new StringBuilder();
            for (int i = 0; i < n; i++) {
                total += weights[i];
                if (weights[i] == pack[i]) { newSlices[i] = slices[i]; continue; }
                Object slice = slices[i].getSecond();
                Class<?> c = slice.getClass();
                Object copy = null;
                for (var ctor : c.getDeclaredConstructors())
                    if (ctor.getParameterCount() == 3 && ctor.getParameterTypes()[1] == int.class) { ctor.setAccessible(true); copy = ctor.newInstance(c.getMethod("levels").invoke(slice), weights[i], providers[i]); }
                if (copy == null) throw new ReflectiveOperationException("no constructor (levels, weight, provider) on " + c.getName());
                newSlices[i] = com.mojang.datafixers.util.Pair.of(slices[i].getFirst(), copy);
                draw.decided(slices[i].getFirst().toString(), weights[i]);
                said.append(said.length() == 0 ? "" : ", ").append(slices[i].getFirst()).append(' ').append(pack[i]).append(" to ").append(weights[i]).append(sliceBiomes.get(i).size() > 1 ? " (its biomes " + sliceBiomes.get(i) + " move together)" : "");
            }
            DESIGN.count(dim, 0);
            if (total <= 0) { DivineWorldgen.LOG.warn("divine_worldgen: biome values in {}: every Blueprint slice would weigh 0; its map is left as it is", dim.location()); return; }
            if (said.length() > 0) {
                map.divine$setSlices(newSlices, total);
                DESIGN.count(dim, 1);
                prune(map, dim);
            }
            draw.done();
            DivineWorldgen.LOG.info("divine_worldgen: biome values in {} (Blueprint's slices): {}", dim.location(), said.length() == 0 ? "no weight changes" : said);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            DivineWorldgen.LOG.warn("divine_worldgen: could not set Blueprint's slice weights in {} from the design; its map is left with the pack's weights", dim.location(), ex);
        }
    }

    /**
     * A biome only slices at weight 0 hold (taken out by the design, or a slice that came after the world was made), and the
     * original map doesn't, leaves the map's possible biomes, so a search for it answers at once (Atmospheric's rainforest,
     * taken out, took 46.5 s to be "not found", 2026-12-14). Blueprint works them out from every slice, whatever its weight.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void prune(BlueprintSlices map, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim) {
        try {
            com.mojang.datafixers.util.Pair<ResourceLocation, ?>[] slices = map.divine$slices();
            var biomes = map.divine$biomes();
            var marker = map.divine$marker();
            Set<String> live = new java.util.HashSet<>(), dead = new java.util.HashSet<>();
            for (var h : map.divine$original().possibleBiomes()) h.unwrapKey().ifPresent(k -> live.add(k.location().toString()));
            for (var s : slices) {
                Object slice = s.getSecond();
                int weight = (Integer) slice.getClass().getMethod("weight").invoke(slice);
                Object provider = slice.getClass().getMethod("provider").invoke(slice);
                java.lang.reflect.Method possible = null;
                for (java.lang.reflect.Method m : provider.getClass().getMethods()) if (m.getName().equals("getAdditionalPossibleBiomes") && m.getParameterCount() == 1) possible = m;
                if (possible == null) continue;
                for (var h : (Set<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>>) possible.invoke(provider, biomes)) {
                    if (h.value() == marker) continue;
                    h.unwrapKey().ifPresent(k -> (weight > 0 ? live : dead).add(k.location().toString()));
                }
            }
            dead.removeAll(live);
            if (dead.isEmpty()) return;
            net.minecraft.world.level.biome.BiomeSource source = (net.minecraft.world.level.biome.BiomeSource) map;
            Set<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> keep = new java.util.LinkedHashSet<>();
            for (var h : source.possibleBiomes()) if (!dead.contains(h.unwrapKey().map(k -> k.location().toString()).orElse(""))) keep.add(h);
            String said = divine.worldgen.ListValues.keepPossible(source, keep);
            DivineWorldgen.LOG.info("divine_worldgen: biome values in {} (Blueprint's slices): {} only in slices at weight 0, out of the map's possible biomes; {}", dim.location(), dead, said);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            DivineWorldgen.LOG.warn("divine_worldgen: could not take Blueprint's unused biomes out of {}'s possible biomes; a search for one runs to its limit", dim.location(), ex);
        }
    }

    /** Blueprint's draw replayed at the sampled places with these weights: each biome's share of the places. */
    private static Map<String, Double> replay(int[] weights, long[] random, String[][] biomeAt) {
        Map<String, Double> land = new java.util.HashMap<>();
        int n = weights.length, total0 = 0;
        for (int w : weights) total0 += w;
        boolean[] gone = new boolean[n];
        for (int p = 0; p < random.length; p++) {
            java.util.Arrays.fill(gone, false);
            int total = total0;
            String got = null;
            if (total > 0) {
                int rw = (int) Math.floorMod(random[p], (long) total), i = 0;
                while (i < n) {
                    if (!gone[i] && (rw -= weights[i]) < 0) {
                        if (biomeAt[p][i] != null) { got = biomeAt[p][i]; break; }
                        gone[i] = true;
                        total -= weights[i];
                        if (total <= 0) break;
                        rw = (int) Math.floorMod(random[p], (long) total);
                        i = 0;
                        continue;
                    }
                    i++;
                }
            }
            if (got != null) land.merge(got, 1.0 / random.length, Double::sum);
        }
        return land;
    }

    /** `copyMods`: each copy's id with the mods its data comes from (its allowed mods and what they depend on). */
    static void writeSlices(Path root, List<Copies.Copy> copies, Map<String, Set<String>> copyMods, Set<String> mainOut) throws IOException {
        ResourceManager all = DataStacks.forAllExcept(Set.of());
        Map<ResourceLocation, JsonObject> originals = new TreeMap<>();
        Map<String, Set<String>> byCopy = new TreeMap<>();
        Set<String> leftOut = new TreeSet<>();
        for (Map.Entry<ResourceLocation, Resource> e : new TreeMap<>(all.listResources(DIR, f -> f.getPath().endsWith(".json"))).entrySet()) {
            JsonObject slice;
            try (Reader r = e.getValue().openAsReader()) { slice = JsonParser.parseReader(r).getAsJsonObject(); }
            catch (Exception ex) { DivineWorldgen.LOG.warn("divine_worldgen: could not read Blueprint slice {}", e.getKey(), ex); continue; }
            JsonArray levels = slice.has("levels") && slice.get("levels").isJsonArray() ? slice.getAsJsonArray("levels") : null;
            if (levels == null || !levels.contains(new JsonPrimitive(OVERWORLD))) continue; // a slice of another dimension: no overworld copy's
            JsonObject provider = slice.has("provider") && slice.get("provider").isJsonObject() ? slice.getAsJsonObject("provider") : null;
            if (provider != null && provider.has("type") && "blueprint:original".equals(provider.get("type").getAsString())) {
                originals.put(e.getKey(), slice);
                continue;
            }
            String owner = e.getKey().getNamespace();
            JsonArray out = new JsonArray();
            for (JsonElement l : levels) if (!(OVERWORLD.equals(l.getAsString()) && mainOut.contains(owner))) out.add(l);
            if (mainOut.contains(owner)) leftOut.add(owner);
            for (Copies.Copy c : copies) {
                if (!c.ofOverworld() || !copyMods.getOrDefault(c.id(), Set.of()).contains(owner)) continue;
                out.add(DivineWorldgen.MOD_ID + ":" + c.id());
                byCopy.computeIfAbsent(c.id(), k -> new TreeSet<>()).add(owner);
            }
            if (!out.equals(levels)) {
                slice.add("levels", out);
                write(root, e.getKey(), slice);
            }
        }
        if (!byCopy.isEmpty()) {
            for (Map.Entry<ResourceLocation, JsonObject> e : originals.entrySet()) {
                JsonArray levels = e.getValue().getAsJsonArray("levels");
                for (String c : byCopy.keySet()) levels.add(DivineWorldgen.MOD_ID + ":" + c);
                write(root, e.getKey(), e.getValue());
            }
        }
        if (!byCopy.isEmpty() || !leftOut.isEmpty())
            DivineWorldgen.LOG.info("divine_worldgen: Blueprint biome slices: copies get {}; the main overworld leaves out {}", byCopy, leftOut);
    }

    /** What a dimension's slices and slice size come to. */
    public record Values(com.mojang.datafixers.util.Pair<ResourceLocation, ?>[] slices, int total, int size) { }

    /**
     * The slices of the map Blueprint has just built for a dimension, with the weights and the slice size of the
     * world's record of its biome values (BiomeValues): a slice weighs what the pack gave it when the world was made
     * (one that came later weighs 0; the "original" slice, the dimension's own map, never counts as late). Null: leave
     * it as built.
     * {@code idHash}: the hash of the dimension's name, which is all Blueprint hands its map.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Values values(long idHash, com.mojang.datafixers.util.Pair<ResourceLocation, ?>[] slices, int size) {
        try {
            var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server == null || slices == null || slices.length == 0) return null;
            net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim = null;
            for (var k : server.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.LEVEL_STEM).registryKeySet())
                if (k.location().hashCode() == idHash) dim = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, k.location());
            divine.worldgen.BiomeValues.Draw draw = divine.worldgen.BiomeValues.draw(server, dim, MOD);
            if (draw == null) return null;
            com.mojang.datafixers.util.Pair[] out = new com.mojang.datafixers.util.Pair[slices.length];
            int total = 0;
            boolean changed = false;
            for (int i = 0; i < slices.length; i++) {
                Object slice = slices[i].getSecond();
                Class<?> c = slice.getClass();
                int pack = (Integer) c.getMethod("weight").invoke(slice);
                Object provider = c.getMethod("provider").invoke(slice);
                ResourceLocation id = slices[i].getFirst();
                boolean original = provider.getClass().getSimpleName().contains("Original");
                int w = draw.weight(id.toString(), original ? null : id.getNamespace(), pack);
                total += w;
                if (w == pack) { out[i] = slices[i]; continue; }
                changed = true;
                Object copy = null;
                for (var ctor : c.getDeclaredConstructors())
                    if (ctor.getParameterCount() == 3 && ctor.getParameterTypes()[1] == int.class && ctor.getParameterTypes()[0].isInstance(c.getMethod("levels").invoke(slice))) {
                        ctor.setAccessible(true);
                        copy = ctor.newInstance(c.getMethod("levels").invoke(slice), w, provider);
                    }
                if (copy == null) throw new ReflectiveOperationException("no constructor (levels, weight, provider) on " + c.getName());
                out[i] = com.mojang.datafixers.util.Pair.of(id, copy);
            }
            int newSize = draw.doublings("slices", size, 1, 16);
            draw.done();
            VALUES.count(dim, 0);
            if (total <= 0) {
                DivineWorldgen.LOG.warn("divine_worldgen: every Blueprint slice of {} weighs 0 in this world's biome values; its map is left as Blueprint built it", dim.location());
                return null;
            }
            if (changed) VALUES.count(dim, 1);
            if (newSize != size) VALUES.count(dim, 2);
            return changed || newSize != size ? new Values(out, total, newSize) : null;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            DivineWorldgen.LOG.warn("divine_worldgen: could not set Blueprint's slice weights and size from the world's biome values; its map is left as Blueprint built it", ex);
            return null;
        }
    }

    /** The slices' weights, in their order (for the measure). */
    public static int[] weights(com.mojang.datafixers.util.Pair<ResourceLocation, ?>[] slices) {
        int[] w = new int[slices.length];
        try {
            for (int i = 0; i < w.length; i++) w[i] = (Integer) slices[i].getSecond().getClass().getMethod("weight").invoke(slices[i].getSecond());
        } catch (ReflectiveOperationException | RuntimeException ex) {
            DivineWorldgen.LOG.warn("divine_worldgen: could not read Blueprint's slice weights for the measure", ex);
        }
        return w;
    }

    private static void write(Path root, ResourceLocation id, JsonElement json) throws IOException {
        Copies.writeJson(root.resolve("data").resolve(id.getNamespace()).resolve(id.getPath()), json);
    }
}
