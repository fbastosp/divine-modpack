package divine.worldgen;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.IntFunction;

/**
 * How common biomes are, in a dimension's climate lists (D-061 to D-063; docs/systems/worldgen.md, section 18): which
 * entries of the lists are handed from one biome to another, which yield where two overlap and which are taken out,
 * worked out from the entries' ranges, what each biome is (its own climate, its kind) and how much ground each entry
 * wins. Pure arithmetic, nothing of the game, so it is unit-tested by itself (ListEditTest, D-054); ListValues measures
 * a dimension, asks this, and puts the result into the game's lists.
 * <p>
 * An entry holds its ranges as {temperature, humidity, continentalness, erosion, depth, weirdness}, quantized as the
 * game counts them (x 10,000), an offset (the game adds its square to the entry's distance from every place) and a
 * biome (an index into the caller's table). A dimension may have several lists (a library's regions, each answering in
 * its own cells); a biome's land is its entries' land summed over all of them. <b>No range is ever changed and no entry
 * is removed but a mod's deep copies</b>: an entry changes biome, or yields where it ties. So every list still covers
 * every climate it covered (a gap would let a cave biome's entry be the nearest one at the surface).
 * <p>
 * In this order (the plan, docs/archive/2026-12-14-biome-lists-plan.md, section 3):
 * <ol>
 * <li><b>Entries laid over a list</b> are recognised by what they are: an entry overlapping an earlier entry of another
 * biome, with the same offset (mods add theirs after the list's own); a biome most of whose entries are such is
 * <i>laid over</i> (every MCreator biome mod's). <b>Deep copies</b>: a laid-over biome's entries at depth 1, in a list
 * whose own surface biomes have none there (Terralith's); they claim the deep underground beneath the list's own land,
 * and are taken out.</li>
 * <li><b>Defaults</b> (D-063): a laid-over biome the design doesn't name keeps the land it has today by the game's luck
 * at ties ({@code pack}), now by rule: entries inside its own climate ranges are handed to it.</li>
 * <li><b>Never and only</b>: each entry of the biome goes to its most alike neighbour (an heir named in the design
 * first).</li>
 * <li><b>Land and times</b>: commoner by taking the set of alike entries whose land comes closest to the goal; rarer by
 * handing away the biome's own entries farthest from the middle of its climate first, so it keeps its heart.</li>
 * <li><b>Ties settled</b> last, by the final biomes: where two entries of different biomes overlap, the later gets a
 * hair more distance, so the earlier (the list's own) wins every time, however the game's search is asked.</li>
 * </ol>
 * <b>Which entries change hands</b> (D-062): never across the climate fence (a biome's own temperature: snowy with
 * snowy, hot with hot; its rainfall: dry with dry; and what it is: land, ocean, river, shore or cave, where a biome is
 * water, a shore or a cave by its tags and land otherwise), and at the same depth; then heirs named in the design,
 * entries inside the biome's own ranges, its own kind (tags: a biome of the same kind first; any other, with tags or
 * without, by the readings alone), entries touching its own, the same shape of ground, the nearest climate. A giver
 * keeps at least half its land. Whole entries only, and an entry takes its twins (the same ranges at another depth)
 * with it.
 */
final class ListEdit {
    private ListEdit() { }

    static final int TEMPERATURE = 0, HUMIDITY = 1, CONTINENTALNESS = 2, EROSION = 3, DEPTH = 4, WEIRDNESS = 5;
    /** The game's quantized 1.0 (Climate.quantizeCoord). */
    static final long ONE = 10_000;
    /** How much the ground's shape (continentalness, erosion, weirdness) counts against the climate in likeness: squared, so 100 times linearly. */
    static final long SHAPE = 10_000;

    /** An entry's depth: at the surface (its range holds 0), a deep copy (exactly depth 1), or a cave entry (anything else). */
    static final int SURFACE = 0, DEEP = 1, CAVE = 2;
    /** A biome's climate band, from its own temperature: snow falls below 0.15 (vanilla's own line), hot above 1. */
    static final int SNOWY = 0, MILD = 1, HOT = 2;
    /** What a biome is: land, ocean, river, shore (beach), underground; unknown only for a biome the caller's table doesn't hold. */
    static final int LAND = 0, OCEAN = 1, RIVER = 2, BEACH = 3, UNDERGROUND = 4, UNKNOWN = -1;
    /** How much of the climate fence a receiver must pass: all of it, what it is only (the climate given up first), or none. */
    static final int FENCE_ALL = 2, FENCE_CLASS = 1, FENCE_NONE = 0;

    /**
     * What a biome is, from what its tags say: a cave, an ocean, a river or a shore; **land otherwise**. A biome that
     * carries no tag at all (vanilla's ice spikes, most MCreator biomes) is land: its land never goes to water or a shore,
     * nor theirs to it (taking it for "unknown" let ice spikes become frozen river and plains become stony shore).
     */
    static int classOf(boolean underground, boolean ocean, boolean river, boolean shore) {
        return underground ? UNDERGROUND : ocean ? OCEAN : river ? RIVER : shore ? BEACH : LAND;
    }

    /** One entry of a climate list: its ranges (see the class), its offset, its biome (an index into the caller's table). */
    record Entry(long[] lo, long[] hi, long offset, int biome) { }

    static int depthKind(Entry e) {
        long lo = e.lo[DEPTH], hi = e.hi[DEPTH];
        if (lo <= 0 && 0 <= hi) return SURFACE;
        if (lo == ONE && hi == ONE) return DEEP;
        return CAVE;
    }

    static int band(float temperature) { return temperature < 0.15f ? SNOWY : temperature > 1.0f ? HOT : MILD; }

    /** What the edit knows of each biome, by index: its band and rainfall (its own definition), its kinds (tags, bits), what it is, and whether it is a library's placeholder that never moves. */
    static final class Facts {
        final int n;
        final int[] band, wet, cls;
        final long[] kinds;
        final boolean[] fixed;
        /** each biome's name, for the notes */
        final String[] names;

        Facts(int n) {
            this.n = n;
            band = new int[n];
            wet = new int[n];
            cls = new int[n];
            kinds = new long[n];
            fixed = new boolean[n];
            names = new String[n];
            Arrays.fill(band, MILD);
            Arrays.fill(wet, 1);
            Arrays.fill(cls, LAND);
            for (int i = 0; i < n; i++) names[i] = "biome " + i;
        }
    }

