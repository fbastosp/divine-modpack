package divine.worldgen;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The list trial's arithmetic (ListEdit): ties, never, times and land, on small made-up lists (D-054). */
class ListEditTest {
    private static final long ONE = 10_000; // the game's quantized 1.0

    /** An entry over temperature [t0, t1] and humidity [h0, h1], every other reading full, at one depth. */
    private static ListEdit.Entry entry(double t0, double t1, double h0, double h1, double depth, int biome) {
        long[] lo = {q(t0), q(h0), -ONE, -ONE, q(depth), -ONE}, hi = {q(t1), q(h1), ONE, ONE, q(depth), ONE};
        return new ListEdit.Entry(lo, hi, 0, biome);
    }

    private static long q(double v) { return Math.round(v * ONE); }

    /** Five biomes in temperature bands of 0.4, each band cut in four by humidity, each entry at depth 0 and again at depth 1. */
    private static List<ListEdit.Entry> bands() {
        List<ListEdit.Entry> out = new ArrayList<>();
        for (int b = 0; b < 5; b++) for (int h = 0; h < 4; h++) for (double d : new double[]{0, 1})
            out.add(entry(-1 + 0.4 * b, -0.6 + 0.4 * b, -1 + 0.5 * h, -0.5 + 0.5 * h, d, b));
        return out;
    }

    /**
     * The surface land of each entry: the bands' depth-0 entries share it evenly, with biome 3 a little ahead (so it
     * wins a likeness tie); an entry laid over them later (biome 9) wins none, as it yields wherever it overlaps.
     */
    private static double[] land(List<ListEdit.Entry> e) {
        double[] l = new double[e.size()];
        for (int i = 0; i < l.length; i++) if (e.get(i).lo()[ListEdit.DEPTH] == 0 && e.get(i).biome() < 5) l[i] = e.get(i).biome() == 3 ? 0.051 : 0.049;
        return l;
    }

    private static double landOf(ListEdit.Result r, double[] land, int biome) {
        double s = 0;
        for (int i = 0; i < land.length; i++) if (r.biome[i] == biome) s += land[i];
        return s;
    }

    @Test
    void aLaterEntryYieldsWhereItOverlapsAnEarlierOneOfAnotherBiome() {
        ListEdit.Entry a = entry(-1, 0, -1, 1, 0, 0), b = entry(0, 1, -1, 1, 0, 1), f = entry(-0.5, 0.5, -1, 1, 0, 2), g = entry(-0.2, 0.2, -1, 1, 0, 2);
        int[] y = new int[1];
        long[] off = ListEdit.settleTies(new ListEdit.Entry[]{a, b, f, g}, y);
        assertEquals(0, off[0]);
        assertEquals(0, off[1]); // a and b only touch end to end: no tie of any size
        assertEquals(1, off[2]); // f overlaps both
        assertEquals(1, off[3]); // g overlaps a and b, and f is of its own biome
        assertEquals(2, y[0]);
        ListEdit.Entry deep = entry(-0.5, 0.5, -1, 1, 1, 2); // another depth: no place in common with a
        assertEquals(0, ListEdit.settleTies(new ListEdit.Entry[]{a, deep}, null)[1]);
        ListEdit.Entry weak = new ListEdit.Entry(f.lo(), f.hi(), 5, 2); // an offset of its author's: kept
        assertEquals(5, ListEdit.settleTies(new ListEdit.Entry[]{a, weak}, null)[1]);
    }

    @Test
    void neverHandsEachEntryToItsMostAlikeNeighbourAndTwinsFollow() {
        List<ListEdit.Entry> e = bands();
        double[] land = land(e);
        ListEdit.Result r = ListEdit.decide(e.toArray(new ListEdit.Entry[0]), land, new ListEdit.Wishes(Set.of(2), Map.of(), Map.of(), true), null);
        for (int i = 0; i < r.biome.length; i++) {
            assertFalse(r.biome[i] == 2, "entry " + i + " still biome 2");
            if (e.get(i).biome() == 2) assertEquals(3, r.biome[i], "entry " + i); // bands 1 and 3 are as alike; 3 has more land
            else assertEquals(e.get(i).biome(), r.biome[i]);
        }
        assertEquals(8, r.moves.size()); // four surface entries and their four twins at depth 1
        assertEquals(0, r.yielded); // a tiling has no overlap
    }

