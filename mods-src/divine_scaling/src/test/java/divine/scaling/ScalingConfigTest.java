package divine.scaling;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The settings file as a whole: a wrong one leaves the last good settings in force, all of them (C-12). */
class ScalingConfigTest {
    private static JsonObject json(String text) { return JsonParser.parseString(text.replace('\'', '"')).getAsJsonObject(); }

    @Test
    void aFileWrongInOnePartChangesNothing() {
        ScalingConfig.apply(json("{'items': [{'match': 'minecraft:stick', 'gives': {'damage': {'add': 4}}}], 'player': {'from_start': {'damage': {'times': 0.5}}}}"));
        Players.follow(null, List.of());
        byte[] items = Items.tell();
        for (String wrong : List.of("{'items': [], 'player': []}", "{'items': [], 'mobs': 4}", "{'items': [], 'world_age': []}", "{'items': {}, 'player': {}}")) {
            assertThrows(RuntimeException.class, () -> ScalingConfig.apply(json(wrong)), wrong);
            Players.follow(null, List.of());
            assertArrayEquals(items, Items.tell(), wrong);
            assertEquals(new Change(false, 0.5), Players.deed(Deeds.DAMAGE), wrong);
        }
        assertEquals("the design says nothing on how strong mobs and items are", ScalingConfig.apply(json("{}")));
    }
}
