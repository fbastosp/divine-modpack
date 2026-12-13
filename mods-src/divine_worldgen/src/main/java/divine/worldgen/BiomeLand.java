package divine.worldgen;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/**
 * The land against the map (biome shares, D-060): makes a square of real chunks and compares the biome each chunk
 * holds, column by column and at several heights, with what the dimension's map answers there by its shares
 * ({@code /divineworldgen biomes land NAME X Z RADIUS}). The measure (BiomeMap) reads the map without making land; this
 * is the check that the land a player walks on is that map: on 2026-12-13 the two differed (an answer worked out deep
 * in a column was used again at its surface, so cave biomes covered the ground) and only the owner's playtest saw it.
 * <p>
 * Also counts the biomes at the real surface and just above the bottom, by column: what the land is, not what a
 * reading in the sky says. Test tooling kept in the mod's package, like Survey and BiomeMap. Server thread: it makes
 * the chunks itself, so it holds the server while it runs (a test's command).
 */
final class BiomeLand {
    private BiomeLand() { }

    static String check(ServerLevel level, String name, int blockX, int blockZ, int radius) throws Exception {
        BiomeSource source = level.getChunkSource().getGenerator().getBiomeSource();
        Climate.Sampler sampler = level.getChunkSource().randomState().sampler();
        int cx0 = blockX >> 4, cz0 = blockZ >> 4;
        int minY = level.getMinBuildHeight(), maxY = level.getMaxBuildHeight();
        long columns = 0, asked = 0, differ = 0, differAtSurface = 0, gameOwn = 0;
        Map<String, Long> surface = new TreeMap<>(), deep = new TreeMap<>(), wrong = new TreeMap<>();
        JsonArray examples = new JsonArray();
        long t0 = System.nanoTime();
        for (int cx = cx0 - radius; cx <= cx0 + radius; cx++) for (int cz = cz0 - radius; cz <= cz0 + radius; cz++) {
            ChunkAccess chunk = level.getChunk(cx, cz); // made in full if it isn't yet
            for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) {
                int x = (cx << 4) + (i << 2) + 2, z = (cz << 4) + (j << 2) + 2;
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15);
                columns++;
                // the ground itself, a little above and below it, the middle of the rock and the bottom
                int[] ys = {top, Math.min(maxY - 1, top + 8), Math.max(minY, top - 12), Math.max(minY, (top + minY) / 2), minY + 8};
                for (int k = 0; k < ys.length; k++) {
                    int qx = QuartPos.fromBlock(x), qy = QuartPos.fromBlock(ys[k]), qz = QuartPos.fromBlock(z);
                    Holder<Biome> has = chunk.getNoiseBiome(qx, qy, qz);
                    Holder<Biome> raw = source.getNoiseBiome(qx, qy, qz, sampler);
                    Holder<Biome> map = BiomeShare.adjust(source, raw, qx, qy, qz, sampler);
                    String hasId = id(has);
                    asked++;
                    if (k == 0) surface.merge(hasId, 1L, Long::sum);
                    if (k == 4) deep.merge(hasId, 1L, Long::sum);
                    // the game fills a chunk from a reading it keeps for that chunk, a little coarser than the one a single question gets: at an
                    // edge between two biomes the two can differ by themselves. Where the shares changed nothing at the place and would let the
                    // land's biome in, the difference is the game's own; any other is ours
                    if (has != map && raw == map && BiomeShare.adjust(source, has, qx, qy, qz, sampler) == has) gameOwn++;
                    else if (has != map) {
                        differ++;
                        if (k == 0) differAtSurface++;
                        wrong.merge(hasId + " where the map says " + id(map) + (k == 0 ? " (at the surface)" : k == 4 ? " (at the bottom)" : ""), 1L, Long::sum);
                        if (examples.size() < 12) examples.add(x + " " + ys[k] + " " + z + ": the land has " + hasId + ", the map says " + id(map));
                    }
                }
            }
        }
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        o.addProperty("dimension", level.dimension().location().toString());
        o.addProperty("centre", blockX + "," + blockZ);
        o.addProperty("chunks", (2L * radius + 1) * (2L * radius + 1));
        o.addProperty("columns", columns);
        o.addProperty("placesAsked", asked);
        o.addProperty("differ", differ);
        o.addProperty("differAtSurface", differAtSurface);
        o.addProperty("differByTheGamesOwnReading", gameOwn);
        o.addProperty("millis", (System.nanoTime() - t0) / 1_000_000);
        o.add("surface", counts(surface));
        o.add("bottom", counts(deep));
        o.add("differences", counts(wrong));
        o.add("examples", examples);
        Path dir = FMLPaths.GAMEDIR.get().resolve(DivineWorldgen.MOD_ID);
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("biomes-land-" + name + ".json"), new GsonBuilder().setPrettyPrinting().create().toJson(o), StandardCharsets.UTF_8);
        return "biome land " + name + " of " + level.dimension().location() + ": " + o.get("chunks") + " chunks made, " + asked + " places compared with the map: " + differ + " differ by the shares (" + differAtSurface
                + " at the surface), " + gameOwn + " by the game's own two readings where no share acts; at the surface " + top(surface, columns);
    }

    private static String id(Holder<Biome> b) { return b.unwrapKey().map(k -> k.location().toString()).orElse("?"); }

    private static JsonObject counts(Map<String, Long> m) {
        JsonObject o = new JsonObject();
        m.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).forEach(e -> o.addProperty(e.getKey(), e.getValue()));
        return o;
    }

    private static String top(Map<String, Long> m, long total) {
        StringBuilder sb = new StringBuilder();
        m.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).limit(8)
                .forEach(e -> sb.append(sb.length() == 0 ? "" : ", ").append(e.getKey()).append(' ').append(Math.round(1000.0 * e.getValue() / Math.max(1, total)) / 10.0).append('%'));
        return sb.toString();
    }
}
