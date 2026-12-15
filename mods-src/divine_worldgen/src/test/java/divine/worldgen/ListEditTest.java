package divine.worldgen;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * How common biomes are, in a dimension's climate lists (ListEdit; D-061 to D-063): ties, entries laid over a list,
 * deep copies, defaults, never and only, commoner and rarer within the climate fence, heirs, several lists (a library's
 * regions), and the world's record applied to a changed list. Small made-up lists (D-054).
 */
class ListEditTest {
    private static final long ONE = ListEdit.ONE;

    /** An entry over temperature [t0, t1] and humidity [h0, h1], every other reading full, at one depth. */
    private static ListEdit.Entry entry(double t0, double t1, double h0, double h1, double depth, int biome) {
        long[] lo = {q(t0), q(h0), -ONE, -ONE, q(depth), -ONE}, hi = {q(t1), q(h1), ONE, ONE, q(depth), ONE};
        return new ListEdit.Entry(lo, hi, 0, biome);
    }

    private static long q(double v) { return Math.round(v * ONE); }

    /**
     * Five biomes in temperature bands of 0.4, each band cut in four by humidity; with {@code deep} each entry again at
     * depth 1 (vanilla's habit), without it only at the surface (Terralith's).
     */
    private static List<ListEdit.Entry> bands(boolean deep) {
        List<ListEdit.Entry> out = new ArrayList<>();
        for (int b = 0; b < 5; b++) for (int h = 0; h < 4; h++) for (double d : deep ? new double[]{0, 1} : new double[]{0})
            out.add(entry(-1 + 0.4 * b, -0.6 + 0.4 * b, -1 + 0.5 * h, -0.5 + 0.5 * h, d, b));
        return out;
    }

    /**
     * The surface land of each entry: the bands' surface entries share it evenly, with biome 3 a little ahead (so it wins
     * a likeness tie); anything laid over them later wins none (it yields wherever it overlaps).
     */
    private static double[] land(List<ListEdit.Entry> e) {
        double[] l = new double[e.size()];
        for (int i = 0; i < l.length; i++) if (e.get(i).lo()[ListEdit.DEPTH] == 0 && e.get(i).biome() < 5) l[i] = e.get(i).biome() == 3 ? 0.051 : 0.049;
        return l;
    }

    private static ListEdit.Facts facts(int n) { return new ListEdit.Facts(n); }

    /** One list, its land, and what the pack gives each biome (its entries' land, unless set). */
    private static ListEdit.Lists one(List<ListEdit.Entry> e, double[] land, int biomes) {
        double[] pack = new double[biomes];
        for (int i = 0; i < land.length; i++) pack[e.get(i).biome()] += land[i];
        return new ListEdit.Lists(new ListEdit.Entry[][]{e.toArray(new ListEdit.Entry[0])}, new double[][]{land}, pack);
    }

    private static double landOf(ListEdit.Result r, ListEdit.Lists l, int biome) {
        double s = 0;
        for (int k = 0; k < l.entries.length; k++) for (int i = 0; i < l.land[k].length; i++) if (!r.removed[k][i] && r.biome[k][i] == biome) s += l.land[k][i];
        return s;
    }

    private static void noTieLeft(ListEdit.Result r, ListEdit.Lists l) {
        for (int k = 0; k < l.entries.length; k++) {
            ListEdit.Entry[] e = l.entries[k];
            for (int j = 0; j < e.length; j++) for (int i = 0; i < j; i++) {
                if (r.removed[k][i] || r.removed[k][j] || r.biome[k][i] == r.biome[k][j]) continue;
                ListEdit.Entry a = new ListEdit.Entry(e[i].lo(), e[i].hi(), r.offset[k][i], r.biome[k][i]), b = new ListEdit.Entry(e[j].lo(), e[j].hi(), r.offset[k][j], r.biome[k][j]);
                if (ListEdit.overlap(a, b)) assertTrue(r.offset[k][i] != r.offset[k][j], "list " + k + ": entries " + i + " and " + j + " still tie");
            }
        }
    }

    // ------------------------------------------------------------------ ties, entries laid over a list, deep copies
    @Test
    void aLaterEntryYieldsWhereItOverlapsAnEarlierOneOfAnotherBiome() {
        ListEdit.Entry a = entry(-1, 0, -1, 1, 0, 0), b = entry(0, 1, -1, 1, 0, 1), f = entry(-0.5, 0.5, -1, 1, 0, 2), g = entry(-0.2, 0.2, -1, 1, 0, 2);
        int[] y = new int[1];
        long[] off = ListEdit.settleTies(new ListEdit.Entry[]{a, b, f, g}, null, y);
        assertEquals(0, off[0]);
        assertEquals(0, off[1]); // a and b only touch end to end: no tie of any size
        assertEquals(1, off[2]); // f overlaps both
        assertEquals(1, off[3]); // g overlaps a and b, and f is of its own biome
        assertEquals(2, y[0]);
        ListEdit.Entry deep = entry(-0.5, 0.5, -1, 1, 1, 2); // another depth: no place in common with a
        assertEquals(0, ListEdit.settleTies(new ListEdit.Entry[]{a, deep}, null, null)[1]);
        ListEdit.Entry weak = new ListEdit.Entry(f.lo(), f.hi(), 5, 2); // an offset of its author's: kept
        assertEquals(5, ListEdit.settleTies(new ListEdit.Entry[]{a, weak}, null, null)[1]);
    }

