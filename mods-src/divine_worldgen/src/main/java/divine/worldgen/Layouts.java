package divine.worldgen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.JsonOps;
import divine.worldgen.mixin.OverworldBiomeBuilderInvoker;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.biome.OverworldBiomeBuilder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Biome layouts per dimension, and which of vanilla's worldgen files the overworld uses.
 *
 * Some mods add their biomes to vanilla's overworld or Nether layout in code (Galosphere's caves, BetterNether's biomes),
 * so no data stack can leave them out: where a dimension mustn't have them (a copy that doesn't allow the mod, or the main overworld when its
 * blacklist names it), its layout is written out in full from vanilla's layout as the game builds it, keeping only
 * the biomes the dimension may have. Those mods only add points, so what remains is vanilla's layout exactly.
 */
final class Layouts {
    private Layouts() { }

    /** Vanilla's overworld layout as the game builds it now, with what mods add in code, point by point. */
    static List<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> liveOverworld() {
        List<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> out = new ArrayList<>();
        ((OverworldBiomeBuilderInvoker) (Object) new OverworldBiomeBuilder()).divine$addBiomes(out::add);
        return out;
    }

    /** Vanilla's Nether layout as the game builds it now, with what mods add in code (through Fabric's biome library, for one), point by point. */
    static List<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> liveNether() {
        return MultiNoiseBiomeSourceParameterList.knownPresets().get(MultiNoiseBiomeSourceParameterList.Preset.NETHER).values();
    }

    /**
     * The biome source with only the biomes whose namespace `keep` accepts, or null if none had to go (the source
     * then stays as it was; vanilla's Nether layout is written out all the same). A multi-noise source built on vanilla's overworld or Nether layout (through a parameter list in
     * the stack) is written out in full; one with its own list of biomes (Terralith's) is filtered. Other kinds of
     * biome source are left alone. The namespaces left out are added to `dropped`.
     */
    static JsonObject filter(JsonObject source, ResourceManager stack, Predicate<String> keep, Set<String> dropped) {
        if (source == null || !source.has("type") || !"minecraft:multi_noise".equals(source.get("type").getAsString())) return null;
        if (source.has("biomes") && source.get("biomes").isJsonArray()) {
            JsonArray all = source.getAsJsonArray("biomes"), kept = new JsonArray();
            for (JsonElement e : all) {
                String ns = namespace(e.getAsJsonObject().get("biome").getAsString());
                if (keep.test(ns)) kept.add(e); else dropped.add(ns);
            }
            if (kept.size() == all.size()) return null;
            JsonObject out = source.deepCopy();
            out.add("biomes", kept);
            return out;
        }
        if (!source.has("preset") || !source.get("preset").isJsonPrimitive()) return null;
        ResourceLocation id = new ResourceLocation(source.get("preset").getAsString());
        JsonElement list = DataStacks.json(stack, new ResourceLocation(id.getNamespace(), "worldgen/multi_noise_biome_source_parameter_list/" + id.getPath() + ".json"));
        String preset = list == null || !list.isJsonObject() || !list.getAsJsonObject().has("preset") ? "" : list.getAsJsonObject().get("preset").getAsString();
        List<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> live = switch (preset) {
            case "minecraft:overworld" -> liveOverworld();
            case "minecraft:nether" -> liveNether();
            default -> null;
        };
        if (live == null) return null;
        JsonArray kept = new JsonArray();
        boolean any = false;
        for (Pair<Climate.ParameterPoint, ResourceKey<Biome>> p : live) {
            String ns = p.getSecond().location().getNamespace();
            if (!keep.test(ns)) { dropped.add(ns); any = true; continue; }
            JsonObject e = new JsonObject();
            e.addProperty("biome", p.getSecond().location().toString());
            e.add("parameters", Climate.ParameterPoint.CODEC.encodeStart(JsonOps.INSTANCE, p.getFirst()).getOrThrow(false, s -> { }));
            kept.add(e);
        }
        // a mod may add its biomes to the Nether's layout only as a world loads, after this (BCLib): written out always, they can't
        if (!any && !"minecraft:nether".equals(preset)) return null;
        JsonObject out = new JsonObject();
        out.addProperty("type", "minecraft:multi_noise");
        out.add("biomes", kept);
        return out;
    }

    private static String namespace(String id) {
        int i = id.indexOf(':');
        return i < 0 ? "minecraft" : id.substring(0, i);
    }

