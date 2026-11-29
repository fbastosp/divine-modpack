package divine.worldgen;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.common.base.Suppliers;
import divine.worldgen.mixin.ChunkGeneratorAccessor;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.VanillaPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Overworld copies (D-022, step 2): plain vanilla overworlds listed in config/divine_worldgen.json under "copies",
 * each with its own seed and the mods allowed to generate there ("allow", a dimension whitelist for the rules).
 * <p>
 * A copy must not inherit what terrain mods did to the overworld: Terralith, for one, overwrites vanilla's own
 * terrain files. So at startup this writes a small datapack holding, in our namespace, vanilla's overworld
 * dimension type and its terrain (noise settings, every density function and noise they use) copied from the
 * pristine vanilla pack inside the game jar, plus one dimension per copy. The files are generated, not shipped:
 * they're Mojang's. A copy has its own dimension type, so TerraBlender adds no biomes to it (it only touches the
 * dimension types in its "overworld_regions" tag). Copies keep vanilla's biome ids, so whitelisted mods find their
 * biomes as usual; a mod that edits vanilla biomes themselves still shows there.
 * <p>
 * Copies are added or removed at restart (dimensions load with the world); their allow lists reload with the rules.
 */
public final class Copies {
    /** {@code portal}: null when the copy has none (then it's reached only by command). */
    public record Copy(String id, List<String> allow, Long seed, Portal portal) {
        public ResourceKey<Level> key() { return Copies.key(id); }
    }

    /**
     * A copy's portal, built like a nether portal: a frame of this block, lit with this item, lightable only in the
     * overworld (the owner's choice, 2026-11-29), tinted this colour (light brown unless set).
     */
    public record Portal(ResourceLocation frame, ResourceLocation igniter, int color) { }

    static final int DEFAULT_PORTAL_COLOR = 0xC4A484; // light brown

    /** The configured copies (as read at startup). */
    public static List<Copy> all() { return List.copyOf(byKey.values()); }

    /** The copies listed in the config file now (for startup work that runs before the server reads the rules). */
    public static List<Copy> fromConfigFile() { return readConfig(); }

    private static final Pattern ID = Pattern.compile("[a-z0-9_]{1,40}");
    private static final String NS = DivineWorldgen.MOD_ID;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile Map<ResourceKey<Level>, Copy> byKey = Map.of();

    private Copies() { }

    public static ResourceKey<Level> key(String id) {
        return ResourceKey.create(Registries.DIMENSION, new ResourceLocation(NS, id));
    }

    public static List<String> ids() { return byKey.values().stream().map(Copy::id).sorted().toList(); }

    public static boolean isCopy(ResourceKey<Level> dim) { return dim != null && byKey.containsKey(dim); }

    /** The namespaces a copy allows (from its allow list; tags don't count), or null for a dimension that isn't a copy. */
    public static Set<String> allowedNamespaces(ResourceKey<Level> dim) {
        Copy c = dim == null ? null : byKey.get(dim);
        if (c == null) return null;
        Set<String> out = new java.util.TreeSet<>();
        for (String a : c.allow()) { String ns = namespaceOf(a); if (!ns.isEmpty()) out.add(ns); }
        return Set.copyOf(out);
    }

    /**
     * The copy a chunk generator belongs to, from its noise settings (each copy has its own, divine_worldgen:vanilla/ID);
     * null for any other generator. Works before the level exists, unlike Dimensions.
     */
    public static ResourceKey<Level> copyOf(ChunkGenerator generator) {
        if (!(generator instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator n)) return null;
        var key = n.generatorSettings().unwrapKey();
        if (key.isEmpty() || !NS.equals(key.get().location().getNamespace()) || !key.get().location().getPath().startsWith("vanilla/")) return null;
        ResourceKey<Level> dim = key(key.get().location().getPath().substring("vanilla/".length()));
        return isCopy(dim) ? dim : null;
    }

    static void set(List<Copy> list) {
        Map<ResourceKey<Level>, Copy> m = new LinkedHashMap<>();
        for (Copy c : list) m.put(c.key(), c);
        byKey = Map.copyOf(m);
    }

