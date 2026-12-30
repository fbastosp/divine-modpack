package divine.scaling;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The player's own power by stage (D-039): which numbers are in force, and what current health becomes. */
class PlayersTest {
    private final List<String> problems = new ArrayList<>();

    private Map<String, String> with(String json, String... open) {
        Map<String, String> out = new TreeMap<>();
        Players.inForce(Players.read(JsonParser.parseString(json).getAsJsonObject(), problems), List.of(open)).forEach((k, c) -> out.put(k, c.toString()));
        return out;
    }

    @Test
    void theStageOpenedLastWinsForWhatItSays() {
        String d = "{\"from_start\": {\"health\": {\"add\": 2}, \"damage\": {\"times\": 0.9}}, \"by_stage\": {\"one\": {\"health\": {\"add\": 4}}, \"two\": {\"health\": {\"add\": 8}, \"speed\": {\"times\": 1.1}}}}";
        assertEquals(Map.of(Strengths.HEALTH, "+2", "damage", "x0.9"), with(d));
        assertEquals(Map.of(Strengths.HEALTH, "+4", "damage", "x0.9"), with(d, "one"));
        assertEquals(Map.of(Strengths.HEALTH, "+8", "damage", "x0.9", Strengths.WALKING, "x1.1"), with(d, "one", "two"));
        assertEquals("+4", with(d, "two", "one").get(Strengths.HEALTH));
        assertTrue(problems.isEmpty(), problems.toString());
    }

    @Test
    void oneAndNothingAddedPutAThingBack() {
        assertEquals(Map.of(), with("{\"from_start\": {\"health\": {\"add\": 2}}, \"by_stage\": {\"one\": {\"health\": {\"times\": 1}}}}", "one"));
    }

    @Test
    void whatCantBeReadIsSaidAndTheRestStays() {
        assertEquals(Map.of(Strengths.HEALTH, "+2"), with("{\"from_start\": {\"health\": {\"add\": 2}, \"sight\": {\"times\": 2}}, \"by_stage\": {\"one\": 7}}", "one"));
        assertEquals(2, problems.size(), problems.toString());
    }

    /** The part by stage must hold stages: anything else is said, not passed over (C-12). */
    @Test
    void whatIsNoListOfStagesIsSaid() {
        assertEquals(Map.of(Strengths.HEALTH, "+2"), with("{\"from_start\": {\"health\": {\"add\": 2}}, \"by_stage\": [1]}", "one"));
        assertEquals(1, problems.size(), problems.toString());
    }

    /** More hearts come full to someone who is at full health, and empty to someone who is hurt; fewer take only what no longer fits. */
    @Test
    void currentHealth() {
        assertEquals(24, Players.healthAfter(20, 20, 24));
        assertEquals(12, Players.healthAfter(12, 20, 24));
        assertEquals(16, Players.healthAfter(20, 20, 16));
        assertEquals(16, Players.healthAfter(18, 20, 16));
        assertEquals(9, Players.healthAfter(9, 20, 16));
    }
}
