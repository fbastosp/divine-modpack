package divine.tools.testkit;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.village.VillageSiege;
import net.minecraft.world.entity.npc.CatSpawner;
import net.minecraft.world.entity.npc.WanderingTraderSpawner;
import net.minecraft.world.level.CustomSpawner;
import net.minecraft.world.level.levelgen.PatrolSpawner;
import net.minecraft.world.level.levelgen.PhantomSpawner;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import java.util.TreeMap;

/**
 * The mobs that come by themselves (/testkit spawners ...): phantoms, patrols, village cats, zombie sieges and the
 * wandering trader, each run by a spawner of the game's in the level's own list. Left to themselves they take minutes to
 * days. Hurried, every one of them that a level holds is due at every tick, and only the waiting is cut: where, when in
 * the day, near whom and by what chance stay the game's own. It asks each level what it holds, so it judges the overworld
 * and any other dimension alike and names no mod of ours.
 * <p>
 * What came is counted by dimension, kind and the reason the game gives. Server thread; forgotten when the server stops
 * (C-08).
 */
final class SpawnerChecks {
    private static final Field LIST = field(ServerLevel.class, "f_8558_"), PHANTOMS = field(PhantomSpawner.class, "f_64573_"), PATROLS = field(PatrolSpawner.class, "f_64562_"),
            CATS = field(CatSpawner.class, "f_35324_"), TRADER_TICK = field(WanderingTraderSpawner.class, "f_35910_"), TRADER_DAY = field(WanderingTraderSpawner.class, "f_35911_"),
            SIEGE = field(VillageSiege.class, "f_26999_");
    /** the siege's own word for "tonight": the game says it once in ten nights, at midnight */
    private static final int TONIGHT = 1;

    private static int hurried;
    private static boolean counting;
    private static final Map<String, Integer> COUNTS = new TreeMap<>();

    private SpawnerChecks() { }

    private static Field field(Class<?> c, String name) { return ObfuscationReflectionHelper.findField(c.asSubclass(Object.class), name); }

    @SuppressWarnings("unchecked")
    private static List<CustomSpawner> of(ServerLevel level) throws IllegalAccessException { return (List<CustomSpawner>) LIST.get(level); }

    /** For so many ticks from now every spawner of every level is due; the count begins again. */
    static String hurry(int ticks) {
        hurried = ticks;
        counting = true;
        COUNTS.clear();
        return "the game's spawners are due at every tick, for " + ticks + " ticks";
    }

    static void tickStarts(MinecraftServer server) {
        if (hurried <= 0) return;
        hurried--;
        try {
            for (ServerLevel level : server.getAllLevels()) for (CustomSpawner s : of(level)) {
                if (s instanceof PhantomSpawner) PHANTOMS.setInt(s, 0);
                else if (s instanceof PatrolSpawner) PATROLS.setInt(s, 0);
                else if (s instanceof CatSpawner) CATS.setInt(s, 0);
                else if (s instanceof WanderingTraderSpawner) { TRADER_TICK.setInt(s, 1); TRADER_DAY.setInt(s, 0); }
                else if (s instanceof VillageSiege && !level.isDay() && ((Enum<?>) SIEGE.get(s)).ordinal() != TONIGHT) SIEGE.set(s, SIEGE.getType().getEnumConstants()[TONIGHT]);
            }
        } catch (IllegalAccessException ex) {
            hurried = 0;
            DivineTestkit.LOG.error("divine_testkit: can't reach the game's spawners", ex);
        }
    }

    static void joined(EntityJoinLevelEvent e) {
        if (!counting || e.loadedFromDisk() || !(e.getLevel() instanceof ServerLevel level) || !(e.getEntity() instanceof Mob mob)) return;
        COUNTS.merge(level.dimension().location() + " " + ForgeRegistries.ENTITY_TYPES.getKey(mob.getType()) + " " + (mob.getSpawnType() == null ? "?" : mob.getSpawnType().name().toLowerCase(Locale.ROOT)), 1, Integer::sum);
    }

    static String counts() {
        StringJoiner out = new StringJoiner("; ");
        COUNTS.forEach((k, n) -> out.add(k + " " + n));
        return "came since: " + (COUNTS.isEmpty() ? "nothing" : out) + (hurried > 0 ? " (hurried for " + hurried + " ticks more)" : "");
    }

    /** What each level's own spawners cost a tick as things stand (nobody there, somebody there): the mean of many. Their clocks run on by as much. */
    static String cost(MinecraftServer server) {
        StringJoiner out = new StringJoiner("; ");
        int rounds = 50_000;
        for (ServerLevel level : server.getAllLevels()) {
            for (int i = 0; i < rounds; i++) level.tickCustomSpawners(true, true); // warmed up first
            long t0 = System.nanoTime();
            for (int i = 0; i < rounds; i++) level.tickCustomSpawners(true, true);
            out.add(String.format(Locale.ROOT, "%s %.0f ns a tick (%d players there)", level.dimension().location(), (System.nanoTime() - t0) / (double) rounds, level.players().size()));
        }
        return "spawners: " + out;
    }

    /** The player hasn't slept for so long (ticks): what phantoms go by. */
    static String tired(ServerPlayer player, int ticks) {
        player.getStats().setValue(player, Stats.CUSTOM.get(Stats.TIME_SINCE_REST), ticks);
        return player.getGameProfile().getName() + " hasn't slept for " + ticks + " ticks";
    }

    /** The world's clock and weather, as saved: "day 1, time 13, clear". */
    static String sky(MinecraftServer server) {
        ServerLevelData d = server.getWorldData().overworldData();
        return "day " + d.getDayTime() / 24000 + ", time " + d.getDayTime() % 24000 + ", " + (d.isThundering() && d.isRaining() ? "thunder" : d.isRaining() ? "rain" : "clear");
    }

    static void forget() {
        hurried = 0;
        counting = false;
        COUNTS.clear();
    }
}
