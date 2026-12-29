package divine.scaling;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * How old vanilla takes the world to be, where the design says so (D-109). The game gives mobs more and better gear, and
 * zombies leaders, the older the world (from day 3 to day 63) and the longer somebody has been in a place (up to 50
 * hours): its local difficulty (DifficultyInstance). That is difficulty by time played, which this pack rules out
 * (D-039). A design gives a number instead, from the start or from a stage on: 0 as in a new world, 1 as in the oldest,
 * and the stage opened last wins (D-044). Where none is in force, nothing changes (D-032).
 * <p>
 * Asked at the one place the game works it out, and at the one it uses while land is made (mixin/LevelMixin,
 * mixin/WorldGenRegionMixin). Threads: written on the server thread; read there and while land is made, one number.
 */
public final class WorldAge {
    /** the days and the time in a place at which the game's own sum stops growing, in ticks */
    private static final long FIRST = 72_000, DAYS = 1_440_000, LIVED = 3_600_000;

    /** "" (the start) or a stage -> its number */
    private static Map<String, Double> said = Map.of();
    /** in force now; below 0: the design says nothing */
    private static volatile double age = -1;

    private WorldAge() { }

    /** Reads {"from_start": 0, "by_stage": {"stage": 0.5}} (null: none). A number that can't be read is left out and said. */
    static void settings(JsonObject o, List<String> problems) {
        Map<String, Double> read = new HashMap<>();
        if (o != null) {
            if (o.has("from_start")) read("", o.get("from_start"), read, problems);
            if (o.has("by_stage") && o.get("by_stage").isJsonObject())
                for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("by_stage").entrySet()) read(e.getKey(), e.getValue(), read, problems);
        }
        said = Map.copyOf(read);
    }

    private static void read(String stage, JsonElement e, Map<String, Double> into, List<String> problems) {
        try {
            double v = e.getAsDouble();
            if (v >= 0 && v <= 1) { into.put(stage, v); return; }
        } catch (RuntimeException notANumber) { /* said below, like any other that isn't one from 0 to 1 */ }
        problems.add("world_age, " + (stage.isEmpty() ? "from the start" : stage) + ": a number from 0 (a new world) to 1 (the oldest) was expected, got " + e);
    }

    /** The stages changed: which number is in force. */
    static void follow(List<String> openInOrder) {
        double now = said.getOrDefault("", -1.0);
        for (String stage : openInOrder) now = said.getOrDefault(stage, now);
        age = now;
    }

    /** The world's days, in ticks, as the game's sum should take them. */
    public static long days(long ticks) {
        double a = age;
        return a < 0 ? ticks : FIRST + Math.round(a * DAYS);
    }

    /** The time somebody has been in a place, in ticks, as the game's sum should take it. */
    public static long lived(long ticks) {
        double a = age;
        return a < 0 ? ticks : Math.round(a * LIVED);
    }

    /** The server stopped (C-08): the next world's stages say it again. */
    static void forget() { age = -1; }

    static String summary() { return age < 0 ? "vanilla's local difficulty as vanilla has it" : "vanilla's mobs as in a world of age " + Change.plain(age) + " (0 new, 1 the oldest)"; }
}
