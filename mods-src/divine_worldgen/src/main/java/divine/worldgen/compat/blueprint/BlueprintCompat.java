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
 * <li>its layout: a copy's slices laid out from the copy's seed and the overworld's name (mixin/BlueprintCopySlicesMixin).</li>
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

    private BlueprintCompat() { }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        if (ModList.get().isLoaded(MOD)) Copies.addDataHelper(BlueprintCompat::writeSlices);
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

    private static void write(Path root, ResourceLocation id, JsonElement json) throws IOException {
        Copies.writeJson(root.resolve("data").resolve(id.getNamespace()).resolve(id.getPath()), json);
    }
}