    @Test
    void aBiomeWhoseEntriesOverlapTheListsOwnIsLaidOverAndOneStrayOverlapIsNot() {
        List<ListEdit.Entry> e = bands(true);
        e.add(entry(-0.3, 0.3, -1, 0, 0, 9)); // a mod's biome added after the list, over biomes 1, 2 and 3
        e.add(entry(-0.3, 0.3, -1, 0, 1, 9));
        e.add(entry(0.5, 0.7, -1, -0.5, 0, 4)); // one more entry of the list's own biome 4, over biome 3: a stray overlap
        ListEdit.Result r = ListEdit.decide(one(e, land(e), 10), facts(10), new ListEdit.Wishes());
        assertEquals(Set.of(9), r.laidOver);
        assertTrue(r.offset[0][e.size() - 3] > 0, "the laid-over entry yields to the list's own");
        assertTrue(r.offset[0][e.size() - 1] > 0, "the stray overlap yields too: ties are settled for every entry");
    }

    @Test
    void aCaveBiomeOverlappingAnEarlierOneIsNotLaidOver() {
        // vanilla's own list: dripstone caves far inland, lush caves where it is humid, after it: they overlap, by vanilla's design
        List<ListEdit.Entry> e = bands(true);
        e.add(entry(-1, 1, -1, 1, 0.5, 5));
        e.add(entry(-1, 1, 0.7, 1, 0.5, 6));
        assertTrue(ListEdit.laidOver(one(e, land(e), 7).entries, facts(7)).isEmpty(), "no mod's surface biome here: nothing for the list piece to do without wishes");
    }

    @Test
    void deepCopiesOfALaidOverBiomeLeaveAListWithNoneOfItsOwnAndStayInOneWithThem() {
        // Terralith-like: the list's own surface biomes have no entries at depth 1
        List<ListEdit.Entry> t = bands(false);
        t.add(entry(-0.3, 0.3, -1, 0, 0, 9));
        t.add(entry(-0.3, 0.3, -1, 0, 1, 9)); // its deep copy: under the list's own land, it would claim the caves
        ListEdit.Result rt = ListEdit.decide(one(t, land(t), 10), facts(10), new ListEdit.Wishes());
        assertTrue(rt.removed[0][t.size() - 1], "the deep copy is taken out");
        assertFalse(rt.removed[0][t.size() - 2], "its surface entry stays (it yields)");
        assertEquals(1, rt.deepCopies);
        // vanilla-like: the list has deep copies of its own, so a mod's deep copy ties with them and is settled
        List<ListEdit.Entry> v = bands(true);
        v.add(entry(-0.3, 0.3, -1, 0, 0, 9));
        v.add(entry(-0.3, 0.3, -1, 0, 1, 9));
        ListEdit.Result rv = ListEdit.decide(one(v, land(v), 10), facts(10), new ListEdit.Wishes());
        assertFalse(rv.removed[0][v.size() - 1]);
        assertEquals(0, rv.deepCopies);
        assertTrue(rv.offset[0][v.size() - 1] > 0, "it yields to the list's own deep entries");
    }

    // ------------------------------------------------------------------ defaults: a laid-over biome keeps what it has today
    @Test
    void aLaidOverBiomeGetsItsLuckLandBackFromEntriesInsideItsOwnRanges() {
        List<ListEdit.Entry> e = bands(false);
        e.add(entry(-0.3, 0.3, -1, 0, 0, 9));
        double[] land = land(e);
        ListEdit.Lists l = one(e, land, 10);
        l.pack[9] = 0.06; // what it wins today by the game's luck at ties
        ListEdit.Result r = ListEdit.decide(l, facts(10), new ListEdit.Wishes());
        assertEquals(0.06, landOf(r, l, 9), 0.051 / 2 + 1e-9, "near its land today, within half an entry");
        ListEdit.Target t = r.targets.get("default " + 9);
        assertNotNull(t);
        assertEquals(0.06, t.asked(), 1e-12);
        for (ListEdit.Move m : r.moves) {
            assertEquals(9, m.to());
            assertTrue(ListEdit.inside(e.get(m.entry()), e.get(e.size() - 1)) > 0, "only from inside its own ranges: " + m);
        }
        noTieLeft(r, l);
    }

    @Test
    void aLaidOverBiomeNamedNeverGetsNothingBack() {
        List<ListEdit.Entry> e = bands(false);
        e.add(entry(-0.3, 0.3, -1, 0, 0, 9));
        ListEdit.Lists l = one(e, land(e), 10);
        l.pack[9] = 0.06;
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.never.add(9);
        ListEdit.Result r = ListEdit.decide(l, facts(10), w);
        assertEquals(0, landOf(r, l, 9), 1e-12);
        assertFalse(r.targets.containsKey("default " + 9));
    }

    // ------------------------------------------------------------------ never and only
    @Test
    void neverHandsEachEntryToItsMostAlikeNeighbourAndTwinsFollow() {
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.never.add(2);
        ListEdit.Result r = ListEdit.decide(l, facts(5), w);
        for (int i = 0; i < e.size(); i++) {
            assertFalse(r.biome[0][i] == 2, "entry " + i + " still biome 2");
            if (e.get(i).biome() == 2) assertEquals(3, r.biome[0][i], "entry " + i); // bands 1 and 3 are as alike; 3 has more land
            else assertEquals(e.get(i).biome(), r.biome[0][i]);
        }
        assertEquals(8, r.moves.size()); // four surface entries and their four twins at depth 1
        assertEquals(0, r.yielded); // a tiling has no overlap
    }

