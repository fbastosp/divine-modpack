package divine.scaling;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Which number of the design a mob gets (D-044, D-079, D-108), as pure logic: a mob is a name and its #tags here. No
 * running game.
 */
class StrengthsTest {
    private static final String OVERWORLD = "minecraft:overworld", NETHER = "minecraft:the_nether", TWILIGHT = "twilightforest:twilight_forest";
    private static final String HEALTH = "minecraft:generic.max_health", ARMOR = "minecraft:generic.armor", SPEED = "minecraft:generic.movement_speed", FLYING = "minecraft:generic.flying_speed";

    private final List<String> problems = new ArrayList<>();

    private List<Strengths.Section> read(String mobs) {
        return Strengths.read(JsonParser.parseString(mobs).getAsJsonObject(), problems);
    }

    /** What this mob gets in this dimension with these stages open, in the order they opened: stat to "x1.5" or "+4". */
    private static Map<String, String> of(List<Strengths.Section> sections, String mob, Set<String> tags, String dimension, String... open) {
        ResourceLocation id = ResourceLocation.tryParse(mob);
        Map<String, String> out = new TreeMap<>();
        Strengths.inForce(Strengths.active(sections, List.of(open)), s -> s.naming(id, tags::contains), dimension)
                .forEach((stat, n) -> out.put(stat, (n.change().adds() ? "+" : "x") + n.change().amount()));
        return out;
    }

    private static String line(String match, String gives) { return "{\"match\": \"" + match + "\", \"gives\": {" + gives + "}}"; }
    private static String line(String match, String gives, String dimensions) { return "{\"match\": \"" + match + "\", \"dimensions\": [" + dimensions + "], \"gives\": {" + gives + "}}"; }

    @Test
    void aWordOfTheDesignIsTheGamesStat() {
        var s = read("{\"from_start\": [" + line("minecraft:zombie", "\"health\": {\"times\": 1.5}, \"speed\": {\"times\": 2}") + "]}");
        assertEquals(Map.of(HEALTH, "x1.5", SPEED, "x2.0", FLYING, "x2.0"), of(s, "minecraft:zombie", Set.of(), OVERWORLD));
        assertEquals(Map.of(), of(s, "minecraft:husk", Set.of(), OVERWORLD));
        assertTrue(problems.isEmpty(), problems.toString());
    }

    /** Within a section the line naming a mob most precisely wins, stat by stat: what it doesn't say, a wider line still does. */
    @Test
    void eachNumberStandsOnItsOwnAndTheMostPreciseLineWins() {
        var s = read("{\"from_start\": ["
                + line("*:*", "\"health\": {\"times\": 1.1}, \"armor\": {\"add\": 1}, \"toughness\": {\"add\": 9}") + ","
                + line("minecraft", "\"health\": {\"times\": 1.2}, \"armor\": {\"add\": 2}") + ","
                + line("#minecraft:undead", "\"health\": {\"times\": 1.3}") + ","
                + line("minecraft:*zombie*", "\"health\": {\"times\": 1.4}") + ","
                + line("minecraft:zombie", "\"speed\": {\"times\": 3}") + "]}");
        Map<String, String> zombie = of(s, "minecraft:zombie", Set.of("minecraft:undead"), OVERWORLD);
        assertEquals("x1.4", zombie.get(HEALTH), "a pattern before a #tag, a mod and everything");
        assertEquals("+2.0", zombie.get(ARMOR), "the mod's line, since nothing more precise says armour");
        assertEquals("+9.0", zombie.get("minecraft:generic.armor_toughness"), "only the catch-all says it");
        assertEquals("x3.0", zombie.get(SPEED));
        assertEquals("x1.3", of(s, "minecraft:skeleton", Set.of("minecraft:undead"), OVERWORLD).get(HEALTH));
        assertEquals("x1.2", of(s, "minecraft:cow", Set.of(), OVERWORLD).get(HEALTH));
        assertEquals("x1.1", of(s, "alexsmobs:bear", Set.of(), OVERWORLD).get(HEALTH));
    }

