package divine.worldgen;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rates by stage as pure logic (D-054): the even pattern a structure's share of its spots follows (D-045), how many
 * times a kind's part runs in a chunk (D-049), which section's factor is in force (the stage opened last wins, D-044),
 * and how the rules are read. No running game: a structure and a kind are a name and a factor here, a chunk two numbers.
 */
class RatesTest {
    private static final long SEED = 1234567890123L;

    private static LongAdder[] counters() {
        LongAdder[] c = new LongAdder[4];
        for (int i = 0; i < c.length; i++) c[i] = new LongAdder();
        return c;
    }

    private static Rates.StructureRate structure(double factor, int cell) {
        return new Rates.StructureRate(new ResourceLocation("test", "structure"), factor, counters(), cell, Rates.fnv("test:set"));
    }

    /** Which of the 64 by 64 grid cells around the origin a structure keeps (one chunk asked per cell). */
    private static boolean[][] cellsKept(Rates.StructureRate rate) {
        boolean[][] kept = new boolean[64][64];
        for (int x = 0; x < 64; x++) for (int z = 0; z < 64; z++) kept[x][z] = Rates.available(rate, SEED, new ChunkPos(x * rate.cell, z * rate.cell));
        return kept;
    }

    private static int count(boolean[][] kept) {
        int n = 0;
        for (boolean[] row : kept) for (boolean b : row) if (b) n++;
        return n;
    }

    // ------------------------------------------------------------------ the even pattern (D-045)
    @Test
    void thePatternHoldsEveryNumberOnce() {
        boolean[] seen = new boolean[4096];
        for (int[] row : Rates.DITHER) for (int v : row) {
            assertFalse(seen[v], v + " twice");
            seen[v] = true;
        }
    }

    @Test
    void aFactorOfOneOrMoreTakesEverySpotAndZeroNone() {
        assertEquals(4096, count(cellsKept(structure(1, 32))));
        assertEquals(4096, count(cellsKept(structure(3, 32))));
        assertEquals(0, count(cellsKept(structure(0, 32))));
    }

    @Test
    void halfIsACheckerboard() {
        boolean[][] kept = cellsKept(structure(0.5, 32));
        assertEquals(2048, count(kept), "exactly half the cells");
        for (int x = 0; x < 64; x++) for (int z = 0; z < 64; z++)
            if (kept[x][z]) {
                assertFalse(kept[(x + 1) & 63][z], "two kept cells side by side at " + x + ", " + z);
                assertFalse(kept[x][(z + 1) & 63], "two kept cells side by side at " + x + ", " + z);
            }
    }

    @Test
    void aQuarterNeverPutsTwoInNeighbouringCells() {
        boolean[][] kept = cellsKept(structure(0.25, 32));
        assertEquals(1024, count(kept), "exactly a quarter of the cells");
        for (int x = 0; x < 64; x++) for (int z = 0; z < 64; z++)
            if (kept[x][z])
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                    if (dx != 0 || dz != 0) assertFalse(kept[(x + dx) & 63][(z + dz) & 63], "neighbours kept at " + x + ", " + z);
    }

    @Test
    void anyShareIsKeptToTheNearestCell() {
        assertEquals(256, count(cellsKept(structure(1 / 16.0, 32))), "one cell in 16");
        assertEquals(410, count(cellsKept(structure(0.1, 32))), "a tenth, to the nearest 1/4096");
        assertEquals(1, count(cellsKept(structure(0.000001, 32))), "never fewer than one cell in 4096 above 0");
    }

    /** Raising a rate at a stage only adds spots: what was kept at a lower share stays kept. */
    @Test
    void aHigherShareKeepsWhatALowerOneKept() {
        boolean[][] low = cellsKept(structure(0.25, 32)), high = cellsKept(structure(0.6, 32));
        for (int x = 0; x < 64; x++) for (int z = 0; z < 64; z++) if (low[x][z]) assertTrue(high[x][z], "lost at " + x + ", " + z);
    }

    @Test
    void everyChunkOfACellGetsTheSameAnswer() {
        Rates.StructureRate rate = structure(0.5, 32);
        for (int cx = -3; cx <= 3; cx++) for (int cz = -3; cz <= 3; cz++) {
            boolean first = Rates.available(rate, SEED, new ChunkPos(cx * 32, cz * 32));
            for (int dx = 0; dx < 32; dx += 7) for (int dz = 0; dz < 32; dz += 5)
                assertEquals(first, Rates.available(rate, SEED, new ChunkPos(cx * 32 + dx, cz * 32 + dz)), "cell " + cx + ", " + cz);
        }
    }

