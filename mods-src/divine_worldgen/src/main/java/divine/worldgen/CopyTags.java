package divine.worldgen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.VanillaPackResources;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModFileInfo;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where vanilla structures may go, as an overworld copy sees it. Mods change that in several ways: Biome Makeover
 * empties the woodland mansion's biome tag (BWG and Terralith then add their own forests), Towns and Towers rewrites
 * the villages' tags, and Structurify replaces every structure's biome tag with a fixed list at startup. So in a copy,
 * a vanilla structure takes its biomes from vanilla's own definition of it (the mansion: #has_structure/woodland_mansion),
 * each vanilla tag meaning vanilla's own list plus what the copy's allowed mods add to it in their own files
 * ("replace": true starts over). An allowed mod's own structures keep their biomes as loaded.
 * Used where Minecraft decides which structures a world can have, where it places them, and by /locate's prediction.
 */
public final class CopyTags {
    private static final Map<ResourceKey<Level>, Map<Structure, HolderSet<Biome>>> CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Optional<JsonObject>> VANILLA = new ConcurrentHashMap<>();
    private static final ThreadLocal<ResourceKey<Level>> STATE = new ThreadLocal<>();
    private static volatile VanillaPackResources vanilla;

    private CopyTags() { }

    static void newRun() { CACHE.clear(); }

    /** structure state -> the copy it belongs to (recorded when ChunkGenerator.createState makes it) */
    private static final Map<Object, ResourceKey<Level>> STATES = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    public static void rememberState(Object state, ResourceKey<Level> dim) { if (state != null && dim != null) STATES.put(state, dim); }

    public static ResourceKey<Level> stateOf(Object state) { return STATES.get(state); }

    /** The copy whose structure layout is being worked out on this thread (createState, ensureStructuresGenerated). */
    public static void enterState(ResourceKey<Level> dim) { if (dim != null) STATE.set(dim); }

    public static void exitState() { STATE.remove(); }

    public static ResourceKey<Level> stateDimension() { return STATE.get(); }

    /** A structure's biomes as this dimension sees them (unchanged outside copies, and for allowed mods' structures). */
    public static HolderSet<Biome> structureBiomes(ResourceKey<Level> dim, Structure structure) {
        HolderSet<Biome> loaded = structure.biomes();
        if (dim == null || !Copies.isCopy(dim)) return loaded;
        Map<Structure, HolderSet<Biome>> byStructure = CACHE.computeIfAbsent(dim, d -> new ConcurrentHashMap<>());
        HolderSet<Biome> out = byStructure.get(structure);
        if (out == null) {
            out = build(dim, structure, loaded);
            byStructure.putIfAbsent(structure, out);
        }
        return out;
    }

    private static HolderSet<Biome> build(ResourceKey<Level> dim, Structure structure, HolderSet<Biome> loaded) {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return loaded;
        ResourceLocation id = server.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(structure);
        if (id == null || !"minecraft".equals(id.getNamespace())) return loaded;
        Optional<JsonObject> def = vanillaFile("worldgen/structure/" + id.getPath() + ".json");
        if (def.isEmpty() || !def.get().has("biomes")) return loaded;
        Registry<Biome> biomes = server.registryAccess().registryOrThrow(Registries.BIOME);
        Set<String> allowed = Copies.allowedNamespaces(dim);
        Map<ResourceLocation, Set<ResourceLocation>> memo = new ConcurrentHashMap<>();
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        JsonElement b = def.get().get("biomes"); // "#a:tag", "a:biome", or a list of biomes
        List<String> entries = new ArrayList<>();
        if (b.isJsonArray()) b.getAsJsonArray().forEach(e -> entries.add(e.getAsString())); else entries.add(b.getAsString());
        for (String s : entries) {
            if (s.startsWith("#")) ids.addAll(resolve(new ResourceLocation(s.substring(1)), allowed == null ? Set.of() : allowed, biomes, memo, new HashSet<>()));
            else ids.add(new ResourceLocation(s));
        }
        List<Holder<Biome>> holders = new ArrayList<>();
        for (ResourceLocation biome : ids) biomes.getHolder(ResourceKey.create(Registries.BIOME, biome)).ifPresent(holders::add);
        return HolderSet.direct(holders);
    }

    private static Set<ResourceLocation> resolve(ResourceLocation tag, Set<String> allowed, Registry<Biome> biomes,
                                                 Map<ResourceLocation, Set<ResourceLocation>> memo, Set<ResourceLocation> inProgress) {
        Set<ResourceLocation> done = memo.get(tag);
        if (done != null) return done;
        if (!inProgress.add(tag)) return Set.of(); // a cycle: stop
        Set<ResourceLocation> acc = new LinkedHashSet<>();
        if (!"minecraft".equals(tag.getNamespace())) {
            // not one of vanilla's files: take the tag as the game loaded it
            biomes.getTag(TagKey.create(Registries.BIOME, tag)).ifPresent(set -> set.forEach(h -> h.unwrapKey().ifPresent(k -> acc.add(k.location()))));
        } else {
            List<JsonObject> files = new ArrayList<>();
            vanillaTag(tag.getPath()).ifPresent(files::add);
            for (String mod : allowed) modTag(mod, tag).ifPresent(files::add);
            for (JsonObject f : files) {
                if (f.has("replace") && f.get("replace").getAsBoolean()) acc.clear();
                if (!f.has("values")) continue;
                for (JsonElement v : f.getAsJsonArray("values")) {
                    String s = v.isJsonObject() ? v.getAsJsonObject().get("id").getAsString() : v.getAsString();
                    if (s.startsWith("#")) acc.addAll(resolve(new ResourceLocation(s.substring(1)), allowed, biomes, memo, inProgress));
                    else acc.add(new ResourceLocation(s));
                }
            }
        }
        inProgress.remove(tag);
        memo.put(tag, acc);
        return acc;
    }

    private static Optional<JsonObject> vanillaTag(String path) { return vanillaFile("tags/worldgen/biome/" + path + ".json"); }

    /** One of vanilla's own data files (data/minecraft/PATH), as the game jar has it. */
    private static Optional<JsonObject> vanillaFile(String path) {
        return VANILLA.computeIfAbsent(path, p -> {
            try {
                VanillaPackResources v = vanilla;
                if (v == null) vanilla = v = ServerPacksSource.createVanillaPackSource();
                IoSupplier<InputStream> in = v.getResource(PackType.SERVER_DATA, new ResourceLocation("minecraft", p));
                if (in == null) return Optional.empty();
                try (Reader r = new InputStreamReader(in.get(), StandardCharsets.UTF_8)) { return Optional.of(JsonParser.parseReader(r).getAsJsonObject()); }
            } catch (Exception ex) {
                DivineWorldgen.LOG.warn("divine_worldgen: could not read vanilla's {}", p, ex);
                return Optional.empty();
            }
        });
    }

    /** An allowed mod's own file for a vanilla tag, read from its jar (a mod's namespace is its mod id). */
    private static Optional<JsonObject> modTag(String mod, ResourceLocation tag) {
        IModFileInfo info = ModList.get().getModFileById(mod);
        if (info == null) return Optional.empty();
        String[] parts = ("data/" + tag.getNamespace() + "/tags/worldgen/biome/" + tag.getPath() + ".json").split("/");
        Path file = info.getFile().findResource(parts);
        if (!Files.exists(file)) return Optional.empty();
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return Optional.of(JsonParser.parseReader(r).getAsJsonObject());
        } catch (Exception ex) {
            DivineWorldgen.LOG.warn("divine_worldgen: could not read {}'s file for the tag {}", mod, tag, ex);
            return Optional.empty();
        }
    }
}