    /**
     * The biomes laid over the lists: a surface biome most of whose surface entries overlap an earlier entry of another
     * biome with the same offset, in their list (mods add theirs after the list's own: every MCreator biome mod's). Its
     * deep copies don't count (under a list with none of its own, Terralith's, they overlap nothing), and a biome with no
     * entry at the surface is never one: its land at the ground is none, and vanilla's own lush caves overlaps its
     * dripstone caves (an overlap settled with the other ties, the earlier entry winning, when the list is edited).
     * A library's placeholder never counts.
     */
    static Set<Integer> laidOver(Entry[][] lists, Facts f) {
        Map<Integer, int[]> counts = new HashMap<>(); // biome -> {surface entries, of them laid over}
        for (Entry[] e : lists)
            for (int j = 0; j < e.length; j++) {
                if (depthKind(e[j]) != SURFACE) continue;
                int[] c = counts.computeIfAbsent(e[j].biome, x -> new int[2]);
                boolean laid = false;
                for (int i = 0; i < j && !laid; i++) laid = e[i].biome != e[j].biome && e[i].offset == e[j].offset && overlap(e[i], e[j]);
                c[0]++;
                if (laid) c[1]++;
            }
        Set<Integer> out = new TreeSet<>();
        counts.forEach((b, c) -> { if (!(b < f.n && f.fixed[b]) && 2 * c[1] > c[0]) out.add(b); });
        return out;
    }

    /** What the design asks of a dimension, by biome index. {@code land}: shares of the ground, 0 to 1. {@code kept}: null without "only". */
    static final class Wishes {
        final Set<Integer> never = new TreeSet<>();
        final Map<Integer, Double> times = new LinkedHashMap<>();
        final Map<Integer, Double> land = new LinkedHashMap<>();
        final Map<Integer, Integer> heirs = new HashMap<>();
        Set<Integer> kept;

        boolean isEmpty() { return never.isEmpty() && times.isEmpty() && land.isEmpty() && kept == null; }
    }

    /**
     * A dimension's lists and what its measure found: each entry's share of the ground (ties counted for the earlier
     * entry, as they will be settled), and each biome's land as the pack gives it today (the game's own search at ties).
     */
    static final class Lists {
        final Entry[][] entries;
        final double[][] land;
        final double[] pack;

        Lists(Entry[][] entries, double[][] land, double[] pack) { this.entries = entries; this.land = land; this.pack = pack; }
    }

    /** One entry handed over: its list and index, its biome before and after, the ground it wins, and the wish. */
    record Move(int list, int entry, int from, int to, double land, String wish) { }

    /** One wish's outcome: what the pack gives the biome, what was asked, what the edited lists give it, and how. */
    /**
     * A wish's outcome: the land before, asked and expected, the entries handed and the largest; {@code stepLeft} the
     * smallest whole entry it could still have taken or handed away (-1: none), so that "as near as whole entries allow"
     * can be checked: no single entry left would have brought it nearer than half its land.
     */
    record Target(String wish, int biome, double before, double asked, double expected, int entries, double largest, double stepLeft, double available) { }

    static final class Result {
        final int[][] biome;
        final long[][] offset;
        final boolean[][] removed;
        final List<Move> moves = new ArrayList<>();
        final Map<String, Target> targets = new LinkedHashMap<>();
        final Set<Integer> laidOver = new TreeSet<>();
        final boolean[] hasOwnDeep;
        /** each biome's land after the edit, by the measure */
        double[] landAfter;
        int yielded, deepCopies;
        /** entries of a cave biome left out with nothing kept at their depth: taken out, so the land above reaches down */
        int takenOut;
        final List<String> notes = new ArrayList<>();

        Result(Lists l) {
            int k = l.entries.length;
            biome = new int[k][];
            offset = new long[k][];
            removed = new boolean[k][];
            hasOwnDeep = new boolean[k];
            for (int i = 0; i < k; i++) {
                Entry[] e = l.entries[i];
                biome[i] = new int[e.length];
                offset[i] = new long[e.length];
                removed[i] = new boolean[e.length];
                for (int j = 0; j < e.length; j++) { biome[i][j] = e[j].biome; offset[i][j] = e[j].offset; }
            }
        }

        boolean changesAnything() { return !moves.isEmpty() || yielded > 0 || deepCopies > 0; }
    }

    // ------------------------------------------------------------------ geometry
    /**
     * Whether two ranges share more than an edge: a common stretch of some length, or one is a single value lying
     * inside (or equal to) the other. Two ranges that only touch end to end don't: that is how a list's entries tile
     * the readings, and a place exactly on the edge is a tie the game settles by order, of no size.
     */
    static boolean share(long lo1, long hi1, long lo2, long hi2) {
        boolean point1 = lo1 == hi1, point2 = lo2 == hi2;
        if (point1 && point2) return lo1 == lo2;
        if (point1) return lo2 <= lo1 && lo1 <= hi2;
        if (point2) return lo1 <= lo2 && lo2 <= hi1;
        return Math.max(lo1, lo2) < Math.min(hi1, hi2);
    }

    /** Two entries hold places in common: their ranges share more than an edge in all six readings. */
    static boolean overlap(Entry a, Entry b) {
        for (int k = 0; k < 6; k++) if (!share(a.lo[k], a.hi[k], b.lo[k], b.hi[k])) return false;
        return true;
    }

    /** Two entries at the same depth: their depth ranges meet (edges included). */
    static boolean sameDepth(Entry a, Entry b) { return a.lo[DEPTH] <= b.hi[DEPTH] && b.lo[DEPTH] <= a.hi[DEPTH]; }

    /** The same biome, the same five ranges, another depth: the entry a surface biome has again further down. */
    static boolean twin(Entry a, Entry b) {
        if (a.biome != b.biome || a.lo[DEPTH] == b.lo[DEPTH] && a.hi[DEPTH] == b.hi[DEPTH]) return false;
        for (int k = 0; k < 6; k++) if (k != DEPTH && (a.lo[k] != b.lo[k] || a.hi[k] != b.hi[k])) return false;
        return true;
    }

    /** 0 when two entries meet in the five readings (edges included), else how far apart, the ground's shape counting {@link #SHAPE} times the climate. */
    static long apart(Entry a, Entry b) {
        return SHAPE * (gap(a.lo[CONTINENTALNESS], a.hi[CONTINENTALNESS], b.lo[CONTINENTALNESS], b.hi[CONTINENTALNESS])
                + gap(a.lo[EROSION], a.hi[EROSION], b.lo[EROSION], b.hi[EROSION]) + gap(a.lo[WEIRDNESS], a.hi[WEIRDNESS], b.lo[WEIRDNESS], b.hi[WEIRDNESS]))
                + gap(a.lo[TEMPERATURE], a.hi[TEMPERATURE], b.lo[TEMPERATURE], b.hi[TEMPERATURE]) + gap(a.lo[HUMIDITY], a.hi[HUMIDITY], b.lo[HUMIDITY], b.hi[HUMIDITY]);
    }

