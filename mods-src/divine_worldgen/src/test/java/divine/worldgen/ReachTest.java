package divine.worldgen;

import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The reach of searches as pure logic (D-083, D-054): how the design's values are read, which rule a structure or a
 * biome gets, and how a distance in blocks becomes the rings of a structure's grid. No running game: a structure is
 * its id and its tags here.
 */
class ReachTest {
    private static List<Reach.Rule> rules(String json, List<String> problems) {
        return Reach.rules(JsonParser.parseString(json), "reach.structures", problems);
    }

    private static int reachOf(List<Reach.Rule> rules, String id, String... tags) {
        return Reach.pick(rules, new ResourceLocation(id), () -> List.of(tags));
    }

    @Test
    void aReachIsADistanceInBlocksOrUnlimited() {
        List<String> problems = new ArrayList<>();
        List<Reach.Rule> rules = rules("[{\"match\":\"minecraft:mansion\",\"blocks\":-1},{\"match\":\"minecraft:igloo\",\"blocks\":\"unlimited\"},"
                + "{\"match\":\"minecraft:village_plains\",\"blocks\":20000},{\"match\":\"minecraft:swamp_hut\",\"blocks\":\"1500\"}]", problems);
        assertTrue(problems.isEmpty(), problems.toString());
        assertEquals(Reach.UNLIMITED, reachOf(rules, "minecraft:mansion"), "-1 is how the generator writes \"unlimited\"");
        assertEquals(Reach.UNLIMITED, reachOf(rules, "minecraft:igloo"));
        assertEquals(20000, reachOf(rules, "minecraft:village_plains"));
        assertEquals(1500, reachOf(rules, "minecraft:swamp_hut"));
        assertEquals(Reach.OWN, reachOf(rules, "minecraft:shipwreck"), "what no rule names keeps the finder's own limit");
    }

    @Test
    void aValueThatIsNoReachIsLeftOutAndSaid() {
        List<String> problems = new ArrayList<>();
        List<Reach.Rule> rules = rules("[{\"match\":\"minecraft:mansion\",\"blocks\":0},{\"match\":\"minecraft:igloo\"},{\"blocks\":500},"
                + "{\"match\":\"minecraft:fortress\",\"blocks\":\"far\"},{\"match\":\"minecraft:village_plains\",\"blocks\":300}]", problems);
        assertEquals(1, rules.size(), "only the good rule is kept");
        assertEquals(4, problems.size(), problems.toString());
        assertEquals(300, reachOf(rules, "minecraft:village_plains"));
        assertEquals(Reach.OWN, reachOf(rules, "minecraft:mansion"), "a reach of 0 is no reach: the finder's own limit stands");
    }

    @Test
    void noRulesAtAllIsEveryFindersOwnLimit() {
        List<String> problems = new ArrayList<>();
        assertTrue(Reach.rules(null, "reach.structures", problems).isEmpty());
        assertTrue(rules("{}", problems).isEmpty(), "not a list: nothing read");
        assertEquals(Reach.OWN, reachOf(List.of(), "minecraft:mansion"));
    }

    @Test
    void theMostPreciseRuleWins() {
        List<String> problems = new ArrayList<>();
        // written from the most precise to the least, so that the order alone would pick wrongly
        List<Reach.Rule> rules = rules("[{\"match\":\"minecraft:village_plains\",\"blocks\":-1},{\"match\":\"minecraft:village_*\",\"blocks\":5000},"
                + "{\"match\":\"#minecraft:village\",\"blocks\":3000},{\"match\":\"minecraft\",\"blocks\":1000},{\"match\":\"*:*\",\"blocks\":400}]", problems);
        assertTrue(problems.isEmpty(), problems.toString());
        assertEquals(Reach.UNLIMITED, reachOf(rules, "minecraft:village_plains", "minecraft:village"), "its own id");
        assertEquals(5000, reachOf(rules, "minecraft:village_desert", "minecraft:village"), "a pattern before a #tag");
        assertEquals(3000, reachOf(rules, "minecraft:pillager_outpost", "minecraft:village"), "a #tag before its whole mod");
        assertEquals(1000, reachOf(rules, "minecraft:igloo"), "the whole mod");
        assertEquals(400, reachOf(rules, "othermod:tower"), "the catch-all, below everything");
    }

    @Test
    void ofTwoRulesAsPreciseTheLaterWins() {
        List<String> problems = new ArrayList<>();
        List<Reach.Rule> rules = rules("[{\"match\":\"minecraft:mansion\",\"blocks\":1000},{\"match\":\"minecraft:mansion\",\"blocks\":9000}]", problems);
        assertEquals(9000, reachOf(rules, "minecraft:mansion"));
    }

    @Test
    void aDistanceBecomesTheRingsThatCoverIt() {
        // a village's grid: 34 chunks between spots, 544 blocks a ring
        assertEquals(1, Reach.rings(1, 34));
        assertEquals(1, Reach.rings(544, 34));
        assertEquals(2, Reach.rings(545, 34));
        assertEquals(4, Reach.rings(2000, 34));
        // a mansion's: 80 chunks, 1,280 blocks a ring
        assertEquals(16, Reach.rings(20000, 80));
        // a placement whose spacing can't be read counts as the finest grid, a chunk: never searched less far than asked
        assertEquals(125, Reach.rings(2000, 1));
        assertEquals(125, Reach.rings(2000, 0));
        // the largest distance a design can give stays a number
        assertEquals((Integer.MAX_VALUE - 1 + 15L) / 16L, Reach.rings(Integer.MAX_VALUE - 1, 1));
    }
}
