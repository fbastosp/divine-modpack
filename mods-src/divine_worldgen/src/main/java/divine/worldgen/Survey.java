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
 * With a settling time, the land is generated first and counted only after that many seconds: some mods decorate a
 * chunk a little after it is made, from their own queue (Chaos Persists' generator), and what they place, and the
 * creatures they bring, are counted with the rest.
 * <p>
 * Test tooling kept in the mod's own package (a departure from C-39, on purpose): it reads some thirty counters and
 * lists of the classes around it that are otherwise nobody's business, and a package of its own would make all of
 * them public. Server thread (its work is spread over ticks).
 */
final class Survey {
    private final String name;
    private final ServerLevel level;
    private final int cx0, cz0, radius, total;
    /**
     * Only as far as structure starts (no terrain, no decorations): a large square cheaply, for counting structures. A
     * structure's spot is decided at that point, so the land then keeps it.
     */
    private final boolean startsOnly;
    /** server ticks to wait between generating the land and counting it (0: each chunk counted as it is made) */
    private final int settleTicks;
    /** 0 generating, 1 settling, 2 counting (after settling), 3 done */
    private int phase;
    private int waited, countIndex;
    private boolean started;
    private int index;
    private long genNanos;
    /** every block in the land, by block, by the biome it stands in and by height in bands of 16 (full surveys) */
    private final Map<net.minecraft.world.level.block.Block, long[]> blockIds = new java.util.IdentityHashMap<>();
    private final Map<Holder<Biome>, Map<net.minecraft.world.level.block.Block, long[]>> blocksInBiome = new java.util.IdentityHashMap<>();
    private final Map<Integer, Map<net.minecraft.world.level.block.Block, long[]>> blocksInBand = new TreeMap<>();
    /** biome, then height band: an ore follows both (coal high in the mountains, more gold in the basalt deltas) */
    private final Map<Holder<Biome>, Map<Integer, Map<net.minecraft.world.level.block.Block, long[]>>> blocksInCell = new java.util.IdentityHashMap<>();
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

    Survey(String name, ServerLevel level, int blockX, int blockZ, int radius, boolean startsOnly) {
        this(name, level, blockX, blockZ, radius, startsOnly, 0);
    }

    Survey(String name, ServerLevel level, int blockX, int blockZ, int radius, boolean startsOnly, int settleSeconds) {
        this.name = name;
        this.level = level;
        this.cx0 = blockX >> 4;
        this.cz0 = blockZ >> 4;
        this.radius = radius;
        this.startsOnly = startsOnly;
        this.settleTicks = startsOnly ? 0 : Math.max(0, settleSeconds) * 20;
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

    String progress() {
        return name + ": " + index + "/" + total + " chunks" + (phase == 1 ? ", settling " + waited / 20 + "/" + settleTicks / 20 + " s" : phase == 2 ? ", counted " + countIndex : "");
    }

    /** One tick of work: generate and count up to ~40 ms of chunks (with a settling time: generate, wait, then count). */
    void tick() {
        if (!started) {
            // what the rates (step 6) and the hooks into other mods did is counted from here: surveys run one at a time
            started = true;
            Rates.resetCounters();
            HookCounts.reset();
            Rates.recording = true;
        }
        long deadline = System.nanoTime() + 40_000_000L;
        int side = 2 * radius + 1;
        if (phase == 0) {
            while (index < total && System.nanoTime() < deadline) {
                int cx = cx0 - radius + index % side, cz = cz0 - radius + index / side;
                long t0 = System.nanoTime();
                if (startsOnly) {
                    var chunk = level.getChunk(cx, cz, net.minecraft.world.level.chunk.ChunkStatus.STRUCTURE_STARTS, true);
                    genNanos += System.nanoTime() - t0;
                    countStarts(chunk);
                    sampleBiome(cx, cz);
                } else {
                    LevelChunk chunk = level.getChunk(cx, cz); // generates to FULL if new
                    genNanos += System.nanoTime() - t0;
                    if (settleTicks == 0) count(chunk);
                }
                index++;
            }
            if (index >= total) phase = settleTicks > 0 ? 1 : 3;
        }
        if (phase == 1 && ++waited >= settleTicks) phase = 2;
        if (phase == 2) {
            while (countIndex < total && System.nanoTime() < deadline) {
                int cx = cx0 - radius + countIndex % side, cz = cz0 - radius + countIndex / side;
                count(level.getChunk(cx, cz)); // made already: loaded again if it was put away
                countIndex++;
            }
            if (countIndex >= total) phase = 3;
        }
        if (phase == 3 && !done) { done = true; Rates.recording = false; write(); }
    }

    private void countStarts(net.minecraft.world.level.chunk.ChunkAccess chunk) {
        var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (Map.Entry<Structure, StructureStart> e : chunk.getAllStarts().entrySet()) {
            if (!e.getValue().isValid()) continue;
            ResourceLocation id = reg.getKey(e.getKey());
            if (id == null) continue;
            structures.merge(id.getNamespace(), 1, Integer::sum);
            structureIds.merge(id.toString(), 1, Integer::sum);
            // where it started (its chunk): how evenly a rarer structure is spread (the rates test)
            startPositions.computeIfAbsent(id.toString(), k -> new java.util.ArrayList<>()).add(new int[]{e.getValue().getChunkPos().x, e.getValue().getChunkPos().z});
        }
    }

    /** structure -> the chunks its starts are in (starts-only surveys) */
    private final Map<String, java.util.List<int[]>> startPositions = new TreeMap<>();

    /** biome -> chunks whose middle has it at the land's surface (starts-only surveys: the land's biomes, before they are generated) */
    private final Map<String, Integer> chunksByBiome = new TreeMap<>();

    /**
     * The biome a chunk's middle has at the land's surface (the sea floor under water), asked of the generator as the
     * land isn't made yet: what a structure checks before it starts there, so the rates test compares a structure's
     * count with as much land of the biomes it can be in (T-16).
     */
    private void sampleBiome(int cx, int cz) {
        var source = level.getChunkSource();
        var gen = source.getGenerator();
        int x = (cx << 4) + 8, z = (cz << 4) + 8;
        int y = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, source.randomState());
        Holder<Biome> b = gen.getBiomeSource().getNoiseBiome(net.minecraft.core.QuartPos.fromBlock(x), net.minecraft.core.QuartPos.fromBlock(y),
                net.minecraft.core.QuartPos.fromBlock(z), source.randomState().sampler());
        b.unwrapKey().ifPresent(k -> chunksByBiome.merge(k.location().toString(), 1, Integer::sum));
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
        LevelChunkSection[] sections = chunk.getSections();
        for (int si = 0; si < sections.length; si++) {
            LevelChunkSection section = sections[si];
            if (section.hasOnlyAir()) continue;
            int bandY = chunk.getSectionYFromSectionIndex(si) * 16;
            Map<net.minecraft.world.level.block.Block, long[]> band = blocksInBand.computeIfAbsent(bandY, k -> new java.util.IdentityHashMap<>());
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                BlockState st = section.getBlockState(x, y, z);
                if (st.isAir()) continue;
                net.minecraft.world.level.block.Block b = st.getBlock();
                // every block by id, by the biome it stands in and by height (what the rates of ores and features change:
                // an ore's amount follows the rock at its own heights and in its own biomes)
                blockIds.computeIfAbsent(b, k -> new long[1])[0]++;
                band.computeIfAbsent(b, k -> new long[1])[0]++;
                Holder<Biome> at = section.getNoiseBiome(x >> 2, y >> 2, z >> 2);
                blocksInBiome.computeIfAbsent(at, k -> new java.util.IdentityHashMap<>()).computeIfAbsent(b, k -> new long[1])[0]++;
                blocksInCell.computeIfAbsent(at, k -> new TreeMap<>()).computeIfAbsent(bandY, k -> new java.util.IdentityHashMap<>()).computeIfAbsent(b, k -> new long[1])[0]++;
                ResourceLocation id = ForgeRegistries.BLOCKS.getKey(b);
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
        o.addProperty("settleSeconds", settleTicks / 20);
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
        o.addProperty("startsOnly", startsOnly);
        if (startsOnly) {
            JsonObject at = new JsonObject();
            startPositions.forEach((id, list) -> {
                com.google.gson.JsonArray a = new com.google.gson.JsonArray();
                for (int[] p : list) { com.google.gson.JsonArray xz = new com.google.gson.JsonArray(); xz.add(p[0]); xz.add(p[1]); a.add(xz); }
                at.add(id, a);
            });
            o.add("structurePositions", at);
            JsonObject biomes = new JsonObject();
            chunksByBiome.forEach(biomes::addProperty);
            o.add("chunksByBiome", biomes);
        }
        // the values by stage (step 6): what they did while this land generated, and the rates in force here
        o.add("rates", Rates.countersJson());
        o.add("ratesNow", Rates.describe(level.dimension()));
        // what the hooks into other mods' code did meanwhile, by dimension (E-08: each shows that it applied)
        o.add("hooks", HookCounts.json());
        // the game's spot question (D-047): how often it was asked, by whom, and what our answer costs, measured warmed up
        o.add("spotQuestion", StructureSpots.json(level));
        if (!startsOnly) {
            o.add("blocks", blockMap(blockIds));
            JsonObject byBiome2 = new JsonObject();
            Map<String, JsonObject> sorted = new TreeMap<>();
            blocksInBiome.forEach((b, m) -> sorted.put(b.unwrapKey().map(k -> k.location().toString()).orElse("?"), blockMap(m)));
            sorted.forEach(byBiome2::add);
            o.add("blocksByBiome", byBiome2);
            JsonObject byBand = new JsonObject();
            blocksInBand.forEach((y, m) -> byBand.add("y" + y, blockMap(m)));
            o.add("blocksByHeight", byBand);
            // "biome|band": both at once, what the rates test compares two lands by (T-16)
            JsonObject byCell = new JsonObject();
            Map<String, JsonObject> cells = new TreeMap<>();
            blocksInCell.forEach((b, bands) -> {
                String biome = b.unwrapKey().map(k -> k.location().toString()).orElse("?");
                bands.forEach((y, m) -> cells.put(biome + "|y" + y, blockMap(m)));
            });
            cells.forEach(byCell::add);
            o.add("blocksByBiomeAndHeight", byCell);
        }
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

    private static JsonObject blockMap(Map<net.minecraft.world.level.block.Block, long[]> m) {
        Map<String, Long> sorted = new TreeMap<>();
        m.forEach((b, n) -> sorted.put(String.valueOf(ForgeRegistries.BLOCKS.getKey(b)), n[0]));
        JsonObject o = new JsonObject();
        sorted.forEach(o::addProperty);
        return o;
    }
}