    private static long gap(long loA, long hiA, long loB, long hiB) {
        long d = loB > hiA ? loB - hiA : loA > hiB ? loA - hiB : 0;
        return d * d;
    }

    /** How far apart two entries' middles lie, the ground's shape counting {@link #SHAPE} times the climate; depth left out. */
    static long likeness(Entry a, Entry b) {
        long t = mid(a, TEMPERATURE) - mid(b, TEMPERATURE), h = mid(a, HUMIDITY) - mid(b, HUMIDITY);
        long c = mid(a, CONTINENTALNESS) - mid(b, CONTINENTALNESS), e = mid(a, EROSION) - mid(b, EROSION), w = mid(a, WEIRDNESS) - mid(b, WEIRDNESS);
        return SHAPE * (c * c + e * e + w * w) + t * t + h * h;
    }

    private static long mid(Entry a, int k) { return (a.lo[k] + a.hi[k]) / 2; }

    /** The part of entry a's five ranges that lies inside entry b's (1: all of it; 0: none), a single value counting as inside or not. */
    static double inside(Entry a, Entry b) {
        double f = 1;
        for (int k = 0; k < 6; k++) {
            if (k == DEPTH) continue;
            long lo = Math.max(a.lo[k], b.lo[k]), hi = Math.min(a.hi[k], b.hi[k]);
            if (a.lo[k] == a.hi[k]) { if (a.lo[k] < b.lo[k] || a.lo[k] > b.hi[k]) return 0; continue; }
            if (hi <= lo) return 0;
            f *= (hi - lo) / (double) (a.hi[k] - a.lo[k]);
        }
        return f;
    }

    // ------------------------------------------------------------------ ties
    /**
     * Each entry's offset after ties are settled: an entry that holds places in common with an earlier entry of
     * another biome and the same offset gets an offset one larger than that one's (the game's distance to it is larger
     * by a hair, and the earlier entry wins exactly where they tie). Offsets that differ were set by the list's author
     * and are kept. Entries marked in {@code skip} (taken out) play no part.
     */
    static long[] settleTies(Entry[] e, boolean[] skip, int[] yieldedCount) {
        long[] off = new long[e.length];
        int yielded = 0;
        for (int j = 0; j < e.length; j++) {
            long o = e[j].offset;
            if (skip == null || !skip[j])
                for (int i = 0; i < j; i++)
                    if ((skip == null || !skip[i]) && e[i].biome != e[j].biome && e[i].offset == e[j].offset && off[i] >= o && overlap(e[i], e[j])) o = off[i] + 1;
            if (o != e[j].offset) yielded++;
            off[j] = o;
        }
        if (yieldedCount != null) yieldedCount[0] = yielded;
        return off;
    }

    // ------------------------------------------------------------------ the edit
    static Result decide(Lists lists, Facts f, Wishes w) { return new Decision(lists, f, w, null).run(); }

    /** The same, with the biomes laid over the lists already worked out ({@link #laidOver}). */
    static Result decide(Lists lists, Facts f, Wishes w, Set<Integer> laidOver) { return new Decision(lists, f, w, laidOver).run(); }

    /** One run of the edit: its working state, so that the steps can share it. */
    private static final class Decision {
        final Lists l;
        final Facts f;
        final Wishes w;
        final Result r;
        final int nl, nb;
        final int[][] cur;
        final boolean[][] moved, deepCopy, takenOut;
        /** entries moved by a wish of land or times (or a default): never moved again; those handed by never or only may be */
        final boolean[][] wished;
        /** each biome's land once never and only are done: a giver keeps at least half of it */
        private double[] base0;
        /** the last commoner or rarer: the smallest whole entry it could still have taken or handed away (-1: none) */
        private double stepLeft = -1;
        /** the last commoner or rarer: all the land it could still have taken (every giver keeping half) or handed away */
        private double available = 0;
        /** biomes whose number is decided (defaults, land, times done): they take no more land unless nothing else can */
        private final Set<Integer> settled = new HashSet<>();
        /** the biomes a hand-over now avoids as receivers, unless nothing else can take the entry (softAvoid false: not even then) */
        private Set<Integer> avoid = Set.of();
        private boolean softAvoid = true;
        /** the biomes a hand-over never gives to (a biome made rarer never gives to one whose number is decided) */
        private Set<Integer> hardAvoid = Set.of();
        final double[] now, start, pack;
        /** per list: entries with the same original biome and five ranges (twins), by a key */
        final List<Map<String, List<Integer>>> twins = new ArrayList<>();
        final Set<Integer> never = new TreeSet<>(), present = new TreeSet<>(), goals = new HashSet<>();
        final Set<Integer> known;

        Decision(Lists lists, Facts facts, Wishes wishes, Set<Integer> laidOver) {
            l = lists;
            f = facts;
            w = wishes;
            known = laidOver;
            r = new Result(lists);
            nl = lists.entries.length;
            int max = Math.max(facts.n, lists.pack.length);
            for (Entry[] e : lists.entries) for (Entry x : e) max = Math.max(max, x.biome + 1);
            nb = max;
            cur = r.biome;
            moved = new boolean[nl][];
            deepCopy = new boolean[nl][];
            takenOut = new boolean[nl][];
            wished = new boolean[nl][];
            for (int k = 0; k < nl; k++) {
                int n = lists.entries[k].length;
                moved[k] = new boolean[n]; deepCopy[k] = new boolean[n]; takenOut[k] = new boolean[n]; wished[k] = new boolean[n];
            }
            now = new double[nb];
            pack = Arrays.copyOf(lists.pack, nb);
            start = new double[nb];
        }

        private boolean fixed(int b) { return b < f.n && f.fixed[b]; }

        /** The whole climate fence: the same temperature band, dry with dry, and the same class (what it is). */
        private boolean fence(int a, int b) {
            if (fixed(a) || fixed(b)) return false;
            if (a >= f.n || b >= f.n) return true;
            if (f.band[a] != f.band[b] && f.band[a] >= 0 && f.band[b] >= 0) return false;
            if (f.wet[a] != f.wet[b] && f.wet[a] >= 0 && f.wet[b] >= 0) return false;
            return sameClass(a, b);
        }

        /** The same class: land with land, water with the same water, shore with shore, cave with cave. */
        private boolean sameClass(int a, int b) {
            if (fixed(a) || fixed(b)) return false;
            if (a >= f.n || b >= f.n) return true;
            return f.cls[a] == UNKNOWN || f.cls[b] == UNKNOWN || f.cls[a] == f.cls[b];
        }