    @Test
    void neverStaysInsideTheClimateFenceAndHeirsComeFirst() {
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Facts f = facts(5);
        f.band[3] = ListEdit.SNOWY; // biome 3 would win the likeness tie, but snow never takes a mild biome's land
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.never.add(2);
        ListEdit.Result r = ListEdit.decide(l, f, w);
        for (int i = 0; i < e.size(); i++) if (e.get(i).biome() == 2) assertEquals(1, r.biome[0][i]);
        ListEdit.Wishes h = new ListEdit.Wishes();
        h.never.add(2);
        h.heirs.put(2, 4); // taste: biome 2 becomes biome 4, though they don't touch
        ListEdit.Result rh = ListEdit.decide(l, facts(5), h);
        for (int i = 0; i < e.size(); i++) if (e.get(i).biome() == 2) assertEquals(4, rh.biome[0][i]);
    }

    @Test
    void neverHandsLandToItsOwnKindFirst() {
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Facts f = facts(5);
        f.kinds[2] = 1; f.kinds[4] = 1; // two forests
        f.kinds[1] = 2; f.kinds[3] = 2; // its neighbours are plains
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.never.add(2);
        ListEdit.Result r = ListEdit.decide(l, f, w);
        for (int i = 0; i < e.size(); i++) if (e.get(i).biome() == 2) assertEquals(4, r.biome[0][i], "entry " + i + ": a forest's land goes to a forest");
    }

    /** An entry over temperature, humidity and continentalness ranges, erosion and weirdness full, at the surface. */
    private static ListEdit.Entry ground(double h0, double h1, double c0, double c1, int biome) {
        long[] lo = {-ONE, q(h0), q(c0), -ONE, 0, -ONE}, hi = {ONE, q(h1), q(c1), ONE, 0, ONE};
        return new ListEdit.Entry(lo, hi, 0, biome);
    }

    @Test
    void aBiomeWhoseTagsSayNothingIsNotPreferredOverAnotherKindTheReadingsDecide() {
        // plains (0) inland and dry; a forest (1) beside it in rainfall, on the same ground; a stony shore (2) beside it
        // towards the sea, carrying no kind tag, with the most land. Found in vanilla's plain copy (2026-12-14): ranking
        // "says nothing" above "another kind" sent every plains entry to stony shore.
        List<ListEdit.Entry> e = List.of(ground(-1, -0.1, -0.11, 0.3, 0), ground(-0.1, 1, -0.11, 0.3, 1), ground(-1, 1, -0.19, -0.11, 2));
        ListEdit.Lists l = one(e, new double[]{0.3, 0.3, 0.4}, 3);
        ListEdit.Facts f = facts(3);
        f.kinds[0] = 1; f.kinds[1] = 2; // plains, a forest; the shore says nothing
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.never.add(0);
        ListEdit.Result r = ListEdit.decide(l, f, w);
        assertEquals(1, r.biome[0][0], "plains' land goes to the forest on the same ground, not to the shore");
    }

    @Test
    void aLandBiomeNeverGivesItsLandToWaterOrAShoreNorTakesTheirs() {
        // biome 2 (land, no tag of its own: ice spikes) between a river (1) and a shore (3), both touching it; the land
        // biomes 0 and 4 don't touch it. Found in vanilla's plain copy: ice spikes became frozen river and frozen ocean.
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Facts f = facts(5);
        f.cls[1] = ListEdit.RIVER;
        f.cls[3] = ListEdit.BEACH;
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.never.add(2);
        ListEdit.Result r = ListEdit.decide(l, f, w);
        for (int i = 0; i < e.size(); i++) if (e.get(i).biome() == 2) assertTrue(r.biome[0][i] == 0 || r.biome[0][i] == 4, "entry " + i + " went to " + r.biome[0][i]);
        assertTrue(r.notes.stream().noneMatch(s -> s.contains("fence")), "land was found inside the fence: " + r.notes);
        ListEdit.Wishes t = new ListEdit.Wishes();
        t.times.put(2, 2.0); // and made commoner, it takes no water or shore entry
        ListEdit.Result rt = ListEdit.decide(l, f, t);
        assertFalse(rt.moves.isEmpty(), "it was made commoner from land");
        for (ListEdit.Move m : rt.moves) assertTrue(m.from() == 0 || m.from() == 4, "taken from land only: " + m);
    }

    @Test
    void aBiomeIsWaterAShoreOrACaveByItsTagsAndLandOtherwise() {
        assertEquals(ListEdit.LAND, ListEdit.classOf(false, false, false, false)); // no tag at all: land
        assertEquals(ListEdit.UNDERGROUND, ListEdit.classOf(true, false, false, false));
        assertEquals(ListEdit.OCEAN, ListEdit.classOf(false, true, false, false));
        assertEquals(ListEdit.RIVER, ListEdit.classOf(false, false, true, false));
        assertEquals(ListEdit.BEACH, ListEdit.classOf(false, false, false, true));
        assertEquals(ListEdit.LAND, facts(1).cls[0], "a made-up biome is land unless a test says otherwise");
    }

