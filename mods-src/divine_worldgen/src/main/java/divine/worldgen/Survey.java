package divine.worldgen;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/**
 * Test tool: generates a square of chunks (a few per tick, so the server stays responsive), then counts what landed
 * there, by mod: structure starts, blocks (ores and decorations show up here) and mobs spawned with the land.
 * Also reports generation time and how much of it the rule checks took. Result: divine_worldgen/survey-NAME.json.
 */
final class Survey {
    private final String name;
    private final ServerLevel level;
    private final int cx0, cz0, radius, total;
    private int index;
    private long genNanos;
    private final long[] checks0 = new long[3], blocked0 = new long[3];
    private final long nanos0;
    private final Map<String, Integer> structures = new TreeMap<>(), blocks = new TreeMap<>(), mobs = new TreeMap<>();
    private final Map<String, Integer> structureIds = new TreeMap<>(), mobIds = new TreeMap<>(), biomeChunks = new TreeMap<>(), eraChunks = new TreeMap<>();
    /** biome -> the creature list animals placed with new land were picked from there (id -> weight) */
    private final Map<String, Map<String, Integer>> biomeLists = new TreeMap<>();
    private JsonObject centreLists;
    /** terrain fingerprint: surface height at each chunk's middle */
    private int surfaceMin = Integer.MAX_VALUE, surfaceMax = Integer.MIN_VALUE, chunksAbove160;
    private long surfaceSum;
    boolean done;

    Survey(String name, ServerLevel level, int blockX, int blockZ, int radius) {
        this.name = name;
        this.level = level;
        this.cx0 = blockX >> 4;
        this.cz0 = blockZ >> 4;
        this.radius = radius;
        this.total = (2 * radius + 1) * (2 * radius + 1);
        for (int k = 0; k < 3; k++) { checks0[k] = Rules.CHECKS[k].sum(); blocked0[k] = Rules.BLOCKED[k].sum(); }
        nanos0 = Rules.NANOS.sum();
        changed0 = SpawnFilter.CHANGED.sum();
        restored0 = SpawnFilter.RESTORED.sum();
        Rules.resetBlockedIds(); // surveys run one at a time
        // land generated before the survey (a new world's spawn area) has its mobs already: count them now
        for (Entity en : level.getAllEntities()) {
            if (en instanceof Player || !inArea(en)) continue;
            ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(en.getType());
            if (id != null) present.merge(id.getNamespace(), 1, Integer::sum);
        }
    }

    private final long changed0, restored0;
    /** entities already in the area when the survey began, by mod */
    private final Map<String, Integer> present = new TreeMap<>();

    private boolean inArea(Entity en) {
        int cx = en.blockPosition().getX() >> 4, cz = en.blockPosition().getZ() >> 4;
        return Math.abs(cx - cx0) <= radius && Math.abs(cz - cz0) <= radius;
    }

    String progress() { return name + ": " + index + "/" + total + " chunks"; }

    /** One tick of work: generate and count up to ~40 ms of chunks. */
    void tick() {
        long deadline = System.nanoTime() + 40_000_000L;
        while (index < total && System.nanoTime() < deadline) {
            int side = 2 * radius + 1;
            int cx = cx0 - radius + index % side, cz = cz0 - radius + index / side;
            long t0 = System.nanoTime();
            LevelChunk chunk = level.getChunk(cx, cz); // generates to FULL if new
            genNanos += System.nanoTime() - t0;
            count(chunk);
            index++;
        }
        if (index >= total && !done) { done = true; write(); }
    }

