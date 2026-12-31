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
import net.minecraft.server.packs.resources.ResourceManager;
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
 * Copies of the overworld (D-022, step 2) and of the Nether ("of", D-112): plain vanilla ones, listed in config/divine_worldgen.json under "copies",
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
 * Copies are added or removed at restart (dimensions load with the world); their allow lists reload with the rules, and
 * so does what they have of the overworld beyond its land (AsOverworld).
 */
public final class Copies {
    /** {@code of}: the dimension it is a copy of, the overworld or the Nether; {@code portal}: null when the copy has none (then it's reached only by command); {@code asOverworld}: what it has of the overworld beyond its land, {@code asNether}: of the Nether; each empty for a copy of the other. */
    public record Copy(String id, ResourceKey<Level> of, List<String> allow, Long seed, Portal portal, Set<AsOverworld.Part> asOverworld, Set<AsNether.Part> asNether) {
        public ResourceKey<Level> key() { return Copies.key(id); }

        /** Whether it is a copy of the overworld (what only the overworld has is then its too). */
        public boolean ofOverworld() { return of == Level.OVERWORLD; }
    }

    /**
     * A copy's portal, built like a nether portal: a frame of this block, lit with this item, lightable only in the
     * overworld (the owner's choice, 2026-11-29), tinted this colour (light brown unless set).
     */
    public record Portal(ResourceLocation frame, ResourceLocation igniter, int color) { }

    static final int DEFAULT_PORTAL_COLOR = 0xC4A484; // light brown

    /**
     * What a folder for another mod adds to the copies' datapack (a biome library's own data: which dimensions its
     * biome regions or slices go to). Each folder adds itself when its mod is installed (D-050), and the copies' setup
     * goes through the list; this class names no mod.
     */
    @FunctionalInterface
    public interface DataHelper {
        /** `copyMods`: each copy's id with the mods its data comes from; `mainOut`: the mods the main overworld leaves out. */
        void write(Path root, List<Copy> copies, Map<String, Set<String>> copyMods, Set<String> mainOut) throws IOException;
    }

    private static final List<DataHelper> HELPERS = new java.util.concurrent.CopyOnWriteArrayList<>();

    public static void addDataHelper(DataHelper helper) { HELPERS.add(helper); }

    /** What a folder for a biome library does when a copy's mods lay their biomes out on a map of the library's own: gives the copy that map. */
    public interface MapHelper {
        /** The copies' data is about to be written anew: what was kept of the last time goes. */
        default void begin() { }

        /** The copy's generator with the library's map in it, or null to leave it as it is; `mods`: the mods its data comes from. */
        JsonObject map(Copy copy, Set<String> mods, JsonObject generator);
    }

    private static final List<MapHelper> MAPS = new java.util.concurrent.CopyOnWriteArrayList<>();

    public static void addMapHelper(MapHelper helper) { MAPS.add(helper); }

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

    /** The dimension this copy is a copy of; null for a dimension that is no copy. Any thread. */
    public static ResourceKey<Level> originalOf(ResourceKey<Level> dim) {
        Copy c = dim == null ? null : byKey.get(dim);
        return c == null ? null : c.of();
    }

    /** Whether this dimension is a copy of the Nether with this part of it on. Any thread. */
    public static boolean hasOfNether(ResourceKey<Level> dim, AsNether.Part part) {
        Copy c = dim == null ? null : byKey.get(dim);
        return c != null && c.asNether().contains(part);
    }

    /** Whether this dimension id ("divine_worldgen:plain") is one of the copies, for code that has the id as text. Any thread. */
    public static boolean isCopyName(String dim) {
        if (dim == null || !dim.startsWith(NS + ":")) return false;
        for (ResourceKey<Level> k : byKey.keySet()) if (k.location().toString().equals(dim)) return true;
        return false;
    }

    /** For Blueprint, which seeds a dimension by its id: the copy whose id has this hash, or null. */
    public static ResourceKey<Level> copyWithIdHash(long hash) {
        for (ResourceKey<Level> k : byKey.keySet()) if (k.location().hashCode() == hash) return k;
        return null;
    }

