package divine.worldgen;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The arithmetic of the list trial (ListTrial; the owner's idea of 2026-12-13, docs/guides/biome-maps-explained.md,
 * section 5.5): which entries of a dimension's climate list are handed to another biome, and which yield where two
 * overlap, worked out from the entries' ranges and from how much land each entry wins. Nothing of the game in it, so
 * that it can be tested by itself (D-054). A trial, not a design: the brainstorm decides what of it stays.
 * <p>
 * An entry holds its ranges as {temperature, humidity, continentalness, erosion, depth, weirdness}, quantized as the
 * game counts them (x 10,000), and an offset (the game adds its square to the entry's distance from every place).
 * <b>No entry is removed and no range changed</b>: an entry only changes biome, or yields where it ties with an
 * earlier one. So the list still covers every climate it covered: removing a biome's entries would open gaps, and in
 * a gap a cave biome's entry (listed for depths 0.2 to 0.9) can be the nearest one at the surface.
 * <ul>
 * <li><b>Ties.</b> Where two entries of different biomes both hold a place, the game's search tree answers whichever
 * it meets first, or the one the same thread answered just before (Climate.RTree.search keeps its last answer while
 * nothing is strictly better): an accident of order. With {@code earlierWinsTies}, a later entry that overlaps an
 * earlier one with the same offset gets an offset one larger than that one's, so the earlier entry wins every tie, as
 * the game's own reference lookup (findValueBruteForce) has it. Mods that add entries add them after the list's own.</li>
 * <li><b>Never.</b> Each entry of the biome goes to the biome of its most alike neighbour: an entry that meets it in
 * every reading at the same depth, the same ground's shape before the same climate (ShareCells.SHAPE).</li>
 * <li><b>Times.</b> Entries of other biomes that meet the biome's own are handed to it, most alike first, while that
 * brings its land nearer the factor asked.</li>
 * <li><b>Land.</b> Entries lying inside the biome's own entries (where its author put it) are handed to it, most
 * inside first, while that brings its land nearer the share asked. A biome with no entry of its own gets nothing.</li>
 * </ul>
 * A biome giving entries keeps at least half its land. An entry handed over takes its twin with it (the same ranges at
 * another depth, of the same biome: vanilla lists a surface biome at depth 0 and again at depth 1), so a column stays
 * one biome down to the caves.
 */
final class ListEdit {
    private ListEdit() { }

    static final int TEMPERATURE = 0, HUMIDITY = 1, CONTINENTALNESS = 2, EROSION = 3, DEPTH = 4, WEIRDNESS = 5;

    /** One entry of a climate list: its ranges (see the class), its offset, its biome (an index into the caller's table). */
    record Entry(long[] lo, long[] hi, long offset, int biome) { }

    /**
     * What is asked of the list: biomes with no entry left ({@code never}); a biome's land times a factor
     * ({@code times}); a biome's land set to a share of the surface, 0 to 1 ({@code land}); whether a later entry
     * yields where it ties with an earlier one ({@code earlierWinsTies}). The maps keep the order the wishes were written in.
     */
    record Wishes(Set<Integer> never, Map<Integer, Double> times, Map<Integer, Double> land, boolean earlierWinsTies) { }

    /** One entry handed over: its index, its biome before and after, the share of the surface it wins, and the wish. */
    record Move(int entry, int from, int to, double land, String wish) { }

    static final class Result {
        /** each entry's biome after the edit */
        final int[] biome;
        /** each entry's offset after the edit */
        final long[] offset;
        final List<Move> moves = new ArrayList<>();
        /** per biome asked for: {its land before, the land asked, the land after}, shares of the surface */
        final Map<Integer, double[]> targets = new LinkedHashMap<>();
        /** entries given a larger offset so that they yield where they tie with an earlier one */
        int yielded;
        final List<String> notes = new ArrayList<>();

        Result(int n) { biome = new int[n]; offset = new long[n]; }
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

    /** 0 when two entries meet in the five readings (edges included), else how far apart, the ground's shape first (ShareCells.between). */
    static long apart(Entry a, Entry b) { return ShareCells.between(a.lo, a.hi, b.lo, b.hi); }

    /** How far apart two entries' middles lie, the ground's shape counting ShareCells.SHAPE times the climate; depth left out. */
    static long likeness(Entry a, Entry b) {
        long t = mid(a, TEMPERATURE) - mid(b, TEMPERATURE), h = mid(a, HUMIDITY) - mid(b, HUMIDITY);
        long c = mid(a, CONTINENTALNESS) - mid(b, CONTINENTALNESS), e = mid(a, EROSION) - mid(b, EROSION), w = mid(a, WEIRDNESS) - mid(b, WEIRDNESS);
        return ShareCells.SHAPE * (c * c + e * e + w * w) + t * t + h * h;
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

    // ------------------------------------------------------------------ the edit
    /**
     * Each entry's offset after ties are settled: an entry that holds places in common with an earlier entry of
     * another biome and the same offset gets an offset one larger than that one's (so the game's distance to it is
     * larger by a hair, and the earlier entry wins exactly where they tie). Offsets that differ were set by the list's
     * author and are kept.
     */
    static long[] settleTies(Entry[] e, int[] yieldedCount) {
        long[] off = new long[e.length];
        int yielded = 0;
        for (int j = 0; j < e.length; j++) {
            long o = e[j].offset;
            for (int i = 0; i < j; i++)
                if (e[i].biome != e[j].biome && e[i].offset == e[j].offset && off[i] >= o && overlap(e[i], e[j])) o = off[i] + 1;
            if (o != e[j].offset) yielded++;
            off[j] = o;
        }
        if (yieldedCount != null) yieldedCount[0] = yielded;
        return off;
    }

    /**
     * The edit: {@code land[i]} is the share of the surface entry i wins (with ties settled as {@code wishes} says),
     * from a measure of the dimension's readings.
     */
    static Result decide(Entry[] e, double[] land, Wishes wishes, Map<Integer, String> names) {
        int n = e.length;
        Result r = new Result(n);
        for (int i = 0; i < n; i++) { r.biome[i] = e[i].biome; r.offset[i] = e[i].offset; }
        Map<Integer, Double> before = new TreeMap<>();
        for (int i = 0; i < n; i++) before.merge(e[i].biome, land[i], Double::sum);
        Map<Integer, Double> now = new TreeMap<>(before);
        boolean[] moved = new boolean[n];
        Set<Integer> asked = new java.util.HashSet<>(wishes.times().keySet());
        asked.addAll(wishes.land().keySet());

        // never: each entry to its most alike neighbour at the same depth, never to a biome asked for (its land is counted apart) or another never
        for (int b : new java.util.TreeSet<>(wishes.never())) {
            int had = 0;
            for (int i = 0; i < n; i++) {
                if (e[i].biome != b || moved[i]) continue;
                had++;
                int best = -1;
                long bestApart = Long.MAX_VALUE, bestLike = Long.MAX_VALUE;
                for (int j = 0; j < n; j++) {
                    int c = r.biome[j];
                    if (j == i || c == b || wishes.never().contains(c) || asked.contains(c) || !sameDepth(e[i], e[j])) continue;
                    long a = apart(e[i], e[j]);
                    if (a > bestApart) continue;
                    long l = likeness(e[i], e[j]);
                    if (a < bestApart || l < bestLike || l == bestLike && now.getOrDefault(c, 0.0) > now.getOrDefault(r.biome[best], 0.0)) { best = j; bestApart = a; bestLike = l; }
                }
                if (best < 0) { r.notes.add("never " + name(names, b) + ": entry " + i + " has no neighbour at its depth; left as it is"); continue; }
                hand(e, r, moved, now, land, i, r.biome[best], "never");
            }
            if (had == 0) r.notes.add("never " + name(names, b) + ": the list has no entry of it");
        }

        // times: entries meeting the biome's own, most alike first
        for (Map.Entry<Integer, Double> t : wishes.times().entrySet()) {
            int target = t.getKey();
            double had = now.getOrDefault(target, 0.0), goal = had * (t.getValue() - 1);
            if (!(t.getValue() > 1)) { r.notes.add("times " + name(names, target) + " " + t.getValue() + ": only more is tried here"); continue; }
            if (had <= 0) { r.notes.add("times " + name(names, target) + ": it has no land at the surface, so a factor gives it none"); r.targets.put(target, new double[]{0, 0, 0}); continue; }
            List<Integer> own = surfaceEntriesOf(e, r, land, target);
            List<long[]> ranked = new ArrayList<>(); // {entry, meets, likeness}
            for (int j = 0; j < n; j++) {
                if (moved[j] || !(land[j] > 0) || r.biome[j] == target || wishes.never().contains(r.biome[j]) || asked.contains(r.biome[j])) continue;
                long meet = Long.MAX_VALUE, like = Long.MAX_VALUE;
                for (int o : own) { meet = Math.min(meet, apart(e[o], e[j]) == 0 ? 0 : 1); like = Math.min(like, likeness(e[o], e[j])); }
                ranked.add(new long[]{j, meet, like});
            }
            ranked.sort(Comparator.<long[]>comparingLong(a -> a[1]).thenComparingLong(a -> a[2]).thenComparingLong(a -> a[0]));
            double gained = greedy(e, r, moved, now, before, land, ranked, target, goal, "times");
            r.targets.put(target, new double[]{had, had * t.getValue(), had + gained});
        }

        // land: entries inside the biome's own entries, most inside first
        for (Map.Entry<Integer, Double> t : wishes.land().entrySet()) {
            int target = t.getKey();
            double had = now.getOrDefault(target, 0.0), goal = t.getValue() - had;
            List<Integer> own = new ArrayList<>();
            for (int i = 0; i < n; i++) if (e[i].biome == target && e[i].lo[DEPTH] <= 0 && 0 <= e[i].hi[DEPTH]) own.add(i);
            if (own.isEmpty()) { r.notes.add("land " + name(names, target) + ": it has no entry of its own at the surface to say where it belongs; given nothing"); r.targets.put(target, new double[]{had, t.getValue(), had}); continue; }
            if (goal <= 0) { r.notes.add("land " + name(names, target) + ": it has as much already; only more is tried here"); r.targets.put(target, new double[]{had, t.getValue(), had}); continue; }
            List<long[]> ranked = new ArrayList<>(); // {entry, -inside x 1e6, likeness}
            for (int j = 0; j < n; j++) {
                if (moved[j] || !(land[j] > 0) || r.biome[j] == target || wishes.never().contains(r.biome[j]) || asked.contains(r.biome[j])) continue;
                double in = 0;
                long like = Long.MAX_VALUE;
                for (int o : own) { in = Math.max(in, inside(e[j], e[o])); like = Math.min(like, likeness(e[o], e[j])); }
                if (in <= 0) continue;
                ranked.add(new long[]{j, -Math.round(in * 1_000_000), like});
            }
            ranked.sort(Comparator.<long[]>comparingLong(a -> a[1]).thenComparingLong(a -> a[2]).thenComparingLong(a -> a[0]));
            double gained = greedy(e, r, moved, now, before, land, ranked, target, goal, "land");
            r.targets.put(target, new double[]{had, t.getValue(), had + gained});
        }

        // ties last, by the biomes the entries end with: a list may hold two overlapping entries of one biome (Terralith
        // does), harmless until one of them is handed to another biome; then their overlap is a tie the edit made. The
        // land each entry was credited with above already gave every overlap to the earlier entry, as this settles it.
        if (wishes.earlierWinsTies()) {
            Entry[] after = new Entry[n];
            for (int i = 0; i < n; i++) after[i] = new Entry(e[i].lo, e[i].hi, e[i].offset, r.biome[i]);
            int[] y = new int[1];
            long[] off = settleTies(after, y);
            System.arraycopy(off, 0, r.offset, 0, n);
            r.yielded = y[0];
        }
        return r;
    }

    private static List<Integer> surfaceEntriesOf(Entry[] e, Result r, double[] land, int biome) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < e.length; i++) if (r.biome[i] == biome && land[i] > 0) out.add(i);
        return out;
    }

    /** Takes ranked entries for a biome while each brings its land nearer the goal; a giver keeps half its land at least. Returns the land gained. */
    private static double greedy(Entry[] e, Result r, boolean[] moved, Map<Integer, Double> now, Map<Integer, Double> before, double[] land,
                                 List<long[]> ranked, int target, double goal, String wish) {
        double gained = 0;
        for (long[] c : ranked) {
            if (gained >= goal) break;
            int j = (int) c[0];
            if (moved[j]) continue;
            double l = land[j];
            int giver = r.biome[j];
            if (now.getOrDefault(giver, 0.0) - l < 0.5 * before.getOrDefault(giver, 0.0)) continue;
            if (Math.abs(goal - (gained + l)) >= Math.abs(goal - gained)) continue;
            hand(e, r, moved, now, land, j, target, wish);
            gained += l;
        }
        return gained;
    }

    /** Entry i, and its twins, to another biome. */
    private static void hand(Entry[] e, Result r, boolean[] moved, Map<Integer, Double> now, double[] land, int i, int to, String wish) {
        for (int k = 0; k < e.length; k++) {
            if (k != i && !(twin(e[i], e[k]) && r.biome[k] == e[i].biome) || moved[k]) continue;
            int from = r.biome[k];
            r.biome[k] = to;
            moved[k] = true;
            now.merge(from, -land[k], Double::sum);
            now.merge(to, land[k], Double::sum);
            r.moves.add(new Move(k, from, to, land[k], wish));
        }
    }

    private static String name(Map<Integer, String> names, int b) { return names == null ? String.valueOf(b) : names.getOrDefault(b, String.valueOf(b)); }
}
