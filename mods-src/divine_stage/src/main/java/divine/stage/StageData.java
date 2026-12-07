package divine.stage;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;

/** The open stages as saved with the world (in the overworld's data folder). */
final class StageData extends SavedData {
    static final String NAME = "divine_stage";
    /** where they were kept before, in the same format: by divine_core (this mod's name until D-040), and by divine_worldgen's stand-in list */
    static final String[] OLD_NAMES = { "divine_core_stages", "divine_worldgen_stages" };

    /**
     * In the order they opened, the first first (a stage opened again goes to the end), and saved in that order: where
     * two open stages set the same value, the stage opened last wins (D-044). Worlds saved before kept them sorted.
     */
    final Set<String> stages = new LinkedHashSet<>();
    /** stages whose trigger fired while a stage they require was still closed: they open when it does */
    final Set<String> fired = new TreeSet<>();

    static StageData load(CompoundTag tag) {
        StageData d = new StageData();
        for (Tag t : tag.getList("unlocked", Tag.TAG_STRING)) d.stages.add(t.getAsString());
        for (Tag t : tag.getList("fired", Tag.TAG_STRING)) d.fired.add(t.getAsString());
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (String s : stages) list.add(StringTag.valueOf(s));
        tag.put("unlocked", list);
        ListTag waiting = new ListTag();
        for (String s : fired) waiting.add(StringTag.valueOf(s));
        tag.put("fired", waiting);
        return tag;
    }
}