        /**
         * 0: both biomes' tags say they are of a kind in common; 1 otherwise. A biome of another kind and a biome whose
         * tags say nothing are alike here: the readings decide between them (ranking "says nothing" above "another kind"
         * sent plains to stony shore, which carries no kind tag, rather than to the forest beside it).
         */
        private int kind(int a, int b) {
            if (a >= f.n || b >= f.n || f.kinds[a] == 0 || f.kinds[b] == 0) return 1;
            return (f.kinds[a] & f.kinds[b]) != 0 ? 0 : 1;
        }

        private String name(int b) { return b >= 0 && b < f.n && f.names[b] != null ? f.names[b] : "biome " + b; }

        Result run() {
            findLaidOverAndDeepCopies();
            for (int k = 0; k < nl; k++) for (int i = 0; i < l.entries[k].length; i++) {
                if (deepCopy[k][i]) continue;
                now[cur[k][i]] += l.land[k][i];
                present.add(cur[k][i]);
            }
            System.arraycopy(now, 0, start, 0, nb);
            base0 = start.clone();
            for (int b : w.never) if (present.contains(b) && !fixed(b)) never.add(b); else if (!present.contains(b)) r.notes.add("never " + name(b) + ": no entry of it in this dimension's lists; nothing to do");
            if (w.kept != null) for (int b : present) if (!w.kept.contains(b) && !fixed(b)) never.add(b);
            for (int b : w.land.keySet()) if (present.contains(b) && !never.contains(b)) goals.add(b);
            for (int b : w.times.keySet()) if (present.contains(b) && !never.contains(b)) goals.add(b);
            for (int b : r.laidOver) if (!never.contains(b)) goals.add(b);

            // defaults: a laid-over biome the design doesn't name keeps its land of today, by rule and from inside its own ranges (D-063)
            for (int b : r.laidOver) {
                if (never.contains(b) || w.times.containsKey(b) || w.land.containsKey(b)) continue;
                adjust(b, pack[b], "default", true);
            }
            // never and only: every entry to its most alike neighbour
            for (int b : never) handAway(b);
            base0 = now.clone(); // what each biome has once the others are left out: a giver keeps at least half of that
            for (Map.Entry<Integer, Double> t : w.land.entrySet()) {
                int b = t.getKey();
                if (never.contains(b)) { r.notes.add("land " + name(b) + ": it is also left out (never or only); left out"); continue; }
                if (!present.contains(b)) { r.notes.add("land " + name(b) + ": no entry of it in this dimension's lists to say where it belongs; given nothing"); r.targets.put("land " + b, new Target("land", b, 0, t.getValue(), 0, 0, 0, -1, 0)); continue; }
                adjust(b, t.getValue(), "land", false);
            }
            for (Map.Entry<Integer, Double> t : w.times.entrySet()) {
                int b = t.getKey();
                if (never.contains(b)) { r.notes.add("times " + name(b) + ": it is also left out (never or only); left out"); continue; }
                if (!present.contains(b)) { r.notes.add("times " + name(b) + ": no entry of it in this dimension's lists; nothing to do"); continue; }
                // the factor works on what the biome has once never and only are done (a copy's kept biomes have gained what the others
                // lost), or on what the pack gives it (a biome laid over the list wins today by luck what its entries don't hold)
                double base = Math.max(now[b], pack[b]);
                if (!(base > 0)) { r.notes.add("times " + name(b) + ": it has no land here today, so a factor gives it none (\"land\" gives a biome a share of the ground)"); r.targets.put("times " + b, new Target("times", b, 0, 0, now[b], 0, 0, -1, 0)); continue; }
                adjust(b, base * t.getValue(), "times", false, base);
            }
            // each wish's outcome as the world gets it: its biome's land once every wish is done (one decided early can still have
            // been given land when nothing else could take it; the plan reported crimson tundra's share before allium gave it 0.9%)
            for (Map.Entry<String, Target> e : r.targets.entrySet()) {
                Target t = e.getValue();
                if (t.biome() >= 0 && t.biome() < nb) e.setValue(new Target(t.wish(), t.biome(), t.before(), t.asked(), now[t.biome()], t.entries(), t.largest(), t.stepLeft(), t.available()));
            }
            // deep copies out, then ties settled by the final biomes (a hand-over makes ties of its own: two overlapping entries of one biome, one handed away)
            for (int k = 0; k < nl; k++) for (int i = 0; i < l.entries[k].length; i++) {
                if (deepCopy[k][i]) { r.removed[k][i] = true; r.deepCopies++; }
                else if (takenOut[k][i]) { r.removed[k][i] = true; r.takenOut++; }
            }
            for (int k = 0; k < nl; k++) {
                Entry[] e = l.entries[k], fin = new Entry[e.length];
                for (int i = 0; i < e.length; i++) fin[i] = new Entry(e[i].lo, e[i].hi, e[i].offset, cur[k][i]);
                int[] y = new int[1];
                r.offset[k] = settleTies(fin, r.removed[k], y);
                r.yielded += y[0];
            }
            r.landAfter = now.clone();
            return r;
        }

        private void findLaidOverAndDeepCopies() {
            boolean[] surfaceBiome = new boolean[nb];
            for (int k = 0; k < nl; k++) {
                Entry[] e = l.entries[k];
                Map<String, List<Integer>> tw = new HashMap<>();
                for (int j = 0; j < e.length; j++) {
                    tw.computeIfAbsent(twinKey(e[j]), x -> new ArrayList<>()).add(j);
                    if (depthKind(e[j]) == SURFACE) surfaceBiome[e[j].biome] = true;
                }
                twins.add(tw);
            }
            r.laidOver.addAll(known != null ? known : laidOver(l.entries, f));
            for (int k = 0; k < nl; k++) {
                Entry[] e = l.entries[k];
                int own = 0, withDeep = 0;
                for (int i = 0; i < e.length; i++) {
                    if (r.laidOver.contains(e[i].biome) || fixed(e[i].biome) || depthKind(e[i]) != SURFACE) continue;
                    own++;
                    for (int m : twins.get(k).getOrDefault(twinKey(e[i]), List.of())) if (depthKind(e[m]) == DEEP) { withDeep++; break; }
                }
                r.hasOwnDeep[k] = own == 0 || withDeep * 10 >= own;
                if (r.hasOwnDeep[k]) continue;
                for (int i = 0; i < e.length; i++) deepCopy[k][i] = r.laidOver.contains(e[i].biome) && depthKind(e[i]) == DEEP && surfaceBiome[e[i].biome];
            }
        }

        private static String twinKey(Entry e) {
            StringBuilder sb = new StringBuilder().append(e.biome);
            for (int k = 0; k < 6; k++) if (k != DEPTH) sb.append(',').append(e.lo[k]).append(',').append(e.hi[k]);
            return sb.toString();
        }

