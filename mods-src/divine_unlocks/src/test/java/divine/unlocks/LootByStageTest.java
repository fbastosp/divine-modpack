package divine.unlocks;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Reading "loot_by_stage" (D-043) and which stage has the last word (D-044), as pure logic (D-054). No running game:
 * "is this an item" is answered by a short list of the test's own.
 */
class LootByStageTest {
    private static final Set<String> ITEMS = Set.of("minecraft:diamond", "minecraft:emerald", "minecraft:stick");

    @BeforeEach
    void itemsOfTheTest() {
        LootByStage.knownItem = id -> ITEMS.contains(id.toString());
    }

    private static String read(String json) {
        return LootByStage.setRules(json == null ? null : (JsonObject) JsonParser.parseString(json));
    }

    private static LootByStage.Rule rule(String stage, String table) {
        return LootByStage.rulesRead().get(stage).get(new ResourceLocation(table));
    }

    @Test
    void nothingWrittenIsNoRules() {
        assertEquals("no loot by stage", read(null));
        assertEquals("no loot by stage", read("{}"));
        assertTrue(LootByStage.rulesRead().isEmpty());
    }

    @Test
    void everyKindOfChangeIsRead() {
        String summary = read("{\"first\": {\"minecraft:chests/simple_dungeon\": {"
                + "\"add\": [{\"item\": \"minecraft:diamond\", \"weight\": 3, \"count\": [2, 4], \"pool\": 2}, {\"item\": \"minecraft:stick\"}],"
                + "\"add_pool\": {\"rolls\": 2, \"entries\": [{\"item\": \"minecraft:emerald\", \"count\": 5}]},"
                + "\"remove\": [\"minecraft:stick\", \"#minecraft:music_discs\"],"
                + "\"weight\": {\"minecraft:diamond\": 2, \"#forge:gems\": 0},"
                + "\"replace\": \"minecraft:chests/igloo_chest\"}}}");
        assertEquals("loot by stage: 1 table rule(s) in 1 stage(s)", summary);
        LootByStage.Rule r = rule("first", "minecraft:chests/simple_dungeon");
        assertEquals(List.of(new LootByStage.Add(new ResourceLocation("minecraft:diamond"), 3, 2, 4, 2), new LootByStage.Add(new ResourceLocation("minecraft:stick"), 1, 1, 1, 1)), r.add());
        assertEquals(List.of(new LootByStage.Add(new ResourceLocation("minecraft:emerald"), 1, 5, 5, 1)), r.pool(), "a pool of its own: entries count as pool 1");
        assertEquals(2, r.poolRolls());
        assertEquals(List.of("minecraft:stick", "#minecraft:music_discs"), r.remove());
        assertEquals(Map.of("minecraft:diamond", 2.0, "#forge:gems", 0.0), r.weight());
        assertEquals(new ResourceLocation("minecraft:chests/igloo_chest"), r.replace());
        assertTrue(LootByStage.problemsRead().isEmpty(), "nothing to complain about: " + LootByStage.problemsRead());
    }

    @Test
    void whatCantBeReadIsLeftOutAndSaid() {
        String summary = read("{\"Not A Stage\": {\"minecraft:chests/x\": {}},"
                + "\"first\": {\"not a table id\": {}, \"minecraft:chests/a\": {"
                + "\"add\": [{\"item\": \"minecraft:no_such_item\"}, {\"weight\": 2}, {\"item\": \"minecraft:diamond\", \"count\": [3, 1]}, {\"item\": \"minecraft:diamond\", \"pool\": 0},"
                + " {\"item\": \"minecraft:emerald\", \"weight\": 0}],"
                + "\"remove\": [\"minecraft:no_such_item\"], \"weight\": {\"minecraft:diamond\": -1}}}}");
        LootByStage.Rule r = rule("first", "minecraft:chests/a");
        assertEquals(List.of(new LootByStage.Add(new ResourceLocation("minecraft:emerald"), 1, 1, 1, 1)), r.add(), "the one entry that can be read; a weight below 1 counts as 1");
        assertTrue(r.remove().isEmpty());
        assertTrue(r.weight().isEmpty());
        assertNull(r.replace());
        assertNull(LootByStage.rulesRead().get("Not A Stage"));
        assertEquals(8, LootByStage.problemsRead().size(), "each thing left out is said once: " + LootByStage.problemsRead());
        assertEquals("loot by stage: 1 table rule(s) in 1 stage(s), 8 problem(s) (see the log)", summary);
    }

    /** D-044: where open stages say something about the same entry, the stage opened last has the last word. */
    @Test
    void theStageOpenedLastHasTheLastWord() {
        Map<String, Integer> openedAt = Map.of("first", 0, "second", 1, "third", 2);
        assertEquals(2, LootByStage.latest(Set.of("first", "third"), openedAt));
        assertEquals(1, LootByStage.latest(Set.of("second", "never_opened"), openedAt), "a closed stage says nothing");
        assertEquals(-1, LootByStage.latest(Set.of("never_opened"), openedAt));
        assertEquals(-1, LootByStage.latest(Set.of(), openedAt));
    }
}