    // ------------------------------------------------------------------ what the overworld uses

    private static final String[] KINDS = { "worldgen/density_function", "worldgen/noise", "worldgen/noise_settings", "worldgen/biome",
            "worldgen/placed_feature", "worldgen/configured_feature", "worldgen/configured_carver", "worldgen/structure",
            "worldgen/structure_set", "worldgen/template_pool", "worldgen/processor_list",
            "worldgen/multi_noise_biome_source_parameter_list", "dimension_type" };
    private static final String[] TAG_KINDS = { "tags/worldgen/biome", "tags/worldgen/structure", "tags/worldgen/placed_feature",
            "tags/worldgen/configured_feature", "tags/worldgen/configured_carver" };
    private static final String POOLS = "worldgen/template_pool/";

    private static Set<ResourceLocation> vanillaFiles;
    private static Set<ResourceLocation> overworldFiles;
    private static Set<ResourceLocation> overworldBiomes;
    private static Set<String> otherPoolFolders;

    /**
     * Whether a vanilla worldgen file matters to the overworld, so the main overworld's undo may put it back. False
     * for what only the Nether and the End use, so blacklisting a mod in the main overworld never changes them. A file
     * vanilla doesn't have (a mod's own, in vanilla's namespace) counts as the overworld's.
     */
    static synchronized boolean overworldUses(ResourceLocation file) {
        String p = file.getPath();
        if (p.startsWith("dimension/")) return p.equals("dimension/overworld.json");
        if (p.startsWith("dimension_type/")) return p.equals("dimension_type/overworld.json") || p.equals("dimension_type/overworld_caves.json");
        ResourceManager vanilla = DataStacks.forMods(Set.of());
        if (overworldFiles == null) walk(vanilla);
        if (!vanillaFiles.contains(file)) return true;
        if (p.startsWith("tags/worldgen/biome/")) {
            Set<ResourceLocation> biomes = tagBiomes(vanilla, new ResourceLocation(file.getNamespace(), p.substring("tags/worldgen/biome/".length(), p.length() - 5)), new HashSet<>());
            return biomes.isEmpty() || biomes.stream().anyMatch(overworldBiomes::contains);
        }
        if (p.startsWith("tags/")) return true;
        if (p.startsWith(POOLS)) return !otherPoolFolders.contains(topFolder(p.substring(POOLS.length())));
        return overworldFiles.contains(file);
    }

