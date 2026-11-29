package divine.worldgen;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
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
    private final Map<String, Integer> structureIds = new TreeMap<>();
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
        Rules.resetBlockedIds(); // surveys run one at a time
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
        if (done || en instanceof Player || en.level() != level) return;
        int cx = en.blockPosition().getX() >> 4, cz = en.blockPosition().getZ() >> 4;
        if (Math.abs(cx - cx0) > radius || Math.abs(cz - cz0) > radius) return;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(en.getType());
        if (id != null) mobs.merge(id.getNamespace(), 1, Integer::sum);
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

    private static JsonObject map(Map<String, Integer> m) {
        JsonObject o = new JsonObject();
        m.forEach(o::addProperty);
        return o;
    }
}