    /**
     * The seed a dimension generates with: a copy's own (from config, or derived from the world seed and its id).
     * Fixed for the server's run on first use: a copy's terrain and its decorations must never disagree, even if the
     * config changes while the server runs.
     */
    public static long seedFor(ResourceKey<Level> dim, long worldSeed) {
        Copy c = dim == null ? null : byKey.get(dim);
        if (c == null) return worldSeed;
        return SEEDS.computeIfAbsent(dim, k -> {
            if (c.seed() != null) return c.seed();
            long h = 0xcbf29ce484222325L; // FNV-1a of the id, then SplitMix64: stable across runs and machines
            for (char ch : c.id().toCharArray()) { h ^= ch; h *= 0x100000001b3L; }
            long z = worldSeed ^ h;
            z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
            z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
            return z ^ (z >>> 31);
        });
    }

    private static final Map<ResourceKey<Level>, Long> SEEDS = new java.util.concurrent.ConcurrentHashMap<>();

    /** A new server run (another world, in single player) starts with fresh seeds. */
    static void newRun() { SEEDS.clear(); }

    /** The "copies" list of the config; invalid entries are logged and skipped. */
    static List<Copy> parse(JsonObject root) {
        List<Copy> out = new ArrayList<>();
        if (root == null || !root.has("copies")) return out;
        for (JsonElement e : root.getAsJsonArray("copies")) {
            JsonObject o = e.getAsJsonObject();
            String id = o.has("id") ? o.get("id").getAsString() : "";
            if (!ID.matcher(id).matches() || id.equals("overworld")) { DivineWorldgen.LOG.error("divine_worldgen: copy id '{}' must be 1-40 of a-z, 0-9 and _ (not \"overworld\"); skipped", id); continue; }
            if (out.stream().anyMatch(c -> c.id().equals(id))) { DivineWorldgen.LOG.error("divine_worldgen: copy '{}' listed twice; the second is skipped", id); continue; }
            List<String> allow = new ArrayList<>();
            if (o.has("allow")) for (JsonElement a : o.getAsJsonArray("allow")) allow.add(a.getAsString());
            Long seed = o.has("seed") ? o.get("seed").getAsLong() : null;
            out.add(new Copy(id, List.copyOf(allow), seed, portal(id, o, out)));
        }
        return List.copyOf(out);
    }

    /** The copy's "portal" entry: frame and igniter required, color optional; each copy needs its own frame block. */
    private static Portal portal(String id, JsonObject o, List<Copy> earlier) {
        if (!o.has("portal")) return null;
        JsonObject p = o.getAsJsonObject("portal");
        ResourceLocation frame = p.has("frame") ? ResourceLocation.tryParse(p.get("frame").getAsString()) : null;
        ResourceLocation igniter = p.has("igniter") ? ResourceLocation.tryParse(p.get("igniter").getAsString()) : null;
        if (frame == null || igniter == null) {
            DivineWorldgen.LOG.error("divine_worldgen: copy '{}': a portal needs \"frame\" (a block) and \"igniter\" (an item); no portal", id);
            return null;
        }
        for (Copy c : earlier) {
            if (c.portal() != null && c.portal().frame().equals(frame)) {
                DivineWorldgen.LOG.error("divine_worldgen: copy '{}': frame block {} is already copy '{}''s; each copy needs its own; no portal", id, frame, c.id());
                return null;
            }
        }
        int color = DEFAULT_PORTAL_COLOR;
        if (p.has("color")) {
            String s = p.get("color").getAsString().replace("#", "");
            try { color = Integer.parseInt(s, 16) & 0xFFFFFF; }
            catch (NumberFormatException ex) { DivineWorldgen.LOG.error("divine_worldgen: copy '{}': portal color '{}' isn't a hex colour like #C4A484; using light brown", id, s); }
        }
        return new Portal(frame, igniter, color);
    }

