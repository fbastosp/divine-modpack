import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Checks a run of tools\strength-test.ps1 (how strong mobs are, step 5, divine_scaling) against a design, and writes the
 * report.
 *
 * Usage: java tools/StrengthTest.java RUN_DIR CONFIG_DIR OUT_MD [TITLE]
 *
 * RUN_DIR holds phases.txt (one line per phase: NAME|stage,stage in the order they were opened), data\ (what the test mod
 * read of the creatures: strength-PHASE-mobs.json, -nether-mobs, -end-mobs, -kept, -wither, -raid, -sight; and what
 * /divine strength said, PHASE.txt) and server*.log. CONFIG_DIR is the generator's output for the design being checked.
 *
 * What each creature should have is worked out here again, by itself (nothing of divine_scaling's code): for each stat, going
 * back from the stage opened last, the first section with a line that names the creature and gives that stat; in it, the
 * line that names it most precisely (an id, a pattern, a #tag, a mod, everything), then one for this dimension before one for
 * all, then the last written. Checks, for every kind of living creature in every phase with rules:
 *  1. each stat is exactly what the game's own sum gives with the design's number on it (within the limits the game had),
 *     as it joins and half a second later; where the design says nothing, nothing of ours is on it;
 *  2. a creature that is full without rules is full with them; one that isn't has the same share of its health;
 *  3. without our number, the stat is what it was with no rules (what differs between two runs without rules is random);
 *  4. one given `sight` hunts from that far (or the share of it that its own behaviour takes, as a llama's quarter);
 *  5. creatures that stay have the same strength after every stage, after a portal and after a restart;
 *  6. the Wither summoned from blocks is full when it is done charging; a raid counts what its raiders have; a creature
 *     notices a player from its distance and not from farther;
 *  7. vanilla's local difficulty is the game's own sum with the world's age the design gives (D-109), and zombies wear
 *     armour and lead others as often as it says;
 *  8. every hit in the fights (each kind against a still villager) is what the design makes of it: before our change and
 *     after it, by the number of the creature the hit names, or of the one that fights there when it names none; an effect at
 *     work on the villager (poison, burning) is left alone. An arrow counts for its shooter when that is gone;
 *  9. the log says every number that the game's limit cut, and no other; no error of ours; a line that names nobody names
 *     a mod that isn't installed.
 * Pure ASCII (Java 17 reads source files as Windows-1252).
 */
public class StrengthTest {
    /** what a mob does, beside its stats: it carries the number, and the game's stats don't show it */
    static final List<String> DEEDS = List.of("damage");
    static final String OURS = "divine_scaling", HEALTH = "minecraft:generic.max_health", SIGHT = "minecraft:generic.follow_range";
    static final Map<String, List<String>> WORDS = Map.of("health", List.of(HEALTH), "armor", List.of("minecraft:generic.armor"),
            "toughness", List.of("minecraft:generic.armor_toughness"), "speed", List.of("minecraft:generic.movement_speed", "minecraft:generic.flying_speed"),
            "knockback_resistance", List.of("minecraft:generic.knockback_resistance"), "sight", List.of(SIGHT));

    // ------------------------------------------------------------------ the design
    record Num(boolean add, double n) {
        boolean nothing() { return n == (add ? 0 : 1); }
        public String toString() { return add ? (n < 0 ? "" : "+") + show(n) : "x" + show(n); }
    }
    record Line(String match, List<String> dims, Map<String, Num> gives) { }
    /** "" (the start) or a stage -> its lines */
    static final Map<String, List<Line>> SECTIONS = new LinkedHashMap<>();

    /** "" (the start) or a stage -> how old vanilla should take the world to be (D-109) */
    static final Map<String, Double> AGES = new LinkedHashMap<>();

    static void readDesign(Path cfg) throws Exception {
        Map<String, Object> all = json(cfg.resolve("config").resolve("divine_scaling.json")), mobs = map(all.get("mobs")), ages = map(all.get("world_age"));
        if (ages != null && ages.get("from_start") != null) AGES.put("", (Double) ages.get("from_start"));
        if (ages != null && ages.get("by_stage") != null) map(ages.get("by_stage")).forEach((stage, v) -> AGES.put(stage, (Double) v));
        SECTIONS.put("", lines(mobs.get("from_start")));
        map(mobs.get("by_stage")).forEach((stage, l) -> SECTIONS.put(stage, lines(l)));
    }

    static List<Line> lines(Object o) {
        List<Line> out = new ArrayList<>();
        for (Object x : list(o)) {
            Map<String, Object> l = map(x);
            Map<String, Num> gives = new TreeMap<>();
            map(l.get("gives")).forEach((word, v) -> {
                Map<String, Object> n = map(v);
                Num num = n.containsKey("times") ? new Num(false, (Double) n.get("times")) : new Num(true, (Double) n.get("add"));
                for (String stat : WORDS.getOrDefault(word, List.of(word))) gives.put(stat, num);
            });
            List<String> dims = new ArrayList<>();
            for (Object d : list(l.get("dimensions"))) dims.add(String.valueOf(d));
            out.add(new Line(String.valueOf(l.get("match")), dims, gives));
        }
        return out;
    }

    /** How precisely a line names this creature: 0 not at all, 1 everything, 2 its mod, 3 a #tag, 4 a pattern, 5 its id. */
    static int precision(String match, String id, Set<String> tags) {
        if (match.matches("\\*+(:\\*+)?")) return 1;
        if (match.startsWith("#")) return tags.contains(match.substring(1)) ? 3 : 0;
        if (match.contains("*")) {
            StringBuilder re = new StringBuilder();
            for (char c : match.toCharArray()) re.append(c == '*' ? ".*" : "\\Q" + c + "\\E");
            return id.matches(re.toString()) ? 4 : 0;
        }
        if (match.contains(":")) return match.equals(id) ? 5 : 0;
        return id.startsWith(match + ":") ? 2 : 0;
    }

    static boolean here(Line l, String dim) {
        if (!l.dims().isEmpty()) return l.dims().contains(dim);
        return precision(l.match(), "?", Set.of()) != 1 || List.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end").contains(dim) || dim.startsWith("divine_worldgen:");
    }

    /** The number the design has in force for one stat of one creature, or null. */
    static Num wanted(String stat, String id, Set<String> tags, String dim, List<String> open) {
        List<String> back = new ArrayList<>(List.of(""));
        back.addAll(open);
        Collections.reverse(back);
        for (String section : back) {
            Num best = null;
            int bestScore = -1;
            int n = 0;
            for (Line l : SECTIONS.getOrDefault(section, List.of())) {
                n++;
                int p = precision(l.match(), id, tags);
                if (p == 0 || !here(l, dim) || !l.gives().containsKey(stat)) continue;
                int score = p * 1_000_000 + (l.dims().isEmpty() ? 0 : 100_000) + n;
                if (score > bestScore) { bestScore = score; best = l.gives().get(stat); }
            }
            if (best != null) return best;
        }
        return null;
    }

    // ------------------------------------------------------------------ the game's sum
    /** base plus what is added; plus shares of that; times what multiplies all. {@code on}: [name, operation, amount]; ours left out; {@code num}: put on instead. */
    static double sum(double base, List<Object> on, Num num) {
        double added = base + (num != null && num.add() ? num.n() : 0), shares = 0, times = num != null && !num.add() ? num.n() : 1;
        for (Object o : on) {
            List<Object> m = list(o);
            if (OURS.equals(m.get(0))) continue;
            double a = (Double) m.get(2);
            switch (String.valueOf(m.get(1))) {
                case "ADDITION" -> added += a;
                case "MULTIPLY_BASE" -> shares += a;
                default -> times *= 1 + a;
            }
        }
        return added * (1 + shares) * times;
    }

    static boolean same(double a, double b) { return Math.abs(a - b) <= 1e-6 * Math.max(1, Math.max(Math.abs(a), Math.abs(b))); }

    // ------------------------------------------------------------------ the checks
    static final List<String> failures = new ArrayList<>(), notes = new ArrayList<>();
    static final Map<String, int[]> tally = new LinkedHashMap<>();
    /** how many failures of each check are listed: java -Dshown=100000 for all of them */
    static final int SHOWN = Integer.getInteger("shown", 12);
    static final Map<String, Map<String, Object>> CUT = new TreeMap<>();

    static boolean check(String what, boolean ok, String detail) {
        int[] t = tally.computeIfAbsent(what, k -> new int[2]);
        t[0]++;
        if (!ok) { t[1]++; if (t[1] <= SHOWN) failures.add(what + ": " + detail); else if (t[1] == SHOWN + 1) failures.add(what + ": ... and more"); }
        return ok;
    }

    static final String STAT = "each stat is what the design says", NOTHING = "nothing of ours where the design says nothing", FULL = "full as without rules, or the same share",
            WITHOUT = "without our number, the stat is as with no rules", HUNT = "one given sight hunts from that far", CARRY = "it carries the design's number for what it does", HIT = "each hit is what the design makes of it", LATER = "half a second later it still has it";

    /** id -> what the readings without rules gave, in every dimension: stat -> the value(s). More than one: random, or by the place */
    static final Map<String, Map<String, Set<String>>> YARD = new TreeMap<>();
    static final Map<String, Map<String, Object>> YARD_READ = new TreeMap<>();
    static final Map<String, Map<String, Set<String>>> SEEN = new TreeMap<>();
    static int kinds;

    static void yardstick(Map<String, Object> dump) {
        String dim = String.valueOf(dump.get("dimension"));
        for (Object o : list(dump.get("mobs"))) {
            Map<String, Object> m = map(o);
            if (m.get("spawned") == null) continue;
            String key = m.get("id") + "|" + dim;
            YARD_READ.putIfAbsent(key, m);
            map(map(m.get("spawned")).get("stats")).forEach((stat, v) -> YARD.computeIfAbsent(String.valueOf(m.get("id")), k -> new TreeMap<>()).computeIfAbsent(stat, k -> new TreeSet<>()).add(show(sum((Double) map(v).get("base"), list(map(v).get("on")), null))));
        }
    }

    static void phase(String name, List<String> open, Map<String, Object> dump) {
        String dim = String.valueOf(dump.get("dimension")), where = name + ", " + dim.replace("minecraft:", "");
        Map<String, Object> limits = map(dump.get("limits"));
        int n = 0;
        for (Object o : list(dump.get("mobs"))) {
            Map<String, Object> m = map(o);
            String id = String.valueOf(m.get("id")), key = id + "|" + dim, at = where + ", " + id;
            Map<String, Object> yard = YARD_READ.get(key);
            if (m.get("spawned") == null) {
                check("spawns as it does without rules", yard == null, at + ": " + m.get("error"));
                continue;
            }
            n++;
            Set<String> tags = new TreeSet<>();
            for (Object t : list(m.get("tags"))) tags.add(String.valueOf(t));
            boolean named = !id.equals("minecraft:armor_stand"); // not a creature: left alone whatever the design says
            Map<String, Object> spawned = map(m.get("spawned")), later = map(m.get("later"));
            boolean alive = Boolean.TRUE.equals(m.get("alive")), hurt = Boolean.TRUE.equals(m.get("hurt"));
            map(spawned.get("stats")).forEach((stat, v) -> {
                Num num = named ? wanted(stat, id, tags, dim, open) : null;
                stat(STAT, at, stat, map(v), num, limits, id);
                Map<String, Object> after = later == null || !alive ? null : map(map(later.get("stats")).get(stat));
                if (after != null) stat(LATER, at, stat, after, num, limits, id);
                SEEN.computeIfAbsent(key, k -> new TreeMap<>()).computeIfAbsent(stat, k -> new TreeSet<>()).add(show(sum((Double) map(v).get("base"), list(map(v).get("on")), null)));
            });
            for (String deed : DEEDS) {
                Num num = named ? wanted(deed, id, tags, dim, open) : null;
                Map<String, Object> carries = spawned.get("carries") == null ? null : map(map(spawned.get("carries")).get(deed));
                check(CARRY, num == null || num.nothing() ? carries == null : carries != null && same((Double) carries.getOrDefault(num.add() ? "add" : "times", Double.NaN), num.n()), at + ", " + deed + ": " + num + " wanted, carries " + carries);
            }
            double health = (Double) spawned.get("health"), max = (Double) spawned.get("maxHealth");
            if (yard != null) {
                Map<String, Object> y = map(yard.get("spawned"));
                double yh = (Double) y.get("health"), ym = (Double) y.get("maxHealth");
                boolean full = yh >= ym - 1e-3;
                // its own maximum may differ from last time by chance; a zombie born a leader gets a higher one without being filled up
                Map<String, Object> hs = map(map(spawned.get("stats")).get(HEALTH));
                double own = hs == null ? ym : sum((Double) hs.get("base"), list(hs.get("on")), null);
                boolean asLeader = !same(own, ym) && Math.abs(health / max - Math.min(1, yh / own)) < 0.02;
                check(FULL, asLeader || (full ? health >= max - 1e-3 * max : Math.abs(health / max - yh / ym) < 0.02 || random(id, HEALTH)), at + ": " + show(health) + " of " + show(max) + "; without rules " + show(yh) + " of " + show(ym));
                Map<String, Object> yl = map(yard.get("later"));
                if (full && later != null && yl != null && alive && !hurt && (Double) yl.get("health") >= (Double) yl.get("maxHealth") - 1e-3)
                    check(LATER, (Double) later.get("health") >= Math.min(health, (Double) later.get("maxHealth")) * 0.98, at + ": health " + show((Double) later.get("health")) + " of " + show((Double) later.get("maxHealth")) + ", unhurt");
            }
            Num sight = named ? wanted(SIGHT, id, tags, dim, open) : null;
            if (sight != null && !sight.nothing() && spawned.get("hunts") != null) {
                double far = (Double) map(map(spawned.get("stats")).get(SIGHT)).get("value");
                List<Object> hunts = list(spawned.get("hunts")), before = yard == null ? List.of() : list(map(yard.get("spawned")).get("hunts"));
                double base = yard == null ? 0 : (Double) map(map(map(yard.get("spawned")).get("stats")).get(SIGHT)).get("base");
                boolean judged = hunts.size() == before.size() && base > 0, ok = judged; // the game sets them from the base, as the creature is made
                for (int k = 0; judged && k < hunts.size(); k++) ok &= same((Double) hunts.get(k), far * (Double) before.get(k) / base);
                String how = at + ": sees " + show(far) + " far, hunts from " + hunts + "; without rules it sees " + show(base) + " and hunts from " + before;
                if (judged) check(HUNT, ok, how); else notes.add(how + " (not judged)");
            }
        }
        kinds = Math.max(kinds, n);
        check("every phase read the creatures", n > 50, where + ": only " + n);
    }

    static boolean random(String id, String stat) { Set<String> s = YARD.getOrDefault(id, Map.of()).get(stat); return s != null && s.size() > 1; }

    static void stat(String what, String at, String stat, Map<String, Object> v, Num num, Map<String, Object> limits, String id) {
        List<Object> on = list(v.get("on"));
        long ours = on.stream().filter(m -> OURS.equals(list(m).get(0))).count();
        double base = (Double) v.get("base"), value = (Double) v.get("value");
        if (num == null || num.nothing()) {
            check(NOTHING, ours == 0, at + ", " + stat + ": carries " + on);
            num = null;
        } else if (!check(what, ours == 1, at + ", " + stat + ": " + num + " wanted, carries " + (ours == 0 ? "nothing of ours" : on))) return;
        double free = sum(base, on, num);
        List<Object> limit = list(limits.get(stat));
        double min = limit.isEmpty() ? Double.NEGATIVE_INFINITY : (Double) limit.get(0), max = limit.isEmpty() ? Double.POSITIVE_INFINITY : (Double) limit.get(1);
        double should = Math.max(min, Math.min(max, free));
        check(what, same(value, should), at + ", " + stat + ": " + show(value) + ", should be " + show(should) + (num == null ? "" : " (" + num + ")"));
        if (num != null && free > max * (1 + 1e-9)) CUT.computeIfAbsent(id + ", " + stat, k -> new TreeMap<>()).put(show(free) + " wanted, " + show(max) + " allowed", at);
    }

    static void withoutOurs() {
        SEEN.forEach((key, stats) -> stats.forEach((stat, values) -> {
            Set<String> yard = YARD.getOrDefault(key.substring(0, key.indexOf('|')), Map.of()).get(stat);
            if (yard == null || yard.size() != 1) return; // random, or not there without rules
            check(WITHOUT, values.contains(yard.iterator().next()), key.replace("|", ", ") + ", " + stat + ": " + values + ", with no rules " + yard);
        }));
    }

    static void kept(Path data, List<String> labels) throws Exception {
        Map<String, Map<String, Object>> first = null;
        for (String label : labels) {
            Map<String, Object> f = json(data.resolve("strength-" + label + "-kept.json"));
            if (f == null) { check("creatures that stay keep their strength", false, label + ": not read"); continue; }
            Map<String, Map<String, Object>> now = new TreeMap<>();
            for (Object o : list(f.get("mobs"))) now.put(String.valueOf(map(o).get("uuid")), map(o));
            if (first == null) {
                first = now;
                check("creatures that stay keep their strength", now.size() >= 8, label + ": only " + now.size() + " stay");
                continue;
            }
            check("creatures that stay keep their strength", now.keySet().equals(first.keySet()), label + ": " + now.size() + " of " + first.size() + " are there");
            for (Map.Entry<String, Map<String, Object>> e : now.entrySet()) {
                Map<String, Object> was = first.get(e.getKey());
                if (was == null) continue;
                Map<String, Object> a = map(was.get("spawned")), b = map(e.getValue().get("spawned"));
                String diff = "";
                for (String k : List.of("health", "maxHealth")) if (!same((Double) a.get(k), (Double) b.get(k))) diff += k + " " + show((Double) a.get(k)) + " -> " + show((Double) b.get(k)) + "; ";
                for (Map.Entry<String, Object> s : map(a.get("stats")).entrySet()) {
                    Map<String, Object> then = map(s.getValue()), after = map(map(b.get("stats")).get(s.getKey()));
                    if (after == null || !same((Double) then.get("value"), (Double) after.get("value"))) diff += s.getKey() + " " + show((Double) then.get("value")) + " -> " + (after == null ? "gone" : show((Double) after.get("value"))) + "; ";
                }
                if (!String.valueOf(a.get("carries")).equals(String.valueOf(b.get("carries")))) diff += "carries " + a.get("carries") + " -> " + b.get("carries") + "; ";
                if (!String.valueOf(a.get("hunts")).equals(String.valueOf(b.get("hunts")))) diff += "hunts from " + a.get("hunts") + " -> " + b.get("hunts") + "; ";
                check("creatures that stay keep their strength", diff.isEmpty(), label + ", " + e.getValue().get("id") + " in " + e.getValue().get("dimension") + ": " + diff);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        Path run = Paths.get(args[0]), cfg = Paths.get(args[1]), out = Paths.get(args[2]);
        String title = args.length > 3 ? args[3] : run.getFileName().toString();
        readDesign(cfg);
        Path data = run.resolve("data");
        Map<String, List<String>> phases = new LinkedHashMap<>();
        for (String line : Files.readAllLines(run.resolve("phases.txt"), StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            String[] p = line.trim().split("\\|", -1);
            List<String> open = new ArrayList<>();
            for (String s : p[1].split(",")) if (!s.isBlank()) open.add(s.trim());
            phases.put(p[0], open);
        }
        String[] places = { "-mobs", "-nether-mobs", "-end-mobs" };
        for (String name : phases.keySet()) if (name.startsWith("norules")) for (String place : places) {
            Map<String, Object> d = json(data.resolve("strength-" + name + place + ".json"));
            if (d != null) yardstick(d);
        }
        if (YARD.isEmpty()) throw new IllegalStateException("no reading without rules: nothing to compare with");
        List<String> keptLabels = new ArrayList<>(), rows = new ArrayList<>(), singles = new ArrayList<>();
        for (Map.Entry<String, List<String>> p : phases.entrySet()) {
            String name = p.getKey();
            int read = 0;
            for (String place : places) {
                Map<String, Object> d = json(data.resolve("strength-" + name + place + ".json"));
                if (d == null) continue;
                read++;
                if (!name.startsWith("norules")) phase(name, p.getValue(), d);
            }
            if (Files.exists(data.resolve("strength-" + name + "-kept.json"))) keptLabels.add(name);
            Map<String, Object> w = json(data.resolve("strength-" + name + "-wither.json"));
            if (w != null) {
                Map<String, Object> born = map(w.get("born")), ready = map(w.get("ready"));
                String how = name + ": born with " + show((Double) born.get("health")) + " of " + show((Double) born.get("maxHealth")) + ", done charging with " + show((Double) ready.get("health")) + " of " + show((Double) ready.get("maxHealth"));
                singles.add("The Wither from blocks, " + how);
                check("the Wither is full when it is done charging", (Double) ready.get("health") >= (Double) ready.get("maxHealth") - 1e-3, how);
                Num num = wanted(HEALTH, "minecraft:wither", tagsOf("minecraft:wither"), "minecraft:overworld", p.getValue());
                List<Object> limit = list(map(w.get("limits")).get(HEALTH));
                check("the Wither is full when it is done charging", same((Double) ready.get("maxHealth"), Math.min((Double) limit.get(1), name.startsWith("norules") || num == null ? 300 : num.add() ? 300 + num.n() : 300 * num.n())), how + ": not the maximum the design gives");
            }
            Map<String, Object> r = json(data.resolve("strength-" + name + "-raid.json"));
            if (r != null) {
                String how = name + ": counted " + show((Double) r.get("counted")) + ", its " + show((Double) r.get("raiders")) + " raiders have " + show((Double) r.get("have"));
                singles.add("A raid, " + how);
                check("a raid counts what its raiders have", same((Double) r.get("counted"), (Double) r.get("have")) && (Double) r.get("raiders") == 3, how);
            }
            for (String which : List.of("", "-orphan")) {
                Map<String, Object> f = json(data.resolve("strength-" + name + which + "-fight.json"));
                if (f != null) singles.add(fights(name + which, p.getValue(), f));
            }
            Map<String, Object> g = json(data.resolve("strength-" + name + "-gear.json"));
            if (g != null) singles.add(gear(name, p.getValue(), g));
            Map<String, Object> s = json(data.resolve("strength-" + name + "-sight.json"));
            if (s != null) {
                String id = String.valueOf(s.get("id"));
                double base = 0;
                Map<String, Object> y = YARD_READ.get(id + "|minecraft:overworld");
                if (y != null) base = (Double) map(map(map(y.get("spawned")).get("stats")).get(SIGHT)).get("base");
                Num num = name.startsWith("norules") ? null : wanted(SIGHT, id, tagsOf(id), "minecraft:overworld", p.getValue());
                double far = num == null ? base : num.add() ? base + num.n() : base * num.n(), distance = (Double) s.get("distance");
                boolean should = far >= distance;
                String how = name + ": " + id + ", a player " + show(distance) + " blocks away, should see " + show(far) + " far: " + (Boolean.TRUE.equals(s.get("noticed")) ? "noticed after " + show((Double) s.get("ticks")) + " ticks" : "not noticed");
                singles.add(how);
                check("notices a player from its distance and no farther", Boolean.TRUE.equals(s.get("noticed")) == should, how);
            }
            rows.add("| " + name + " | " + (p.getValue().isEmpty() ? "-" : String.join(", ", p.getValue())) + " | " + read + " |");
        }
        withoutOurs();
        kept(data, keptLabels);
        log(run);

        StringBuilder md = new StringBuilder("# How strong mobs are, tested: " + title + "\n\n> Written by `tools\\strength-test.ps1` (`tools\\StrengthTest.java`); not edited by hand. What it checks: `docs/guides/test-tools.md`.\n\n");
        Path desc = run.resolve("server.txt"), design = cfg.resolve("design.txt");
        md.append("Server: ").append(Files.exists(desc) ? Files.readString(desc, StandardCharsets.UTF_8).trim() : "?").append(". Design: `").append(Files.exists(design) ? Files.readString(design, StandardCharsets.UTF_8).trim() : "?").append("`. ")
                .append(kinds).append(" kinds of living creature read in each dimension of each phase.\n\n");
        int failed = 0, total = 0;
        for (int[] t : tally.values()) { total += t[0]; failed += t[1]; }
        md.append(failed == 0 ? "**Every check held** (" + total + ").\n\n" : "**" + failed + " of " + total + " checks failed.**\n\n");
        md.append("| Check | Asked | Failed |\n|---|---:|---:|\n");
        tally.forEach((k, t) -> md.append("| ").append(k).append(" | ").append(t[0]).append(" | ").append(t[1]).append(" |\n"));
        if (!failures.isEmpty()) { md.append("\n## Failed\n"); for (String f : failures) md.append("- ").append(f).append('\n'); }
        md.append("\n## Phases\n\n| Phase | Stages, in the order they opened | Dimensions read |\n|---|---|---:|\n");
        for (String r : rows) md.append(r).append('\n');
        if (!singles.isEmpty()) { md.append("\n## Single cases\n"); for (String s : singles) md.append("- ").append(s).append('\n'); }
        if (!CUT.isEmpty()) { md.append("\n## Cut by the game's limits\n"); CUT.forEach((k, v) -> md.append("- ").append(k).append(": ").append(String.join("; ", v.keySet())).append('\n')); }
        md.append("\n## What it cost\n");
        if (Files.exists(data.resolve("bench.txt"))) md.append("- The note of whose turn it is (Turn), around every creature's and thing's turn: ").append(Files.readString(data.resolve("bench.txt"), StandardCharsets.UTF_8).trim()).append(".\n");
        for (String name : phases.keySet()) { Path t = data.resolve(name + ".txt"); if (Files.exists(t)) md.append("- ").append(name).append(": ").append(Files.readString(t, StandardCharsets.UTF_8).trim()).append('\n'); }
        if (!notes.isEmpty()) { md.append("\n## Noted, not failed\n"); for (String s : new TreeSet<>(notes)) md.append("- ").append(s).append('\n'); }
        if (out.getParent() != null) Files.createDirectories(out.getParent());
        Files.writeString(out, md.toString(), StandardCharsets.UTF_8);
        System.out.println((failed == 0 ? "PASS: " : "FAIL: ") + (total - failed) + " of " + total + " checks held, " + kinds + " kinds of creature -> " + out);
        for (String f : failures) System.out.println("  " + f);
        System.exit(failed == 0 ? 0 : 1);
    }

    /** Every hit of the fights of one phase against the number that should be on it. Returns what the hits were. */
    static String fights(String name, List<String> open, Map<String, Object> f) {
        String dim = String.valueOf(f.get("dimension"));
        boolean rules = !name.startsWith("norules");
        int hits = 0, hitters = 0, unnamed = 0, things = 0, effects = 0, changed = 0;
        Map<String, Integer> missed = new TreeMap<>();
        for (Object o : list(f.get("fights"))) {
            Map<String, Object> fight = map(o);
            String kind = String.valueOf(fight.get("id"));
            if ((Double) fight.get("hits") > 0) hitters++;
            for (Object x : list(fight.get("by"))) {
                Map<String, Object> g = map(x);
                int n = ((Double) g.get("hits")).intValue();
                boolean creature = Boolean.TRUE.equals(g.get("creature")), own = Boolean.TRUE.equals(g.get("own")) && !creature;
                String who = creature ? String.valueOf(g.get("who")) : kind;
                Num num = !rules || own ? null : wanted("damage", who, tagsOf(who), dim, open);
                if (num != null && num.nothing()) num = null;
                hits += n;
                if (own) effects += n; else if (!creature) { if ("-".equals(g.get("who")) && "-".equals(g.get("by"))) unnamed += n; else things += n; }
                if (num != null) changed += n;
                for (Object y : list(g.get("pairs"))) {
                    double before = (Double) list(y).get(0), after = (Double) list(y).get(1), should = num == null ? before : Math.max(0, num.add() ? before + num.n() : before * num.n());
                    if (!check(HIT, Math.abs(after - should) <= 1e-4 * Math.max(1, should), name + ", " + kind + " fights: " + g.get("type") + " by " + g.get("who") + " with " + g.get("by") + (own ? " (an effect at work)" : "") + ": " + show(before) + " became " + show(after) + ", should be " + show(should) + " (" + num + ")"))
                        missed.merge(kind + " " + g.get("type"), 1, Integer::sum);
                }
            }
        }
        check("the fights had hits", hits > 0, name);
        return "Fights, " + name + ": " + hits + " hits by " + hitters + " kinds, " + changed + " of them with a number of the design. By whom, as the game says: a creature " + (hits - unnamed - things - effects) + ", a thing " + things + ", nobody " + unnamed + "; effects at work " + effects + (missed.isEmpty() ? "" : ". Missed: " + missed);
    }

    /** Vanilla's local difficulty as the game sums it up, with the world's age from the design where it gives one; and what zombies wear by it. */
    static String gear(String name, List<String> open, Map<String, Object> g) {
        Double age = name.startsWith("norules") ? null : AGES.get("");
        if (!name.startsWith("norules")) for (String s : open) if (AGES.get(s) != null) age = AGES.get(s);
        double level = (Double) g.get("difficulty"), moon = (Double) g.get("moon");
        double days = age != null ? age : Math.max(0, Math.min(1, ((Double) g.get("days") - 72_000) / 1_440_000)), lived = age != null ? age : Math.min(1, (Double) g.get("lived") / 3_600_000);
        double local = lived * (level == 3 ? 1 : 0.75) + Math.min(moon * 0.25, days * 0.25), should = level * (0.75 + days * 0.25 + (level == 1 ? local / 2 : local));
        double special = should < 2 ? 0 : should > 4 ? 1 : (should - 2) / 2, n = (Double) g.get("zombies");
        String how = name + " (world age " + (age == null ? "as vanilla: day " + show((Double) g.get("days") / 24_000) : show(age)) + "): local difficulty " + show((Double) g.get("effective")) + ", should be " + show(should);
        check("vanilla's local difficulty by the world's age", Math.abs((Double) g.get("effective") - should) < 0.01, how);
        for (Object[] w : new Object[][] { { "armour", 0.15 * special }, { "leaders", 0.05 * special } }) {
            double p = (Double) w[1], got = (Double) g.get((String) w[0]);
            how += "; " + show(got) + " of " + show(n) + " zombies " + (w[0].equals("armour") ? "wear armour" : "lead") + ", about " + show(n * p) + " should";
            check("zombies' gear by the world's age", p == 0 ? got == 0 : Math.abs(got - n * p) <= 4.5 * Math.sqrt(n * p * (1 - p)), how);
        }
        return "Vanilla's gear, " + how;
    }

    static Set<String> tagsOf(String id) {
        Set<String> out = new TreeSet<>();
        Map<String, Object> y = YARD_READ.get(id + "|minecraft:overworld");
        if (y != null) for (Object t : list(y.get("tags"))) out.add(String.valueOf(t));
        return out;
    }

    static void log(Path run) throws Exception {
        List<String> all = new ArrayList<>();
        try (var files = Files.list(run)) { for (Path p : files.filter(f -> f.getFileName().toString().matches("server.*\\.log")).sorted().toList()) all.addAll(Files.readAllLines(p, StandardCharsets.ISO_8859_1)); }
        check("the log", !all.isEmpty(), "no server log");
        Set<String> said = new TreeSet<>();
        for (String l : all) {
            if (!l.contains("divine_scaling")) continue;
            if (l.contains("/ERROR]")) check("no error of ours in the log", false, l);
            if (l.contains("no creature is called that")) check("a line that names nobody names a mod that isn't there", l.contains("isn't installed"), l);
            if (l.contains("none of the creatures it names has")) check("no stat that nobody has", false, l);
            int k = l.indexOf("divine_scaling: ");
            if (l.contains(" wanted, ") && k > 0) said.add(l.substring(k + 16, l.indexOf(": ", k + 16)));
        }
        check("no error of ours in the log", true, "");
        for (String c : CUT.keySet()) check("the log says what the game's limit cut", said.contains(c), c + ": not said");
        for (String c : said) check("the log says what the game's limit cut", CUT.containsKey(c), c + ": said, and nothing was cut");
    }

    // ------------------------------------------------------------------ small things
    static String show(double v) { double r = Math.round(v * 10000) / 10000.0; return r == Math.rint(r) && Math.abs(r) < 1e15 ? String.valueOf((long) r) : String.format(Locale.ROOT, "%s", r); }
    @SuppressWarnings("unchecked") static Map<String, Object> map(Object o) { return (Map<String, Object>) o; }
    @SuppressWarnings("unchecked") static List<Object> list(Object o) { return o == null ? List.of() : (List<Object>) o; }
    static Map<String, Object> json(Path p) throws Exception { return Files.exists(p) ? map(Json.parse(Files.readString(p, StandardCharsets.UTF_8))) : null; }

    // ------------------------------------------------------------------ minimal JSON reader (as in Absence.java)
    static final class Json {
        final String s; int i;
        Json(String s) { this.s = s; }
        static Object parse(String s) { if (!s.isEmpty() && s.charAt(0) == (char) 0xFEFF) s = s.substring(1); return new Json(s).val(); }
        void ws() { while (i < s.length() && " \n\r\t".indexOf(s.charAt(i)) >= 0) i++; }
        Object val() {
            ws();
            char c = s.charAt(i);
            if (c == '{') {
                i++; LinkedHashMap<String, Object> m = new LinkedHashMap<>(); ws();
                if (s.charAt(i) == '}') { i++; return m; }
                while (true) {
                    ws(); String k = str(); ws();
                    if (s.charAt(i) != ':') throw new RuntimeException("expected : at " + i);
                    i++; m.put(k, val()); ws();
                    char d = s.charAt(i++);
                    if (d == '}') return m;
                    if (d != ',') throw new RuntimeException("expected , or } at " + i);
                }
            }
            if (c == '[') {
                i++; ArrayList<Object> a = new ArrayList<>(); ws();
                if (s.charAt(i) == ']') { i++; return a; }
                while (true) {
                    a.add(val()); ws();
                    char d = s.charAt(i++);
                    if (d == ']') return a;
                    if (d != ',') throw new RuntimeException("expected , or ] at " + i);
                }
            }
            if (c == '"') return str();
            int st = i;
            while (i < s.length() && ",}] \n\r\t".indexOf(s.charAt(i)) < 0) i++;
            String t = s.substring(st, i);
            if (t.equals("true")) return Boolean.TRUE;
            if (t.equals("false")) return Boolean.FALSE;
            if (t.equals("null")) return null;
            try { return Double.parseDouble(t); } catch (Exception e) { return t; }
        }
        String str() {
            if (s.charAt(i) != '"') throw new RuntimeException("expected string at " + i);
            i++; StringBuilder b = new StringBuilder();
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n': b.append('\n'); break; case 't': b.append('\t'); break; case 'r': b.append('\r'); break;
                        case 'b': b.append('\b'); break; case 'f': b.append('\f'); break;
                        case 'u': b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break;
                        default: b.append(e);
                    }
                } else b.append(c);
            }
        }
    }
}
