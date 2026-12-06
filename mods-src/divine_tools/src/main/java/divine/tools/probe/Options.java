package divine.tools.probe;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;

/** Dump options, read from {@code divine_probe/options.properties} (written by tools\balance.ps1). */
final class Options {
    int budgetMs = 200;            // server-thread time per tick spent on the dump
    int lootRolls = 100;           // simulated kills per mob loot table
    int bossLootRolls = 400;       // ...per boss loot table
    boolean kills = true;          // real kill test for bosses (captures drops made in code, not by loot tables)
    double killMinHealth = 100;    // a mob with at least this much max health counts as a boss candidate
    int killWindowTicks = 400;     // how long drops are collected after a kill (death animations)
    int killBatch = 8;             // bosses killed at the same time, each in its own spot
    int arenaTicks = 300;          // before the kill, each boss fights a target dummy this long; its hits are recorded (0 = off)
    String spawnType = "COMMAND";  // MobSpawnType used for the "as spawned" stats (COMMAND = like /summon)
    boolean resume = true;         // skip phases whose output already exists (after a crash and restart)
    Set<String> killExtra = new LinkedHashSet<>();  // extra entity ids for the kill test
    Set<String> skip = new LinkedHashSet<>();       // entity ids never spawned (e.g. crashed the server before)

    static Options load(Path file) {
        Options o = new Options();
        if (!Files.isRegularFile(file)) return o;
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { p.load(r); } catch (IOException e) { return o; }
        o.budgetMs = intOf(p, "budgetMs", o.budgetMs);
        o.lootRolls = intOf(p, "lootRolls", o.lootRolls);
        o.bossLootRolls = intOf(p, "bossLootRolls", o.bossLootRolls);
        o.kills = Boolean.parseBoolean(p.getProperty("kills", String.valueOf(o.kills)));
        o.killMinHealth = Double.parseDouble(p.getProperty("killMinHealth", String.valueOf(o.killMinHealth)));
        o.killWindowTicks = intOf(p, "killWindowTicks", o.killWindowTicks);
        o.killBatch = Math.max(1, intOf(p, "killBatch", o.killBatch));
        o.arenaTicks = Math.max(0, intOf(p, "arenaTicks", o.arenaTicks));
        o.spawnType = p.getProperty("spawnType", o.spawnType).trim();
        o.resume = Boolean.parseBoolean(p.getProperty("resume", String.valueOf(o.resume)));
        o.killExtra = list(p.getProperty("killExtra", ""));
        o.skip = list(p.getProperty("skip", ""));
        return o;
    }

    private static int intOf(Properties p, String k, int def) {
        try { return Integer.parseInt(p.getProperty(k, String.valueOf(def)).trim()); } catch (NumberFormatException e) { return def; }
    }

    private static Set<String> list(String s) {
        Set<String> out = new LinkedHashSet<>();
        Arrays.stream(s.split("[,\\s]+")).map(String::trim).filter(x -> !x.isEmpty()).forEach(out::add);
        return out;
    }
}
