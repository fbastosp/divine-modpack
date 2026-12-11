package divine.worldgen;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chunk eras: which stages were unlocked when a chunk's land was decorated (its ores, plants and structure pieces
 * placed), so a player can tell early land from land that formed after an unlock. Shown on F3 (EraNetwork, client/EraClient).
 * Saved per dimension with the world: an era number per chunk, and the list of distinct stage sets.
 */
public final class Eras extends SavedData {
    private static final String NAME = "divine_worldgen_eras";
    private static final Map<ResourceKey<Level>, Eras> LOADED = new ConcurrentHashMap<>();

    private final List<List<String>> eras = new ArrayList<>();
    private final Long2IntOpenHashMap chunks = new Long2IntOpenHashMap();

    private Eras() { chunks.defaultReturnValue(-1); }

    /** At level load (main thread): generation threads then reach it without touching the data storage. */
    static void attach(ServerLevel level) { LOADED.put(level.dimension(), level.getDataStorage().computeIfAbsent(Eras::load, Eras::new, NAME)); }

    static void detach(ServerLevel level) { LOADED.remove(level.dimension()); }

    /** A chunk is being decorated now, with these stages unlocked (called on generation threads). */
    public static void record(ResourceKey<Level> dim, ChunkPos pos, Set<String> stages) {
        Eras e = LOADED.get(dim);
        if (e != null) e.put(pos, stages);
    }

    /** The stages of the chunk's era, or null when the chunk was never recorded (land older than the eras). */
    static List<String> at(ResourceKey<Level> dim, ChunkPos pos) {
        Eras e = LOADED.get(dim);
        return e == null ? null : e.get(pos);
    }

    static String describe(List<String> era) {
        if (era == null) return "older than the eras";
        if (era.isEmpty()) return "first era (before any unlock)";
        return "after " + String.join(", ", era);
    }

    private synchronized void put(ChunkPos pos, Set<String> stages) {
        List<String> key = stages.stream().sorted().toList();
        int i = eras.indexOf(key);
        if (i < 0) { eras.add(key); i = eras.size() - 1; }
        chunks.put(pos.toLong(), i);
        setDirty();
    }

    private synchronized List<String> get(ChunkPos pos) {
        int i = chunks.get(pos.toLong());
        return i < 0 || i >= eras.size() ? null : eras.get(i);
    }

    private static Eras load(CompoundTag tag) {
        Eras e = new Eras();
        for (Tag t : tag.getList("eras", Tag.TAG_LIST)) {
            List<String> stages = new ArrayList<>();
            for (Tag s : (ListTag) t) stages.add(s.getAsString());
            e.eras.add(List.copyOf(stages));
        }
        long[] pos = tag.getLongArray("chunks");
        int[] era = tag.getIntArray("era");
        for (int k = 0; k < Math.min(pos.length, era.length); k++) e.chunks.put(pos[k], era[k]);
        return e;
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (List<String> stages : eras) {
            ListTag l = new ListTag();
            for (String s : stages) l.add(StringTag.valueOf(s));
            list.add(l);
        }
        tag.put("eras", list);
        long[] pos = new long[chunks.size()];
        int[] era = new int[chunks.size()];
        int k = 0;
        for (Long2IntOpenHashMap.Entry en : chunks.long2IntEntrySet()) { pos[k] = en.getLongKey(); era[k] = en.getIntValue(); k++; }
        tag.put("chunks", new LongArrayTag(pos));
        tag.put("era", new IntArrayTag(era));
        return tag;
    }
}