    private void count(LevelChunk chunk) {
        // the biome Minecraft reads for this chunk's animals (top of the world at the chunk's corner), and its list
        Holder<Biome> biome = level.getBiome(chunk.getPos().getWorldPosition().atY(level.getMaxBuildHeight() - 1));
        String bid = biome.unwrapKey().map(k -> k.location().toString()).orElse("?");
        biomeChunks.merge(bid, 1, Integer::sum);
        eraChunks.merge(Eras.describe(Eras.at(level.dimension(), chunk.getPos())), 1, Integer::sum);
        int surface = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, 8, 8);
        surfaceMin = Math.min(surfaceMin, surface); surfaceMax = Math.max(surfaceMax, surface); surfaceSum += surface;
        if (surface > 160) chunksAbove160++;
        biomeLists.computeIfAbsent(bid, k -> weights(SpawnFilter.biomeList(biome, MobCategory.CREATURE, level.dimension())));
        if (chunk.getPos().x == cx0 && chunk.getPos().z == cz0) centreLists = listsAt(chunk); // while it's loaded
        var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (Map.Entry<Structure, StructureStart> e : chunk.getAllStarts().entrySet()) {
            if (!e.getValue().isValid()) continue;
            ResourceLocation id = reg.getKey(e.getKey());
            if (id == null) continue;
            structures.merge(id.getNamespace(), 1, Integer::sum);
            structureIds.merge(id.toString(), 1, Integer::sum);
        }
        for (LevelChunkSection section : chunk.getSections()) {
            if (section.hasOnlyAir()) continue;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                BlockState st = section.getBlockState(x, y, z);
                ResourceLocation id = ForgeRegistries.BLOCKS.getKey(st.getBlock());
                if (id != null && !"minecraft".equals(id.getNamespace())) blocks.merge(id.getNamespace(), 1, Integer::sum);
            }
        }
    }

    /**
     * Mobs placed with new land join the level while their chunk generates, but chunks without a player nearby keep
     * them hidden from area searches, so they are counted as they join (DivineWorldgen forwards the event).
     */
    void onJoin(Entity en) {
        if (done || en instanceof Player || en.level() != level || !inArea(en)) return;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(en.getType());
        if (id == null) return;
        mobs.merge(id.getNamespace(), 1, Integer::sum);
        mobIds.merge(id.toString(), 1, Integer::sum);
    }

    private void write() {
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        o.addProperty("dimension", level.dimension().location().toString());
        o.addProperty("centerChunk", cx0 + "," + cz0);
        o.addProperty("chunks", total);
        o.add("unlockedStages", com.google.gson.JsonParser.parseString(new com.google.gson.Gson().toJson(Rules.unlocked())));
        o.addProperty("generationMs", genNanos / 1e6);
        o.addProperty("msPerChunk", genNanos / 1e6 / total);
        double checkMs = (Rules.NANOS.sum() - nanos0) / 1e6;
        o.addProperty("ruleCheckMs", checkMs);
        o.addProperty("ruleCheckShare", genNanos == 0 ? 0 : checkMs / (genNanos / 1e6));
        JsonObject checks = new JsonObject();
        String[] kinds = {"structure", "feature", "spawn"};
        for (int k = 0; k < 3; k++) {
            JsonObject c = new JsonObject();
            c.addProperty("checked", Rules.CHECKS[k].sum() - checks0[k]);
            c.addProperty("blocked", Rules.BLOCKED[k].sum() - blocked0[k]);
            checks.add(kinds[k], c);
        }
        o.add("checks", checks);
        o.addProperty("spawnListsChanged", SpawnFilter.CHANGED.sum() - changed0);
        o.addProperty("spawnListsRestored", SpawnFilter.RESTORED.sum() - restored0);
        o.add("spawnListAtCentre", centreLists != null ? centreLists : new JsonObject());
        JsonObject byBiome = new JsonObject();
        biomeLists.forEach((b, w) -> {
            JsonObject e = new JsonObject();
            e.addProperty("chunks", biomeChunks.get(b));
            e.add("creature", map(w));
            byBiome.add(b, e);
        });
        o.add("spawnListsByBiome", byBiome);
        o.add("entities", map(mobIds));
        o.add("presentByMod", map(present));
        o.add("erasByChunk", map(eraChunks));
        JsonObject surfaceStats = new JsonObject();
        surfaceStats.addProperty("min", surfaceMin); surfaceStats.addProperty("avg", total == 0 ? 0 : surfaceSum / (double) total);
        surfaceStats.addProperty("max", surfaceMax); surfaceStats.addProperty("chunksAbove160", chunksAbove160);
        o.add("surface", surfaceStats);
        // since the server started (rebuilds happen once per biome, often before a survey begins)
        o.addProperty("spawnRebuilds", BiomeRebuild.REBUILDS.sum());
        o.addProperty("spawnRebuildMs", BiomeRebuild.NANOS.sum() / 1e6);
        JsonObject refused = new JsonObject();
        for (int k = 0; k < 3; k++) {
            JsonObject ids = new JsonObject();
            Rules.BLOCKED_IDS[k].entrySet().stream()
                    .sorted((x, y) -> Long.compare(y.getValue().sum(), x.getValue().sum())).limit(40)
                    .forEach(en -> ids.addProperty(en.getKey().toString(), en.getValue().sum()));
            refused.add(kinds[k], ids);
        }
        o.add("refused", refused);
        o.add("structuresByMod", map(structures));
        o.add("structures", map(structureIds));
        o.add("blocksByMod", map(blocks));
        o.add("entitiesByMod", map(mobs));
        try {
            Path dir = FMLPaths.GAMEDIR.get().resolve("divine_worldgen");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("survey-" + name + ".json"), new GsonBuilder().setPrettyPrinting().create().toJson(o), StandardCharsets.UTF_8);
        } catch (Exception e) {
            DivineWorldgen.LOG.error("divine_worldgen: could not write survey {}", name, e);
        }
        DivineWorldgen.LOG.info("divine_worldgen: survey {} done: {} chunks, {} ms/chunk, rule checks {} ms", name, total, String.format("%.1f", genNanos / 1e6 / total), String.format("%.1f", checkMs));
    }

    /**
     * What ordinary spawning would pick from on the surface in the middle of this chunk, by mob id and total weight:
     * the exact lists, free of the luck that makes mob counts noisy. Worlds can be compared entry by entry. Read from
     * the chunk itself while it's loaded (the level answers "bottom of the world" for an unloaded chunk's height).
     */
    private JsonObject listsAt(LevelChunk chunk) {
        BlockPos pos = new BlockPos(chunk.getPos().getMiddleBlockX(), chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 8, 8) + 1,
                chunk.getPos().getMiddleBlockZ());
        JsonObject o = new JsonObject();
        o.addProperty("at", pos.toShortString());
        o.addProperty("biome", level.getBiome(pos).unwrapKey().map(k -> k.location().toString()).orElse("?"));
        for (MobCategory cat : new MobCategory[]{MobCategory.CREATURE, MobCategory.MONSTER})
            o.add(cat.getName(), map(weights(SpawnFilter.effectiveAt(level, pos, cat))));
        return o;
    }

    private static Map<String, Integer> weights(net.minecraft.util.random.WeightedRandomList<MobSpawnSettings.SpawnerData> list) {
        Map<String, Integer> w = new TreeMap<>();
        for (MobSpawnSettings.SpawnerData d : list.unwrap())
            w.merge(String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(d.type)), d.getWeight().asInt(), Integer::sum);
        return w;
    }

    private static JsonObject map(Map<String, Integer> m) {
        JsonObject o = new JsonObject();
        m.forEach(o::addProperty);
        return o;
    }
}
