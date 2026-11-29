package divine.worldgen;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Set;
import java.util.TreeSet;

/**
 * Prototype stand-in for the progression core (D-015): world-wide unlocked stages, saved with the world and
 * changed by /divineworldgen stage. The real build reads History Stages (or AStages) instead; one stage system.
 */
final class StageStore extends SavedData {
    private static final String NAME = "divine_worldgen_stages";
    private final Set<String> unlocked = new TreeSet<>();

    static StageStore get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(StageStore::load, StageStore::new, NAME);
    }

    private static StageStore load(CompoundTag tag) {
        StageStore s = new StageStore();
        for (Tag t : tag.getList("unlocked", Tag.TAG_STRING)) s.unlocked.add(t.getAsString());
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (String s : unlocked) list.add(StringTag.valueOf(s));
        tag.put("unlocked", list);
        return tag;
    }

    Set<String> unlocked() { return Set.copyOf(unlocked); }

    boolean set(String stage, boolean open) {
        boolean changed = open ? unlocked.add(stage) : unlocked.remove(stage);
        if (changed) { setDirty(); Rules.setUnlocked(unlocked); }
        return changed;
    }
}