        private void adjust(int b, double goal, String wish, boolean insideOnly) { adjust(b, goal, wish, insideOnly, pack[b]); }

        /** Commoner or rarer, toward a goal (a share of the ground); its outcome recorded under the wish's name, with what it was measured against. */
        private void adjust(int b, double goal, String wish, boolean insideOnly, double before) {
            int moves0 = r.moves.size();
            stepLeft = -1;
            available = 0;
            if (goal > now[b] + 1e-12) commoner(b, goal, wish, insideOnly);
            else if (goal < now[b] - 1e-12) rarer(b, goal, wish);
            settled.add(b);
            int entries = 0;
            double largest = 0;
            for (int i = moves0; i < r.moves.size(); i++) {
                Move m = r.moves.get(i);
                if (depthKind(l.entries[m.list()][m.entry()]) == SURFACE) entries++; // twins at another depth follow; not counted
                largest = Math.max(largest, m.land());
            }
            r.targets.put(wish + " " + b, new Target(wish, b, before, goal, now[b], entries, largest, stepLeft, available));
        }

        /** The biome's own surface entries, as the lists have them, to say where it belongs; else those it holds now. */
        private List<int[]> reference(int b) {
            List<int[]> ref = new ArrayList<>();
            for (int k = 0; k < nl; k++) for (int i = 0; i < l.entries[k].length; i++)
                if (l.entries[k][i].biome == b && depthKind(l.entries[k][i]) == SURFACE) ref.add(new int[]{k, i});
            if (ref.isEmpty()) for (int k = 0; k < nl; k++) for (int i = 0; i < l.entries[k].length; i++)
                if (cur[k][i] == b && depthKind(l.entries[k][i]) == SURFACE) ref.add(new int[]{k, i});
            return ref;
        }

        private void commoner(int b, double goal, String wish, boolean insideOnly) {
            double need = goal - now[b];
            List<int[]> ref = reference(b);
            if (ref.isEmpty()) { r.notes.add(wish + " " + name(b) + ": no entry of its own at the surface to say where it belongs; given nothing"); return; }
            List<double[]> ranked = new ArrayList<>(); // {list, entry, heir, outside, -inside, kind, touch, likeness}
            // inside the whole climate fence; with nothing there, the climate gives way (land still with land): a biome a copy keeps
            // with nothing of its climate beside it (jacaranda jungle, crag gardens under "only") got nothing at all
            for (int fenceKind : new int[]{FENCE_ALL, FENCE_CLASS}) {
                for (int k = 0; k < nl; k++) {
                    Entry[] e = l.entries[k];
                    for (int j = 0; j < e.length; j++) {
                        // an entry handed by never or only is its new biome's land and may be taken; one moved by another wish may not
                        if (wished[k][j] || deepCopy[k][j] || takenOut[k][j] || !(l.land[k][j] > 0) || depthKind(e[j]) != SURFACE) continue;
                        int c = cur[k][j];
                        if (c == b || never.contains(c) || fixed(c) || goals.contains(c) || !passes(fenceKind, b, c)) continue;
                        // a giver already down to half its land can't give this entry: left out before the pools are made, or the
                        // pools fill with entries no one can take and the pick gives up (the owner's example, design B: the whole of
                        // Biomes We've Gone made twice as common, 23 of its biomes took nothing with land still left to take)
                        if (now[c] - l.land[k][j] < 0.5 * base0[c] - 1e-12) continue;
                        double in = 0;
                        long touch = 1, like = Long.MAX_VALUE;
                        for (int[] o : ref) {
                            Entry own = l.entries[o[0]][o[1]];
                            in = Math.max(in, inside(e[j], own));
                            if (apart(e[j], own) == 0) touch = 0;
                            like = Math.min(like, likeness(e[j], own));
                        }
                        if (insideOnly && in <= 0) continue;
                        ranked.add(new double[]{k, j, Integer.valueOf(b).equals(w.heirs.get(c)) ? 0 : 1, in > 0 ? 0 : 1, -in, kind(b, c), touch, like});
                    }
                }
                if (!ranked.isEmpty()) {
                    if (fenceKind == FENCE_CLASS) r.notes.add(wish + " " + name(b) + ": nothing of its climate (temperature band, rainfall) to take; it took from the most alike land of another climate");
                    break;
                }
            }
            if (ranked.isEmpty()) { r.notes.add(wish + " " + name(b) + ": no entry of a biome alike (what it is, at the surface) to take; given nothing"); return; }
            ranked.sort(Comparator.<double[]>comparingDouble(a -> a[2]).thenComparingDouble(a -> a[3]).thenComparingDouble(a -> a[4])
                    .thenComparingDouble(a -> a[5]).thenComparingDouble(a -> a[6]).thenComparingDouble(a -> a[7]).thenComparingDouble(a -> a[0]).thenComparingDouble(a -> a[1]));
            // the set closest to the goal: pools of the most alike candidates, from just enough to three times the goal; in each,
            // the whole entries nearest the need (pick); the best pool wins, a smaller (more alike) one when it lands within a
            // tenth of the goal of the best
            int m0 = 0;
            double sum = 0;
            while (m0 < ranked.size() && sum < need) sum += land(ranked.get(m0++));
            int best = -1;
            double bestError = Double.MAX_VALUE;
            List<List<double[]>> picks = new ArrayList<>();
            List<Double> errors = new ArrayList<>();
            List<Integer> sizes = new ArrayList<>();
            int m = Math.max(1, m0);
            while (true) {
                List<double[]> pick = pick(ranked.subList(0, m), need);
                double got = 0;
                for (double[] c : pick) got += land(c);
                double err = Math.abs(need - got);
                picks.add(pick);
                errors.add(err);
                sizes.add(m);
                if (err < bestError) { bestError = err; best = picks.size() - 1; }
                if (sum >= 3 * need || m >= ranked.size()) break;
                int next = Math.min(ranked.size(), m + Math.max(1, m / 8)); // pools grow by an eighth: a few dozen tries at most
                while (m < next) sum += land(ranked.get(m++));
            }
            for (int i = 0; i < picks.size(); i++) if (errors.get(i) <= bestError + 0.1 * need) { best = i; break; }
            if (best < 0) return;
            List<double[]> chosen = picks.get(best);
            for (double[] c : chosen) hand((int) c[0], (int) c[1], b, wish);
            // the smallest entry of that pool it could still have taken (its giver keeping half), for "as near as whole entries allow";
            // and all the land every candidate could still give, for "the givers ran out" (each keeps half its land)
            double least = -1;
            for (double[] c : ranked.subList(0, sizes.get(best))) {
                if (chosen.contains(c)) continue;
                int k = (int) c[0], j = (int) c[1], giver = cur[k][j];
                double x = l.land[k][j];
                if (giver == b || now[giver] - x < 0.5 * base0[giver] - 1e-12) continue;
                if (least < 0 || x < least) least = x;
            }
            stepLeft = least;
            Map<Integer, Double> left = new HashMap<>();
            double avail = 0;
            for (double[] c : ranked) {
                int k = (int) c[0], j = (int) c[1], giver = cur[k][j];
                if (giver == b) continue;
                double x = l.land[k][j], has = left.getOrDefault(giver, now[giver]);
                if (has - x < 0.5 * base0[giver] - 1e-12) continue;
                left.put(giver, has - x);
                avail += x;
            }
            available = avail;
        }

