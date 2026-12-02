package divine.core;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Set;
import java.util.TreeSet;

/** The open stages as saved with the world (in the overworld's data folder). */
final class StageData extends SavedData {
    static final String NAME = "divine_core_stages";
    /** where divine_worldgen's stand-in list kept them, in the same format */
    static final String OLD_NAME = "divine_worldgen_stages";

    final Set<String> stages = new TreeSet<>();

    static StageData load(CompoundTag tag) {
        StageData d = new StageData();
        for (Tag t : tag.getList("unlocked", Tag.TAG_STRING)) d.stages.add(t.getAsString());
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (String s : stages) list.add(StringTag.valueOf(s));
        tag.put("unlocked", list);
        return tag;
    }
}