    @Test
    void thePatternIsFixedByTheWorldAndShiftsWithIt() {
        Rates.StructureRate rate = structure(0.1, 32);
        boolean[][] once = cellsKept(rate), again = cellsKept(rate);
        int worldsThatDiffer = 0;
        for (int x = 0; x < 64; x++) for (int z = 0; z < 64; z++) assertEquals(once[x][z], again[x][z], "the same question twice");
        // the pattern is shifted by a number drawn from the seed; a shift can leave a regular pattern as it was, so several worlds are asked
        for (long other = 1; other <= 8; other++) {
            boolean differs = false;
            for (int x = 0; x < 64 && !differs; x++) for (int z = 0; z < 64; z++)
                if (once[x][z] != Rates.available(rate, SEED + other, new ChunkPos(x * 32, z * 32))) { differs = true; break; }
            if (differs) worldsThatDiffer++;
        }
        assertTrue(worldsThatDiffer >= 6, "other seeds move the pattern (" + worldsThatDiffer + " of 8 did)");
    }

    @Test
    void withoutAGridTheDrawIsFixedAndCloseToTheShare() {
        Rates.StructureRate rate = structure(0.3, 0);
        int kept = 0, asked = 0;
        for (int x = -150; x < 150; x++) for (int z = -150; z < 150; z++) {
            boolean a = Rates.available(rate, SEED, new ChunkPos(x, z));
            assertEquals(a, Rates.available(rate, SEED, new ChunkPos(x, z)));
            if (a) kept++;
            asked++;
        }
        assertEquals(0.3, kept / (double) asked, 0.01, "the share of 90,000 chunks");
    }

    // ------------------------------------------------------------------ how many runs (D-049)
    private static int[] runsOver64(double factor) {
        Rates.KindRate rate = new Rates.KindRate(new ResourceLocation("test", "generator/kind"), factor, null, counters());
        int[] byCount = new int[8];
        for (int x = 0; x < 64; x++) for (int z = 0; z < 64; z++) byCount[Rates.runs(rate, SEED, new ChunkPos(x, z), null)]++;
        return byCount;
    }

    @Test
    void aWholeFactorRunsThatManyTimesInEveryChunk() {
        assertEquals(4096, runsOver64(0)[0]);
        assertEquals(4096, runsOver64(1)[1]);
        assertEquals(4096, runsOver64(2)[2]);
    }

    @Test
    void theRestOfAFactorIsOneMoreRunInThatShareOfChunks() {
        int[] half = runsOver64(0.5);
        assertEquals(2048, half[0]);
        assertEquals(2048, half[1]);
        int[] twoAndAHalf = runsOver64(2.5);
        assertEquals(2048, twoAndAHalf[2]);
        assertEquals(2048, twoAndAHalf[3]);
        int[] quarter = runsOver64(0.25);
        assertEquals(1024, quarter[1]);
        assertEquals(3072, quarter[0]);
        assertEquals(1, runsOver64(0.000001)[1], "never fewer than one chunk in 4096 above 0");
    }

    @Test
    void runsAreCounted() {
        LongAdder[] counts = counters();
        Rates.KindRate rate = new Rates.KindRate(new ResourceLocation("test", "generator/kind"), 2.5, null, counts);
        int runs = 0;
        for (int x = 0; x < 64; x++) for (int z = 0; z < 64; z++) runs += Rates.runs(rate, SEED, new ChunkPos(x, z), null);
        assertEquals(4096, counts[0].sum(), "chunks asked");
        assertEquals(runs, counts[1].sum(), "runs in all");
        assertEquals(0, counts[2].sum(), "chunks where it didn't run");
        assertEquals(4096, counts[3].sum(), "chunks where it ran more than once");
    }

    // ------------------------------------------------------------------ reading the rules, and which is in force (D-044)
    private static List<Rates.Rule> rules(String json, boolean biomesAllowed, List<String> problems) {
        return Rates.rules((JsonArray) JsonParser.parseString(json), "test", biomesAllowed, problems);
    }

    @Test
    void aRuleThatCantBeReadIsLeftOutAndSaid() {
        List<String> problems = new ArrayList<>();
        List<Rates.Rule> read = rules("[{\"match\": \"mod\", \"factor\": 0.5}, {\"match\": \"mod:x\"}, {\"match\": \"mod:y\", \"factor\": -1},"
                + " {\"match\": \"mod:z\", \"factor\": 1000000, \"dimensions\": \"minecraft:the_nether\", \"biomes\": [\"#minecraft:is_forest\", \"mod:swamp\"]}]", true, problems);
        assertEquals(2, read.size());
        assertEquals(2, problems.size(), "one without a factor, one below 0: " + problems);
        assertEquals(0.5, read.get(0).factor());
        assertEquals(10000, read.get(1).factor(), "a factor is capped");
        assertEquals(List.of("minecraft:the_nether"), List.copyOf(read.get(1).dimensions()));
        assertEquals(2, read.get(1).biomes().size());
        assertEquals(4, read.get(1).order(), "its place in the section, counting the ones left out");
    }