        private double land(double[] c) { return l.land[(int) c[0]][(int) c[1]]; }

        /**
         * In a pool, the whole entries whose land comes nearest the need, each giver keeping half its land. Several tries,
         * the nearest kept (the first on a tie): the largest entries first, each taken if it brings the total nearer; the
         * same leaving out the largest one, two, ... (a single large entry can overshoot by more than the rest would miss:
         * under Tectonic one entry held 0.79% of the ground for a biome given 0.5%); and the largest first that keep the
         * total under the need, then the one entry that brings it nearest. Nothing changes.
         */
        private List<double[]> pick(List<double[]> pool, double need) {
            List<double[]> bySize = new ArrayList<>(pool);
            bySize.sort(Comparator.<double[]>comparingDouble(c -> -land(c))); // stable: equal sizes keep the pool's order
            List<double[]> best = null;
            double bestErr = Double.MAX_VALUE;
            int starts = Math.min(bySize.size(), 12);
            for (int s = 0; s < starts; s++) for (boolean under : new boolean[]{false, true}) {
                List<double[]> out = greedy(bySize, s, need, under);
                double got = 0;
                for (double[] c : out) got += land(c);
                double err = Math.abs(need - got);
                if (err < bestErr - 1e-12) { bestErr = err; best = out; }
            }
            return best == null ? List.of() : best;
        }

        /** One try: from the skip-th largest entry on, each taken if it brings the total nearer (or, under, if it keeps it under the need, then the one entry that brings it nearest); every giver keeps half its land. */
        private List<double[]> greedy(List<double[]> bySize, int skip, double need, boolean under) {
            Map<Integer, Double> left = new HashMap<>();
            List<double[]> out = new ArrayList<>();
            boolean[] taken = new boolean[bySize.size()];
            double got = 0;
            for (int i = skip; i < bySize.size(); i++) {
                double[] c = bySize.get(i);
                double x = land(c);
                int giver = cur[(int) c[0]][(int) c[1]];
                double has = left.getOrDefault(giver, now[giver]);
                if (has - x < 0.5 * base0[giver] - 1e-12) continue;
                if (under ? got + x > need + 1e-12 : Math.abs(need - (got + x)) >= Math.abs(need - got)) continue;
                out.add(c);
                taken[i] = true;
                left.put(giver, has - x);
                got += x;
            }
            if (under) { // then the one entry, of any size, that brings the total nearest
                int at = -1;
                double err = Math.abs(need - got);
                for (int i = 0; i < bySize.size(); i++) {
                    if (taken[i]) continue;
                    double[] c = bySize.get(i);
                    double x = land(c);
                    int giver = cur[(int) c[0]][(int) c[1]];
                    if (left.getOrDefault(giver, now[giver]) - x < 0.5 * base0[giver] - 1e-12) continue;
                    if (Math.abs(need - (got + x)) < err - 1e-12) { err = Math.abs(need - (got + x)); at = i; }
                }
                if (at >= 0) out.add(bySize.get(at));
            }
            return out;
        }

        private void rarer(int b, double goal, String wish) {
            List<int[]> own = new ArrayList<>();
            double tw = 0, sw = 0, hw = 0;
            for (int k = 0; k < nl; k++) for (int i = 0; i < l.entries[k].length; i++) {
                if (cur[k][i] != b || wished[k][i] || deepCopy[k][i] || takenOut[k][i] || !(l.land[k][i] > 0) || depthKind(l.entries[k][i]) != SURFACE) continue;
                own.add(new int[]{k, i});
                double x = l.land[k][i];
                sw += x;
                tw += x * mid(l.entries[k][i], TEMPERATURE);
                hw += x * mid(l.entries[k][i], HUMIDITY);
            }
            if (own.isEmpty() || sw <= 0) { r.notes.add(wish + " " + name(b) + ": none of its land can be handed away"); return; }
            double ct = tw / sw, ch = hw / sw;
            own.sort(Comparator.<int[]>comparingDouble(o -> {
                Entry e = l.entries[o[0]][o[1]];
                double dt = mid(e, TEMPERATURE) - ct, dh = mid(e, HUMIDITY) - ch;
                return -(dt * dt + dh * dh);
            }).thenComparingDouble(o -> l.land[o[0]][o[1]]));
            int stuck = 0, climate = 0;
            // its land goes outside every biome with a number of its own (a whole mod made rarer gives to other biomes, not to its
            // own: BWG at 0.5 kept 0.97 of its land handing it among its biomes); with none inside the climate fence, to the most
            // alike of what it is outside it (a hot sea to a warm one); only then to a biome still to be decided; never to one whose
            // number is decided (red rock valley, made rarer, ended at 0.61% for 0.05% asked when others gave to it afterwards)
            avoid = goals;
            hardAvoid = settled;
            for (int[] o : own) {
                double x = l.land[o[0]][o[1]];
                if (Math.abs(goal - (now[b] - x)) >= Math.abs(goal - now[b])) continue;
                softAvoid = false;
                int to = receiver(o[0], o[1], b, FENCE_ALL);
                if (to < 0) { to = receiver(o[0], o[1], b, FENCE_CLASS); if (to >= 0) climate++; }
                softAvoid = true;
                if (to < 0) to = receiver(o[0], o[1], b, FENCE_ALL);
                if (to < 0) { to = receiver(o[0], o[1], b, FENCE_CLASS); if (to >= 0) climate++; }
                if (to < 0) { stuck++; continue; }
                hand(o[0], o[1], to, wish);
            }
            avoid = Set.of();
            hardAvoid = Set.of();
            if (climate > 0) r.notes.add(wish + " " + name(b) + ": " + climate + " of its entries had no taker of its climate (temperature band, rainfall); they went to the most alike of what it is (land, water, shore, cave) outside that climate fence");
            if (stuck > 0) r.notes.add(wish + " " + name(b) + ": " + stuck + " of its entries had no alike neighbour to go to; kept");
            // the smallest entry it still holds, for "as near as whole entries allow", and all the land it still holds
            double least = -1, held = 0;
            for (int[] o : own) if (cur[o[0]][o[1]] == b) { held += l.land[o[0]][o[1]]; if (least < 0 || l.land[o[0]][o[1]] < least) least = l.land[o[0]][o[1]]; }
            stepLeft = least;
            available = held;
        }