    /**
     * Follows vanilla's own references from the overworld: the overworld of each vanilla world preset (its type,
     * terrain settings, density functions, noises), the biomes of vanilla's layout (their features and carvers),
     * every structure that can stand in those biomes, the sets that place them, and the jigsaw pools (all of them but
     * the Nether's own: pieces also name pools from inside their structure files, which this doesn't read).
     */
    private static void walk(ResourceManager vanilla) {
        Set<ResourceLocation> all = new HashSet<>();
        for (String dir : List.of("worldgen", "tags/worldgen", "dimension_type"))
            all.addAll(vanilla.listResources(dir, f -> f.getPath().endsWith(".json")).keySet());
        Set<ResourceLocation> seen = new HashSet<>();
        Set<String> refs = new HashSet<>();
        ArrayDeque<ResourceLocation> todo = new ArrayDeque<>();
        Consumer<String> ref = s -> {
            if (!refs.add(s)) return;
            boolean tag = s.startsWith("#");
            String body = tag ? s.substring(1) : s;
            if (body.indexOf(':') <= 0) return;
            ResourceLocation id = ResourceLocation.tryParse(body);
            if (id == null) return;
            for (String kind : tag ? TAG_KINDS : KINDS) {
                ResourceLocation f = new ResourceLocation(id.getNamespace(), kind + "/" + id.getPath() + ".json");
                if (all.contains(f) && seen.add(f)) todo.add(f);
            }
        };
        for (ResourceLocation f : all) {
            if (!f.getPath().startsWith("worldgen/world_preset/")) continue;
            JsonElement preset = DataStacks.json(vanilla, f);
            if (preset == null || !preset.getAsJsonObject().has("dimensions")) continue;
            JsonElement ow = preset.getAsJsonObject().getAsJsonObject("dimensions").get("minecraft:overworld");
            if (ow != null) strings(ow, ref);
        }
        Set<ResourceLocation> biomes = new HashSet<>();
        for (Pair<Climate.ParameterPoint, ResourceKey<Biome>> p : liveOverworld())
            if ("minecraft".equals(p.getSecond().location().getNamespace())) biomes.add(p.getSecond().location());
        biomes.forEach(b -> ref.accept(b.toString()));
        drain(vanilla, todo, ref);
        Set<String> otherPools = new HashSet<>();
        for (ResourceLocation f : all) {
            if (!f.getPath().startsWith("worldgen/structure/")) continue;
            JsonElement s = DataStacks.json(vanilla, f);
            if (s == null || !s.isJsonObject()) continue;
            String id = f.getNamespace() + ":" + f.getPath().substring("worldgen/structure/".length(), f.getPath().length() - 5);
            if (biomesOf(vanilla, s.getAsJsonObject().get("biomes")).stream().anyMatch(biomes::contains)) ref.accept(id);
            else if (s.getAsJsonObject().has("start_pool")) otherPools.add(topFolder(new ResourceLocation(s.getAsJsonObject().get("start_pool").getAsString()).getPath()));
        }
        drain(vanilla, todo, ref);
        for (ResourceLocation f : all) {
            String p = f.getPath();
            if (p.startsWith("worldgen/structure_set/")) {
                JsonElement s = DataStacks.json(vanilla, f);
                if (s == null || !s.isJsonObject() || !s.getAsJsonObject().has("structures")) continue;
                for (JsonElement e : s.getAsJsonObject().getAsJsonArray("structures")) {
                    ResourceLocation st = new ResourceLocation(e.getAsJsonObject().get("structure").getAsString());
                    if (seen.contains(new ResourceLocation(st.getNamespace(), "worldgen/structure/" + st.getPath() + ".json")) && seen.add(f)) { todo.add(f); break; }
                }
            } else if (p.startsWith(POOLS) && !otherPools.contains(topFolder(p.substring(POOLS.length()))) && seen.add(f)) {
                todo.add(f);
            }
        }
        drain(vanilla, todo, ref);
        vanillaFiles = all;
        overworldFiles = seen;
        overworldBiomes = biomes;
        otherPoolFolders = otherPools;
        DivineWorldgen.LOG.info("divine_worldgen: the vanilla overworld uses {} of vanilla's {} worldgen files ({} biomes; Nether and End jigsaw pools: {})",
                seen.size(), all.size(), biomes.size(), otherPools);
    }

    private static Set<ResourceLocation> netherFiles;

    /**
     * Whether a vanilla worldgen file matters to the Nether and not to the overworld, so the normal Nether's undo may put
     * it back. False for what the overworld uses too (it follows the overworld's own list) and for what only the End uses.
     */
    static synchronized boolean onlyNetherUses(ResourceLocation file) {
        String p = file.getPath();
        if (p.startsWith("dimension/")) return p.equals("dimension/the_nether.json");
        if (p.startsWith("dimension_type/")) return p.equals("dimension_type/the_nether.json");
        if (overworldUses(file)) return false;
        ResourceManager vanilla = DataStacks.forMods(Set.of());
        if (netherFiles == null) netherFiles = walkNether(vanilla);
        if (p.startsWith("tags/worldgen/biome/")) {
            Set<ResourceLocation> biomes = tagBiomes(vanilla, new ResourceLocation(file.getNamespace(), p.substring("tags/worldgen/biome/".length(), p.length() - 5)), new HashSet<>());
            return biomes.stream().anyMatch(b -> netherFiles.contains(new ResourceLocation(b.getNamespace(), "worldgen/biome/" + b.getPath() + ".json")));
        }
        if (p.startsWith(POOLS)) return otherPoolFolders.contains(topFolder(p.substring(POOLS.length())));
        return netherFiles.contains(file);
    }