    /** The namespaces a copy allows (from its allow list; tags don't count), or null for a dimension that isn't a copy. */
    public static Set<String> allowedNamespaces(ResourceKey<Level> dim) {
        Copy c = dim == null ? null : byKey.get(dim);
        if (c == null) return null;
        Set<String> out = new java.util.TreeSet<>();
        for (String a : c.allow()) { String ns = namespaceOf(a); if (!ns.isEmpty()) out.add(ns); }
        try { for (String dep : DataStacks.withDependencies(out)) if (!"forge".equals(dep)) out.add(dep); } // what they require is allowed too (D-029)
        catch (RuntimeException ex) { DivineWorldgen.LOG.warn("divine_worldgen: could not work out what the allowed mods require", ex); }
        return Set.copyOf(out);
    }

    /**
     * The copy a chunk generator belongs to, from its noise settings (each copy has its own, divine_worldgen:ID/settings);
     * null for any other generator. Works before the level exists, unlike Dimensions.
     */
    public static ResourceKey<Level> copyOf(ChunkGenerator generator) {
        if (!(generator instanceof net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator n)) return null;
        var key = n.generatorSettings().unwrapKey();
        if (key.isEmpty() || !NS.equals(key.get().location().getNamespace()) || !key.get().location().getPath().endsWith("/settings")) return null;
        String path = key.get().location().getPath();
        ResourceKey<Level> dim = key(path.substring(0, path.length() - "/settings".length()));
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
            String original = original(id, o);
            if (original == null) continue;
            ResourceKey<Level> of = original.equals(Level.NETHER.location().toString()) ? Level.NETHER : Level.OVERWORLD;
            List<String> allow = new ArrayList<>();
            if (o.has("allow")) for (JsonElement a : o.getAsJsonArray("allow")) allow.add(a.getAsString());
            Long seed = o.has("seed") ? o.get("seed").getAsLong() : null;
            out.add(new Copy(id, of, List.copyOf(allow), seed, portal(id, o, out), of == Level.OVERWORLD ? AsOverworld.parse(id, o) : Set.of(), of == Level.NETHER ? AsNether.parse(id, o) : Set.of()));
        }
        return List.copyOf(out);
    }

    /** What a copy can be a copy of, by id; the first unless its "of" says otherwise. */
    private static final List<String> ORIGINALS = List.of("minecraft:overworld", "minecraft:the_nether");

    /** The copy's "of" entry, or null (said in the log) for anything it can't be a copy of. Pure (unit tested: a dimension's key can't be made there). */
    static String original(String id, JsonObject o) {
        if (!o.has("of")) return ORIGINALS.get(0);
        String of = o.get("of").isJsonPrimitive() ? o.get("of").getAsString() : o.get("of").toString();
        if (ORIGINALS.contains(of)) return of;
        DivineWorldgen.LOG.error("divine_worldgen: copy '{}': \"of\" is one of {}, not {}; skipped", id, ORIGINALS, of);
        return null;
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

    // ------------------------------------------------------------------ decorations without the mods kept out

    /** dimension -> its generator, noted at level load */
    private static final Map<ResourceKey<Level>, ChunkGenerator> GENERATORS = new java.util.concurrent.ConcurrentHashMap<>();
    /** the dimensions whose generator reads its biomes' decorations through here */
    private static final Set<ResourceKey<Level>> PATCHED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * Gives a generator its biomes' features and carvers as Forge would have built them without the mods the rules
     * keep out of the dimension now (left out, or wholly locked behind a stage): what those mods add is gone and what
     * they remove from vanilla is back (Caverns & Chasms takes vanilla's gold and dirt ores out to put its own in),
     * and every feature keeps the place in the order it has in a world without them, so vanilla's ores and stone
     * land where they would there (D-030). A copy also starts from pristine vanilla plus its allowed mods, so a
     * mod's edits of vanilla's own files (biomes, trees, ...) never reach it. Redone when the rules or stages change;
     * land generated after an unlock has the mod's decorations and order.
     */
    static void patchGenerator(ServerLevel level) {
        ResourceKey<Level> dim = level.dimension();
        ChunkGenerator gen = level.getChunkSource().getGenerator();
        GENERATORS.put(dim, gen);
        boolean copy = isCopy(dim);
        Set<String> skip = keptOutOwners(dim);
        Set<String> inCode = dim == Level.NETHER ? keptOutInCode(gen) : Set.of();
        if (!copy && skip.isEmpty() && inCode.isEmpty() && !PATCHED.contains(dim)) return; // nothing to change, and nothing changed before
        PATCHED.add(dim);
        Map<Holder<Biome>, BiomeGenerationSettings> byBiome = new java.util.concurrent.ConcurrentHashMap<>();
        Function<Holder<Biome>, BiomeGenerationSettings> getter = h -> {
            BiomeGenerationSettings s = byBiome.get(h);
            if (s == null) {
                s = BiomeRebuild.of(h, skip, copy, copy ? Shadows.of(dim) : null, codeAdditionsOf(dim), inCode).generationSettings();
                byBiome.putIfAbsent(h, s);
            }
            return s;
        };
        ChunkGeneratorAccessor acc = (ChunkGeneratorAccessor) gen;
        acc.divine$setGenerationSettingsGetter(getter);
        acc.divine$setFeaturesPerStep(Suppliers.memoize(() ->
                FeatureSorter.buildFeaturesPerStep(List.copyOf(gen.getBiomeSource().possibleBiomes()), h -> getter.apply(h).features(), true)));
    }

    /**
     * The mods with a feature in one of the normal Nether's biomes that are kept out of it now as a whole: by its list, or by
     * a stage. BetterNether puts its ores in vanilla's biomes in code, where they have no name of their own once they run, so
     * they can't be refused one by one: they leave the biomes' lists here, before anything is picked (D-033, D-112).
     */
    private static Set<String> keptOutInCode(ChunkGenerator gen) {
        Set<String> out = new java.util.TreeSet<>(), seen = new java.util.HashSet<>(Set.of("minecraft"));
        if (!Rules.active()) return Set.of();
        for (Holder<Biome> b : gen.getBiomeSource().possibleBiomes())
            for (var step : b.value().getGenerationSettings().features())
                for (var h : step) {
                    String ns = h.unwrapKey().map(k -> k.location().getNamespace()).orElse("minecraft");
                    if (seen.add(ns) && Rules.blocked(Rules.Kind.FEATURE, Level.NETHER, new ResourceLocation(ns, "divine_whole_mod_probe"), List::of, false)) out.add(ns);
                }
        return Set.copyOf(out);
    }

    /**
     * The mods whose additions to other biomes made in code, not in a file or a biome modifier, a copy takes from the biomes
     * as they are in the game (BiomeRebuild): what a copy of the Nether allows. Empty elsewhere: the overworld's copies are
     * left as they always were (D-112).
     */
    static Set<String> codeAdditionsOf(ResourceKey<Level> dim) { return originalOf(dim) == Level.NETHER ? allowedNamespaces(dim) : Set.of(); }

    static void forgetGenerator(ServerLevel level) { GENERATORS.remove(level.dimension()); PATCHED.remove(level.dimension()); }

    /** After the rules reload or a stage changes: the mods kept out of each dimension may have changed. */
    static void rulesChanged() {
        net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        for (ResourceKey<Level> dim : List.copyOf(GENERATORS.keySet())) {
            ServerLevel level = server.getLevel(dim);
            if (level != null) patchGenerator(level);
        }
    }

    /** The mods owning biome modifiers that the rules keep out of this dimension as a whole now: by its allow or leave-out list, or a stage lock. */
    private static Set<String> keptOutOwners(ResourceKey<Level> dim) {
        Set<String> out = new java.util.TreeSet<>();
        if (Rules.active())
            for (String ns : BiomeRebuild.owners())
                if (Rules.blocked(Rules.Kind.FEATURE, dim, new ResourceLocation(ns, "divine_whole_mod_probe"), List::of, false)) out.add(ns);
        return Set.copyOf(out);
    }

    // ------------------------------------------------------------------ the generated datapack

    /** Offers the generated pack to the server's datapack list (always on), rebuilt from the config each time. */
    static RepositorySource packSource() {
        return add -> {
            List<Copy> list = readConfig();
            set(list);
            netherOut = Set.copyOf(leftOutOf("minecraft:the_nether"));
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
            Set<String> mainOut = mainOverworldBlacklist();
            if (list.isEmpty() && mainOut.isEmpty() && netherOut.isEmpty()) return null;
            if (!mainOut.isEmpty()) undoIn(root, mainOut, "overworld", Layouts::overworldUses);
            if (!netherOut.isEmpty()) undoIn(root, netherOut, "the_nether", Layouts::onlyNetherUses);
            Path data = root.resolve("data").resolve(NS);
            Map<String, Set<String>> copyMods = new LinkedHashMap<>();
            for (MapHelper h : MAPS) h.begin();
            for (Copy c : list) try {
                copyMods.put(c.id(), DataStacks.withDependencies(modsOf(c)));
                // the copy's data: vanilla plus its allowed mods. Its overworld (terrain, dimension type, biome layout)
                // is read from there and copied under the copy's own name, so copies never share terrain objects and
                // a mod the copy doesn't allow can't shape it, even where it rewrote vanilla's own files
                Set<String> mods = modsOf(c);
                ResourceManager stack = DataStacks.forMods(mods);
                Terrain t = new Terrain(stack, c.id() + "/");
                writeDimension(data, c, stack, t);
                for (Map.Entry<ResourceLocation, JsonElement> e : t.densityFunctions.entrySet())
                    write(data.resolve("worldgen/density_function/" + t.path(e.getKey()) + ".json"), e.getValue());
                for (Map.Entry<ResourceLocation, JsonElement> e : t.noises.entrySet())
                    write(data.resolve("worldgen/noise/" + t.path(e.getKey()) + ".json"), e.getValue());
                DivineWorldgen.LOG.info("divine_worldgen: copy '{}' from {}: {} density functions, {} noises; terrain files from {}",
                        c.id(), DataStacks.describe(mods), t.densityFunctions.size(), t.noises.size(), t.sources.isEmpty() ? "vanilla only" : t.sources);
            } catch (IOException | RuntimeException ex) { // one that can't be made never takes the others down (C-31): it isn't in this world, and what was written of it goes
                DivineWorldgen.LOG.error("divine_worldgen: copy '{}' could not be made from the data of {}; it is left out of this run, the others stay", c.id(), c.allow(), ex);
                Files.deleteIfExists(data.resolve("dimension/" + c.id() + ".json"));
                deleteTree(data.resolve("worldgen/noise_settings/" + c.id()));
                deleteTree(data.resolve("worldgen/multi_noise_biome_source_parameter_list/" + c.id()));
            }
            DivineWorldgen.LOG.info("divine_worldgen: {} cop{} ({})", list.size(), list.size() == 1 ? "y" : "ies", list.stream().map(Copy::id).toList());
            // the biome libraries' own data (which dimensions their regions or slices go to): written by their folders
            for (DataHelper h : HELPERS) h.write(root, list, copyMods, mainOut);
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

    /** The mods the normal Nether leaves out as a whole, as read when the data was last put together (a restart changes them, as copies). */
    private static volatile Set<String> netherOut = Set.of();

    /** The mods the normal Nether leaves out as a whole. Any thread. */
    public static Set<String> netherLeavesOut() { return netherOut; }

    /**
     * The loaded mods the main overworld's blacklist names as a whole ("dimensions": {"minecraft:overworld": {"mode":
     * "blacklist", "match": [...]}}): their worldgen data is undone there (undoIn).
     */
    public static Set<String> mainOverworldBlacklist() { return leftOutOf("minecraft:overworld"); }

    /** The same for one of the game's own dimensions, by its id: the overworld or the Nether. */
    private static Set<String> leftOutOf(String dimension) {
        Set<String> out = new java.util.TreeSet<>();
        Path file = DivineWorldgen.configFile();
        if (!Files.exists(file)) return out;
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
            if (!root.has("dimensions")) return out;
            JsonObject dims = root.getAsJsonObject("dimensions");
            if (!dims.has(dimension)) return out;
            JsonObject ow = dims.getAsJsonObject(dimension);
            boolean white = ow.has("mode") && ow.get("mode").getAsString().equalsIgnoreCase("whitelist");
            if (white || !ow.has("match")) return out; // a whitelisted main overworld isn't supported for worldgen data yet
            for (JsonElement m : ow.getAsJsonArray("match")) {
                String s = m.getAsString();
                if (s.startsWith("#")) continue;
                String ns = namespaceOf(s);
                boolean whole = !s.contains(":") || s.endsWith(":*");
                if (whole && net.minecraftforge.fml.ModList.get().isLoaded(ns)) out.add(ns);
            }
        } catch (Exception ex) {
            DivineWorldgen.LOG.error("divine_worldgen: could not read the blacklist of {} from {}", dimension, file, ex);
        }
        return out;
    }

    /**
     * The main overworld, or the normal Nether, without some worldgen mods (`uses`: which vanilla files are that dimension's): every vanilla worldgen file they rewrote (terrain, dimension type,
     * the overworld itself, vanilla biomes and features, vanilla tags) goes back to what the other mods and vanilla
     * make of it, written into our pack, which sits above all others. Copies keep their own renamed terrain, so they
     * aren't touched; the mods' own content stays installed and is kept out of the main overworld by the rules.
     */
    private static void undoIn(Path root, Set<String> out, String name, java.util.function.Predicate<ResourceLocation> uses) throws IOException {
        String file = "dimension/" + name + ".json", dimension = "minecraft:" + name;
        ResourceManager rest = DataStacks.forAllExcept(out);
        Set<ResourceLocation> files = new java.util.TreeSet<>();
        for (String mod : out)
            for (net.minecraft.server.packs.PackResources pack : DataStacks.packsOf(mod))
                for (String dir : List.of("worldgen", "dimension", "dimension_type", "tags/worldgen"))
                    pack.listResources(PackType.SERVER_DATA, "minecraft", dir, (id, in) -> { if (id.getPath().endsWith(".json")) files.add(id); });
        int written = 0, otherDims = 0;
        JsonElement overworldDef = null;
        for (ResourceLocation id : files) {
            // what only the Nether and the End use stays as it is: this blacklist is the main overworld's
            if (!uses.test(id)) { otherDims++; continue; }
            JsonElement replacement;
            if (id.getPath().startsWith("tags/")) {
                // tags merge: rebuild the tag from the other packs (with Forge's "remove" lists) and replace whatever
                // is below us. What the left-out mods list of their own (their biomes, their tags) stays listed: it
                // never occurs in the main overworld, and copies that allow those mods still find it in the tag.
                JsonArray values = new JsonArray();
                JsonArray removes = new JsonArray();
                for (JsonElement v : DataStacks.jsonStack(rest, id)) {
                    JsonObject o = v.getAsJsonObject();
                    if (o.has("replace") && o.get("replace").getAsBoolean()) { values = new JsonArray(); removes = new JsonArray(); }
                    if (o.has("values")) for (JsonElement e : o.getAsJsonArray("values")) values.add(e);
                    if (o.has("remove")) for (JsonElement e : o.getAsJsonArray("remove")) removes.add(e);
                }
                for (String mod : out)
                    for (net.minecraft.server.packs.PackResources pack : DataStacks.packsOf(mod)) {
                        JsonElement theirs = DataStacks.json(pack, id);
                        if (theirs == null || !theirs.isJsonObject() || !theirs.getAsJsonObject().has("values")) continue;
                        for (JsonElement e : theirs.getAsJsonObject().getAsJsonArray("values"))
                            if (out.contains(tagEntryNamespace(e)) && !values.contains(e)) values.add(e);
                    }
                JsonObject tag = new JsonObject();
                tag.addProperty("replace", true);
                tag.add("values", values);
                if (!removes.isEmpty()) tag.add("remove", removes);
                replacement = tag;
            } else if (id.getPath().equals(file) && DataStacks.json(rest, id) == null) {
                // vanilla defines the overworld in its world preset, not as a file
                JsonElement preset = DataStacks.json(rest, new ResourceLocation("minecraft", "worldgen/world_preset/normal.json"));
                replacement = preset == null ? null : preset.getAsJsonObject().getAsJsonObject("dimensions").get(dimension);
            } else {
                replacement = DataStacks.json(rest, id); // null: only those mods have it, and nothing vanilla uses it
            }
            if (replacement == null) continue;
            if (id.getPath().equals(file)) overworldDef = replacement;
            write(root.resolve("data/minecraft").resolve(id.getPath()), replacement);
            written++;
        }
        DivineWorldgen.LOG.info("divine_worldgen: {} without {}: {} of their {} vanilla worldgen files put back ({} are other dimensions' too, left alone)",
                dimension, out, written, files.size(), otherDims);
        // biomes these mods add to vanilla's layout in code (Galosphere's caves): the overworld's layout is written out
        // without them. That overworld follows the normal world preset (as a mod that redefines the overworld does).
        JsonElement def = overworldDef != null ? overworldDef : DataStacks.json(rest, new ResourceLocation("minecraft", file));
        if (def == null) {
            JsonElement preset = DataStacks.json(rest, new ResourceLocation("minecraft", "worldgen/world_preset/normal.json"));
            def = preset == null ? null : preset.getAsJsonObject().getAsJsonObject("dimensions").get(dimension);
        }
        JsonObject gen = def != null && def.isJsonObject() && def.getAsJsonObject().has("generator") ? def.getAsJsonObject().getAsJsonObject("generator") : null;
        JsonElement source = gen == null ? null : gen.get("biome_source");
        Set<String> dropped = new java.util.TreeSet<>();
        JsonObject filtered = source != null && source.isJsonObject() ? Layouts.filter(source.getAsJsonObject(), rest, ns -> !out.contains(ns), dropped) : null;
        if (filtered != null) {
            JsonObject copy = def.getAsJsonObject().deepCopy();
            copy.getAsJsonObject("generator").add("biome_source", filtered);
            write(root.resolve("data/minecraft").resolve(file), copy);
            DivineWorldgen.LOG.info("divine_worldgen: {}: the biomes {} add to vanilla's layout in code are left out", dimension, dropped);
        }
    }

    /** A copy's renamed terrain file (divine_worldgen:COPY/NS/PATH) back to its original id (NS:PATH); any other id as it is. */
    public static ResourceLocation originalId(ResourceLocation id) {
        if (!NS.equals(id.getNamespace())) return id;
        String[] p = id.getPath().split("/", 3);
        if (p.length < 3 || !ResourceLocation.isValidNamespace(p[1])) return id;
        return new ResourceLocation(p[1], p[2]);
    }

    /** The mods a copy's data comes from: the namespaces in its allow list (DataStacks adds what they depend on). */
    static Set<String> modsOf(Copy c) {
        Set<String> out = new java.util.TreeSet<>();
        for (String a : c.allow()) { String ns = namespaceOf(a); if (!ns.isEmpty()) out.add(ns); }
        return out;
    }

    /** A copy's data stack (vanilla plus its allowed mods), or null for a dimension that isn't a copy. */
    public static ResourceManager stackOf(ResourceKey<Level> dim) {
        Copy c = dim == null ? null : byKey.get(dim);
        return c == null ? null : DataStacks.forMods(modsOf(c));
    }

    /**
     * Writes the copy's dimension, built from the one it copies as its stack defines it: a mod's own version if one
     * redefines it (Terralith does, with its biome layout), else vanilla's from the normal world preset. The terrain
     * settings, dimension type and biome layout are copied under the copy's own name.
     */
    private static void writeDimension(Path data, Copy c, ResourceManager stack, Terrain t) throws IOException {
        ResourceLocation original = c.of().location(), originalFile = new ResourceLocation(original.getNamespace(), "dimension/" + original.getPath() + ".json");
        JsonElement own = DataStacks.json(stack, originalFile);
        JsonObject def;
        if (own != null) {
            def = own.getAsJsonObject();
            t.note(stack, originalFile);
        } else {
            JsonElement preset = DataStacks.json(stack, new ResourceLocation("minecraft", "worldgen/world_preset/normal.json"));
            if (preset == null) throw new IOException("no definition of " + original + " in the stack");
            def = preset.getAsJsonObject().getAsJsonObject("dimensions").getAsJsonObject(original.toString());
        }
        ResourceLocation typeId = new ResourceLocation(def.get("type").getAsString());
        ResourceLocation typeFile = new ResourceLocation(typeId.getNamespace(), "dimension_type/" + typeId.getPath() + ".json");
        JsonElement type = DataStacks.json(stack, typeFile);
        if (type == null) throw new IOException("no dimension type " + typeId);
        t.note(stack, typeFile);
        write(data.resolve("dimension_type/" + c.id() + ".json"), c.of() == Level.NETHER ? AsNether.type(type.getAsJsonObject(), c.asNether()) : type);
        JsonObject gen = def.getAsJsonObject("generator").deepCopy();
        JsonElement settings = gen.get("settings");
        if (settings.isJsonPrimitive()) {
            ResourceLocation id = new ResourceLocation(settings.getAsString());
            ResourceLocation file = new ResourceLocation(id.getNamespace(), "worldgen/noise_settings/" + id.getPath() + ".json");
            JsonElement s = DataStacks.json(stack, file);
            if (s == null) throw new IOException("no noise settings " + id);
            t.note(stack, file);
            settings = s;
        }
        t.legacy = settings.isJsonObject() && settings.getAsJsonObject().has("legacy_random_source") && settings.getAsJsonObject().get("legacy_random_source").getAsBoolean();
        write(data.resolve("worldgen/noise_settings/" + c.id() + "/settings.json"), t.rename(settings, null));
        gen.addProperty("settings", NS + ":" + c.id() + "/settings");
        for (MapHelper h : MAPS) {
            JsonObject mapped = h.map(c, DataStacks.withDependencies(modsOf(c)), gen);
            if (mapped != null) gen = mapped;
        }
        JsonObject biomes = gen.has("biome_source") && gen.get("biome_source").isJsonObject() ? gen.getAsJsonObject("biome_source") : null;
        // only vanilla's biomes and the copy's mods': some mods add theirs to vanilla's layout in code (Galosphere's caves)
        Set<String> mods = DataStacks.withDependencies(modsOf(c));
        Set<String> dropped = new java.util.TreeSet<>();
        JsonObject filtered = Layouts.filter(biomes, stack, ns -> "minecraft".equals(ns) || mods.contains(ns), dropped);
        if (filtered != null) {
            gen.add("biome_source", filtered);
            if (!dropped.isEmpty()) DivineWorldgen.LOG.info("divine_worldgen: copy '{}': the biomes {} add to vanilla's layout in code are left out", c.id(), dropped);
        } else if (biomes != null && biomes.has("preset") && biomes.get("preset").isJsonPrimitive()) {
            ResourceLocation id = new ResourceLocation(biomes.get("preset").getAsString());
            ResourceLocation file = new ResourceLocation(id.getNamespace(), "worldgen/multi_noise_biome_source_parameter_list/" + id.getPath() + ".json");
            JsonElement p = DataStacks.json(stack, file);
            if (p == null) throw new IOException("no biome layout " + id);
            t.note(stack, file);
            write(data.resolve("worldgen/multi_noise_biome_source_parameter_list/" + c.id() + "/biomes.json"), p);
            biomes.addProperty("preset", NS + ":" + c.id() + "/biomes");
        }
        JsonObject dim = new JsonObject();
        dim.addProperty("type", NS + ":" + c.id());
        dim.add("generator", gen);
        write(data.resolve("dimension/" + c.id() + ".json"), dim);
    }

    /** The namespace a tag entry points to ("ns:id", "#ns:tag" or {"id": ..., "required": ...}), or "". */
    private static String tagEntryNamespace(JsonElement entry) {
        String s = entry.isJsonPrimitive() ? entry.getAsString()
                : entry.isJsonObject() && entry.getAsJsonObject().has("id") ? entry.getAsJsonObject().get("id").getAsString() : "";
        if (s.startsWith("#")) s = s.substring(1);
        int i = s.indexOf(':');
        return i < 0 ? "minecraft" : s.substring(0, i);
    }

    /** The namespace an allow-list entry names: "a_mod" from "a_mod", "a_mod:*" or "a_mod:some_id"; "" for a tag. */
    public static String namespaceOf(String match) {
        if (match.startsWith("#")) return "";
        int i = match.indexOf(':');
        return i < 0 ? match : match.substring(0, i);
    }

    /** Writes a JSON file of the copies' datapack (for the folders that add to it), pretty-printed as the rest. */
    public static void writeJson(Path file, JsonElement json) throws IOException { write(file, json); }

    /**
     * Copies a copy's terrain into our namespace: every string naming a density function or noise of the stack (in
     * any namespace: minecraft, terralith, tectonic...) becomes "divine_worldgen:COPY/NS/PATH", and that file is copied
     * too (once, following its own references). Other strings (block names, biome ids, type ids) are left alone: they
     * name no such file.
     */
    private static final class Terrain {
        final ResourceManager src;
        final String prefix;
        final Map<ResourceLocation, JsonElement> densityFunctions = new LinkedHashMap<>(), noises = new LinkedHashMap<>();
        /** the packs other than vanilla that terrain files came from (evidence for the log) */
        final Set<String> sources = new java.util.TreeSet<>();

        static final Set<String> NOT_TERRAIN_NAMES = Set.of("type", "Name", "biome", "biome_is", "random_name");

        /**
         * The noises the game seeds by their exact name where the terrain uses the old kind of randomness (the Nether:
         * RandomState), without reading their files: under another name they would give another biome map.
         */
        static final Set<String> SEEDED_BY_NAME = Set.of("minecraft:temperature", "minecraft:vegetation", "minecraft:offset");
        /** whether this terrain uses the old kind of randomness */
        boolean legacy;

        Terrain(ResourceManager src, String prefix) { this.src = src; this.prefix = prefix; }

        String path(ResourceLocation rl) { return prefix + rl.getNamespace() + "/" + rl.getPath(); }

        void note(ResourceManager stack, ResourceLocation file) {
            stack.getResource(file).ifPresent(r -> { if (!"vanilla".equals(r.sourcePackId())) sources.add(r.sourcePackId()); });
        }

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
            // Not everything that looks like a terrain file's name is one: vanilla has noises called calcite, gravel,
            // ice, packed_ice and powder_snow, and a block's name ("Name") or a biome list must stay what it is
            if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() && !NOT_TERRAIN_NAMES.contains(String.valueOf(key))) {
                ResourceLocation rl = ResourceLocation.tryParse(e.getAsString());
                if (rl != null) {
                    boolean df = copy("worldgen/density_function/", rl, densityFunctions);
                    boolean nz = !(legacy && SEEDED_BY_NAME.contains(rl.toString())) && copy("worldgen/noise/", rl, noises);
                    if (df || nz) return new JsonPrimitive(NS + ":" + path(rl));
                }
            }
            return e;
        }

        private boolean copy(String dir, ResourceLocation rl, Map<ResourceLocation, JsonElement> into) throws IOException {
            if (into.containsKey(rl)) return true;
            ResourceLocation file = new ResourceLocation(rl.getNamespace(), dir + rl.getPath() + ".json");
            JsonElement json = DataStacks.json(src, file);
            if (json == null) return false;
            note(src, file);
            into.put(rl, JsonNull.INSTANCE); // claimed first, so a reference cycle can't loop
            into.put(rl, rename(json, null));
            return true;
        }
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