    @Test
    void theStageOpenedLastWinsForWhatItSays() {
        var s = read("{\"from_start\": [" + line("minecraft:zombie", "\"health\": {\"times\": 1.5}, \"armor\": {\"add\": 1}") + "], \"by_stage\": {"
                + "\"one\": [" + line("minecraft:zombie", "\"health\": {\"times\": 2}") + "],"
                + "\"two\": [" + line("minecraft", "\"health\": {\"times\": 3}") + "]}}");
        assertEquals(Map.of(HEALTH, "x1.5", ARMOR, "+1.0"), of(s, "minecraft:zombie", Set.of(), OVERWORLD));
        assertEquals(Map.of(HEALTH, "x2.0", ARMOR, "+1.0"), of(s, "minecraft:zombie", Set.of(), OVERWORLD, "one"));
        assertEquals("x3.0", of(s, "minecraft:zombie", Set.of(), OVERWORLD, "one", "two").get(HEALTH), "however it names the mob");
        assertEquals("x2.0", of(s, "minecraft:zombie", Set.of(), OVERWORLD, "two", "one").get(HEALTH));
        assertEquals("+1.0", of(s, "minecraft:zombie", Set.of(), OVERWORLD, "two", "one").get(ARMOR), "no later stage says armour");
    }

    @Test
    void aLineForSomeDimensionsWinsThereAndIsNothingElsewhere() {
        var s = read("{\"from_start\": [" + line("minecraft:zombie", "\"health\": {\"times\": 3}", "\"" + NETHER + "\"") + ","
                + line("minecraft:zombie", "\"health\": {\"times\": 2}, \"armor\": {\"add\": 1}") + "]}");
        assertEquals("x3.0", of(s, "minecraft:zombie", Set.of(), NETHER).get(HEALTH));
        assertEquals("+1.0", of(s, "minecraft:zombie", Set.of(), NETHER).get(ARMOR));
        assertEquals("x2.0", of(s, "minecraft:zombie", Set.of(), OVERWORLD).get(HEALTH));
    }

    /** D-079: with no dimensions of its own, "*:*" reaches the three vanilla dimensions and the overworld copies. */
    @Test
    void theCatchAllStaysOutOfOtherModsDimensions() {
        var s = read("{\"from_start\": [" + line("*:*", "\"health\": {\"times\": 2}") + "]}");
        for (String d : List.of(OVERWORLD, NETHER, "minecraft:the_end", "divine_worldgen:copy")) assertEquals("x2.0", of(s, "a:b", Set.of(), d).get(HEALTH), d);
        assertEquals(Map.of(), of(s, "a:b", Set.of(), TWILIGHT));
        var named = read("{\"from_start\": [" + line("*:*", "\"health\": {\"times\": 2}", "\"" + TWILIGHT + "\"") + "]}");
        assertEquals("x2.0", of(named, "a:b", Set.of(), TWILIGHT).get(HEALTH));
    }

    /** The word and the stat's own id are one thing: the more precise line wins whichever way each writes it. */
    @Test
    void anyStatCanBeNamedByItsId() {
        var s = read("{\"from_start\": [" + line("minecraft", "\"health\": {\"times\": 2}") + ","
                + line("minecraft:zombie", "\"minecraft:generic.max_health\": {\"times\": 5}, \"somemod:luck\": {\"add\": 3}") + "]}");
        assertEquals(Map.of(HEALTH, "x5.0", "somemod:luck", "+3.0"), of(s, "minecraft:zombie", Set.of(), OVERWORLD));
    }

    /** What a mob does is a word of the design, not a stat of the game; it is chosen the same way. */
    @Test
    void damageIsAWordOfItsOwn() {
        var s = read("{\"from_start\": [" + line("minecraft", "\"damage\": {\"times\": 2}") + "," + line("minecraft:zombie", "\"health\": {\"times\": 3}") + "]}");
        assertEquals(Map.of("damage", "x2.0", HEALTH, "x3.0"), of(s, "minecraft:zombie", Set.of(), OVERWORLD));
        assertTrue(problems.isEmpty(), problems.toString());
    }