    @Test
    void neverWithNothingInsideTheFenceStillHandsItsEntriesAndSaysSo() {
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Facts f = facts(5);
        f.band[2] = ListEdit.HOT; // the only hot biome: nothing alike to take its land
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.never.add(2);
        ListEdit.Result r = ListEdit.decide(l, f, w);
        for (int i = 0; i < e.size(); i++) assertFalse(r.biome[0][i] == 2);
        assertTrue(r.notes.stream().anyMatch(s -> s.contains("fence")), "a note says the fence was crossed: " + r.notes);
    }

    @Test
    void onlyHandsEveryOtherBiomesEntriesToTheKeptOnes() {
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.kept = Set.of(0, 4);
        ListEdit.Result r = ListEdit.decide(l, facts(5), w);
        for (int i = 0; i < e.size(); i++) assertTrue(r.biome[0][i] == 0 || r.biome[0][i] == 4, "entry " + i + " is " + r.biome[0][i]);
        for (int i = 0; i < e.size(); i++) if (e.get(i).biome() == 1) assertEquals(0, r.biome[0][i]);
        for (int i = 0; i < e.size(); i++) if (e.get(i).biome() == 3) assertEquals(4, r.biome[0][i]);
    }

    @Test
    void aCaveBiomeLeftOutWithNothingKeptAtItsDepthIsTakenOutSoTheLandAboveReachesDown() {
        // the first vanilla run (2026-12-14) handed the deep dark to the most alike kept biome at another depth: a river
        List<ListEdit.Entry> e = bands(true);
        e.add(entry(-1, 1, -1, 1, 1.1, 5)); // the deep dark: the very bottom, every climate
        ListEdit.Lists l = one(e, land(e), 6);
        ListEdit.Facts f = facts(6);
        f.cls[5] = ListEdit.UNDERGROUND;
        f.cls[2] = ListEdit.RIVER; // a kept river: never the deep dark's heir
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.kept = Set.of(1, 2, 3); // no cave biome kept
        ListEdit.Result r = ListEdit.decide(l, f, w);
        assertTrue(r.removed[0][e.size() - 1], "the deep dark's entry is taken out, not handed to " + r.biome[0][e.size() - 1]);
        assertEquals(1, r.takenOut);
        assertTrue(r.notes.stream().anyMatch(s -> s.contains("taken out")), r.notes.toString());
    }

    @Test
    void aBiomeWithNothingOfItsClimateKeptGoesToLandOfAnotherClimateNeverToWaterOrAShore() {
        // the first vanilla run: under "only forests and taigas" a hot desert had nothing of its climate kept, gave up the
        // whole fence at once and went to the beach beside it
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Facts f = facts(5);
        f.band[2] = ListEdit.HOT; f.wet[2] = 0; // a desert
        f.cls[1] = ListEdit.BEACH;              // touching it: a beach and a river, both kept
        f.cls[3] = ListEdit.RIVER;
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.kept = Set.of(0, 1, 3, 4);            // land of another climate (0, 4), the beach, the river
        ListEdit.Result r = ListEdit.decide(l, f, w);
        for (int i = 0; i < e.size(); i++) if (e.get(i).biome() == 2) assertTrue(r.biome[0][i] == 0 || r.biome[0][i] == 4, "entry " + i + " went to " + r.biome[0][i]);
        assertTrue(r.notes.stream().anyMatch(s -> s.contains("of its climate")), r.notes.toString());
        assertTrue(r.notes.stream().noneMatch(s -> s.contains("whole climate fence")), r.notes.toString());
    }

    // ------------------------------------------------------------------ commoner and rarer
    @Test
    void timesTwoTakesTheClosestSetOfAlikeEntriesAndNoGiverLosesMoreThanHalf() {
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.times.put(2, 2.0);
        ListEdit.Result r = ListEdit.decide(l, facts(5), w);
        double before = 4 * 0.049, after = landOf(r, l, 2);
        assertEquals(2 * before, after, 0.051 / 2 + 1e-9); // within half a step of the goal
        assertEquals(after, r.targets.get("times " + 2).expected(), 1e-9);
        for (int b : new int[]{0, 1, 3, 4}) {
            double had = 4 * (b == 3 ? 0.051 : 0.049);
            assertTrue(landOf(r, l, b) >= had / 2 - 1e-9, "biome " + b + " lost more than half");
        }
        for (ListEdit.Move m : r.moves) assertTrue(m.from() == 1 || m.from() == 3, "taken from a neighbour band only: " + m);
        for (int i = 0; i < e.size(); i++) if (r.biome[0][i] == 2 && e.get(i).biome() != 2)
            for (int k = 0; k < e.size(); k++) if (ListEdit.twin(e.get(i), e.get(k))) assertEquals(2, r.biome[0][k], "twin of " + i);
    }

    @Test
    void commonerNeverCrossesTheFenceAndTakesFromItsOwnKindFirst() {
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Facts f = facts(5);
        f.band[1] = ListEdit.SNOWY; // a snowy neighbour: never handed to a mild biome
        f.cls[3] = ListEdit.RIVER;  // a river neighbour: a land biome never takes it
        f.cls[2] = ListEdit.LAND;
        f.cls[0] = ListEdit.LAND;
        f.cls[4] = ListEdit.LAND;
        f.kinds[2] = 1; f.kinds[4] = 1; f.kinds[0] = 2; // biome 4 is a forest like 2; biome 0 isn't
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.times.put(2, 1.5);
        ListEdit.Result r = ListEdit.decide(l, f, w);
        assertFalse(r.moves.isEmpty());
        for (ListEdit.Move m : r.moves) assertEquals(4, m.from(), "only from its own kind, inside the fence: " + m);
    }

