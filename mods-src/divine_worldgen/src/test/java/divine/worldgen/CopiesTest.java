package divine.worldgen;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** What a copy is a copy of ("of", D-102): the overworld unless it says the Nether; anything else is no copy. */
class CopiesTest {
    private static String original(String copy) { return Copies.original("test", JsonParser.parseString(copy).getAsJsonObject()); }

    @Test
    void aCopyIsOfTheOverworldUnlessItSaysTheNether() {
        assertEquals("minecraft:overworld", original("{\"id\": \"test\"}"), "every copy written before \"of\" existed");
        assertEquals("minecraft:overworld", original("{\"of\": \"minecraft:overworld\"}"));
        assertEquals("minecraft:the_nether", original("{\"of\": \"minecraft:the_nether\"}"));
    }

    @Test
    void aCopyOfAnythingElseIsNone() {
        for (String wrong : new String[] { "\"minecraft:the_end\"", "\"nether\"", "\"\"", "[]", "7" }) assertNull(original("{\"of\": " + wrong + "}"), wrong);
    }
}
