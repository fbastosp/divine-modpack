package divine.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.io.File;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The structures ever placed in each dimension of this world, kept with the world (D-081). A search leaves out what
 * can't exist in a dimension right now (Searches): a structure whose rate there is 0 can't stand there only if none of it
 * was ever placed there, since an earlier stage may have had it above 0. A record begun in a dimension that already held
 * land (a world made before the record) is not complete: it then never says "none placed", and searches run as before.
 * Saved per dimension, in its data folder.
 * Threads: noted on world generation threads as structures are placed; read by searches (the server thread, a search
 * mod's own threads); attached and detached on the server thread when a level loads and unloads (C-08). The set is a
 * concurrent one, and the "changed" flag the save reads is atomic (C-04).
 */
public final class Placed extends SavedData {
    private static final String NAME = "divine_worldgen_placed";
    private static final Map<ResourceKey<Level>, Placed> LOADED = new ConcurrentHashMap<>();

    /** the ids of the structures placed in this dimension at least once */
    private final Set<String> ids = ConcurrentHashMap.newKeySet();
    /** whether the record began with the dimension's land, so that it holds every structure ever placed there */
    private final boolean complete;
    private final AtomicBoolean changed = new AtomicBoolean();

    private Placed(boolean complete) { this.complete = complete; }

    /** At level load (server thread): this dimension's record, read from the world, or begun now. */
    static void attach(ServerLevel level) {
        LOADED.put(level.dimension(), level.getDataStorage().computeIfAbsent(Placed::load, () -> begin(level), NAME));
    }

    static void detach(ServerLevel level) { LOADED.remove(level.dimension()); }

    /** A structure was placed in this dimension now (world generation threads). */
    public static void note(ResourceKey<Level> dim, Holder<Structure> structure) {
        Placed p = dim == null ? null : LOADED.get(dim);
        if (p == null) return;
        structure.unwrapKey().ifPresent(k -> { if (p.ids.add(k.location().toString())) p.setDirty(); });
    }

    /** True only when this dimension's record is complete and none of this structure was ever placed there. */
    public static boolean never(ResourceKey<Level> dim, ResourceLocation id) {
        Placed p = dim == null ? null : LOADED.get(dim);
        return p != null && Searches.nonePlaced(p.complete, p.ids, id.toString());
    }

    /** A record begun now is complete if the dimension holds no land yet: no region file with anything in it. */
    private static Placed begin(ServerLevel level) {
        File region = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT)).resolve("region").toFile();
        File[] files = region.listFiles((d, n) -> n.endsWith(".mca"));
        boolean land = false;
        if (files != null) for (File f : files) if (f.length() > 0) { land = true; break; }
        if (land) DivineWorldgen.LOG.info("divine_worldgen: {} held land before its record of placed structures began: its searches don't leave out structures at 0 (D-081)", level.dimension().location());
        Placed p = new Placed(!land);
        p.setDirty(); // written with the world, so the next start reads the same "complete"
        return p;
    }

    private static Placed load(CompoundTag tag) {
        Placed p = new Placed(tag.getBoolean("complete"));
        for (Tag t : tag.getList("placed", Tag.TAG_STRING)) p.ids.add(t.getAsString());
        return p;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putBoolean("complete", complete);
        ListTag list = new ListTag();
        for (String id : new TreeSet<>(ids)) list.add(StringTag.valueOf(id));
        tag.put("placed", list);
        return tag;
    }

    @Override
    public void setDirty(boolean dirty) { changed.set(dirty); }

    @Override
    public boolean isDirty() { return changed.get(); }
}