    @Test
    void aShareOfTheGroundSkipsALargeEntryThatOvershootsWhenSmallerOnesComeNearer() {
        // under Tectonic (2026-12-14) one entry held 0.79% of the ground for a biome given 0.5%: taken largest first, it
        // overshot by more than the smaller entries beside it would have missed
        List<ListEdit.Entry> e = new ArrayList<>(List.of(
                entry(-1.0, -0.9, -1, 1, 0, 0),   // the biome given a share: a thin band, a hair of land
                entry(-0.9, -0.5, -1, 1, 0, 1),   // beside it, one large entry (8%)
                entry(-0.5, -0.4, -1, 1, 0, 2),   // then three small ones: 2%, 2%, 1%
                entry(-0.4, -0.3, -1, 1, 0, 3),
                entry(-0.3, -0.2, -1, 1, 0, 4),
                entry(0.5, 0.6, -1, 1, 0, 1),     // each giver's land elsewhere, so that it can give and keep half
                entry(0.6, 0.7, -1, 1, 0, 2),
                entry(0.7, 0.8, -1, 1, 0, 3),
                entry(0.8, 0.9, -1, 1, 0, 4)));
        ListEdit.Lists l = one(e, new double[]{0.001, 0.08, 0.02, 0.02, 0.01, 0.2, 0.1, 0.1, 0.1}, 5);
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.land.put(0, 0.05);
        ListEdit.Result r = ListEdit.decide(l, facts(5), w);
        assertEquals(0.05, landOf(r, l, 0), 0.005, "the three small entries (5%), not the large one (8%)");
        ListEdit.Target t = r.targets.get("land " + 0);
        assertNotNull(t);
        assertTrue(t.stepLeft() >= 0, "it says what whole entry it could still have taken: " + t.stepLeft());
    }

    @Test
    void aWholeModMadeRarerGivesItsLandOutsideTheMod() {
        // Biomes We've Gone at 0.5 (2026-12-14) kept 0.97 of its land: each of its biomes gave to the most alike, another of its own
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Wishes w = new ListEdit.Wishes();
        for (int b : new int[]{2, 3, 4}) w.times.put(b, 0.5); // the "mod": three neighbours; biome 2, decided first, touches 1 and 3 (3 has more land)
        ListEdit.Result r = ListEdit.decide(l, facts(5), w);
        double before = 4 * 0.049 + 4 * 0.051 + 4 * 0.049, after = landOf(r, l, 2) + landOf(r, l, 3) + landOf(r, l, 4);
        assertEquals(before / 2, after, 0.051 + 1e-9, "the mod's land halves (to within one entry)");
        for (ListEdit.Move m : r.moves) assertTrue(m.to() == 0 || m.to() == 1, "given outside the mod: " + m);
    }

    @Test
    void aBiomeWhoseNumberIsDecidedTakesNoMoreAndThePlanGivesFinalLand() {
        // crimson tundra was given its share, then allium (made rarer after it) gave it 0.9% more, and the plan said the first number
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.land.put(2, 0.30);   // decided first (land comes before times)
        w.times.put(3, 0.5);   // then its neighbour made rarer: its land goes to 4, not to 2
        ListEdit.Result r = ListEdit.decide(l, facts(5), w);
        for (ListEdit.Move m : r.moves) if (m.wish().equals("times")) assertEquals(4, m.to(), "not to the biome whose number is decided: " + m);
        for (ListEdit.Target t : r.targets.values()) assertEquals(landOf(r, l, t.biome()), t.expected(), 1e-9, "the plan gives each wish's final land: " + t);
    }

    @Test
    void afterOnlyAKeptBiomeMadeCommonerTakesTheLandTheOthersGotFromTheLeftOut() {
        // the owner's example (2026-12-14): under "only", most of a copy's land is entries handed from the left-out biomes, and a
        // kept biome made three times commoner could take none of them (an entry once moved was never moved again)
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.kept = Set.of(1, 2, 3);  // 0's land goes to 1, 4's to 3
        w.times.put(2, 3.0);       // then three times what 2 has: it takes from 1 and 3, each keeping half its land after "only"
        ListEdit.Result r = ListEdit.decide(l, facts(5), w);
        assertEquals(3 * 4 * 0.049, landOf(r, l, 2), 0.051 + 1e-9, "three times its land, from the entries 1 and 3 hold after only");
        assertTrue(landOf(r, l, 1) >= 0.5 * 8 * 0.049 - 1e-9 && landOf(r, l, 3) >= 0.5 * (4 * 0.051 + 4 * 0.049) - 1e-9, "each giver keeps half its land after only");
    }