    /** Items have words of their own, no stages and no dimensions; "*:*" is every item (D-039). */
    @Test
    void itemsHaveOneListForTheWholeGame() {
        var s = Strengths.items(JsonParser.parseString("[" + line("*:*", "\"durability\": {\"times\": 2}, \"damage\": {\"times\": 3}") + ","
                + line("minecraft:stick", "\"damage\": {\"add\": 4}, \"health\": {\"times\": 2}, \"minecraft:generic.max_health\": {\"add\": 1}") + ","
                + line("minecraft:bow", "\"attack_speed\": {\"times\": 0}") + ","
                + line("minecraft:egg", "\"damage\": {\"times\": 2}", "\"" + NETHER + "\"") + "]"), problems);
        Map<String, String> stick = new TreeMap<>();
        Strengths.inForce(List.of(s), x -> x.naming(ResourceLocation.tryParse("minecraft:stick"), t -> false), null).forEach((k, n) -> stick.put(k, n.change().toString()));
        assertEquals(Map.of("durability", "x2", "minecraft:generic.attack_damage", "+4", HEALTH, "+1"), stick);
        assertEquals(3, problems.size(), problems.toString());
    }

    /** One wrong line is left out and said; the others stay (C-12, C-31). */
    @Test
    void whatCantBeReadIsSaidAndTheRestStays() {
        var s = read("{\"from_start\": ["
                + line("minecraft:zombie", "\"health\": {\"times\": 2}, \"helth\": {\"times\": 2}") + ","
                + line("minecraft:husk", "\"health\": {\"times\": 0}") + ","
                + line("minecraft:drowned", "\"minecraft:generic.attack_damage\": {\"times\": 2}") + ","
                + "{\"gives\": {\"health\": {\"times\": 2}}},"
                + "7,"
                + line("minecraft:stray", "\"armor\": {\"times\": \"lots\"}") + "], \"by_stage\": [1]}");
        assertEquals("x2.0", of(s, "minecraft:zombie", Set.of(), OVERWORLD).get(HEALTH));
        for (String mob : List.of("minecraft:husk", "minecraft:drowned", "minecraft:stray")) assertEquals(Map.of(), of(s, mob, Set.of(), OVERWORLD), mob);
        assertEquals(7, problems.size(), problems.toString());
        assertTrue(problems.stream().anyMatch(p -> p.contains("helth")), problems.toString());
        assertTrue(problems.stream().anyMatch(p -> p.contains("minecraft:husk") && p.contains("health")), problems.toString());
    }

    @Test
    void noSettingsAreNoLines() {
        assertTrue(Strengths.read(null, problems).isEmpty());
        assertTrue(Strengths.read(new JsonObject(), problems).isEmpty());
        assertTrue(problems.isEmpty());
    }

    @Test
    void aPowerIsWrittenWhereItMakesSense() {
        List<String> problems = new ArrayList<>();
        Map<String, Change> mob = Strengths.gives(JsonParser.parseString("{\"effects\": {\"times\": 2}, \"healing\": {\"times\": 0}, \"explosion\": {\"add\": 1}, \"power\": {\"times\": 2}, \"cooldown\": {\"times\": 2}}").getAsJsonObject(), Strengths.MOBS, "a mob", problems);
        assertEquals(java.util.Set.of("effects", "healing", "explosion"), mob.keySet());
        assertEquals(2, problems.size(), "a mob has no power or cooldown by those words: " + problems);
        problems.clear();
        Map<String, Change> item = Strengths.gives(JsonParser.parseString("{\"power\": {\"times\": 0.5}, \"cooldown\": {\"add\": 2}, \"effects\": {\"times\": 2}, \"healing\": {\"times\": 2}, \"explosion\": {\"times\": 2}}").getAsJsonObject(), Strengths.ITEMS, "an item", problems);
        assertEquals(java.util.Set.of("power", "cooldown", "effects", "healing"), item.keySet());
        assertEquals(1, problems.size(), "an item has no explosion by that word: " + problems);
    }
}