    /** What vanilla's Nether uses, followed as {@link #walk} does for the overworld: its definition, its biomes, the structures that stand in them and the sets that place those. */
    private static Set<ResourceLocation> walkNether(ResourceManager vanilla) {
        Set<ResourceLocation> seen = new HashSet<>();
        ArrayDeque<ResourceLocation> todo = new ArrayDeque<>();
        Consumer<String> ref = s -> {
            boolean tag = s.startsWith("#");
            ResourceLocation id = ResourceLocation.tryParse(tag ? s.substring(1) : s);
            if (id == null || s.indexOf(':') <= 0) return;
            for (String kind : tag ? TAG_KINDS : KINDS) {
                ResourceLocation f = new ResourceLocation(id.getNamespace(), kind + "/" + id.getPath() + ".json");
                if (vanillaFiles.contains(f) && seen.add(f)) todo.add(f);
            }
        };
        JsonElement preset = DataStacks.json(vanilla, new ResourceLocation("minecraft", "worldgen/world_preset/normal.json"));
        if (preset != null) strings(preset.getAsJsonObject().getAsJsonObject("dimensions").get("minecraft:the_nether"), ref);
        Set<ResourceLocation> biomes = new HashSet<>();
        for (Pair<Climate.ParameterPoint, ResourceKey<Biome>> p : liveNether())
            if ("minecraft".equals(p.getSecond().location().getNamespace())) biomes.add(p.getSecond().location());
        biomes.forEach(b -> ref.accept(b.toString()));
        drain(vanilla, todo, ref);
        for (ResourceLocation f : vanillaFiles) {
            if (!f.getPath().startsWith("worldgen/structure/")) continue;
            JsonElement s = DataStacks.json(vanilla, f);
            if (s != null && s.isJsonObject() && biomesOf(vanilla, s.getAsJsonObject().get("biomes")).stream().anyMatch(biomes::contains) && seen.add(f)) todo.add(f);
        }
        drain(vanilla, todo, ref);
        for (ResourceLocation f : vanillaFiles) {
            if (!f.getPath().startsWith("worldgen/structure_set/")) continue;
            JsonElement s = DataStacks.json(vanilla, f);
            if (s == null || !s.isJsonObject() || !s.getAsJsonObject().has("structures")) continue;
            for (JsonElement e : s.getAsJsonObject().getAsJsonArray("structures")) {
                ResourceLocation st = new ResourceLocation(e.getAsJsonObject().get("structure").getAsString());
                if (seen.contains(new ResourceLocation(st.getNamespace(), "worldgen/structure/" + st.getPath() + ".json"))) { seen.add(f); break; }
            }
        }
        return seen;
    }

    private static void drain(ResourceManager vanilla, ArrayDeque<ResourceLocation> todo, Consumer<String> ref) {
        while (!todo.isEmpty()) {
            JsonElement j = DataStacks.json(vanilla, todo.poll());
            if (j != null) strings(j, ref);
        }
    }

    private static void strings(JsonElement e, Consumer<String> out) {
        if (e == null || e.isJsonNull()) return;
        if (e.isJsonPrimitive()) { if (e.getAsJsonPrimitive().isString()) out.accept(e.getAsString()); return; }
        if (e.isJsonArray()) { for (JsonElement x : e.getAsJsonArray()) strings(x, out); return; }
        for (Map.Entry<String, JsonElement> x : e.getAsJsonObject().entrySet()) strings(x.getValue(), out);
    }

    /** The biomes a structure's "biomes" field names: a biome, a list of them, or a biome tag. */
    private static Set<ResourceLocation> biomesOf(ResourceManager vanilla, JsonElement field) {
        Set<ResourceLocation> out = new HashSet<>();
        if (field == null) return out;
        if (field.isJsonArray()) { for (JsonElement e : field.getAsJsonArray()) out.addAll(biomesOf(vanilla, e)); return out; }
        String s = field.getAsString();
        if (s.startsWith("#")) return tagBiomes(vanilla, new ResourceLocation(s.substring(1)), new HashSet<>());
        out.add(new ResourceLocation(s));
        return out;
    }

    private static Set<ResourceLocation> tagBiomes(ResourceManager vanilla, ResourceLocation tag, Set<ResourceLocation> visiting) {
        Set<ResourceLocation> out = new HashSet<>();
        if (!visiting.add(tag)) return out;
        JsonElement t = DataStacks.json(vanilla, new ResourceLocation(tag.getNamespace(), "tags/worldgen/biome/" + tag.getPath() + ".json"));
        if (t == null || !t.isJsonObject() || !t.getAsJsonObject().has("values")) return out;
        for (JsonElement e : t.getAsJsonObject().getAsJsonArray("values")) {
            String s = e.isJsonObject() ? e.getAsJsonObject().get("id").getAsString() : e.getAsString();
            if (s.startsWith("#")) out.addAll(tagBiomes(vanilla, new ResourceLocation(s.substring(1)), visiting));
            else out.add(new ResourceLocation(s));
        }
        return out;
    }

    private static String topFolder(String path) {
        int i = path.indexOf('/');
        return i < 0 ? path : path.substring(0, i);
    }
}
