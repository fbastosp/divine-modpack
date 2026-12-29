package divine.worldgen;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.ServerLevelData;

/**
 * When a copy's wandering trader is next due, saved with the copy (D-094). The game keeps the overworld's in the
 * world's own file and throws every other dimension's away; a copy's spawner would then wait a full day again each time
 * the world is opened, and whoever plays an hour at a time would hardly ever meet the trader there.
 * <p>
 * Two numbers, as the game has them: ticks until the next try, and that try's chance in a hundred. Server thread.
 */
final class TraderClock extends SavedData {
    private static final String NAME = "divine_worldgen_trader";

    /** 0 and 0, as in a new world: the game's spawner then begins with its own first values. */
    private int delay, chance;

    /** What the game's trader spawner reads and writes its clock through: the copy's level data, with a clock that lasts. */
    static ServerLevelData of(ServerLevel level) {
        TraderClock clock = clock(level);
        return new DerivedLevelData(level.getServer().getWorldData(), level.getServer().getWorldData().overworldData()) {
            @Override public int getWanderingTraderSpawnDelay() { return clock.delay; }
            @Override public void setWanderingTraderSpawnDelay(int ticks) { clock.delay = ticks; clock.setDirty(); }
            @Override public int getWanderingTraderSpawnChance() { return clock.chance; }
            @Override public void setWanderingTraderSpawnChance(int percent) { clock.chance = percent; clock.setDirty(); }
        };
    }

    private static TraderClock clock(ServerLevel level) { return level.getDataStorage().computeIfAbsent(TraderClock::load, TraderClock::new, NAME); }

    static String describe(ServerLevel level) {
        TraderClock c = clock(level);
        return "its trader's next try in about " + c.delay + " ticks, at " + c.chance + "%";
    }

    static TraderClock load(CompoundTag tag) {
        TraderClock c = new TraderClock();
        c.delay = tag.getInt("delay");
        c.chance = tag.getInt("chance");
        return c;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("delay", delay);
        tag.putInt("chance", chance);
        return tag;
    }
}