    @Test
    void aCommonerBiomeWithNothingOfItsClimateTakesFromLandOfAnotherClimateNeverWater() {
        // jacaranda jungle and crag gardens in the owner's copy: nothing of their climate kept beside them, given nothing at all
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Facts f = facts(5);
        f.band[2] = ListEdit.HOT;  // the only hot biome
        f.cls[1] = ListEdit.RIVER; // its neighbour on one side is a river: never taken
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.times.put(2, 2.0);
        ListEdit.Result r = ListEdit.decide(l, f, w);
        assertEquals(2 * 4 * 0.049, landOf(r, l, 2), 0.051 + 1e-9, "twice its land, from land of another climate");
        for (ListEdit.Move m : r.moves) assertTrue(m.from() != 1, "never from the river: " + m);
        assertTrue(r.notes.stream().anyMatch(s -> s.contains("another climate")), r.notes.toString());
    }

    @Test
    void aBiomeMadeRarerWithNothingOfItsClimateBesideItGivesToItsOwnKindOfAnotherClimate() {
        // Biomes We've Gone's dead sea at 0.5 (2026-12-14) handed nothing away: a hot sea, and no hot sea beside it
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Facts f = facts(5);
        f.band[2] = ListEdit.HOT;
        for (int b : new int[]{1, 2, 3}) f.cls[b] = ListEdit.OCEAN; // the hot sea between two milder seas; land further off
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.times.put(2, 0.5);
        ListEdit.Result r = ListEdit.decide(l, f, w);
        assertEquals(0.5 * 4 * 0.049, landOf(r, l, 2), 0.051 + 1e-9, "half its land");
        assertFalse(r.moves.isEmpty());
        for (ListEdit.Move m : r.moves) assertTrue(m.to() == 1 || m.to() == 3, "water stays water: " + m);
        assertTrue(r.notes.stream().anyMatch(s -> s.contains("climate")), r.notes.toString());
    }

    @Test
    void aBiomeMadeRarerNeverGivesToOneWhoseNumberIsDecidedEvenWithNothingElseBesideIt() {
        // red rock valley (2026-12-14): decided first, then given land by others with nothing else beside them, 0.61% for 0.05%
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Facts f = facts(5);
        for (int b : new int[]{0, 1, 4}) f.cls[b] = ListEdit.RIVER; // 3's only land neighbour is 2
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.land.put(2, 0.25);   // decided first
        w.times.put(3, 0.5);   // then 3 made rarer, with only 2 to give to
        ListEdit.Result r = ListEdit.decide(l, f, w);
        for (ListEdit.Move m : r.moves) if (m.wish().equals("times")) assertTrue(m.to() != 2, "never to the biome whose number is decided: " + m);
        assertEquals(r.targets.get("land " + 2).expected(), landOf(r, l, 2), 1e-9);
        assertTrue(landOf(r, l, 2) <= 0.25 + 0.051, "its share stays near what it was given: " + landOf(r, l, 2));
        assertTrue(r.notes.stream().anyMatch(s -> s.contains("kept")), "the rarer biome's entries stay, and the plan says so: " + r.notes);
    }

    @Test
    void aCommonerBiomeTakesFromGiversWithRoomLeftWhenTheMostAlikeAreSpent() {
        // the owner's example, design B (2026-12-14): 23 biomes made twice as common took nothing though land was left, because
        // the most alike givers, already down to half their land, filled every pool
        List<ListEdit.Entry> e = bands(true);
        double[] land = new double[e.size()];
        for (int i = 0; i < land.length; i++) if (e.get(i).lo()[ListEdit.DEPTH] == 0) land[i] = e.get(i).biome() == 2 ? 0.4 : e.get(i).biome() == 3 ? 0.051 : 0.049;
        ListEdit.Lists l = one(e, land, 5);
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.times.put(1, 5.0); // decided first: takes two of biome 2's large entries, leaving it at half its land (spent)
        w.times.put(3, 2.0); // then 3: biome 2 beside it is spent, though its land fills three times 3's need; 4 beside it has room
        ListEdit.Result r = ListEdit.decide(l, facts(5), w);
        assertTrue(landOf(r, l, 3) >= 4 * 0.051 + 0.049 - 1e-9, "it took from biome 4: " + landOf(r, l, 3));
        assertTrue(r.moves.stream().anyMatch(m -> m.to() == 3 && m.from() == 4), r.moves.toString());
        assertTrue(landOf(r, l, 2) >= 0.5 * 4 * 0.4 - 1e-9 && landOf(r, l, 4) >= 0.5 * 4 * 0.049 - 1e-9, "every giver keeps half");
    }

    /**
     * Wishes that ask the same land are decided in the order given (the design's, kept by BiomeValues): the first takes
     * what the giver can spare, the next gets what is left. 1 and 3 both made half as common again; 0 and 4 have numbers
     * of their own (so they give nothing), and biome 2 between them can spare two entries.
     */
    @Test
    void wishesAskingTheSameLandAreDecidedInTheOrderGiven() {
        List<ListEdit.Entry> e = bands(true);
        double[] land = new double[e.size()];
        for (int i = 0; i < land.length; i++) if (e.get(i).lo()[ListEdit.DEPTH] == 0) land[i] = 0.049;
        ListEdit.Lists l = one(e, land, 5);
        for (int[] order : new int[][]{{1, 3}, {3, 1}}) {
            ListEdit.Wishes w = new ListEdit.Wishes();
            w.times.put(0, 1.0);
            w.times.put(4, 1.0);
            for (int b : order) w.times.put(b, 1.5);
            ListEdit.Result r = ListEdit.decide(l, facts(5), w);
            int first = order[0], second = order[1];
            assertEquals(1.5 * 4 * 0.049, landOf(r, l, first), 1e-9, "decided first: " + first);
            assertEquals(4 * 0.049, landOf(r, l, second), 1e-9, "decided second, the giver spent: " + second);
            for (ListEdit.Move m : r.moves) assertTrue(m.from() == 2 && m.to() == first, m.toString());
        }
    }

