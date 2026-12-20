import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Checks a run of tools\rates-test.ps1 (rates by stage, step 6 of divine_worldgen, D-043) against a design, and
 * writes the report.
 *
 * Usage: java tools/RatesTest.java RUN_DIR CONFIG_DIR OUT_MD [TITLE]
 *
 * RUN_DIR holds phases.txt (one line per phase: NAME|stage,stage), data\ (per phase: rates-PHASE.json, the dump of
 * /divineworldgen rates dump; survey-PHASE-land.json, survey-PHASE-nether.json, survey-PHASE-starts.json) and
 * server.log. CONFIG_DIR is the generator's output for the design being checked: config\divine_worldgen.json (the
 * rates), config\divine_stage.json (the stages and what belongs to each) and test.json (the design's test section).
 *
 * The rates are worked out here again from the design, independently of the mod (the same rules: a thing gets the factor
 * of the last section in force naming it, the start's first and then the open stages' in the order the phase opened
 * them, D-044; within a section the rule naming a thing most precisely wins), with the game's own facts from the dump
 * (tag members, structure sets, what each placed feature places). Checks, in every phase but the yardsticks:
 *  0. The order the game has the stages opened in, against the order the test opened them in (phases.txt).
 *  1. Spawn lists, exactly: every list of every biome (and every structure's own list) of every dimension, against the
 *     same list with every stage open and no rates (phase norules_open): each mob's share is its weight times its
 *     factor over the list's; a mob a stage still keeps out (step 4) is not there.
 *  2. The rates the mod reports in force for every structure and feature, against the ones worked out here.
 *  3. What the rates did while land generated (the mod's counters): the share of a structure's spots it took, of the
 *     spots it could have been at (a structure other code keeps out of the dimension after the rate kept the spot, as
 *     Better Mineshafts does vanilla's mineshafts: the share of the spots asked about that it kept); the share of the
 *     places a feature's placement picked that were kept. Within 4.5 standard errors; 0 and 1 exactly. A structure in
 *     the land whose rate decided none of its spots fails (placed by a way the rate doesn't see).
 *  4. What came out in the land: structures counted in fresh land (none for a factor of 0; clearly fewer for 0.5 or
 *     less; within half to double for 1), the blocks of the features the test section names (per rock: none, or the
 *     factor within 0.6 to 1.6 of it; by biome where a rule names biomes), and animals placed with new land (none of a
 *     mob at 0).
 *  Kinds of mods' own generators (D-049: a folder for a mod declares them, the dump lists them as facts.kinds), named
 *  under features like features: 2. their rates as the mod reports them; 3. the general answer's counters (the share
 *  of chunks given each extra run, exactly whole runs elsewhere) and every hook into that mod's generator (named
 *  KIND|METHOD: called, skipped, run again, against the kind's factor in that dimension; each must have been called:
 *  E-08); 4. their blocks against the ground they sit in (the test section's "ground", by biome; rock by default) and
 *  their creatures (its "entities": none at 0); a generator of its own (a hook counting "ran") must have decorated every
 *  chunk of the land before it was counted; the game's spot question asked by other code (a mod building structures
 *  at the game's spots): none refused where its set's structures all take their spots.
 *  5. The log: no ERROR from our mods; every rule naming nothing names a mod that isn't installed.
 * Pure ASCII (Java 17 reads source files as Windows-1252).
 */
public class RatesTest {
    static final double Z = 4.5;

    // ------------------------------------------------------------------ the rules, as the design wrote them
    static final class M {
        String ns, exact, tag, text;
        Pattern glob;
        /** the catch-all ("*:*"): every id, ranked below every other rule (D-079) */
        boolean all;

        static M parse(String s) {
            M m = new M();
            m.text = s = s.trim();
            if (s.startsWith("#")) m.tag = s.substring(1);
            else if (s.contains("*")) { m.glob = Pattern.compile(Pattern.quote(s).replace("*", "\\E.*\\Q")); m.all = s.matches("\\*+(:\\*+)?"); }
            else if (s.contains(":")) m.exact = s;
            else m.ns = s;
            return m;
        }

        int rank() { return all ? 0 : exact != null ? 4 : glob != null ? 3 : tag != null ? 2 : 1; }

        boolean matches(String id, Set<String> tagsOfId) {
            if (ns != null) return id.startsWith(ns + ":");
            if (exact != null) return exact.equals(id);
            if (glob != null) return glob.matcher(id).matches();
            return tagsOfId.contains(tag);
        }
    }

    record Rule(M target, List<M> biomes, Set<String> dims, double factor, int order) {
        int place() { return (biomes.isEmpty() ? 0 : 2) + (dims.isEmpty() ? 0 : 1); }

        boolean before(Rule o) {
            if (target.rank() != o.target.rank()) return target.rank() > o.target.rank();
            if (place() != o.place()) return place() > o.place();
            return order > o.order;
        }
    }

    record Section(String stage, Map<String, List<Rule>> byKind) { }

    /** the overworld copies of the run (copies.txt, written by tools\rates-test.ps1 -Copy): the catch-all reaches them */
    static final Set<String> COPIES = new TreeSet<>();

    /**
     * Whether a rule applies in a dimension at all, as the design means it (D-079): one naming dimensions, only there;
     * the catch-all naming none, only in the three vanilla dimensions and the run's copies; any other rule, everywhere.
     */
    static boolean reaches(Rule r, String dim) {
        if (!r.dims.isEmpty()) return dim != null && r.dims.contains(dim);
        if (!r.target.all) return true;
        return dim != null && (dim.equals("minecraft:overworld") || dim.equals("minecraft:the_nether") || dim.equals("minecraft:the_end") || COPIES.contains(dim));
    }

    static final List<Section> SECTIONS = new ArrayList<>();
    /** opens: rule -> stage; always: rules */
    static final List<String[]> OPENS = new ArrayList<>();
    static final List<M> ALWAYS = new ArrayList<>();
    /** the facts of the game, from a dump: tag -> kind -> members */
    static Map<String, Map<String, Set<String>>> TAGS = new HashMap<>();
    static Map<String, List<String>> STRUCTURE_SETS = new HashMap<>();
    /** set -> the size of its grid's cells in chunks (a random spread's spacing), 0 for none */
    static Map<String, Integer> SET_GRIDS = new HashMap<>();
    /** structure -> the biomes it can start in */
    static Map<String, List<String>> STRUCTURE_BIOMES = new HashMap<>();
    static Map<String, String> PLACED = new HashMap<>();
    static Set<String> MODS = new TreeSet<>();
    /** the kinds of mods' own generators the folders for those mods declared (named under features) */
    static Set<String> KINDS = new TreeSet<>();

    static Set<String> tagsOf(String kind, String id) {
        Set<String> out = new TreeSet<>();
        for (Map.Entry<String, Map<String, Set<String>>> e : TAGS.entrySet())
            if (e.getValue().getOrDefault(kind, Set.of()).contains(id)) out.add(e.getKey().substring(1));
        return out;
    }

    /**
     * A thing's factor: that of the last section in force naming it (D-044: the start's first, then the open stages' in
     * the order they opened, which `open` keeps), in that section the most precise rule; 1 if none names it.
     */
    static double effective(String kind, Set<String> open, String dim, Predicate<M> names, Predicate<M> inBiome) {
        double f = 1;
        List<Section> inForce = new ArrayList<>();
        for (Section s : SECTIONS) if (s.stage == null) inForce.add(s);
        for (String stage : open) for (Section s : SECTIONS) if (stage.equals(s.stage)) inForce.add(s);
        for (Section s : inForce) {
            Rule best = null;
            for (Rule r : s.byKind.getOrDefault(kind, List.of())) {
                if (!reaches(r, dim)) continue;
                if (!r.biomes.isEmpty()) {
                    if (inBiome == null) continue;
                    boolean any = false;
                    for (M b : r.biomes) if (inBiome.test(b)) { any = true; break; }
                    if (!any) continue;
                }
                if (!names.test(r.target)) continue;
                if (best == null || r.before(best)) best = r;
            }
            if (best != null) f = best.factor; // a later section overrides an earlier one
        }
        return f;
    }

    static Predicate<M> mob(String id) { Set<String> t = tagsOf("entity_type", id); return m -> m.matches(id, t); }

    static Predicate<M> biome(String id) { Set<String> t = tagsOf("biome", id); return m -> m.matches(id, t); }

    static Predicate<M> structure(String id) {
        Set<String> t = tagsOf("structure", id);
        List<String> sets = STRUCTURE_SETS.getOrDefault(id, List.of());
        return m -> m.matches(id, t) || (m.tag == null && sets.stream().anyMatch(s -> m.matches(s, Set.of())));
    }

    static Predicate<M> feature(String id) {
        Set<String> t = tagsOf("placed_feature", id);
        String configured = PLACED.getOrDefault(id, "");
        return m -> m.matches(id, t) || (m.tag == null && !configured.isEmpty() && m.matches(configured, Set.of()));
    }

    /** step 4: the stage a mob waits for (the most precise "opens" rule), or null when nothing keeps it out */
    static String lockStage(String id) {
        for (M a : ALWAYS) if (a.matches(id, tagsOf("entity_type", id))) return null;
        String best = null;
        int rank = 0;
        for (String[] o : OPENS) {
            M m = M.parse(o[0]);
            if (m.rank() > rank && m.matches(id, tagsOf("entity_type", id))) { best = o[1]; rank = m.rank(); }
        }
        return best;
    }

    // ------------------------------------------------------------------ the checks
    record Check(String phase, String what, boolean ok, String text) { }

    static final List<Check> CHECKS = new ArrayList<>();
    static final List<String> NOTES = new ArrayList<>();
    /** phases the run stopped during (phases.txt's third field): a survey they lack is noted, not failed */
    static final Set<String> STOPPED = new TreeSet<>();

    static void check(String phase, String what, boolean ok, String text) { CHECKS.add(new Check(phase, what, ok, text)); }

    public static void main(String[] args) throws Exception {
        Path run = Paths.get(args[0]), cfg = Paths.get(args[1]), out = Paths.get(args[2]);
        String title = args.length > 3 ? args[3] : run.getFileName().toString();
        readDesign(cfg);
        List<String[]> phases = new ArrayList<>();
        for (String line : Files.readAllLines(run.resolve("phases.txt"), StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            String[] p = line.trim().split("\\|", -1);
            phases.add(new String[]{p[0], p.length > 1 ? p[1] : ""});
            // "NAME|stages|stopped": the run stopped during this phase (low memory, a crash): what it never surveyed is
            // noted, not failed (T-18); what it surveyed is checked as usual
            if (p.length > 2 && p[2].equals("stopped")) STOPPED.add(p[0]);
        }
        Path data = run.resolve("data");
        // the overworld copies, and the dimensions besides the overworld whose structure starts each phase surveyed
        // (tools\rates-test.ps1 -Copy, -StartsIn): checked as the overworld's are
        if (Files.exists(run.resolve("copies.txt")))
            for (String l : Files.readAllLines(run.resolve("copies.txt"), StandardCharsets.UTF_8)) if (!l.isBlank()) COPIES.add(l.trim());
        List<String> startsDims = new ArrayList<>();
        if (Files.exists(run.resolve("starts-dims.txt")))
            for (String l : Files.readAllLines(run.resolve("starts-dims.txt"), StandardCharsets.UTF_8)) if (!l.isBlank()) startsDims.add(l.trim());
        Map<String, Object> ref = json(data.resolve("rates-norules_open.json"));
        if (ref == null) throw new IllegalStateException("no rates-norules_open.json: the yardstick with every stage open is missing");
        // the game's facts: the same in every dump, but a dump lists the members of the tags its rules name, and the
        // yardsticks have no rules: every dump's tags together
        try (var files = Files.list(data)) {
            for (Path p : files.filter(f -> f.getFileName().toString().startsWith("rates-")).sorted().toList()) readFacts(json(p));
        }
        Map<String, Object> refLand = json(data.resolve("survey-norules-land.json"));
        Map<String, Object> refNether = json(data.resolve("survey-norules-nether.json"));
        Map<String, Object> refStarts = json(data.resolve("survey-norules-starts.json"));
        Map<String, Map<String, Object>> test = testSection(cfg);
        // every phase's land, for the kinds of mods' own generators: any land where a kind ran as its mod makes it is a
        // yardstick for it (pooled: the no-rates land alone may lack the biomes a kind grows in)
        for (String[] ph : phases) {
            Set<String> open = new LinkedHashSet<>();
            for (String s : ph[1].split(",")) if (!s.isBlank()) open.add(s.trim());
            if (ph[0].equals("norules_open")) continue;
            for (String which : List.of("land", "nether")) {
                Map<String, Object> s = json(data.resolve("survey-" + ph[0] + "-" + which + ".json"));
                // the no-rates phase and the same land with no rates: nothing rated there
                if (s != null) LANDS.add(new Land(ph[0], ph[0].equals("norules") || ph[0].equals("sameland") ? null : open, which, s));
            }
        }

        StringBuilder costs = new StringBuilder();
        List<String> phaseRows = new ArrayList<>();
        for (String[] ph : phases) {
            String name = ph[0];
            // in the order the test opened them: the stage opened last wins where two set the same thing (D-044)
            Set<String> open = new LinkedHashSet<>();
            for (String s : ph[1].split(",")) if (!s.isBlank()) open.add(s.trim());
            phaseRows.add("| " + name + (STOPPED.contains(name) ? " (the run stopped during it)" : "") + " | " + (open.isEmpty() ? "-" : String.join(", ", open)) + " |");
            if (name.startsWith("norules")) continue;
            if (name.equals("sameland")) { checkSameLand(test); continue; }
            Map<String, Object> dump = json(data.resolve("rates-" + name + ".json"));
            if (dump == null) { check(name, "dump", false, "no dump for this phase"); continue; }
            List<String> gameOrder = new ArrayList<>();
            for (Object o : list(dump.get("order"))) gameOrder.add(str(o));
            check(name, "the order the stages opened in", gameOrder.equals(new ArrayList<>(open)),
                    "the game has " + (gameOrder.isEmpty() ? "none open" : String.join(", ", gameOrder)) + "; the test opened " + (open.isEmpty() ? "none" : String.join(", ", open)));
            checkSpawnLists(name, open, ref, dump);
            checkReported(name, open, dump);
            Map<String, Object> land = json(data.resolve("survey-" + name + "-land.json"));
            Map<String, Object> nether = json(data.resolve("survey-" + name + "-nether.json"));
            Map<String, Object> starts = json(data.resolve("survey-" + name + "-starts.json"));
            checkStructures(name, open, "minecraft:overworld", starts, refStarts);
            for (String dim : startsDims)
                checkStructures(name, open, dim, json(data.resolve("survey-" + name + "-starts-" + fileTag(dim) + ".json")),
                        json(data.resolve("survey-norules-starts-" + fileTag(dim) + ".json")));
            checkFeatureCounters(name, open, land, "minecraft:overworld");
            checkFeatureCounters(name, open, nether, "minecraft:the_nether");
            checkKinds(name, open, land, "minecraft:overworld");
            checkKinds(name, open, nether, "minecraft:the_nether");
            checkBlocks(name, open, land, refLand, "minecraft:overworld", test, "land");
            checkBlocks(name, open, nether, refNether, "minecraft:the_nether", test, "nether");
            checkKindEntities(name, open, land, refLand, "minecraft:overworld", test);
            checkAnimals(name, open, land, refLand, "minecraft:overworld");
            checkSpotAsks(name, open, land);
            costs.append("| ").append(name).append(" | ").append(str(path(dump, "cost", "lastChange"))).append(" | ")
                    .append(fmt(num(path(dump, "cost", "spawnListsMsByThisDump")))).append(" ms (").append((long) num(path(dump, "cost", "spawnListsWorkedOutByThisDump"))).append(" lists) | ")
                    .append(surveyCost(land)).append(" | ").append(surveyCost(starts)).append(" | ").append(spotCost(starts)).append(" |\n");
        }
        // the control for the even spread: how often the judged sets' structures sit side by side with no rate thinning them
        if (refStarts != null) checkSpread("norules", null, "minecraft:overworld", refStarts);
        for (String dim : startsDims) {
            Map<String, Object> r = json(data.resolve("survey-norules-starts-" + fileTag(dim) + ".json"));
            if (r != null) checkSpread("norules", null, dim, r);
        }
        checkLog(run.resolve("server.log"));

        // ------------------------------------------------------------------ the report
        long failed = CHECKS.stream().filter(c -> !c.ok).count();
        String result = failed == 0 ? "PASS: all " + CHECKS.size() + " checks held" : "FAIL: " + failed + " of " + CHECKS.size() + " checks failed";
        StringBuilder md = new StringBuilder();
        md.append("# Rates by stage: test `").append(title).append("`\n\n");
        String server = Files.exists(run.resolve("server.txt")) ? Files.readString(run.resolve("server.txt"), StandardCharsets.UTF_8).trim() : "";
        md.append("> Generated by `tools\\rates-test.ps1` (`tools/RatesTest.java`). Design: `").append(cfg.resolve("design.txt").toFile().exists() ? Files.readString(cfg.resolve("design.txt")).trim() : cfg.toString())
                .append("`. Server: ").append(server).append(".\n\n");
        md.append("**").append(result).append(".**\n\n");
        md.append("## Phases\n\n| phase | stages open |\n|---|---|\n");
        for (String r : phaseRows) md.append(r).append('\n');
        md.append("\n`norules`: the design's stages, no rates (the yardstick for land); `norules_open`: every stage open, no rates (the yardstick for spawn lists, with every mob there).\n\n");
        md.append("## Checks\n");
        Map<String, List<Check>> byPhase = new LinkedHashMap<>();
        for (Check c : CHECKS) byPhase.computeIfAbsent(c.phase, k -> new ArrayList<>()).add(c);
        for (Map.Entry<String, List<Check>> e : byPhase.entrySet()) {
            md.append("\n### ").append(e.getKey()).append("\n\n");
            for (Check c : e.getValue()) md.append("- ").append(c.ok ? "PASS" : "**FAIL**").append(" ").append(c.what).append(": ").append(c.text).append('\n');
        }
        if (!NOTES.isEmpty()) {
            md.append("\n## Not checked\n\n");
            for (String n : new TreeSet<>(NOTES)) md.append("- ").append(n).append('\n');
        }
        md.append("\n## Cost\n\n| phase | the rates at the change | spawn lists worked out by the dump | land: per chunk, the rates' own time | structure starts: per chunk, the rates' own time | the game's spot question (structure starts survey; D-047) |\n|---|---|---|---|---|---|\n").append(costs);
        md.append("\nThe spot question: how often the game asked \"is this chunk a spot for this set?\" per chunk, and how long one answer takes, measured warmed up on the dimension's own sets: asked by the game's own structure step (our check steps aside), by other code (our check answers at the spots), and the set's grid alone (the game's part); the first minus the last is our check's cost at most.\n");
        md.append(sharedSets());
        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.writeString(out, md.toString(), StandardCharsets.UTF_8);
        for (Check c : CHECKS) if (!c.ok) System.out.println("   FAIL [" + c.phase + "] " + c.what + ": " + c.text);
        System.out.println("== " + result + " -> " + out);
        System.exit(failed == 0 ? 0 : 1);
    }

    /** The game's spot question (D-047): asks per chunk, ns per answer by who asks, and our part per chunk at most. */
    static String spotCost(Map<String, Object> s) {
        if (s == null) return "-";
        Map<String, Object> q = map(s.get("spotQuestion"));
        if (q.isEmpty()) return "-";
        Map<String, Object> b = map(q.get("bench"));
        double chunks = num(s.get("chunks")), asks = num(q.get("asks")), game = num(b.get("nsPerAskByGame")),
                other = num(b.get("nsPerAskByOther")), grid = num(b.get("nsGridAlone"));
        double perChunk = chunks > 0 ? asks / chunks : 0, ours = Math.max(0, game - grid);
        return fmt(perChunk) + " asks a chunk; one answer " + fmt(game) + " ns (the grid alone " + fmt(grid) + ", asked by other code "
                + fmt(other) + "): our part at most " + String.format(Locale.ROOT, "%.2f", perChunk * ours / 1000.0) + " microseconds a chunk; other code asked "
                + (long) num(q.get("otherAsked")) + " times (" + (long) num(q.get("otherRefused")) + " refused)";
    }

    static String surveyCost(Map<String, Object> s) {
        if (s == null) return "-";
        double ms = num(s.get("msPerChunk")), chunks = num(s.get("chunks")), decide = num(path(s, "rates", "decideMs"));
        return fmt(ms) + " ms over " + (long) chunks + " chunks; " + fmt(decide) + " ms in all";
    }

    // ------------------------------------------------------------------ 1. spawn lists, exactly
    /** per mob: [lists it is in or should be in, lists with a rate on it, lists where it is off]; examples of what is off */
    static void checkSpawnLists(String phase, Set<String> open, Map<String, Object> ref, Map<String, Object> dump) {
        Map<String, Object> refDims = map(ref.get("dimensions")), dims = map(dump.get("dimensions"));
        int lists = 0, entries = 0, changed = 0;
        Map<String, int[]> byMob = new TreeMap<>();
        Map<String, List<String>> offByMob = new TreeMap<>();
        Map<String, TreeSet<String>> factorsByMob = new TreeMap<>();
        for (String dim : dims.keySet()) {
            Map<String, Object> r = map(refDims.get(dim)), d = map(dims.get(dim));
            if (r.isEmpty()) continue;
            for (String which : List.of("spawnLists", "structureLists")) {
                Map<String, Object> refLists = map(r.get(which)), nowLists = map(d.get(which));
                for (String owner : refLists.keySet()) {
                    Map<String, Object> refCats = map(refLists.get(owner)), nowCats = map(nowLists.get(owner));
                    Predicate<M> inBiome = which.equals("spawnLists") ? biome(owner) : null;
                    Set<String> cats = new TreeSet<>(refCats.keySet());
                    cats.addAll(nowCats.keySet());
                    for (String cat : cats) {
                        Map<String, Object> rw = map(refCats.get(cat)), nw = map(nowCats.get(cat));
                        Map<String, Double> expected = new LinkedHashMap<>();
                        boolean anyRate = false;
                        for (String id : rw.keySet()) {
                            String lock = lockStage(id);
                            boolean locked = lock != null && !open.contains(lock);
                            double f = locked ? 0 : effective("spawns", open, dim, mob(id), inBiome);
                            if (f != 1) anyRate = true;
                            if (f > 0) expected.put(id, num(rw.get(id)) * f);
                            factorsByMob.computeIfAbsent(id, k -> new TreeSet<>()).add(locked ? "kept out (step 4)" : "x" + trim(f));
                        }
                        lists++;
                        if (anyRate) changed++;
                        double se = expected.values().stream().mapToDouble(x -> x).sum(), sn = 0;
                        for (Object v : nw.values()) sn += num(v);
                        for (String id : new TreeSet<>(union(union(expected.keySet(), nw.keySet()), rw.keySet()))) {
                            entries++;
                            int[] c = byMob.computeIfAbsent(id, k -> new int[3]);
                            c[0]++;
                            if (expected.containsKey(id) && Math.abs(expected.get(id) - num(rw.get(id))) > 1e-9 || !expected.containsKey(id)) c[1]++;
                            double e = se == 0 ? 0 : expected.getOrDefault(id, 0.0) / se, n = sn == 0 ? 0 : num(nw.get(id)) / sn;
                            if (Math.abs(e - n) > 1e-3 || (e == 0) != (n == 0)) {
                                c[2]++;
                                List<String> off = offByMob.computeIfAbsent(id, k -> new ArrayList<>());
                                if (off.size() < 4) off.add(dim + " " + owner + " " + cat + ": " + pct(n) + " of the list, expected " + pct(e));
                            }
                        }
                    }
                }
            }
        }
        // one check per mob with a rate or a lock somewhere in this phase (or found off), one for all the others
        int quiet = 0;
        for (Map.Entry<String, int[]> e : byMob.entrySet()) {
            int[] c = e.getValue();
            if (c[1] == 0 && c[2] == 0) { quiet++; continue; }
            check(phase, "spawns " + e.getKey(), c[2] == 0, String.format(Locale.ROOT, "in %d lists, factor %s: its share as its weight times its factor in %d%s",
                    c[0], String.join(" or ", factorsByMob.getOrDefault(e.getKey(), new TreeSet<>())), c[0] - c[2], c[2] == 0 ? "" : "; off in " + c[2] + ", e.g. " + String.join("; ", offByMob.get(e.getKey()))));
        }
        check(phase, "spawn lists", true, lists + " lists (" + changed + " with a rate in force), " + entries + " entries; " + quiet + " mobs with no rate here, each as with no rates");
    }

    static String trim(double f) { return f == Math.rint(f) ? String.valueOf((long) f) : String.valueOf(f); }

    // ------------------------------------------------------------------ 2. the rates the mod reports
    static void checkReported(String phase, Set<String> open, Map<String, Object> dump) {
        Map<String, Object> dims = map(dump.get("dimensions"));
        int quiet = 0;
        Set<String> universeBiomes = new TreeSet<>();
        for (String dim : dims.keySet()) universeBiomes.addAll(map(map(dims.get(dim)).get("spawnLists")).keySet());
        for (String dim : dims.keySet()) {
            Map<String, Object> rates = map(map(dims.get(dim)).get("rates"));
            Map<String, Object> rs = map(rates.get("structures")), capped = map(rates.get("capped")), rf = map(rates.get("features"));
            for (String id : STRUCTURE_SETS.keySet()) {
                double f = effective("structures", open, dim, structure(id), null);
                double want = Math.min(1, f), got = rs.containsKey(id) ? num(rs.get(id)) : 1;
                boolean cappedOk = (f > 1 + 1e-9) == capped.containsKey(id);
                if (want == 1 && got == 1 && cappedOk && f <= 1 + 1e-9) { quiet++; continue; }
                check(phase, "rate of structure " + id + " in " + dim, Math.abs(want - got) <= 1e-9 && cappedOk,
                        "the mod has " + trim(got) + (capped.containsKey(id) ? " (asked " + capped.get(id) + ", kept at 1)" : "") + "; worked out here: " + trim(want) + (f > 1 + 1e-9 ? " (asked " + trim(f) + ", kept at 1)" : ""));
            }
            for (String id : PLACED.keySet()) {
                Predicate<M> names = feature(id);
                double flat = effective("features", open, dim, names, null);
                Map<String, Double> byBiome = new TreeMap<>();
                double max = flat;
                boolean biomeRule = false;
                for (Section s : SECTIONS)
                    if (s.stage == null || open.contains(s.stage))
                        for (Rule r : s.byKind.getOrDefault("features", List.of()))
                            if (!r.biomes.isEmpty() && reaches(r, dim) && names.test(r.target)) biomeRule = true;
                if (biomeRule) for (String b : universeBiomes) {
                    double fb = effective("features", open, dim, names, biome(b));
                    if (fb != flat) byBiome.put(b, fb);
                    max = Math.max(max, fb);
                }
                boolean rated = flat != 1 || !byBiome.isEmpty();
                if (!rated && !rf.containsKey(id)) { quiet++; continue; }
                Map<String, Object> got = map(rf.get(id));
                List<String> bad = new ArrayList<>();
                if (rated != rf.containsKey(id)) bad.add(rated ? "none reported" : "reported " + got + " where none is expected");
                else {
                    if (Math.abs(num(got.get("factor")) - flat) > 1e-9) bad.add("factor " + got.get("factor"));
                    int runs = (int) Math.max(1, Math.ceil(max - 1e-9));
                    if ((long) num(got.get("runs")) != runs) bad.add(got.get("runs") + " runs, expected " + runs);
                    Map<String, Object> gb = map(got.get("byBiome"));
                    for (Map.Entry<String, Double> e : byBiome.entrySet())
                        if (!gb.containsKey(e.getKey()) || Math.abs(num(gb.get(e.getKey())) - e.getValue()) > 1e-9) bad.add("in " + e.getKey() + " " + gb.get(e.getKey()) + ", expected " + e.getValue());
                    for (String b : gb.keySet())
                        if (universeBiomes.contains(b) && !byBiome.containsKey(b)) bad.add("in " + b + " " + gb.get(b) + ", expected " + flat);
                }
                check(phase, "rate of feature " + id + " in " + dim, bad.isEmpty(), "worked out here: " + trim(flat) + (byBiome.isEmpty() ? "" : ", by biome " + byBiome)
                        + (bad.isEmpty() ? "; the mod has the same" : "; the mod: " + String.join(", ", bad)));
            }
            // the kinds of mods' own generators (D-049): named like features; a kind has no tags
            Map<String, Object> rk = map(rates.get("kinds"));
            for (String id : KINDS) {
                Predicate<M> names = kind(id);
                double flat = effective("features", open, dim, names, null);
                Map<String, Double> byBiome = new TreeMap<>();
                if (biomeRuleFor(open, dim, names)) for (String b : universeBiomes) {
                    double fb = effective("features", open, dim, names, biome(b));
                    if (fb != flat) byBiome.put(b, fb);
                }
                boolean rated = flat != 1 || !byBiome.isEmpty();
                if (!rated && !rk.containsKey(id)) { quiet++; continue; }
                Map<String, Object> got = map(rk.get(id));
                List<String> bad = new ArrayList<>();
                if (rated != rk.containsKey(id)) bad.add(rated ? "none reported" : "reported " + got + " where none is expected");
                else {
                    if (Math.abs(num(got.get("factor")) - flat) > 1e-9) bad.add("factor " + got.get("factor"));
                    Map<String, Object> gb = map(got.get("byBiome"));
                    for (Map.Entry<String, Double> e : byBiome.entrySet())
                        if (!gb.containsKey(e.getKey()) || Math.abs(num(gb.get(e.getKey())) - e.getValue()) > 1e-9) bad.add("in " + e.getKey() + " " + gb.get(e.getKey()) + ", expected " + e.getValue());
                    for (String b : gb.keySet())
                        if (universeBiomes.contains(b) && !byBiome.containsKey(b)) bad.add("in " + b + " " + gb.get(b) + ", expected " + flat);
                }
                check(phase, "rate of kind " + id + " in " + dim, bad.isEmpty(), "worked out here: " + trim(flat) + (byBiome.isEmpty() ? "" : ", by biome " + byBiome)
                        + (bad.isEmpty() ? "; the mod has the same" : "; the mod: " + String.join(", ", bad)));
            }
        }
        check(phase, "rates in force", true, quiet + " other structures, features and kinds over " + dims.size() + " dimensions at 1, here and in the mod");
    }

    /** A kind of a mod's own generator is named by its id, its mod or a pattern (it has no tags). */
    static Predicate<M> kind(String id) { return m -> m.matches(id, Set.of()); }

    /** Whether a rule in force here, limited to biomes, names the thing. */
    static boolean biomeRuleFor(Set<String> open, String dim, Predicate<M> names) {
        for (Section s : SECTIONS)
            if (s.stage == null || open.contains(s.stage))
                for (Rule r : s.byKind.getOrDefault("features", List.of()))
                    if (!r.biomes.isEmpty() && reaches(r, dim) && names.test(r.target)) return true;
        return false;
    }

    // ------------------------------------------------------------------ 3: kinds of mods' own generators
    /**
     * The general answer's counters (chunks asked, runs, chunks with none, chunks with more than one), and every hook into
     * the mod's generator (KIND|METHOD: called, skipped, again), against the kind's factor in this dimension. A share is
     * judged within Z standard errors (the pattern is even, so usually far closer); whole runs exactly. Also: a generator
     * of the mod's own (a hook counting "ran") decorated every chunk of the land before it was counted.
     */
    static void checkKinds(String phase, Set<String> open, Map<String, Object> survey, String dim) {
        if (survey == null || KINDS.isEmpty()) return;
        double chunks = num(survey.get("chunks"));
        Map<String, Object> counts = map(path(survey, "rates", "kind", dim));
        for (String id : KINDS) {
            double f = effective("features", open, dim, kind(id), null);
            Map<String, Object> c = map(counts.get(id));
            if (biomeRuleFor(open, dim, kind(id))) {
                NOTES.add(phase + ": kind " + id + " in " + dim + ": its rate follows biomes; its counters mix them (" + c + "); checked by its blocks");
                continue;
            }
            if (f == 1) {
                if (!c.isEmpty()) check(phase, "kind " + id + " in " + dim, false, "counted as rated (" + c + ") but its rate is 1");
                continue;
            }
            long n = (long) num(c.get("chunks")), runs = (long) num(c.get("runs")), skipped = (long) num(c.get("skipped"));
            if (n == 0) { NOTES.add(phase + ": kind " + id + " (rate " + trim(f) + ") in " + dim + ": no chunk of this land reached it"); continue; }
            int whole = (int) Math.floor(f + 1e-9);
            double rest = f - whole;
            long extra = runs - whole * n; // the chunks given one run more than the whole part
            boolean ok = extra >= 0 && extra <= n && skipped == (whole == 0 ? n - extra : 0)
                    && (rest < 1e-9 ? extra == 0 : Math.abs(extra / (double) n - rest) <= Z * Math.sqrt(rest * (1 - rest) / n) + 1e-9);
            check(phase, "kind " + id + " in " + dim, ok, String.format(Locale.ROOT, "rate %s: %d chunks, %d runs (%d chunks with none, %d with one more than %d: %s; expected %s)",
                    trim(f), n, runs, skipped, extra, whole, pct(extra / (double) n), pct(rest)));
        }
        // every hook into a mod's generator, named after its kind
        Map<String, Object> hooks = map(survey.get("hooks"));
        for (String name : new TreeSet<>(hooks.keySet())) {
            Map<String, Object> h = map(map(hooks.get(name)).get(dim));
            int bar = name.indexOf('|');
            String kindId = bar < 0 ? "" : name.substring(0, bar);
            if (h.containsKey("ran") && num(survey.get("settleSeconds")) > 0) {
                long ran = (long) num(h.get("ran")), keptOut = (long) num(h.get("keptOut"));
                check(phase, "hook " + name + " in " + dim, ran + keptOut >= chunks, ran + " chunks decorated by the mod's own generator (and " + keptOut + " kept out by the rules) while this land of "
                        + (long) chunks + " chunks was made and settled: every chunk of it, and others the mod had waiting");
            }
            if (!KINDS.contains(kindId) || h.isEmpty()) continue;
            double f = effective("features", open, dim, kind(kindId), null);
            long called = (long) num(h.get("called")), skipped = (long) num(h.get("skipped")), again = (long) num(h.get("again"));
            if (called == 0) { NOTES.add(phase + ": hook " + name + " in " + dim + ": not called in this land"); continue; }
            if (biomeRuleFor(open, dim, kind(kindId))) { NOTES.add(phase + ": hook " + name + " in " + dim + ": called " + called + ", skipped " + skipped + ", again " + again + " (its rate follows biomes)"); continue; }
            int whole = (int) Math.floor(f + 1e-9);
            double rest = f - whole;
            long ranOnce = called - skipped, extraRuns = again - (long) Math.max(0, whole - 1) * ranOnce;
            boolean ok;
            String expect;
            if (f == 0) { ok = skipped == called && again == 0; expect = "every call skipped"; }
            else if (whole == 0) { ok = again == 0 && Math.abs(ranOnce / (double) called - rest) <= Z * Math.sqrt(rest * (1 - rest) / called) + 1e-9; expect = "run in " + pct(rest) + " of calls"; }
            else if (rest < 1e-9) { ok = skipped == 0 && again == (long) (whole - 1) * called; expect = whole == 1 ? "run once each, none skipped" : "run " + whole + " times each"; }
            else { ok = skipped == 0 && extraRuns >= 0 && Math.abs(extraRuns / (double) called - rest) <= Z * Math.sqrt(rest * (1 - rest) / called) + 1e-9; expect = "run " + whole + " times each, once more in " + pct(rest); }
            check(phase, "hook " + name + " in " + dim, ok, String.format(Locale.ROOT, "rate %s: called %d, skipped %d, run again %d (%s)", trim(f), called, skipped, again, expect));
        }
    }

    /** A kind's creatures (the test section's "entities"): none where its rate is 0; otherwise the ratio, noted (two lands differ: T-16). */
    static void checkKindEntities(String phase, Set<String> open, Map<String, Object> land, Map<String, Object> ref, String dim, Map<String, Map<String, Object>> test) {
        if (land == null || ref == null) return;
        Map<String, Object> entities = test.getOrDefault("entities", Map.of());
        for (String key : entities.keySet()) {
            if (!MODS.contains(namespaceOf(key))) { NOTES.add(key + ": its mod isn't installed here"); continue; }
            String some = null;
            for (String k : KINDS) if (kind(k).test(M.parse(key))) { some = k; break; }
            if (some == null) { NOTES.add(key + ": names no kind here"); continue; }
            double f = effective("features", open, dim, kind(some), null);
            double now = 0, was = 0;
            for (String id : strs(entities.get(key))) { now += num(map(land.get("entities")).get(id)); was += num(map(ref.get("entities")).get(id)); }
            double perChunkNow = now / Math.max(1, num(land.get("chunks"))), perChunkWas = was / Math.max(1, num(ref.get("chunks")));
            String text = String.format(Locale.ROOT, "%s: %d in this land (%.3f a chunk), %d in the land with no rates (%.3f a chunk), rate %s", key, (long) now, perChunkNow, (long) was, perChunkWas, trim(f));
            if (f == 0 && was >= 3) check(phase, "creatures of " + key + " in " + dim, now == 0, text + ": none");
            else NOTES.add(phase + ": creatures of " + text + "; not judged by land (they follow a few biomes; two lands differ: T-16), the rate by its counters");
        }
    }

    /**
     * The game's spot question asked by other code in this land (a mod building structures at the game's spots, D-047): by
     * set, how often and how often refused. None may be refused where every structure of the set takes all its spots; all
     * where none takes any. Otherwise noted (a few spots a land).
     */
    static void checkSpotAsks(String phase, Set<String> open, Map<String, Object> land) {
        if (land == null) return;
        Map<String, Object> bySet = map(path(land, "spotQuestion", "otherBySet"));
        for (String key : new TreeSet<>(bySet.keySet())) {
            int bar = key.indexOf('|');
            String dim = key.substring(0, bar), set = key.substring(bar + 1);
            Map<String, Object> c = map(bySet.get(key));
            long asked = (long) num(c.get("asked")), refused = (long) num(c.get("refused"));
            double lo = 1, hi = 0;
            for (Map.Entry<String, List<String>> e : STRUCTURE_SETS.entrySet())
                if (e.getValue().contains(set)) {
                    double f = Math.min(1, effective("structures", open, dim, structure(e.getKey()), null));
                    lo = Math.min(lo, f); hi = Math.max(hi, f);
                }
            String text = "set " + set + " in " + dim + ": other code asked at " + asked + " of its spots, " + refused + " refused";
            if (lo >= 1) check(phase, "spots asked by other code", refused == 0, text + "; its structures take all their spots: none refused");
            else if (hi <= 0) check(phase, "spots asked by other code", refused == asked, text + "; its structures take none: all refused");
            else NOTES.add(phase + ": " + text + " (its structures take " + trim(lo) + (hi != lo ? " to " + trim(hi) : "") + " of their spots)");
        }
    }

    // ------------------------------------------------------------------ 3 and 4: structures
    /** Of the structures of one dimension's structure-starts survey (the overworld's; a copy's or another's: -StartsIn). */
    static void checkStructures(String phase, Set<String> open, String dim, Map<String, Object> starts, Map<String, Object> refStarts) {
        String in = dim.equals("minecraft:overworld") ? "" : " in " + dim;
        if (starts == null && STOPPED.contains(phase)) { NOTES.add(phase + ": structures" + in + " not checked: the run stopped before this phase's structure-starts survey"); return; }
        if (starts == null || refStarts == null) { check(phase, "structures" + in, false, "no structure-starts survey" + in + " for this phase or for norules"); return; }
        Map<String, Object> counts = map(path(starts, "rates", "structure", dim));
        Map<String, Object> now = map(starts.get("structures")), was = map(refStarts.get("structures"));
        double scale = num(refStarts.get("chunks")) / Math.max(1, num(starts.get("chunks")));
        Set<String> ids = new TreeSet<>(union(now.keySet(), was.keySet()));
        for (String id : STRUCTURE_SETS.keySet()) if (effective("structures", open, dim, structure(id), null) != 1) ids.add(id);
        int rare = 0; // structures with no rate too rare in the yardstick's land to compare
        for (String id : ids) {
            double f = Math.min(1, effective("structures", open, dim, structure(id), null));
            Map<String, Object> c = map(counts.get(id));
            long placed = (long) num(c.get("placed")), validGivenUp = (long) num(c.get("givenUpWhereValid")), tried = (long) num(c.get("tried"));
            long n = placed + validGivenUp;
            double before = num(was.get(id)) / scale, after = num(now.get(id));
            // how many the land with no rates really held: "enough to compare" is judged by that count, never by the
            // count stretched to another land's size (3 found, stretched to 25, once failed a structure no rate touched: T-18)
            long seen = (long) num(was.get(id));
            String counted = String.format(Locale.ROOT, "%s: %d in this land, %.0f in as much land with no rates", id, (long) after, before);
            // like with like (T-16): the yardstick's count over as much land of the biomes it can start in as this land has
            double[] like = likeForLike(id, starts, refStarts);
            boolean compared = true;
            if (like != null) {
                before = like[0];
                counted = String.format(Locale.ROOT, "%s: %d in this land (%.0f chunks of its biomes), %.0f in as much land of its biomes with no rates", id, (long) after, like[1], before);
            } else if (before >= 20 && f > 0) {
                NOTES.add(phase + ": " + id + ": " + (long) after + " in this land, " + Math.round(before) + " in as much land with no rates; not compared: the two lands share too little of its biomes");
                before = 0; compared = false; // judged by its counters only
            }
            if (f < 1) {
                if (n == 0) {
                    // in the land, yet the rate never decided one of its spots: it was placed by a way the rate doesn't see
                    // (before D-079, a vanilla structure restored where the mod switching it off is left out)
                    if (after > 0) check(phase, "structure " + id + in, false, (long) after + " in this land, but its rate (" + f + ") decided none of its spots (tried " + tried + ")");
                    else if (seen > 0) NOTES.add(phase + ": " + id + in + " (rate " + f + ") was never at a spot it could take in the land surveyed (tried " + tried + ")");
                    continue;
                }
                // kept at many spots where it could start, placed at none, and none in the land with no rates either: other
                // code keeps it out of this dimension after the rate kept the spot (a mod switching a vanilla structure off in
                // code: YUNG's Better Mineshafts, vanilla's mineshafts in the overworld). "The spots it could have been at"
                // can't be counted then; what is judged is the rate's own part: the share of the spots asked about that it
                // kept. The spots kept where it could start are estimated as at the spots it gave up (only those are
                // checked); from 10 on, none placed by chance is under 1 in 20,000. Fewer: judged as below (a rare one).
                long givenUp = (long) num(c.get("givenUp")), kept = tried - givenUp;
                double validKept = givenUp > 0 ? kept * (validGivenUp / (double) givenUp) : 0;
                if (f > 0 && placed == 0 && after == 0 && seen == 0 && validKept >= 10) {
                    double keptShare = kept / (double) tried;
                    check(phase, "structure " + id + in, Math.abs(keptShare - f) <= Z * Math.sqrt(f * (1 - f) / tried) + 1e-9,
                            String.format(Locale.ROOT, "kept %d of the %d spots it was asked about (%s), rate %s; about %.0f of them where it could start, yet none placed, and none in the land with no rates either: other code keeps it out of this dimension", kept, tried, pct(keptShare), f, validKept));
                    continue;
                }
                // a share between 0 and 1 is judged from 10 spots on (fewer pass whatever happens: T-15); a rate of 0 from one
                if (f > 0 && n < 10) { NOTES.add(phase + ": " + id + in + " (rate " + f + ") took " + placed + " of the " + n + " spots it could have been at: too few to judge a share"); continue; }
                double share = placed / (double) n;
                boolean ok = f == 0 ? placed == 0 : Math.abs(share - f) <= Z * Math.sqrt(f * (1 - f) / n) + 1e-9;
                check(phase, "structure " + id + in, ok, String.format(Locale.ROOT, "took %d of the %d spots it could have been at (%s), rate %s", placed, n, pct(share), f));
                if (f == 0) check(phase, "structure " + id + in, after == 0, counted + "; rate 0: none");
                else if (f <= 0.5 && before >= 20 && seen >= 20) check(phase, "structure " + id + in, after <= 0.8 * before, counted + "; rate " + f + ": clearly fewer");
                else if (f <= 0.5 && compared) NOTES.add(phase + ": " + counted + in + "; rate " + f + ": too few in the land with no rates to judge \"clearly fewer\" (under 20 there); judged by the spots it took");
            } else if (!counts.containsKey(id) || n == 0) {
                if (before >= 20 && seen >= 20) check(phase, "structure " + id + in, after >= 0.5 * before && after <= 2 * before, counted + "; no rate in force: within half to double");
                else if (compared) rare++;
            } else check(phase, "structure " + id + in, false, "counted as rated (" + c + ") but its rate is 1");
        }
        if (rare > 0) NOTES.add(phase + ": " + rare + " structure(s)" + in + " with no rate in force too rare to compare with the land with no rates (under 20 there)");
        checkSpread(phase, open, dim, starts);
    }

    /**
     * A structure's count in the yardstick's land brought to this land's share of the biomes it can start in (T-16: an
     * ocean ruin follows the oceans, an igloo the snow; two lands differ): {the yardstick's count over as many chunks of
     * its biomes as this land has, this land's chunks of its biomes}. Null when its biomes aren't known or either land has
     * too little of them to compare (under 2% of its chunks: a cave structure's biomes are never at the surface).
     */
    static double[] likeForLike(String id, Map<String, Object> starts, Map<String, Object> ref) {
        List<String> biomes = STRUCTURE_BIOMES.get(id);
        Map<String, Object> nowB = map(starts.get("chunksByBiome")), refB = map(ref.get("chunksByBiome"));
        if (biomes == null || biomes.isEmpty() || nowB.isEmpty() || refB.isEmpty()) return null;
        double nowValid = 0, refValid = 0;
        for (String b : biomes) { nowValid += num(nowB.get(b)); refValid += num(refB.get(b)); }
        if (nowValid < 0.02 * num(starts.get("chunks")) || refValid < 0.02 * num(ref.get("chunks"))) return null;
        return new double[]{num(map(ref.get("structures")).get(id)) * nowValid / refValid, nowValid};
    }

    /**
     * Even spread: in a set with a grid, the spots kept follow an even pattern over its cells. Where every structure of the
     * set takes at most half its spots, no two of them may be in cells side by side; at most a quarter, in no two
     * neighbouring cells, corners included. Where no rate thins a set, the same count is shown (what random spots give).
     */
    static void checkSpread(String phase, Set<String> open, String dim, Map<String, Object> starts) {
        Map<String, Object> positions = map(starts.get("structurePositions"));
        Map<String, List<String>> bySet = new TreeMap<>();
        for (Map.Entry<String, List<String>> e : STRUCTURE_SETS.entrySet()) for (String set : e.getValue()) bySet.computeIfAbsent(set, k -> new ArrayList<>()).add(e.getKey());
        for (Map.Entry<String, List<String>> e : bySet.entrySet()) {
            String set = e.getKey();
            int cell = SET_GRIDS.getOrDefault(set, 0);
            if (cell < 2) continue;
            double most = 0;
            List<int[]> cells = new ArrayList<>();
            for (String id : e.getValue()) {
                most = Math.max(most, open == null ? 1 : Math.min(1, effective("structures", open, dim, structure(id), null)));
                for (Object p : list(positions.get(id))) {
                    List<Object> xz = list(p);
                    cells.add(new int[]{Math.floorDiv((int) num(xz.get(0)), cell), Math.floorDiv((int) num(xz.get(1)), cell)});
                }
            }
            if (most <= 0 || cells.size() < 6) continue;
            int side = 0, corner = 0;
            for (int i = 0; i < cells.size(); i++)
                for (int j = i + 1; j < cells.size(); j++) {
                    int dx = Math.abs(cells.get(i)[0] - cells.get(j)[0]), dz = Math.abs(cells.get(i)[1] - cells.get(j)[1]);
                    if (dx + dz == 1) side++;
                    else if (dx == 1 && dz == 1) corner++;
                }
            String text = String.format(Locale.ROOT, "%d of its structures in %d-chunk cells: %d pairs side by side, %d at a corner", cells.size(), cell, side, corner);
            if (open == null) {
                if (SPREAD_SETS.contains(set)) NOTES.add(phase + ": spread of set " + set + (dim.equals("minecraft:overworld") ? "" : " in " + dim) + " with no rate thinning it (the control): " + text);
                continue;
            }
            if (most <= 0.5) SPREAD_SETS.add(set);
            if (most <= 0.25) check(phase, "spread of set " + set + (dim.equals("minecraft:overworld") ? "" : " in " + dim), side + corner == 0, text + "; at most a quarter of its spots: none in neighbouring cells");
            else if (most <= 0.5) check(phase, "spread of set " + set + (dim.equals("minecraft:overworld") ? "" : " in " + dim), side == 0, text + "; at most half of its spots: none side by side");
        }
    }

    /** the sets whose spread some phase judged: the control (land with no rates) is shown for them */
    static final Set<String> SPREAD_SETS = new TreeSet<>();

    // ------------------------------------------------------------------ 3: features, counters
    static void checkFeatureCounters(String phase, Set<String> open, Map<String, Object> survey, String dim) {
        if (survey == null && STOPPED.contains(phase)) { NOTES.add(phase + ": features in " + dim + " not checked: the run stopped before this survey"); return; }
        if (survey == null) { check(phase, "features in " + dim, false, "no survey of " + dim + " for this phase"); return; }
        Map<String, Object> counts = map(path(survey, "rates", "feature", dim));
        for (String id : new TreeSet<>(counts.keySet())) {
            Map<String, Object> c = map(counts.get(id));
            double flat = effective("features", open, dim, feature(id), null);
            boolean byBiome = false;
            for (Section s : SECTIONS)
                for (Rule r : s.byKind.getOrDefault("features", List.of()))
                    if (!r.biomes.isEmpty() && (s.stage == null || open.contains(s.stage)) && feature(id).test(r.target)) byBiome = true;
            long picked = (long) num(c.get("picked")), kept = (long) num(c.get("kept")), calls = (long) num(c.get("calls")), placed = (long) num(c.get("placedSomething"));
            if (byBiome) { NOTES.add(phase + ": " + id + " in " + dim + ": its rate follows biomes; its counters mix them (" + kept + " of " + picked + " places kept); checked by its blocks"); continue; }
            if (picked == 0) { NOTES.add(phase + ": " + id + " in " + dim + ": called " + calls + " time(s), but its placement picked no place in this land (its biome or height wasn't there)"); continue; }
            int runs = (int) Math.max(1, Math.ceil(flat - 1e-9));
            double p = flat / runs;
            boolean ok = picked > 0 && (p >= 1 ? kept == picked : p <= 0 ? kept == 0 : Math.abs(kept / (double) picked - p) <= Z * Math.sqrt(p * (1 - p) / picked));
            check(phase, "feature " + id + " in " + dim, ok, String.format(Locale.ROOT, "rate %s: %d calls, its placement run %d time(s) each, %d places picked, %d kept (%s; expected %s), placed something in %d run(s)",
                    flat, calls, runs, picked, kept, pct(picked == 0 ? 0 : kept / (double) picked), pct(p), placed));
        }
    }

    // ------------------------------------------------------------------ 4: features, the blocks
    static final Map<String, Set<String>> ROCK = Map.of(
            "minecraft:overworld", Set.of("minecraft:stone", "minecraft:deepslate", "minecraft:granite", "minecraft:diorite", "minecraft:andesite", "minecraft:tuff"),
            "minecraft:the_nether", Set.of("minecraft:netherrack"));

    /** A phase's land (or Nether): its stages in the order opened (null: the no-rates phase, where nothing is rated). */
    record Land(String phase, Set<String> open, String which, Map<String, Object> survey) { }

    static Land land(String phase, String which) {
        for (Land l : LANDS) if (l.phase.equals(phase) && l.which.equals(which)) return l;
        return null;
    }

    /**
     * The same land with no rates (tools\rates-test.ps1 -Settle: a fresh world on the same seed, the base phase's land and
     * Nether surveyed again): every key of the test section compared on the very same land, the base phase's rates (the
     * start's) against none. The land is checked to be the same (its biomes, chunk by chunk counted), then totals: a
     * factor of 0, none; another, within 0.6 to 1.6 of it, judged from 20 expected on (fewer noted, T-18).
     */
    static void checkSameLand(Map<String, Map<String, Object>> test) {
        Set<String> open = new LinkedHashSet<>(); // the base phase: no stage open, the start's rates
        for (String which : List.of("land", "nether")) {
            String dim = which.equals("land") ? "minecraft:overworld" : "minecraft:the_nether";
            Land base = land("base", which), same = land("sameland", which);
            if (base == null || same == null) { check("sameland", "the same land", false, "no survey of the base phase's " + which + ", or of the same land with no rates"); continue; }
            Map<String, Object> bb = map(base.survey.get("spawnListsByBiome")), sb = map(same.survey.get("spawnListsByBiome"));
            int differ = 0;
            for (String b : union(bb.keySet(), sb.keySet())) if (num(map(bb.get(b)).get("chunks")) != num(map(sb.get(b)).get("chunks"))) differ++;
            check("sameland", "the same land in " + dim, differ == 0, (long) num(base.survey.get("chunks")) + " chunks at " + base.survey.get("centerChunk") + ": "
                    + (differ == 0 ? "the same biomes, chunk by chunk counted (" + sb.size() + " biomes)" : differ + " biomes with another number of chunks"));
            for (String part : List.of("blocks", "entities")) {
                Map<String, Object> keys = test.getOrDefault(part, Map.of());
                for (String key : keys.keySet()) {
                    if (!MODS.contains(namespaceOf(key))) continue;
                    M km = M.parse(key);
                    Predicate<M> names = null;
                    for (String pf : PLACED.keySet()) if (feature(pf).test(km)) { names = feature(pf); break; }
                    if (names == null) for (String k : KINDS) if (kind(k).test(km)) { names = kind(k); break; }
                    if (names == null) continue;
                    if (biomeRuleFor(open, dim, names)) { NOTES.add("sameland: " + key + " in " + dim + ": its rate follows biomes here; not compared by totals"); continue; }
                    double f = effective("features", open, dim, names, null);
                    List<String> ids = strs(keys.get(key));
                    double now = 0, was = 0;
                    for (Map.Entry<String, Object> e : map(base.survey.get(part)).entrySet()) if (listed(e.getKey(), ids)) now += num(e.getValue());
                    for (Map.Entry<String, Object> e : map(same.survey.get(part)).entrySet()) if (listed(e.getKey(), ids)) was += num(e.getValue());
                    String what = (part.equals("blocks") ? "blocks of " : "creatures of ") + key + " in " + dim + ", on the same land";
                    String text = String.format(Locale.ROOT, "%d with the start's rates, %d with none: %.2f times, rate %s", (long) now, (long) was, was == 0 ? 0 : now / was, trim(f));
                    if (f == 0) {
                        if (was >= 5) check("sameland", what, now <= 0.05 * was, text + ": none");
                        else NOTES.add("sameland: " + what + ": " + text + "; too few with none to judge \"none\"");
                    } else if (f * was < 20) NOTES.add("sameland: " + what + ": " + text + "; too few to judge (" + Math.round(f * was) + " expected)");
                    else check("sameland", what, now >= 0.6 * f * was && now <= 1.6 * f * was, text + ": within 0.6 to 1.6 of it");
                }
            }
        }
    }

    static final List<Land> LANDS = new ArrayList<>();

    /**
     * For a kind of a mod's own generator: every other phase's land (of the same kind of survey) where the kind runs as
     * its mod makes it in this dimension (a factor of 1 everywhere: the no-rates phase, or a phase whose rules leave it at
     * 1), its counts summed part by part: one yardstick with more land, so more of the biomes the kind grows in.
     */
    static Map<String, Object> pooledYardstick(String phase, String which, String dim, Predicate<M> names, List<String> used) {
        Map<String, Object> pool = new LinkedHashMap<>();
        for (Land l : LANDS) {
            if (l.phase.equals(phase) || !l.which.equals(which)) continue;
            if (l.open != null && (effective("features", l.open, dim, names, null) != 1 || biomeRuleFor(l.open, dim, names))) continue;
            used.add(l.phase);
            for (String key : List.of("blocks", "blocksByBiome", "blocksByHeight", "blocksByBiomeAndHeight")) {
                Map<String, Object> into = map(pool.computeIfAbsent(key, k -> new LinkedHashMap<String, Object>()));
                pool.put(key, into);
                Map<String, Object> from = map(l.survey.get(key));
                if (key.equals("blocks")) { addCounts(into, from); continue; }
                for (Map.Entry<String, Object> part : from.entrySet()) {
                    Map<String, Object> p = map(into.computeIfAbsent(part.getKey(), k -> new LinkedHashMap<String, Object>()));
                    into.put(part.getKey(), p);
                    addCounts(p, map(part.getValue()));
                }
            }
        }
        return pool;
    }

    static void addCounts(Map<String, Object> into, Map<String, Object> from) {
        for (Map.Entry<String, Object> e : from.entrySet()) into.put(e.getKey(), num(into.get(e.getKey())) + num(e.getValue()));
    }

    static void checkBlocks(String phase, Set<String> open, Map<String, Object> survey, Map<String, Object> ref, String dim, Map<String, Map<String, Object>> test, String which) {
        if (survey == null || ref == null) return;
        Map<String, Object> blocks = test.getOrDefault("blocks", Map.of());
        Map<String, Object> grounds = test.getOrDefault("ground", Map.of());
        Map<String, Object> cuts = test.getOrDefault("cut", Map.of());
        for (String key : blocks.keySet()) {
            List<String> ids = strs(blocks.get(key));
            M km = M.parse(key);
            if (!MODS.contains(namespaceOf(key))) { NOTES.add(key + ": its mod isn't installed here"); continue; }
            // the factor of the features (or the kind of a mod's own generator) this key names, here (every rule of the
            // design names them by this key)
            String some = null;
            for (String pf : PLACED.keySet()) if (feature(pf).test(km)) { some = pf; break; }
            boolean isKind = false;
            if (some == null) for (String k : KINDS) if (kind(k).test(km)) { some = k; isKind = true; break; }
            if (some == null) { NOTES.add(key + ": names no placed feature or kind here"); continue; }
            final Predicate<M> names = isKind ? kind(some) : feature(some);
            // what the blocks are measured against: rock (ores), or the ground the test section names (grass for what grows)
            List<String> ground = strs(grounds.get(key));
            // a kind's yardstick: every land where it ran as its mod makes it (the no-rates land may lack its biomes)
            Map<String, Object> yard = ref;
            String from = "";
            if (isKind) {
                List<String> used = new ArrayList<>();
                yard = pooledYardstick(phase, which, dim, names, used);
                from = " (yardstick: the land of " + String.join(", ", used) + ", where it ran as its mod makes it)";
            }
            double flat = effective("features", open, dim, names, null);
            Map<String, Double> factor = new TreeMap<>();
            for (String b : union(map(survey.get("blocksByBiome")).keySet(), map(yard.get("blocksByBiome")).keySet()))
                factor.put(b, effective("features", open, dim, names, biome(b)));
            boolean followsBiomes = factor.values().stream().anyMatch(f -> f != flat);
            // the test section can say a key's blocks follow the height and not the biome (its mod's code places them by
            // rock and height alone): then they are judged by height (T-16 asks for biomes only where blocks follow them)
            boolean byHeight = "height".equals(str(cuts.get(key))) && !followsBiomes;
            if (!followsBiomes) blockCheck(phase, key + " in " + dim + from, flat, expect(survey, yard, ids, dim, null, ground, byHeight), byHeight, isKind && !ground.isEmpty());
            else {
                // grouped by the factor each biome gets
                Map<Double, Set<String>> byFactor = new TreeMap<>();
                factor.forEach((b, f) -> byFactor.computeIfAbsent(f, k -> new TreeSet<>()).add(b));
                for (Map.Entry<Double, Set<String>> e : byFactor.entrySet())
                    blockCheck(phase, key + " in " + dim + ", biomes at " + trim(e.getKey()) + " (" + String.join(", ", e.getValue()) + ")" + from, e.getKey(),
                            expect(survey, yard, ids, dim, e.getValue(), ground, false), false, isKind && !ground.isEmpty());
            }
        }
    }

    /** Whether a block id is one of a test list's: an id, a pattern with *, or a pattern or id after ! to leave out. */
    static boolean listed(String id, List<String> list) {
        boolean in = false;
        for (String s : list) {
            boolean not = s.startsWith("!");
            String p = not ? s.substring(1) : s;
            boolean hit = p.contains("*") ? id.matches(Pattern.quote(p).replace("*", "\\E.*\\Q")) : p.equals(id);
            if (hit && not) return false;
            if (hit) in = true;
        }
        return in;
    }

    /** how the two lands are cut into parts, finest first: [the survey's key, what the report calls it] */
    static final String[][] PARTITIONS = {
            {"blocksByBiomeAndHeight", "biome and height"}, {"blocksByHeight", "height"}, {"blocksByBiome", "biome"}, {"blocks", "the whole land"}};

    /**
     * [the blocks counted in this land, the blocks this land would hold with no rates, the blocks the yardstick had,
     * the partition used]. Ores follow the rock they sit in, at their own heights and in their own biomes (coal high in
     * the mountains, gold and quartz twice as dense in the basalt deltas), so the yardstick's density is taken part by
     * part and weighed by this land's rock in each part (T-16). Two lands rarely share every biome: the finest cut whose
     * shared parts hold most (60%) of this land's rock is used: biome and height, then height alone, then biome alone,
     * then the whole land. {@code biomes}: only parts in these biomes (a rule that names biomes); height alone then
     * doesn't apply.
     */
    static Object[] expect(Map<String, Object> survey, Map<String, Object> ref, List<String> ids, String dim, Set<String> biomes, List<String> ground, boolean byHeight) {
        for (String[] p : PARTITIONS) {
            if (biomes != null && p[0].equals("blocksByHeight")) continue;
            // what grows on the ground follows the biome, not the height: measured against its ground, biome by biome
            if (!ground.isEmpty() && (p[0].equals("blocksByHeight") || p[0].equals("blocksByBiomeAndHeight"))) continue;
            // blocks that follow the height and not the biome: by height
            if (byHeight && (p[0].equals("blocksByBiome") || p[0].equals("blocksByBiomeAndHeight"))) continue;
            Map<String, Object> now, was;
            if (p[0].equals("blocks")) {
                if (biomes != null) continue;
                now = Map.of("all", survey.get("blocks"));
                was = Map.of("all", ref.get("blocks"));
            } else {
                now = map(survey.get(p[0]));
                was = map(ref.get(p[0]));
            }
            double observed = 0, predicted = 0, refBlocks = 0, shared = 0, all = 0;
            for (String part : union(now.keySet(), was.keySet())) {
                if (biomes != null && !biomes.contains(part.contains("|") ? part.substring(0, part.indexOf('|')) : part)) continue;
                double[] n = density(map(now.get(part)), ids, dim, ground), r = density(map(was.get(part)), ids, dim, ground);
                all += n[1];
                if (n[1] < 1000 || r[1] < 1000) continue;
                shared += n[1];
                observed += n[0];
                predicted += r[0] / r[1] * n[1];
                refBlocks += r[0];
            }
            if (all > 0 && shared >= 0.5 * all) return new Object[]{observed, predicted, refBlocks, p[1]};
        }
        return new Object[]{0.0, 0.0, 0.0, "nothing shared"};
    }

    /** [the blocks counted, the rock they sit in (or the ground the test section names for them)] */
    static double[] density(Map<String, Object> counts, List<String> ids, String dim, List<String> ground) {
        double b = 0, rock = 0;
        Set<String> host = ground.isEmpty() ? ROCK.get(dim) : new TreeSet<>(ground);
        for (Map.Entry<String, Object> e : counts.entrySet()) {
            if (listed(e.getKey(), ids)) b += num(e.getValue());
            if (host == null || host.contains(e.getKey())) rock += num(e.getValue());
        }
        return new double[]{b, rock};
    }

    static void blockCheck(String phase, String what, double f, Object[] e, boolean byHeight, boolean surface) {
        double observed = (Double) e[0], predicted = (Double) e[1], refBlocks = (Double) e[2];
        if (refBlocks < 50 || predicted < 30) { NOTES.add(phase + ": " + what + ": too few of these blocks to judge (" + (long) refBlocks + " in the yardstick's shared parts, " + Math.round(predicted) + " expected here; cut by " + e[3] + ")"); return; }
        double ratio = observed / predicted;
        String text = String.format(Locale.ROOT, "%d blocks, against %.0f this land would hold with no rates (the yardstick's density per block of its ground, part by part by %s, in this land's): %.2f times, rate %s", (long) observed, predicted, e[3], ratio, trim(f));
        if (f == 0) check(phase, "blocks of " + what, ratio <= 0.15, text + ": none (a vein placed across a biome's edge aside)");
        // what a mod's own generator grows on the surface follows more than the survey sees (Chaos Persists: the biome
        // under a chunk's corner, the first block from y 100 down): another land doesn't tell how much this one would
        // hold. Judged at 0 above, and on the same land (sameland); here noted (T-16, T-18)
        else if (surface) NOTES.add(phase + ": blocks of " + what + ": " + text + "; not judged across two lands (a mod's own generator grows them by more than the survey sees); judged on the same land, and by its counters");
        else if (byHeight && "height".equals(e[3])) check(phase, "blocks of " + what, ratio >= 0.6 * f && ratio <= 1.6 * f, text + ": within 0.6 to 1.6 of it (its mod places them by rock and height, not biome)");
        else if (!String.valueOf(e[3]).contains("biome"))
            // the two lands share too few biomes: by height alone, an ore that follows the biome can't be judged (in the
            // old instance Caverns & Chasms puts silver in place of gold in cold biomes); a rate of 0 is judged anyway
            NOTES.add(phase + ": blocks of " + what + ": " + text + "; not judged: the two lands share too few biomes for a rate other than 0 (T-16)");
        else check(phase, "blocks of " + what, ratio >= 0.6 * f && ratio <= 1.6 * f, text + ": within 0.6 to 1.6 of it");
    }

    // ------------------------------------------------------------------ 4: animals placed with new land
    static void checkAnimals(String phase, Set<String> open, Map<String, Object> land, Map<String, Object> ref, String dim) {
        if (land == null || ref == null) return;
        Map<String, Object> now = map(land.get("entities")), was = map(ref.get("entities"));
        for (String id : was.keySet()) {
            String lock = lockStage(id);
            double f = lock != null && !open.contains(lock) ? 0 : effective("spawns", open, dim, mob(id), null);
            boolean biomeRules = false;
            for (Section s : SECTIONS) for (Rule r : s.byKind.getOrDefault("spawns", List.of())) if (!r.biomes.isEmpty() && mob(id).test(r.target)) biomeRules = true;
            if (f == 0 && !biomeRules && num(was.get(id)) >= 3)
                check(phase, "animals placed with new land", num(now.get(id)) == 0, id + ": " + (long) num(now.get(id)) + " (no rates: " + (long) num(was.get(id)) + "), rate 0: none");
        }
    }

    // ------------------------------------------------------------------ 5: the log
    static void checkLog(Path log) throws Exception {
        if (!Files.exists(log)) { check("log", "server log", false, "no server log"); return; }
        List<String> lines = Files.readAllLines(log, StandardCharsets.ISO_8859_1);
        List<String> errors = new ArrayList<>(), typos = new ArrayList<>();
        Set<String> notInstalled = new TreeSet<>();
        Pattern ours = Pattern.compile("divine\\.(stage|unlocks|worldgen|tools)\\b|divine_(stage|unlocks|worldgen|tools)\\.mixins");
        Pattern nothing = Pattern.compile("divine_worldgen: rates: .*?: (\\S+) names nothing the game has");
        for (String l : lines) {
            if (l.contains("/ERROR]") && ours.matcher(l).find()) errors.add(l.trim());
            var m = nothing.matcher(l);
            if (m.find()) {
                String ns = namespaceOf(m.group(1));
                if (MODS.contains(ns)) typos.add(l.substring(l.indexOf("rates: ") + 7).trim());
                else notInstalled.add(m.group(1));
            }
        }
        check("log", "server log", errors.isEmpty(), errors.isEmpty() ? "no ERROR lines from our mods" : errors.size() + " ERROR lines from our mods, e.g. " + errors.get(0));
        check("log", "server log", typos.isEmpty(), typos.isEmpty() ? "every rule naming nothing names a mod not installed here" + (notInstalled.isEmpty() ? "" : " (" + String.join(", ", notInstalled) + ")") : "rules naming nothing of an installed mod: " + new TreeSet<>(typos));
        if (!notInstalled.isEmpty()) NOTES.add("rules for mods not installed here, left unchecked: " + String.join(", ", notInstalled));
    }

    // ------------------------------------------------------------------ reading
    @SuppressWarnings("unchecked")
    static void readDesign(Path cfg) throws Exception {
        Map<String, Object> wg = json(cfg.resolve("config").resolve("divine_worldgen.json"));
        Map<String, Object> rates = map(wg == null ? null : wg.get("rates"));
        SECTIONS.add(section(null, map(rates.get("from_start"))));
        for (Map.Entry<String, Object> e : map(rates.get("by_stage")).entrySet()) SECTIONS.add(section(e.getKey(), map(e.getValue())));
        Map<String, Object> st = json(cfg.resolve("config").resolve("divine_stage.json"));
        for (String a : strs(st.get("always"))) ALWAYS.add(M.parse(a));
        for (Object o : (List<Object>) st.getOrDefault("stages", List.of())) {
            Map<String, Object> s = map(o);
            for (String c : strs(s.get("content"))) OPENS.add(new String[]{c, String.valueOf(s.get("id"))});
        }
    }

    static Section section(String stage, Map<String, Object> o) {
        Map<String, List<Rule>> byKind = new LinkedHashMap<>();
        for (String kind : List.of("spawns", "structures", "features")) {
            List<Rule> rules = new ArrayList<>();
            int order = 0;
            for (Object x : list(o.get(kind))) {
                Map<String, Object> r = map(x);
                order++;
                List<M> biomes = new ArrayList<>();
                for (String b : strs(r.get("biomes"))) biomes.add(M.parse(b));
                rules.add(new Rule(M.parse(String.valueOf(r.get("match"))), biomes, new TreeSet<>(strs(r.get("dimensions"))), num(r.get("factor")), order));
            }
            byKind.put(kind, rules);
        }
        return new Section(stage, byKind);
    }

    /**
     * The sets that hold several structures, from the game's facts (the owner, 2026-12-20: listed "just to acknowledge
     * and make sure"): a spot one of them gives up goes to the others (D-045), so a structure kept commoner than its
     * set-mates gains their spots wherever both can start. Marked: the structures sharing a biome with another of the set.
     */
    static String sharedSets() {
        Map<String, List<String>> bySet = new TreeMap<>();
        for (Map.Entry<String, List<String>> e : STRUCTURE_SETS.entrySet()) for (String set : e.getValue()) bySet.computeIfAbsent(set, k -> new ArrayList<>()).add(e.getKey());
        StringBuilder sb = new StringBuilder();
        int shared = 0, overlapping = 0;
        for (Map.Entry<String, List<String>> e : bySet.entrySet()) {
            List<String> st = new ArrayList<>(new TreeSet<>(e.getValue()));
            if (st.size() < 2) continue;
            shared++;
            Set<String> marked = new TreeSet<>();
            int pairs = 0;
            for (int i = 0; i < st.size(); i++)
                for (int k = i + 1; k < st.size(); k++) {
                    Set<String> a = new HashSet<>(STRUCTURE_BIOMES.getOrDefault(st.get(i), List.of()));
                    a.retainAll(STRUCTURE_BIOMES.getOrDefault(st.get(k), List.of()));
                    if (!a.isEmpty()) { pairs++; marked.add(st.get(i)); marked.add(st.get(k)); }
                }
            if (pairs > 0) overlapping++;
            int grid = SET_GRIDS.getOrDefault(e.getKey(), 0);
            List<String> names = new ArrayList<>();
            for (String s : st) names.add(marked.contains(s) ? "**" + s + "**" : s);
            sb.append("| `").append(e.getKey()).append("` | ").append(st.size()).append(" | ").append(grid > 0 ? String.valueOf(grid) : "-").append(" | ")
                    .append(pairs).append(" | ").append(String.join(", ", names)).append(" |\n");
        }
        if (shared == 0) return "";
        return "\n## Sets shared by several structures\n\n" + bySet.size() + " structure sets in this game, " + shared + " holding several structures, " + overlapping
                + " of those with structures that can start in the same biome (in **bold**). In such a set, a spot one structure gives up goes to the others"
                + " where they can start (D-045): an exception keeping one of them commoner than the rest gains their spots there.\n\n"
                + "| set | structures | grid (chunks) | pairs sharing a biome | structures |\n|---|---|---|---|---|\n" + sb;
    }

    static void readFacts(Map<String, Object> dump) {
        if (dump == null) return;
        Map<String, Object> f = map(dump.get("facts"));
        for (Map.Entry<String, Object> e : map(f.get("tags")).entrySet()) {
            Map<String, Set<String>> kinds = TAGS.computeIfAbsent(e.getKey(), k -> new HashMap<>());
            for (Map.Entry<String, Object> k : map(e.getValue()).entrySet()) kinds.computeIfAbsent(k.getKey(), x -> new TreeSet<>()).addAll(strs(k.getValue()));
        }
        for (Map.Entry<String, Object> e : map(f.get("structureSets")).entrySet()) STRUCTURE_SETS.put(e.getKey(), strs(e.getValue()));
        for (Map.Entry<String, Object> e : map(f.get("setGrids")).entrySet()) SET_GRIDS.put(e.getKey(), (int) num(e.getValue()));
        for (Map.Entry<String, Object> e : map(f.get("structureBiomes")).entrySet()) STRUCTURE_BIOMES.put(e.getKey(), strs(e.getValue()));
        for (Map.Entry<String, Object> e : map(f.get("placedFeatures")).entrySet()) PLACED.put(e.getKey(), String.valueOf(e.getValue()));
        MODS.addAll(strs(f.get("mods")));
        KINDS.addAll(strs(f.get("kinds")));
    }

    @SuppressWarnings("unchecked")
    static Map<String, Map<String, Object>> testSection(Path cfg) throws Exception {
        Map<String, Object> t = json(cfg.resolve("test.json"));
        Map<String, Map<String, Object>> out = new HashMap<>();
        if (t != null) for (Map.Entry<String, Object> e : t.entrySet()) out.put(e.getKey(), map(e.getValue()));
        return out;
    }

    static String namespaceOf(String rule) {
        String s = rule.startsWith("#") ? rule.substring(1) : rule;
        int i = s.indexOf(':');
        return i < 0 ? s : s.substring(0, i);
    }

    // ------------------------------------------------------------------ small helpers
    static <T> Set<T> union(Collection<T> a, Collection<T> b) { Set<T> s = new TreeSet<>(a); s.addAll(b); return s; }

    static String pct(double x) { return String.format(Locale.ROOT, "%.1f%%", 100 * x); }

    /** a dimension id as part of a survey's file name (the survey command takes one word): "divine_worldgen:plain" -> "divine_worldgen_plain" */
    static String fileTag(String dim) { return dim.replace(':', '_').replace('/', '_'); }

    static String fmt(double x) { return String.format(Locale.ROOT, "%.1f", x); }

    static Object path(Map<String, Object> o, String... keys) {
        Object cur = o;
        for (String k : keys) { if (!(cur instanceof Map<?, ?> m)) return null; cur = m.get(k); }
        return cur;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Object o) { return o instanceof Map<?, ?> m ? (Map<String, Object>) m : new LinkedHashMap<>(); }

    @SuppressWarnings("unchecked")
    static List<Object> list(Object o) { return o instanceof List<?> l ? (List<Object>) l : new ArrayList<>(); }

    static List<String> strs(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) for (Object x : l) out.add(String.valueOf(x));
        else if (o != null) out.add(String.valueOf(o));
        return out;
    }

    static double num(Object o) { return o instanceof Number n ? n.doubleValue() : 0; }

    static String str(Object o) { return o == null ? "" : String.valueOf(o); }

    @SuppressWarnings("unchecked")
    static Map<String, Object> json(Path p) throws Exception {
        if (p == null || !Files.exists(p)) return null;
        Object o = Json.parse(Files.readString(p, StandardCharsets.UTF_8));
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
    }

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
