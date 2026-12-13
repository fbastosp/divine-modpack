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
            if (levels == null || !levels.contains(new JsonPrimitive(OVERWORLD))) continue; // copies are overworld copies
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
                if (!copyMods.getOrDefault(c.id(), Set.of()).contains(owner)) continue;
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
     * (one that came later weighs 0; the "original" slice, the dimension's own map, never counts as late). How common a
     * mod's biomes are is set on the map's answer, not here (BiomeShare, D-060). Null: leave it as built.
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
