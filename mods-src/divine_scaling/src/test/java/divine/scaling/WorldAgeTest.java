package divine.scaling;

import com.google.gson.JsonParser;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How old vanilla takes the world to be (D-109), against the game's own sum of its local difficulty. */
class WorldAgeTest {
    private static final long DAY = 24_000, HOUR = 72_000; // in ticks

    private final List<String> problems = new ArrayList<>();

    @AfterEach
    void asVanilla() { WorldAge.settings(null, problems); WorldAge.follow(List.of()); }

    private void design(String json, String... open) {
        WorldAge.settings(JsonParser.parseString(json).getAsJsonObject(), problems);
        WorldAge.follow(List.of(open));
    }

    /** What the game makes of a place lived in for so long, in a world of this many days, with no moon. */
    private static DifficultyInstance here(long days, long hours) {
        return new DifficultyInstance(Difficulty.NORMAL, WorldAge.days(days * DAY), WorldAge.lived(hours * HOUR), 0);
    }

    @Test
    void aDesignThatSaysNothingLeavesVanillaAlone() {
        assertEquals(1234, WorldAge.days(1234));
        assertEquals(56, WorldAge.lived(56));
        design("{\"by_stage\": {\"late\": 1}}"); // a stage that isn't open says nothing
        assertEquals(1234, WorldAge.days(1234));
    }

    @Test
    void zeroIsANewWorldHoweverLongItIsPlayed() {
        design("{\"from_start\": 0}");
        assertEquals(1.5F, here(500, 300).getEffectiveDifficulty());
        assertEquals(0, here(500, 300).getSpecialMultiplier(), "nobody wears armour");
    }

    @Test
    void oneIsTheOldestOnTheFirstDay() {
        design("{\"from_start\": 1}");
        assertEquals(3.5F, here(0, 0).getEffectiveDifficulty(), 1e-4F);
        WorldAge.settings(null, problems);
        WorldAge.follow(List.of());
        assertEquals(3.5F, here(63, 50).getEffectiveDifficulty(), 1e-4F, "vanilla's own, at 63 days and 50 hours in the place");
    }

    @Test
    void betweenThemItIsAsMuchOfTheWay() {
        design("{\"from_start\": 0.5}");
        assertEquals(2.5F, here(0, 0).getEffectiveDifficulty(), 1e-4F);
    }

    @Test
    void theStageOpenedLastWins() {
        String d = "{\"from_start\": 0, \"by_stage\": {\"one\": 0.5, \"two\": 1}}";
        design(d, "one");
        assertEquals(2.5F, here(0, 0).getEffectiveDifficulty(), 1e-4F);
        design(d, "one", "two");
        assertEquals(3.5F, here(0, 0).getEffectiveDifficulty(), 1e-4F);
        design(d, "two", "one");
        assertEquals(2.5F, here(0, 0).getEffectiveDifficulty(), 1e-4F);
    }

    @Test
    void whatIsNotFromZeroToOneIsSaidAndLeftOut() {
        design("{\"from_start\": 2, \"by_stage\": {\"one\": \"old\", \"two\": -1, \"three\": 0.5}}", "one", "two");
        assertEquals(1234, WorldAge.days(1234));
        assertEquals(3, problems.size(), problems.toString());
        assertTrue(problems.stream().anyMatch(p -> p.contains("one")), problems.toString());
    }

    /** The part by stage must hold stages: anything else is said, not passed over (C-12). */
    @Test
    void whatIsNoListOfStagesIsSaid() {
        design("{\"from_start\": 0, \"by_stage\": 1}", "one");
        assertEquals(1, problems.size(), problems.toString());
        assertEquals(72_000, WorldAge.days(1234));
    }
}