        /**
         * Every entry of a biome left out (never, or not kept by only) to its most alike neighbour; its surface entries
         * first, their twins following. With nothing inside the climate fence, the fence gives way a step at a time: first
         * the climate (a hot desert in a copy that keeps no hot land goes to the most alike land), only then what it is
         * (land, water, shore, cave). A cave biome's entry with nothing kept at its depth (the deep dark under "only") is
         * taken out: the land above it reaches down, as in vanilla wherever no cave biome fits.
         */
        private void handAway(int b) {
            List<int[]> own = new ArrayList<>();
            for (int k = 0; k < nl; k++) for (int i = 0; i < l.entries[k].length; i++) if (cur[k][i] == b && !deepCopy[k][i]) own.add(new int[]{k, i});
            own.sort(Comparator.comparingInt(o -> depthKind(l.entries[o[0]][o[1]])));
            int climate = 0, crossed = 0, out = 0, nowhere = 0;
            avoid = settled; // a biome whose number is decided takes no more (a biome still to be decided may: D-065, times after only)
            for (int[] o : own) {
                if (cur[o[0]][o[1]] != b) continue; // gone already, as a twin
                int to = receiver(o[0], o[1], b, FENCE_ALL);
                if (to < 0) { to = receiver(o[0], o[1], b, FENCE_CLASS); if (to >= 0) climate++; }
                if (to < 0 && depthKind(l.entries[o[0]][o[1]]) == CAVE) { takeOut(o[0], o[1]); out++; continue; }
                if (to < 0) { to = receiver(o[0], o[1], b, FENCE_NONE); if (to >= 0) crossed++; }
                if (to < 0) { nowhere++; continue; }
                hand(o[0], o[1], to, "never");
            }
            avoid = Set.of();
            double had = start[b];
            if (climate > 0) r.notes.add("never " + name(b) + ": " + climate + " of its entries had no neighbour of its climate (temperature band, rainfall); they went to the most alike of what it is (land, water, shore, cave) outside that climate fence");
            if (crossed > 0) r.notes.add("never " + name(b) + ": " + crossed + " of its entries had no neighbour of what it is (land, water, shore, cave) either; they went to the most alike outside the whole climate fence");
            if (out > 0) r.notes.add("never " + name(b) + ": " + out + " of its cave entries had nothing kept at their depth; taken out, so the land above reaches down (as in vanilla wherever no cave biome fits)");
            if (nowhere > 0) r.notes.add("never " + name(b) + ": " + nowhere + " of its entries had no neighbour at all; kept");
            r.targets.put("never " + b, new Target("never", b, pack[b] > 0 ? pack[b] : had, 0, now[b], own.size(), 0, -1, 0));
        }

        /** An entry of a left-out biome taken out of the list (and its twins with it). */
        private void takeOut(int k, int i) {
            int orig = l.entries[k][i].biome;
            takenOut[k][i] = true;
            moved[k][i] = true;
            now[cur[k][i]] -= l.land[k][i];
            for (int m : twins.get(k).getOrDefault(twinKey(l.entries[k][i]), List.of()))
                if (m != i && !moved[k][m] && !deepCopy[k][m] && cur[k][m] == orig) { takenOut[k][m] = true; moved[k][m] = true; now[cur[k][m]] -= l.land[k][m]; }
        }

        /**
         * Where an entry of biome b goes when b loses it: the design's heir for b, else the biome of the most alike entry
         * near it (the same list first; at its depth; of b's own kind first where both biomes' tags say what they are, D-062;
         * then touching, the ground's shape, the climate; more land on a tie), not left out, and inside the fence asked for:
         * {@link #FENCE_ALL} the whole climate fence, {@link #FENCE_CLASS} what it is only (land, water, shore, cave),
         * {@link #FENCE_NONE} none. Entries that were a left-out biome's are looked at only when nothing else is near:
         * otherwise a kept biome would sweep across a whole climate, one handed entry after another ("only" leaving many
         * biomes out).
         */
        private int receiver(int k, int i, int b, int fence) {
            Integer heir = w.heirs.get(b);
            if (heir != null && heir != b && heir < nb && !never.contains(heir) && !fixed(heir) && present.contains(heir)) return heir;
            int to = receiver(k, i, b, fence, true, true);
            if (to < 0) to = receiver(k, i, b, fence, false, true);
            if (to < 0 && softAvoid && !avoid.isEmpty()) { // the biomes avoided, when nothing else can take it
                to = receiver(k, i, b, fence, true, false);
                if (to < 0) to = receiver(k, i, b, fence, false, false);
            }
            return to;
        }

        private boolean passes(int fenceKind, int b, int c) {
            return fenceKind == FENCE_NONE || (fenceKind == FENCE_CLASS ? sameClass(b, c) : fence(b, c));
        }

        private int receiver(int k, int i, int b, int fenceKind, boolean stable, boolean avoiding) {
            Entry e = l.entries[k][i];
            int best = -1;
            long[] bestKey = null; // {other list, kind, apart, likeness}: the least wins, then more land
            for (int kk = 0; kk < nl; kk++) {
                long key0 = kk == k ? 0 : 1;
                if (bestKey != null && key0 > bestKey[0]) continue;
                Entry[] other = l.entries[kk];
                for (int j = 0; j < other.length; j++) {
                    if (kk == k && j == i || deepCopy[kk][j]) continue;
                    int c = cur[kk][j];
                    if (stable && never.contains(other[j].biome)) continue;
                    if (c == b || never.contains(c) || fixed(c) || hardAvoid.contains(c) || avoiding && avoid.contains(c) || !sameDepth(e, other[j]) || !passes(fenceKind, b, c)) continue;
                    long[] key = {key0, kind(b, c), apart(e, other[j]), 0};
                    if (bestKey != null && (key[0] > bestKey[0] || key[0] == bestKey[0] && (key[1] > bestKey[1] || key[1] == bestKey[1] && key[2] > bestKey[2]))) continue;
                    key[3] = likeness(e, other[j]);
                    int cmp = bestKey == null ? -1 : java.util.Arrays.compare(key, bestKey);
                    if (cmp < 0 || cmp == 0 && now[c] > now[best]) { best = c; bestKey = key; }
                }
                if (best >= 0 && kk == k) break; // found in its own list: the others aren't looked at
            }
            return best;
        }