    @Test
    void timesTwoTakesNeighbouringEntriesUntilNearTheGoalAndNoGiverLosesMoreThanHalf() {
        List<ListEdit.Entry> e = bands();
        double[] land = land(e);
        Map<Integer, Double> times = new LinkedHashMap<>();
        times.put(2, 2.0);
        ListEdit.Result r = ListEdit.decide(e.toArray(new ListEdit.Entry[0]), land, new ListEdit.Wishes(Set.of(), times, Map.of(), true), null);
        double before = 4 * 0.049, after = landOf(r, land, 2);
        assertEquals(2 * before, after, 0.051 / 2 + 1e-9); // within half a step of the goal
        assertEquals(after, r.targets.get(2)[2], 1e-9);
        for (int b : new int[]{0, 1, 3, 4}) {
            double had = 4 * (b == 3 ? 0.051 : 0.049);
            assertTrue(landOf(r, land, b) >= had / 2 - 1e-9, "biome " + b + " lost more than half");
        }
        for (ListEdit.Move m : r.moves) assertTrue(m.from() == 1 || m.from() == 3, "taken from a neighbour band only: " + m);
        for (int i = 0; i < r.biome.length; i++) if (r.biome[i] == 2 && e.get(i).biome() != 2)
            for (int k = 0; k < r.biome.length; k++) if (ListEdit.twin(e.get(i), e.get(k))) assertEquals(2, r.biome[k], "twin of " + i);
    }

    @Test
    void landGivesABiomeEntriesInsideItsOwnRangesNearTheShareAsked() {
        List<ListEdit.Entry> e = bands();
        e.add(entry(-0.3, 0.3, -1, 0, 0, 9)); // a mod's biome laid over the list, after it: it yields everywhere, so no land of its own
        e.add(entry(-0.3, 0.3, -1, 0, 1, 9));
        double[] land = land(e);
        Map<Integer, Double> want = new LinkedHashMap<>();
        want.put(9, 0.1);
        ListEdit.Result r = ListEdit.decide(e.toArray(new ListEdit.Entry[0]), land, new ListEdit.Wishes(Set.of(), Map.of(), want, true), null);
        assertEquals(0.1, landOf(r, land, 9), 0.049 / 2 + 1e-9);
        for (ListEdit.Move m : r.moves) {
            assertEquals(2, m.from(), "the entries most inside its ranges are biome 2's: " + m);
            assertTrue(e.get(m.entry()).hi()[ListEdit.HUMIDITY] <= 0, "inside its humidity: " + m);
        }
        assertEquals(1, r.offset[e.size() - 2]); // its own entries yield to the list's
    }

    @Test
    void twoOverlappingEntriesOfOneBiomeLeaveNoTieWhenOneIsHandedAway() {
        // biome 2 is listed twice over places in common (harmless while both are biome 2: Terralith's list does this);
        // biome 3 times 1.25 takes the one that meets it, and that one must then yield where the two overlap
        List<ListEdit.Entry> e = new ArrayList<>();
        e.add(entry(-1, -0.4, -1, 1, 0, 1));
        e.add(entry(-0.4, 0.1, -1, 1, 0, 2));
        e.add(entry(-0.1, 0.4, -1, 1, 0, 2)); // overlaps the one before in temperature -0.1 to 0.1
        e.add(entry(0.4, 1, -1, 1, 0, 3));
        double[] land = {0.3, 0.2, 0.1, 0.4}; // the overlap counted for the earlier entry, as the game's own reference lookup would
        Map<Integer, Double> times = new LinkedHashMap<>();
        times.put(3, 1.25);
        ListEdit.Result r = ListEdit.decide(e.toArray(new ListEdit.Entry[0]), land, new ListEdit.Wishes(Set.of(), times, Map.of(), true), null);
        assertEquals(2, r.biome[1]);
        assertEquals(3, r.biome[2]);
        assertEquals(0, r.offset[1]);
        assertEquals(1, r.offset[2], "the later of the two now differs and must yield where they overlap");
        assertEquals(1, r.yielded);
        ListEdit.Entry[] after = new ListEdit.Entry[e.size()];
        for (int i = 0; i < after.length; i++) after[i] = new ListEdit.Entry(e.get(i).lo(), e.get(i).hi(), r.offset[i], r.biome[i]);
        for (int j = 0; j < after.length; j++) for (int i = 0; i < j; i++)
            if (after[i].biome() != after[j].biome() && ListEdit.overlap(after[i], after[j])) assertTrue(after[j].offset() > after[i].offset(), "entries " + i + " and " + j + " still tie");
    }

    @Test
    void aBiomeWithNoEntryOfItsOwnGetsNothingAndSaysSo() {
        List<ListEdit.Entry> e = bands();
        double[] land = land(e);
        Map<Integer, Double> want = new LinkedHashMap<>();
        want.put(7, 0.05);
        ListEdit.Result r = ListEdit.decide(e.toArray(new ListEdit.Entry[0]), land, new ListEdit.Wishes(Set.of(), Map.of(), want, true), null);
        assertTrue(r.moves.isEmpty());
        assertEquals(1, r.notes.size());
        assertTrue(r.notes.get(0).contains("no entry of its own"));
    }
}