    @Test
    void timesWorksOnWhatABiomeHasOnceOnlyIsDone() {
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.kept = Set.of(1, 2, 3); // 0 and 4 are left out: 0's land goes to 1, 4's to 3
        w.times.put(1, 1.5);
        ListEdit.Result r = ListEdit.decide(l, facts(5), w);
        ListEdit.Target t = r.targets.get("times " + 1);
        assertEquals(8 * 0.049, t.before(), 1e-9, "its own land and biome 0's, once only is done");
        assertEquals(1.5 * 8 * 0.049, landOf(r, l, 1), 0.051 / 2 + 1e-9);
        for (int i = 0; i < e.size(); i++) assertTrue(r.biome[0][i] != 0 && r.biome[0][i] != 4);
    }

    @Test
    void heirsGiveFirstWhenABiomeIsMadeCommoner() {
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.times.put(2, 1.25);
        w.heirs.put(0, 2); // biome 0's land goes to biome 2 first, though it doesn't touch it
        ListEdit.Result r = ListEdit.decide(l, facts(5), w);
        assertFalse(r.moves.isEmpty());
        for (ListEdit.Move m : r.moves) assertEquals(0, m.from(), m.toString());
    }

    @Test
    void rarerHandsAwayTheEntriesFarthestFromItsMiddleAndKeepsItsHeart() {
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.times.put(2, 0.5);
        ListEdit.Result r = ListEdit.decide(l, facts(5), w);
        assertEquals(2 * 0.049, landOf(r, l, 2), 1e-9);
        for (int i = 0; i < e.size(); i++) {
            if (e.get(i).biome() != 2 || e.get(i).lo()[ListEdit.DEPTH] != 0) continue;
            boolean outer = e.get(i).lo()[ListEdit.HUMIDITY] == -ONE || e.get(i).hi()[ListEdit.HUMIDITY] == ONE;
            assertEquals(!outer, r.biome[0][i] == 2, "entry " + i + (outer ? " (an outer one) should go" : " (its heart) should stay"));
        }
    }

    @Test
    void landGivesABiomeWithNoLandEntriesInsideItsOwnRangesNearTheShareAsked() {
        List<ListEdit.Entry> e = bands(true);
        e.add(entry(-0.3, 0.3, -1, 0, 0, 9)); // laid over the list: it yields everywhere, so no land of its own
        e.add(entry(-0.3, 0.3, -1, 0, 1, 9));
        ListEdit.Lists l = one(e, land(e), 10);
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.land.put(9, 0.1);
        ListEdit.Result r = ListEdit.decide(l, facts(10), w);
        assertEquals(0.1, landOf(r, l, 9), 0.051 / 2 + 1e-9);
        for (ListEdit.Move m : r.moves) if (e.get(m.entry()).lo()[ListEdit.DEPTH] == 0)
            assertTrue(ListEdit.inside(e.get(m.entry()), e.get(e.size() - 2)) > 0, "inside its own ranges: " + m);
        assertTrue(r.offset[0][e.size() - 2] > 0, "its own entries yield to the list's");
        noTieLeft(r, l);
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
        ListEdit.Lists l = one(e, land, 4);
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.times.put(3, 1.25);
        ListEdit.Result r = ListEdit.decide(l, facts(4), w);
        assertEquals(2, r.biome[0][1]);
        assertEquals(3, r.biome[0][2]);
        assertEquals(0, r.offset[0][1]);
        assertEquals(1, r.offset[0][2], "the later of the two now differs and must yield where they overlap");
        noTieLeft(r, l);
    }