        /** Entry i of list k, and its twins there (the same ranges at another depth, with the same biome now), to another biome. */
        private void hand(int k, int i, int to, String wish) {
            int from = cur[k][i];
            move(k, i, to, wish);
            for (int m : twins.get(k).getOrDefault(twinKey(l.entries[k][i]), List.of()))
                if (m != i && !wished[k][m] && !deepCopy[k][m] && !takenOut[k][m] && cur[k][m] == from) move(k, m, to, wish);
        }

        private void move(int k, int i, int to, String wish) {
            int from = cur[k][i];
            double x = l.land[k][i];
            cur[k][i] = to;
            moved[k][i] = true;
            if (!wish.equals("never")) wished[k][i] = true; // handed by never or only, it is its new biome's land, which a later wish may take
            now[from] -= x;
            now[to] += x;
            present.add(to);
            r.moves.add(new Move(k, i, from, to, x, wish));
        }
    }

    // ------------------------------------------------------------------ the world's record (D-058)
    /** An entry's fingerprint: its biome's name, its ranges and its offset (FNV-1a, 64 bits). */
    static long hash(Entry e, String biomeName) {
        long h = 0xcbf29ce484222325L;
        for (byte by : biomeName.getBytes(StandardCharsets.UTF_8)) { h ^= by; h *= 0x100000001b3L; }
        for (int k = 0; k < 6; k++) { h = mix(h, e.lo[k]); h = mix(h, e.hi[k]); }
        return mix(h, e.offset);
    }

    private static long mix(long h, long v) {
        for (int s = 0; s < 64; s += 8) { h ^= (v >>> s) & 0xff; h *= 0x100000001b3L; }
        return h;
    }

    /** Each entry's key in the record: its fingerprint, told apart from an identical entry before it by how many there were. */
    static long[] keys(Entry[] e, String[] names) {
        long[] out = new long[e.length];
        Map<Long, Integer> seen = new HashMap<>();
        for (int i = 0; i < e.length; i++) {
            long h = hash(e[i], names[i]);
            int n = seen.merge(h, 1, Integer::sum) - 1;
            out[i] = n == 0 ? h : mix(h, 0x9E3779B97F4A7C15L * n);
        }
        return out;
    }

    /**
     * What a world keeps of one list's edit: every entry the list had when the world was made ({@code known}, sorted
     * keys), and each entry changed: its new biome and offset, or taken out.
     */
    record Recorded(long[] known, Map<Long, String> biome, Map<Long, Long> offset, Set<Long> removed) {
        /** One line per item: "known BASE64", "c KEY BIOME OFFSET", "r KEY". */
        String write() {
            StringBuilder sb = new StringBuilder();
            ByteBuffer buf = ByteBuffer.allocate(known.length * 8);
            for (long k : known) buf.putLong(k);
            sb.append("known ").append(Base64.getEncoder().encodeToString(buf.array())).append('\n');
            for (Map.Entry<Long, String> c : biome.entrySet()) sb.append("c ").append(Long.toHexString(c.getKey())).append(' ').append(c.getValue()).append(' ').append(offset.get(c.getKey())).append('\n');
            for (long k : removed) sb.append("r ").append(Long.toHexString(k)).append('\n');
            return sb.toString();
        }

        static Recorded read(String text) {
            long[] known = new long[0];
            Map<Long, String> biome = new LinkedHashMap<>();
            Map<Long, Long> offset = new HashMap<>();
            Set<Long> removed = new HashSet<>();
            for (String line : text.split("\n")) {
                String[] p = line.trim().split(" ");
                if (p.length == 2 && p[0].equals("known")) {
                    ByteBuffer buf = ByteBuffer.wrap(Base64.getDecoder().decode(p[1]));
                    known = new long[buf.remaining() / 8];
                    for (int i = 0; i < known.length; i++) known[i] = buf.getLong();
                } else if (p.length == 4 && p[0].equals("c")) {
                    long k = Long.parseUnsignedLong(p[1], 16);
                    biome.put(k, p[2]);
                    offset.put(k, Long.parseLong(p[3]));
                } else if (p.length == 2 && p[0].equals("r")) removed.add(Long.parseUnsignedLong(p[1], 16));
            }
            Arrays.sort(known);
            return new Recorded(known, biome, offset, removed);
        }
    }

    /** The record of one list's edit: the keys of all its entries, and each entry whose biome or offset changed, or that was taken out. */
    static Recorded record(Entry[] e, long[] keys, String[] names, int[] biome, long[] offset, boolean[] removed, IntFunction<String> biomeName) {
        long[] known = keys.clone();
        Arrays.sort(known);
        Map<Long, String> to = new LinkedHashMap<>();
        Map<Long, Long> off = new HashMap<>();
        Set<Long> gone = new HashSet<>();
        for (int i = 0; i < e.length; i++) {
            if (removed[i]) { gone.add(keys[i]); continue; }
            String n = biomeName.apply(biome[i]);
            if (!n.equals(names[i]) || offset[i] != e[i].offset) { to.put(keys[i], n); off.put(keys[i], offset[i]); }
        }
        return new Recorded(known, to, off, gone);
    }

    /** A record applied to a list as the pack has it now: each entry's biome (by name) and offset, or taken out; and what didn't match. */
    static final class Applied {
        final String[] biome;
        final long[] offset;
        final boolean[] removed;
        /** entries the record doesn't know (a mod added later: taken out), and entries it knows that are gone (a mod removed) */
        int unknown, missing, changed;

        Applied(int n) { biome = new String[n]; offset = new long[n]; removed = new boolean[n]; }
    }

    static Applied apply(Entry[] e, String[] names, Recorded rec) {
        long[] keys = keys(e, names);
        Applied a = new Applied(e.length);
        Set<Long> here = new HashSet<>();
        for (int i = 0; i < e.length; i++) {
            long k = keys[i];
            here.add(k);
            a.biome[i] = names[i];
            a.offset[i] = e[i].offset;
            // an entry the world was made without (a mod added later) is taken out: the list is the one the world was made
            // with, so the game's search tree is built from the same entries and settles every border point as it did (kept
            // in at an offset that wins nowhere, it still changed the tree's shape: 8 of 251,001 border points flipped)
            if (Arrays.binarySearch(rec.known(), k) < 0) { a.removed[i] = true; a.unknown++; continue; }
            if (rec.removed().contains(k)) { a.removed[i] = true; a.changed++; continue; }
            String to = rec.biome().get(k);
            if (to != null) { a.biome[i] = to; a.offset[i] = rec.offset().get(k); a.changed++; }
        }
        for (long k : rec.known()) if (!here.contains(k)) a.missing++;
        return a;
    }
}
