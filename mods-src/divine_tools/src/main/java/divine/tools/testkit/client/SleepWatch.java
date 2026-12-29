package divine.tools.testkit.client;

import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A night slept through as the player's game shows it, tick by tick (the client driver's step "sleep"): in bed, awake
 * again, and when the sky turned to morning. The server says the time once a second, so between waking and morning there
 * is up to a second of night: this says how long it was, in any dimension. One at a time. Client thread.
 */
final class SleepWatch {
    private record Seen(boolean inBed, long time) { }

    private static List<Seen> seen;

    private SleepWatch() { }

    static void start() { seen = new ArrayList<>(); }

    static void clientTick(Minecraft mc) {
        if (seen != null && mc.player != null && mc.level != null) seen.add(new Seen(mc.player.isSleeping(), mc.level.getDayTime()));
    }

    static String stop(String name) {
        List<Seen> s = seen;
        seen = null;
        if (s == null) return "sleep \"" + name + "\": nothing was being watched";
        int bed = -1, awake = -1, morning = -1;
        for (int i = 0; i < s.size(); i++) {
            if (s.get(i).inBed && bed < 0) bed = i;
            if (bed >= 0 && awake < 0 && !s.get(i).inBed) awake = i;
            if (i > 0 && morning < 0 && s.get(i).time - s.get(i - 1).time > 1000) morning = i;
        }
        if (bed < 0) return "sleep \"" + name + "\": never in bed";
        return String.format(Locale.ROOT, "sleep \"%s\": %s ticks in bed; %s; day %d before, day %d after", name, awake < 0 ? "still in it, " + (s.size() - bed) : String.valueOf(awake - bed),
                morning < 0 ? "no morning" : "the sky turned " + (morning - awake) + " ticks after waking, from " + s.get(morning - 1).time % 24000 + " to " + s.get(morning).time % 24000 + " in one step",
                s.get(0).time / 24000, s.get(s.size() - 1).time / 24000);
    }
}
