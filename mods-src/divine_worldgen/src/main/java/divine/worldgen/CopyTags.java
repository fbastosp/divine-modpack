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
import net.minecraft.server.packs.resources.ResourceManager;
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
 * <p>
 * Threads: asked while structures are tried and searched (world generation threads, the server thread); what is
 * worked out is kept in maps safe for several threads, and the copy a layout is worked out for is the thread's own
 * note, closed by a wrapper (C-06).
 */
public final class CopyTags {
    private static final Map<ResourceKey<Level>, Map<Structure, HolderSet<Biome>>> CACHE = new ConcurrentHashMap<>();
    private static final ThreadLocal<ResourceKey<Level>> STATE = new ThreadLocal<>();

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
        return structureBiomes(dim, structure, structure.biomes());
    }

    /**
     * The same, for a hook around the game's own read of a structure's biomes: {@code loaded} is what that read gave
     * (and what another mod's hook around it made of it), handed back unchanged outside copies.
     */
    public static HolderSet<Biome> structureBiomes(ResourceKey<Level> dim, Structure structure, HolderSet<Biome> loaded) {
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
        ResourceManager stack = Copies.stackOf(dim);
        if (stack == null) return loaded;
        // the structure as the copy's stack defines it (vanilla's, or an allowed mod's version)
        JsonElement def = DataStacks.json(stack, new ResourceLocation("minecraft", "worldgen/structure/" + id.getPath() + ".json"));
        if (def == null || !def.isJsonObject() || !def.getAsJsonObject().has("biomes")) return loaded;
        Registry<Biome> biomes = server.registryAccess().registryOrThrow(Registries.BIOME);
        Map<ResourceLocation, Set<ResourceLocation>> memo = new ConcurrentHashMap<>();
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        JsonElement b = def.getAsJsonObject().get("biomes"); // "#a:tag", "a:biome", or a list of biomes
        List<String> entries = new ArrayList<>();
        if (b.isJsonArray()) b.getAsJsonArray().forEach(e -> entries.add(e.getAsString())); else entries.add(b.getAsString());
        for (String s : entries) {
            if (s.startsWith("#")) ids.addAll(resolve(stack, new ResourceLocation(s.substring(1)), memo, new HashSet<>()));
            else ids.add(new ResourceLocation(s));
        }
        List<Holder<Biome>> holders = new ArrayList<>();
        for (ResourceLocation biome : ids) biomes.getHolder(ResourceKey.create(Registries.BIOME, biome)).ifPresent(holders::add);
        return HolderSet.direct(holders);
    }

    /** A biome tag as the stack defines it: every pack's file for it in order, "replace": true starting over. */
    private static Set<ResourceLocation> resolve(ResourceManager stack, ResourceLocation tag,
                                                 Map<ResourceLocation, Set<ResourceLocation>> memo, Set<ResourceLocation> inProgress) {
        Set<ResourceLocation> done = memo.get(tag);
        if (done != null) return done;
        if (!inProgress.add(tag)) return Set.of(); // a cycle: stop
        Set<ResourceLocation> acc = new LinkedHashSet<>();
        for (JsonElement f : DataStacks.jsonStack(stack, new ResourceLocation(tag.getNamespace(), "tags/worldgen/biome/" + tag.getPath() + ".json"))) {
            if (!f.isJsonObject()) continue;
            JsonObject o = f.getAsJsonObject();
            if (o.has("replace") && o.get("replace").getAsBoolean()) acc.clear();
            if (!o.has("values")) continue;
            for (JsonElement v : o.getAsJsonArray("values")) {
                String s = v.isJsonObject() ? v.getAsJsonObject().get("id").getAsString() : v.getAsString();
                if (s.startsWith("#")) acc.addAll(resolve(stack, new ResourceLocation(s.substring(1)), memo, inProgress));
                else acc.add(new ResourceLocation(s));
            }
        }
        inProgress.remove(tag);
        memo.put(tag, acc);
        return acc;
    }
}