    private static List<Copy> readConfig() {
        Path file = DivineWorldgen.configFile();
        if (!Files.exists(file)) return List.of();
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return parse(JsonParser.parseReader(r).getAsJsonObject());
        } catch (Exception ex) {
            DivineWorldgen.LOG.error("divine_worldgen: could not read the copies from {}", file, ex);
            return List.of();
        }
    }

    // ------------------------------------------------------------------ decorations from pristine vanilla

    /** copy dimension -> its generator, patched at level load */
    private static final Map<ResourceKey<Level>, ChunkGenerator> GENERATORS = new java.util.concurrent.ConcurrentHashMap<>();
    /** copy dimension -> biome -> its features and carvers (vanilla's own, plus the copy's allowed mods) */
    private static volatile Map<ResourceKey<Level>, Map<Holder<Biome>, BiomeGenerationSettings>> settings = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Gives a copy's generator its biomes' features and carvers rebuilt from pristine vanilla plus the copy's allowed
     * mods, so a mod's edits of vanilla's own files (biomes, trees, ...) never reach it. Stage locks still apply at
     * placement, as everywhere; only the allow list shapes these lists, so the feature order stays put.
     */
    static void patchGenerator(ServerLevel level) {
        ResourceKey<Level> dim = level.dimension();
        if (!isCopy(dim)) return;
        ChunkGenerator gen = level.getChunkSource().getGenerator();
        GENERATORS.put(dim, gen);
        Function<Holder<Biome>, BiomeGenerationSettings> getter = h -> {
            Map<Holder<Biome>, BiomeGenerationSettings> byBiome = settings.computeIfAbsent(dim, d -> new java.util.concurrent.ConcurrentHashMap<>());
            BiomeGenerationSettings s = byBiome.get(h);
            if (s == null) {
                s = BiomeRebuild.of(h, excluded(dim), true).generationSettings();
                byBiome.putIfAbsent(h, s);
            }
            return s;
        };
        ChunkGeneratorAccessor acc = (ChunkGeneratorAccessor) gen;
        acc.divine$setGenerationSettingsGetter(getter);
        acc.divine$setFeaturesPerStep(Suppliers.memoize(() ->
                FeatureSorter.buildFeaturesPerStep(List.copyOf(gen.getBiomeSource().possibleBiomes()), h -> getter.apply(h).features(), true)));
    }

    static void forgetGenerator(ServerLevel level) { GENERATORS.remove(level.dimension()); }

    /** After the rules reload: the allow lists may have changed. */
    static void rulesChanged() {
        settings = new java.util.concurrent.ConcurrentHashMap<>();
        EXCLUDED.clear();
        for (Map.Entry<ResourceKey<Level>, ChunkGenerator> e : GENERATORS.entrySet()) {
            ServerLevel level = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer() == null ? null
                    : net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer().getLevel(e.getKey());
            if (level != null) patchGenerator(level);
        }
    }

    private static final Map<ResourceKey<Level>, Set<String>> EXCLUDED = new java.util.concurrent.ConcurrentHashMap<>();

    /** The mods owning biome modifiers that the copy's allow list keeps out. */
    private static Set<String> excluded(ResourceKey<Level> dim) {
        return EXCLUDED.computeIfAbsent(dim, d -> {
            Set<String> out = new java.util.TreeSet<>();
            for (String ns : BiomeRebuild.owners()) if (Rules.dimensionExcludes(d, ns)) out.add(ns);
            return Set.copyOf(out);
        });
    }

    // ------------------------------------------------------------------ the generated datapack

    /** Offers the generated pack to the server's datapack list (always on), rebuilt from the config each time. */
    static RepositorySource packSource() {
        return add -> {
            List<Copy> list = readConfig();
            set(list);
            Path dir = writePack(list);
            if (dir == null) return;
            Pack pack = Pack.readMetaAndCreate("divine_worldgen_copies", Component.literal("Divine Worldgen: overworld copies"), true,
                    id -> new PathPackResources(id, dir, false), PackType.SERVER_DATA, Pack.Position.TOP, PackSource.BUILT_IN);
            if (pack != null) add.accept(pack);
        };
    }

    private static Path writePack(List<Copy> list) {
        Path root = FMLPaths.GAMEDIR.get().resolve(NS).resolve("copies-pack");
        try {
            deleteTree(root);
            if (list.isEmpty()) return null;
            Path data = root.resolve("data").resolve(NS);
            Set<String> terraBlender = terraBlenderBiomeMods();
            List<String> withTerraBlender = new ArrayList<>();
            try (VanillaPackResources vanilla = ServerPacksSource.createVanillaPackSource()) {
                JsonElement type = read(vanilla, "dimension_type/overworld.json");
                Terrain t = new Terrain(vanilla);
                JsonElement settings = t.rename(read(vanilla, "worldgen/noise_settings/overworld.json"), null);
                for (Map.Entry<String, JsonElement> e : t.densityFunctions.entrySet())
                    write(data.resolve("worldgen/density_function/vanilla/" + e.getKey() + ".json"), e.getValue());
                for (Map.Entry<String, JsonElement> e : t.noises.entrySet())
                    write(data.resolve("worldgen/noise/vanilla/" + e.getKey() + ".json"), e.getValue());
                JsonObject params = new JsonObject();
                params.addProperty("preset", "minecraft:overworld"); // vanilla's built-in biome layout, by name
                // each copy gets its own type, settings and biome layout: TerraBlender edits those objects in place,
                // so a copy that allows a TerraBlender biome mod must not share them with the others
                for (Copy c : list) {
                    write(data.resolve("dimension_type/" + c.id() + ".json"), type);
                    write(data.resolve("worldgen/noise_settings/vanilla/" + c.id() + ".json"), settings);
                    write(data.resolve("worldgen/multi_noise_biome_source_parameter_list/vanilla/" + c.id() + ".json"), params);
                    write(data.resolve("dimension/" + c.id() + ".json"), dimension(c.id()));
                    if (c.allow().stream().map(Copies::namespaceOf).anyMatch(terraBlender::contains)) withTerraBlender.add(NS + ":" + c.id());
                }
                DivineWorldgen.LOG.info("divine_worldgen: {} overworld cop{} ({}); vanilla terrain frozen: {} density functions, {} noises",
                        list.size(), list.size() == 1 ? "y" : "ies", list.stream().map(Copy::id).toList(), t.densityFunctions.size(), t.noises.size());
            }
            if (!withTerraBlender.isEmpty()) {
                // TerraBlender adds its mods' biomes to the dimension types in this tag (minecraft:overworld by default)
                JsonObject tag = new JsonObject();
                tag.addProperty("replace", false);
                JsonArray values = new JsonArray();
                withTerraBlender.forEach(values::add);
                tag.add("values", values);
                write(root.resolve("data/terrablender/tags/dimension_type/overworld_regions.json"), tag);
                DivineWorldgen.LOG.info("divine_worldgen: TerraBlender biome mods {}; their biomes go to the copies {}", terraBlender, withTerraBlender);
            }
            JsonObject meta = new JsonObject(), pack = new JsonObject();
            pack.addProperty("pack_format", 15);
            pack.addProperty("description", "Divine Worldgen: overworld copies (generated from config/divine_worldgen.json)");
            meta.add("pack", pack);
            write(root.resolve("pack.mcmeta"), meta);
            return root;
        } catch (Exception ex) {
            DivineWorldgen.LOG.error("divine_worldgen: could not build the overworld copies' datapack; no copies this run", ex);
            return null;
        }
    }

    private static JsonObject dimension(String id) {
        JsonObject biomes = new JsonObject();
        biomes.addProperty("type", "minecraft:multi_noise");
        biomes.addProperty("preset", NS + ":vanilla/" + id);
        JsonObject gen = new JsonObject();
        gen.addProperty("type", "minecraft:noise");
        gen.add("biome_source", biomes);
        gen.addProperty("settings", NS + ":vanilla/" + id);
        JsonObject dim = new JsonObject();
        dim.addProperty("type", NS + ":" + id);
        dim.add("generator", gen);
        return dim;
    }

    /** "biomeswevegone" from "biomeswevegone", "biomeswevegone:*" or "biomeswevegone:some_id"; "" for a tag. */
    private static String namespaceOf(String match) {
        if (match.startsWith("#")) return "";
        int i = match.indexOf(':');
        return i < 0 ? match : match.substring(0, i);
    }

    /**
     * The mods that add overworld biomes through TerraBlender (BWG, for one), read from TerraBlender itself when it's
     * installed. Reflection keeps TerraBlender optional for this mod.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Set<String> terraBlenderBiomeMods() {
        try {
            Class<?> regions = Class.forName("terrablender.api.Regions");
            Class<? extends Enum> regionType = (Class<? extends Enum>) Class.forName("terrablender.api.RegionType");
            Object overworld = Enum.valueOf(regionType, "OVERWORLD");
            Set<String> out = new java.util.TreeSet<>();
            for (Object region : (Iterable<?>) regions.getMethod("get", regionType).invoke(null, overworld)) {
                ResourceLocation name = (ResourceLocation) region.getClass().getMethod("getName").invoke(region);
                if (!"minecraft".equals(name.getNamespace())) out.add(name.getNamespace()); // not TerraBlender's vanilla region
            }
            return Set.copyOf(out);
        } catch (ClassNotFoundException absent) {
            return Set.of();
        } catch (ReflectiveOperationException | RuntimeException ex) {
            DivineWorldgen.LOG.warn("divine_worldgen: could not ask TerraBlender for its biome mods; copies get none of their biomes", ex);
            return Set.of();
        }
    }

    /**
     * Copies vanilla's terrain into our namespace: every string naming a vanilla density function or noise becomes
     * "divine_worldgen:vanilla/PATH", and that file is copied too (once, following its own references). Other
     * strings (block names, biome ids, type ids) are left alone: they name no such file.
     */
    private static final class Terrain {
        final VanillaPackResources vanilla;
        final Map<String, JsonElement> densityFunctions = new LinkedHashMap<>(), noises = new LinkedHashMap<>();

        Terrain(VanillaPackResources vanilla) { this.vanilla = vanilla; }

        JsonElement rename(JsonElement e, String key) throws IOException {
            if (e.isJsonObject()) {
                JsonObject o = new JsonObject();
                for (Map.Entry<String, JsonElement> en : e.getAsJsonObject().entrySet()) o.add(en.getKey(), rename(en.getValue(), en.getKey()));
                return o;
            }
            if (e.isJsonArray()) {
                JsonArray a = new JsonArray();
                for (JsonElement x : e.getAsJsonArray()) a.add(rename(x, key));
                return a;
            }
            if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() && !"type".equals(key)) {
                ResourceLocation rl = ResourceLocation.tryParse(e.getAsString());
                if (rl != null && "minecraft".equals(rl.getNamespace())) {
                    boolean df = copy("worldgen/density_function/", rl.getPath(), densityFunctions);
                    boolean nz = copy("worldgen/noise/", rl.getPath(), noises);
                    if (df || nz) return new JsonPrimitive(NS + ":vanilla/" + rl.getPath());
                }
            }
            return e;
        }

        private boolean copy(String dir, String path, Map<String, JsonElement> into) throws IOException {
            if (into.containsKey(path)) return true;
            JsonElement src = readOrNull(vanilla, dir + path + ".json");
            if (src == null) return false;
            into.put(path, JsonNull.INSTANCE); // claimed first, so a reference cycle can't loop
            into.put(path, rename(src, null));
            return true;
        }
    }

    private static JsonElement read(VanillaPackResources vanilla, String path) throws IOException {
        JsonElement e = readOrNull(vanilla, path);
        if (e == null) throw new IOException("vanilla data has no " + path);
        return e;
    }

    private static JsonElement readOrNull(VanillaPackResources vanilla, String path) throws IOException {
        IoSupplier<InputStream> in = vanilla.getResource(PackType.SERVER_DATA, new ResourceLocation("minecraft", path));
        if (in == null) return null;
        try (Reader r = new InputStreamReader(in.get(), StandardCharsets.UTF_8)) { return JsonParser.parseReader(r); }
    }

    private static void write(Path file, JsonElement json) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, GSON.toJson(json), StandardCharsets.UTF_8);
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (Stream<Path> s = Files.walk(root)) {
            for (Path p : s.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
        }
    }
}
