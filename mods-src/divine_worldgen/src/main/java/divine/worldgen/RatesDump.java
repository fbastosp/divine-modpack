package divine.worldgen;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;

/**
 * "/divineworldgen rates dump NAME": everything the rates test (tools\rates-test.ps1) reads, at this moment, written to
 * divine_worldgen/rates-NAME.json: the open stages; in every loaded dimension, every biome's spawn lists and every
 * structure's own lists as the game picks from them now, and the structures and features whose rate isn't 1; and the
 * game's own facts the test needs to work the rates out by itself (the members of each tag the rules name, the sets
 * each structure is in, what each placed feature places, the mods installed); the rules that name nothing; the cost.
 * <p>
 * Test tooling kept in the mod's own package for the same reason as Survey (C-39). Server thread.
 */
final class RatesDump {
    private RatesDump() { }

    static int write(MinecraftServer server, String name, Consumer<String> say) {
        long t0 = System.nanoTime();
        long builds0 = SpawnFilter.BUILDS.sum(), nanos0 = SpawnFilter.BUILD_NANOS.sum();
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        o.add("open", strings(divine.stage.Stages.open()));
        o.add("order", strings(divine.stage.Stages.order())); // the order they opened: the last one wins (D-044)
        o.add("sections", strings(Rates.sectionStages()));
        o.addProperty("summary", Rates.summary());
        JsonObject dims = new JsonObject();
        for (ServerLevel level : server.getAllLevels()) {
            ResourceKey<net.minecraft.world.level.Level> dim = level.dimension();
            JsonObject d = new JsonObject();
            JsonObject lists = new JsonObject();
            Map<String, Holder<Biome>> biomes = new TreeMap<>();
            for (Holder<Biome> b : level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes())
                b.unwrapKey().ifPresent(k -> biomes.put(k.location().toString(), b));
            biomes.forEach((id, b) -> {
                JsonObject cats = new JsonObject();
                for (MobCategory cat : MobCategory.values()) {
                    var list = SpawnFilter.biomeList(b, cat, dim);
                    if (!list.isEmpty()) cats.add(cat.getName(), Rates.weights(list));
                }
                lists.add(id, cats);
            });
            d.add("spawnLists", lists);
            JsonObject own = new JsonObject();
            Registry<Structure> structures = server.registryAccess().registryOrThrow(Registries.STRUCTURE);
            Map<String, JsonObject> sorted = new TreeMap<>();
            for (Holder.Reference<Structure> h : structures.holders().toList()) {
                JsonObject cats = new JsonObject();
                h.value().spawnOverrides().forEach((cat, o2) -> {
                    var list = SpawnFilter.structureList(o2.spawns(), dim, cat);
                    if (!list.isEmpty()) cats.add(cat.getName(), Rates.weights(list));
                });
                if (cats.size() > 0) sorted.put(h.key().location().toString(), cats);
            }
            sorted.forEach(own::add);
            d.add("structureLists", own);
            d.add("rates", Rates.describe(dim));
            dims.add(dim.location().toString(), d);
        }
        o.add("dimensions", dims);
        o.add("facts", facts(server));
        JsonArray unmatched = new JsonArray();
        for (String u : Rates.unmatched(server, true)) unmatched.add(u);
        o.add("unmatched", unmatched);
        JsonObject cost = new JsonObject();
        cost.addProperty("lastChange", Rates.lastChange);
        cost.addProperty("spawnListsWorkedOutByThisDump", SpawnFilter.BUILDS.sum() - builds0);
        cost.addProperty("spawnListsMsByThisDump", (SpawnFilter.BUILD_NANOS.sum() - nanos0) / 1e6);
        cost.addProperty("spawnListsSinceTheChange", SpawnFilter.BUILDS.sum());
        cost.addProperty("spawnListsMsSinceTheChange", SpawnFilter.BUILD_NANOS.sum() / 1e6);
        cost.addProperty("dumpMs", (System.nanoTime() - t0) / 1e6);
        o.add("cost", cost);
        try {
            Path file = FMLPaths.GAMEDIR.get().resolve(DivineWorldgen.MOD_ID).resolve("rates-" + name + ".json");
            Files.createDirectories(file.getParent());
            Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(o), StandardCharsets.UTF_8);
            say.accept("rates dump " + name + " written: " + dims.size() + " dimension(s), " + unmatched.size() + " rule(s) naming nothing; " + Rates.summary());
        } catch (Exception ex) {
            DivineWorldgen.LOG.error("divine_worldgen: could not write the rates dump {}", name, ex);
            say.accept("rates dump " + name + ": " + ex);
        }
        return 1;
    }

    /** What the test needs to work the rates out by itself. */
    @SuppressWarnings("deprecation")
    private static JsonObject facts(MinecraftServer server) {
        JsonObject f = new JsonObject();
        var access = server.registryAccess();
        // members of every tag the rules name, by kind
        JsonObject tags = new JsonObject();
        for (String tag : Rates.tagNames()) {
            ResourceLocation tid = ResourceLocation.tryParse(tag);
            if (tid == null) continue;
            JsonObject t = new JsonObject();
            t.add("entity_type", members(access.registryOrThrow(Registries.ENTITY_TYPE), tid));
            t.add("biome", members(access.registryOrThrow(Registries.BIOME), tid));
            t.add("structure", members(access.registryOrThrow(Registries.STRUCTURE), tid));
            t.add("placed_feature", members(access.registryOrThrow(Registries.PLACED_FEATURE), tid));
            tags.add("#" + tag, t);
        }
        f.add("tags", tags);
        // the sets each structure is in
        JsonObject sets = new JsonObject();
        Map<String, TreeSet<String>> bySet = new TreeMap<>();
        for (Holder.Reference<StructureSet> h : access.registryOrThrow(Registries.STRUCTURE_SET).holders().toList())
            for (StructureSet.StructureSelectionEntry e : h.value().structures())
                e.structure().unwrapKey().ifPresent(k -> bySet.computeIfAbsent(k.location().toString(), x -> new TreeSet<>()).add(h.key().location().toString()));
        for (Holder.Reference<Structure> h : access.registryOrThrow(Registries.STRUCTURE).holders().toList())
            bySet.putIfAbsent(h.key().location().toString(), new TreeSet<>());
        bySet.forEach((k, v) -> sets.add(k, strings(v)));
        f.add("structureSets", sets);
        // each set's grid: a random spread's spacing (its cells, in chunks), 0 for a placement without one
        JsonObject grids = new JsonObject();
        Map<String, Integer> sortedGrids = new TreeMap<>();
        for (Holder.Reference<StructureSet> h : access.registryOrThrow(Registries.STRUCTURE_SET).holders().toList())
            sortedGrids.put(h.key().location().toString(), h.value().placement() instanceof net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement spread ? spread.spacing() : 0);
        sortedGrids.forEach(grids::addProperty);
        f.add("setGrids", grids);
        // the biomes each structure can start in: the rates test compares a structure with as much land of them (T-16)
        JsonObject structureBiomes = new JsonObject();
        Map<String, List<String>> sortedBiomes = new TreeMap<>();
        for (Holder.Reference<Structure> h : access.registryOrThrow(Registries.STRUCTURE).holders().toList()) {
            List<String> bs = new ArrayList<>();
            for (Holder<Biome> b : h.value().biomes()) b.unwrapKey().ifPresent(k -> bs.add(k.location().toString()));
            java.util.Collections.sort(bs);
            sortedBiomes.put(h.key().location().toString(), bs);
        }
        sortedBiomes.forEach((k, v) -> structureBiomes.add(k, strings(v)));
        f.add("structureBiomes", structureBiomes);
        // what each placed feature places
        JsonObject placed = new JsonObject();
        Map<String, String> pf = new TreeMap<>();
        for (Holder.Reference<PlacedFeature> h : access.registryOrThrow(Registries.PLACED_FEATURE).holders().toList())
            pf.put(h.key().location().toString(), h.value().feature().unwrapKey().map(k -> k.location().toString()).orElse(""));
        pf.forEach(placed::addProperty);
        f.add("placedFeatures", placed);
        // the kinds of mods' own generators a design can name under features (declared by the folders for those mods)
        f.add("kinds", strings(Rates.kindNames()));
        f.add("mods", strings(new TreeSet<>(ModList.get().getMods().stream().map(m -> m.getModId()).toList())));
        f.add("entityTypes", strings(new TreeSet<>(ForgeRegistries.ENTITY_TYPES.getKeys().stream().map(ResourceLocation::toString).toList())));
        return f;
    }

    private static <T> JsonArray members(Registry<T> reg, ResourceLocation tag) {
        JsonArray a = new JsonArray();
        var named = reg.getTag(TagKey.create(reg.key(), tag));
        if (named.isEmpty()) return a;
        TreeSet<String> ids = new TreeSet<>();
        for (Holder<T> h : named.get()) h.unwrapKey().ifPresent(k -> ids.add(k.location().toString()));
        ids.forEach(a::add);
        return a;
    }

    private static JsonArray strings(java.util.Collection<String> c) {
        JsonArray a = new JsonArray();
        for (String s : c) a.add(s);
        return a;
    }
}