    @Test
    void aWishForABiomeWithNoEntryAnywhereGetsNothingAndSaysSo() {
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 8);
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.land.put(7, 0.05);
        ListEdit.Result r = ListEdit.decide(l, facts(8), w);
        assertTrue(r.moves.isEmpty());
        assertTrue(r.notes.stream().anyMatch(s -> s.contains("no entry")), r.notes.toString());
    }

    // ------------------------------------------------------------------ several lists (a library's regions)
    @Test
    void aRegionsBiomeMadeCommonerTakesEntriesOfTheDimensionsListInsideItsRangesAndPlaceholdersNeverMove() {
        List<ListEdit.Entry> main = bands(true);
        List<ListEdit.Entry> region = new ArrayList<>();
        for (int h = 0; h < 4; h++) for (double d : new double[]{0, 1}) region.add(entry(-0.2, 0.2, -1 + 0.5 * h, -0.5 + 0.5 * h, d, 7));
        region.add(entry(-1, -0.2, -1, 1, 0, 8)); // the library's placeholder: "the dimension's list answers here"
        region.add(entry(0.2, 1, -1, 1, 0, 8));
        double[] mainLand = land(main);
        for (int i = 0; i < mainLand.length; i++) mainLand[i] /= 2; // half the cells use the dimension's list
        double[] regionLand = new double[region.size()];
        for (int i = 0; i < regionLand.length; i++) if (region.get(i).biome() == 7 && region.get(i).lo()[ListEdit.DEPTH] == 0) regionLand[i] = 0.0245;
        double[] pack = new double[9];
        for (int i = 0; i < main.size(); i++) pack[main.get(i).biome()] += mainLand[i];
        pack[7] = 4 * 0.0245;
        ListEdit.Lists l = new ListEdit.Lists(new ListEdit.Entry[][]{main.toArray(new ListEdit.Entry[0]), region.toArray(new ListEdit.Entry[0])}, new double[][]{mainLand, regionLand}, pack);
        ListEdit.Facts f = facts(9);
        f.fixed[8] = true;
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.times.put(7, 1.5); // two entries' worth: biome 2 may give that much and keep half its land
        ListEdit.Result r = ListEdit.decide(l, f, w);
        assertEquals(1.5 * 4 * 0.0245, landOf(r, l, 7), 0.0245 / 2 + 1e-9);
        assertFalse(r.moves.isEmpty());
        for (ListEdit.Move m : r.moves) {
            assertEquals(0, m.list(), "taken from the dimension's own list: " + m);
            assertEquals(2, main.get(m.entry()).biome(), "the entries inside its ranges are biome 2's: " + m);
        }
        for (int i = 0; i < region.size(); i++) if (region.get(i).biome() == 8) assertEquals(8, r.biome[1][i], "a placeholder never moves");
        for (int i = 0; i < main.size(); i++) if (r.biome[0][i] == 7 && main.get(i).lo()[ListEdit.DEPTH] == 0)
            for (int k = 0; k < main.size(); k++) if (ListEdit.twin(main.get(i), main.get(k))) assertEquals(7, r.biome[0][k], "its twin in the same list follows");
    }

    // ------------------------------------------------------------------ the world's record
    @Test
    void theRecordAppliedToAChangedListTakesNewEntriesOutAndNamesTheGoneOnes() {
        List<ListEdit.Entry> e = bands(true);
        String[] names = new String[e.size()];
        for (int i = 0; i < names.length; i++) names[i] = "m:b" + e.get(i).biome();
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Wishes w = new ListEdit.Wishes();
        w.never.add(2);
        ListEdit.Result r = ListEdit.decide(l, facts(5), w);
        long[] keys = ListEdit.keys(l.entries[0], names);
        ListEdit.Recorded rec = ListEdit.record(l.entries[0], keys, names, r.biome[0], r.offset[0], r.removed[0], b -> "m:b" + b);
        // the same list again: exactly the decided result
        ListEdit.Applied same = ListEdit.apply(l.entries[0], names, rec);
        for (int i = 0; i < e.size(); i++) {
            assertEquals("m:b" + r.biome[0][i], same.biome[i]);
            assertEquals(r.offset[0][i], same.offset[i]);
        }
        assertEquals(0, same.unknown);
        assertEquals(0, same.missing);
        // a later pack: one entry gone, one new (a biome mod added to the world later)
        List<ListEdit.Entry> later = new ArrayList<>(e);
        later.remove(0);
        later.add(entry(-0.3, 0.3, -1, 0, 0, 6));
        String[] laterNames = new String[later.size()];
        for (int i = 0; i < laterNames.length; i++) laterNames[i] = "m:b" + later.get(i).biome();
        ListEdit.Applied a = ListEdit.apply(later.toArray(new ListEdit.Entry[0]), laterNames, rec);
        assertEquals(1, a.unknown);
        assertEquals(1, a.missing);
        assertTrue(a.removed[later.size() - 1], "the new entry is taken out: the list is the one the world was made with");
        long[] laterKeys = ListEdit.keys(later.toArray(new ListEdit.Entry[0]), laterNames);
        for (int i = 0; i < later.size() - 1; i++) assertFalse(a.removed[i] && !rec.removed().contains(laterKeys[i]), "only the new entry and the record's own removals are taken out");
        assertEquals("m:b" + r.biome[0][1], a.biome[0], "the others keep what the world recorded");
        // the record survives being written as text
        ListEdit.Recorded back = ListEdit.Recorded.read(rec.write());
        ListEdit.Applied again = ListEdit.apply(l.entries[0], names, back);
        for (int i = 0; i < e.size(); i++) assertEquals(same.biome[i], again.biome[i]);
    }

    @Test
    void anEditWithNothingToDoChangesNothing() {
        List<ListEdit.Entry> e = bands(true);
        ListEdit.Lists l = one(e, land(e), 5);
        ListEdit.Result r = ListEdit.decide(l, facts(5), new ListEdit.Wishes());
        assertTrue(r.moves.isEmpty());
        assertEquals(0, r.yielded);
        assertFalse(r.changesAnything());
        for (int i = 0; i < e.size(); i++) assertEquals(e.get(i).biome(), r.biome[0][i]);
    }

    @Test
    void theFactsOfABiomeFollowItsOwnDefinition() {
        assertEquals(ListEdit.SNOWY, ListEdit.band(0.0f));
        assertEquals(ListEdit.SNOWY, ListEdit.band(-0.5f));
        assertEquals(ListEdit.MILD, ListEdit.band(0.25f));
        assertEquals(ListEdit.MILD, ListEdit.band(0.95f)); // jungle: warm and wet, not hot
        assertEquals(ListEdit.HOT, ListEdit.band(2.0f));
    }
}