    @Test
    void structuresTakeNoBiomes() {
        List<String> problems = new ArrayList<>();
        List<Rates.Rule> read = rules("[{\"match\": \"mod:tower\", \"factor\": 0.5, \"biomes\": \"#minecraft:is_forest\"}]", false, problems);
        assertEquals(1, read.size(), "the rule stays");
        assertTrue(read.get(0).biomes().isEmpty(), "its biomes are left out");
        assertEquals(1, problems.size());
    }

    private static Rates.Section section(String stage, String structures) {
        return new Rates.Section(stage, List.of(), rules(structures, false, new ArrayList<>()), List.of());
    }

    private static double factor(Rates.State state, String id, String dim) {
        ResourceLocation name = new ResourceLocation(id);
        Predicate<Rules.Matcher> names = m -> m.matches(name, List::of);
        return Rates.effective(state, Rates.Kind.STRUCTURES, dim, names, null);
    }

    @Test
    void theStageOpenedLastWins() {
        List<Rates.Section> sections = List.of(
                section(null, "[{\"match\": \"mod:tower\", \"factor\": 0.5}]"),
                section("a", "[{\"match\": \"mod:tower\", \"factor\": 2}]"),
                section("b", "[{\"match\": \"mod:tower\", \"factor\": 0}]"),
                section("c", "[{\"match\": \"mod:other\", \"factor\": 0.1}]"));
        assertEquals(0.5, factor(Rates.State.of(sections, List.of(), 0, 4, 0), "mod:tower", null), "no stage open: the start's");
        assertEquals(2, factor(Rates.State.of(sections, List.of("a"), 0, 4, 0), "mod:tower", null));
        assertEquals(0, factor(Rates.State.of(sections, List.of("a", "b"), 0, 4, 0), "mod:tower", null), "b opened last");
        assertEquals(2, factor(Rates.State.of(sections, List.of("b", "a"), 0, 4, 0), "mod:tower", null), "a opened last");
        assertEquals(2, factor(Rates.State.of(sections, List.of("b", "a", "c"), 0, 4, 0), "mod:tower", null), "a stage that doesn't name it changes nothing");
        assertEquals(1, factor(Rates.State.of(sections, List.of("a", "b"), 0, 4, 0), "mod:unnamed", null), "what no rule names is left as the game has it");
    }

    @Test
    void withinASectionTheMostPreciseRuleWins() {
        List<Rates.Section> sections = List.of(section(null, "[{\"match\": \"mod:tower\", \"factor\": 0.25}, {\"match\": \"mod\", \"factor\": 0.5},"
                + " {\"match\": \"mod:t*\", \"factor\": 0.75}, {\"match\": \"mod\", \"factor\": 0.1, \"dimensions\": \"minecraft:the_nether\"}]"));
        Rates.State state = Rates.State.of(sections, List.of(), 0, 4, 0);
        assertEquals(0.25, factor(state, "mod:tower", "minecraft:overworld"), "an id over a pattern and the mod");
        assertEquals(0.75, factor(state, "mod:temple", "minecraft:overworld"), "a pattern over the mod");
        assertEquals(0.5, factor(state, "mod:hut", "minecraft:overworld"), "the mod's rule");
        assertEquals(0.1, factor(state, "mod:hut", "minecraft:the_nether"), "of two rules as precise, the one naming the dimension");
        assertEquals(0.25, factor(state, "mod:tower", "minecraft:the_nether"), "how precisely the thing is named counts before the dimension");
    }

    private static double factor(Rates.State state, String id, String dim, List<String> tags) {
        ResourceLocation name = new ResourceLocation(id);
        Predicate<Rules.Matcher> names = m -> m.matches(name, () -> tags);
        return Rates.effective(state, Rates.Kind.STRUCTURES, dim, names, null);
    }

    // ------------------------------------------------------------------ the catch-all (D-079)
    @Test
    void onlyAPatternNamingEveryIdIsTheCatchAll() {
        assertTrue(Rules.Matcher.parse("*:*").all());
        assertTrue(Rules.Matcher.parse(" * ").all(), "a bare star names every id too");
        assertTrue(Rules.Matcher.parse("**:*").all());
        assertFalse(Rules.Matcher.parse("minecraft:*").all(), "every id of one mod is a pattern");
        assertFalse(Rules.Matcher.parse("*:village*").all(), "every mod's villages is a pattern");
        assertFalse(Rules.Matcher.parse("minecraft").all());
        assertFalse(Rules.Matcher.parse("#minecraft:village").all());
    }

