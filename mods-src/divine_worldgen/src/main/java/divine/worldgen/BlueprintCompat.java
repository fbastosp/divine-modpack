package divine.worldgen;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.fml.ModList;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Blueprint's biome slices (how Atmospheric, Environmental and the other Abnormals biome mods add their biomes) are
 * data files that list the dimensions they apply to. A copy that allows such a mod gets its slices, and Blueprint's
 * "original" slice beside them (the copy's own layout wherever the mod's slices don't fall); the main overworld's
 * blacklist takes a mod's slices away from it. The changed slice files go into our pack, above the mods' own.
 */
final class BlueprintCompat {
    private static final String DIR = "blueprint/modded_biome_slices";
    private static final String OVERWORLD = "minecraft:overworld";

    private BlueprintCompat() { }

    /** `copyMods`: each copy's id with the mods its data comes from (its allowed mods and what they depend on). */
    static void writeSlices(Path root, List<Copies.Copy> copies, Map<String, Set<String>> copyMods, Set<String> mainOut) throws IOException {
        if (!ModList.get().isLoaded("blueprint")) return;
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
        Path file = root.resolve("data").resolve(id.getNamespace()).resolve(id.getPath());
        Files.createDirectories(file.getParent());
        Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(json), StandardCharsets.UTF_8);
    }
}