    @Test
    void theCatchAllIsTheWeakestRule() {
        // written last, so that only how precisely each rule names a thing decides (the order would favour the catch-all)
        List<Rates.Section> sections = List.of(section(null, "[{\"match\": \"#minecraft:village\", \"factor\": 1}, {\"match\": \"mod\", \"factor\": 0.5},"
                + " {\"match\": \"other:tower*\", \"factor\": 0.75}, {\"match\": \"*:*\", \"factor\": 0.25}]"));
        Rates.State state = Rates.State.of(sections, List.of(), 0, 4, 0);
        String ow = "minecraft:overworld";
        assertEquals(1, factor(state, "minecraft:village_plains", ow, List.of("minecraft:village")), "a #tag over the catch-all");
        assertEquals(0.5, factor(state, "mod:hut", ow, List.of()), "a whole mod over the catch-all");
        assertEquals(0.75, factor(state, "other:tower_big", ow, List.of()), "a pattern over the catch-all");
        assertEquals(0.25, factor(state, "other:camp", ow, List.of()), "what nothing else names: the catch-all");
        assertEquals(0.25, factor(state, "minecraft:stronghold", ow, List.of()));
    }

    @Test
    void aLaterStagesCatchAllStillOverridesAnEarlierSectionsExceptions() {
        // stages override sections whole (D-044): the catch-all of the stage opened last names everything again
        List<Rates.Section> sections = List.of(
                section(null, "[{\"match\": \"*:*\", \"factor\": 0.25}, {\"match\": \"mod\", \"factor\": 1}]"),
                section("a", "[{\"match\": \"*:*\", \"factor\": 0.5}]"));
        assertEquals(1, factor(Rates.State.of(sections, List.of(), 0, 3, 0), "mod:hut", "minecraft:overworld"));
        assertEquals(0.5, factor(Rates.State.of(sections, List.of("a"), 0, 3, 0), "mod:hut", "minecraft:overworld"));
    }

    @Test
    void theCatchAllReachesTheVanillaDimensionsAndTheCopiesOnly() {
        List<Rates.Section> sections = List.of(section(null, "[{\"match\": \"*:*\", \"factor\": 0.25}, {\"match\": \"mod:hut\", \"factor\": 0.5},"
                + " {\"match\": \"*:*\", \"factor\": 0.1, \"dimensions\": [\"othermod:realm\"]}]"));
        Rates.State state = Rates.State.of(sections, List.of(), 0, 3, 0);
        for (String dim : List.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end"))
            assertEquals(0.25, factor(state, "mod:tower", dim), dim);
        assertEquals(1, factor(state, "mod:tower", "twilightforest:twilight_forest"), "another mod's dimension: not reached");
        assertEquals(1, factor(state, "mod:tower", "divine_worldgen:not_a_copy"), "only the copies that exist (none here)");
        assertEquals(1, factor(state, "mod:tower", null), "a dimension not known: not reached");
        assertEquals(0.1, factor(state, "mod:tower", "othermod:realm"), "a catch-all naming a dimension reaches it");
        assertEquals(0.5, factor(state, "mod:hut", "twilightforest:twilight_forest"), "any other rule reaches every dimension");
        // the copies (a copy can't be made here without the game's registries; the rates test checks real ones)
        java.util.function.Predicate<String> copies = "divine_worldgen:plain"::equals;
        assertTrue(Dimensions.reachedByCatchAll("divine_worldgen:plain", copies));
        assertFalse(Dimensions.reachedByCatchAll("divine_worldgen:other", copies));
        assertFalse(Dimensions.reachedByCatchAll("twilightforest:twilight_forest", copies));
        assertTrue(Dimensions.reachedByCatchAll("minecraft:the_end", copies));
        assertFalse(Copies.isCopyName("divine_worldgen:plain"), "no copy is set up in a unit test");
    }

    @Test
    void theDrawsAreStableNumbers() {
        assertEquals(Rates.fnv("minecraft:village"), Rates.fnv("minecraft:village"));
        assertTrue(Rates.fnv("minecraft:village") != Rates.fnv("minecraft:villages"));
        double u = Rates.unit(SEED, 42, 10, -3);
        assertTrue(u >= 0 && u < 1);
        assertEquals(u, Rates.unit(SEED, 42, 10, -3));
        assertTrue(u != Rates.unit(SEED, 42, -3, 10), "x and z are not interchangeable");
    }
}
