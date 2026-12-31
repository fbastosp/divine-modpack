package divine.worldgen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import divine.worldgen.AsNether.Part;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** A copy of the Nether's "as_nether" settings, and what they do to its dimension type (D-112). */
class AsNetherTest {
    private static JsonObject json(String s) { return JsonParser.parseString(s).getAsJsonObject(); }
    private static Set<Part> read(String copy) { return AsNether.parse("crazy", json(copy)); }
    private static Set<Part> allBut(Part p) { return EnumSet.complementOf(EnumSet.of(p)); }
    private static JsonObject nether() { return json("{\"coordinate_scale\": 8.0, \"ultrawarm\": true, \"bed_works\": false, \"respawn_anchor_works\": true, \"piglin_safe\": true, \"has_ceiling\": true}"); }

    @Test void aCopyThatSaysNothingIsTheNether() {
        assertEquals(AsNether.ALL, read("{\"id\": \"crazy\"}"));
        assertEquals(nether(), AsNether.type(nether(), AsNether.ALL));
    }

    @Test void eachPartIsSwitchedOffByItsNameAndTouchesNothingElse() {
        String[][] expected = { {"one_for_eight", "coordinate_scale", "1.0"}, {"heat", "ultrawarm", "false"}, {"beds_explode", "bed_works", "true"},
                {"respawn_anchors", "respawn_anchor_works", "false"}, {"piglins_safe", "piglin_safe", "false"} };
        for (String[] e : expected) {
            JsonObject want = nether();
            want.add(e[1], JsonParser.parseString(e[2]));
            assertEquals(want, AsNether.type(nether(), read("{\"as_nether\": {\"" + e[0] + "\": false}}")), e[0]);
        }
        assertEquals(allBut(Part.NETHER_PORTALS), read("{\"as_nether\": {\"nether_portals\": false}}"));
        assertEquals(nether(), AsNether.type(nether(), allBut(Part.NETHER_PORTALS)));
    }

    @Test void whatCantBeReadChangesNothingElse() {
        assertEquals(allBut(Part.HEAT), read("{\"as_nether\": {\"beds\": false, \"piglins_safe\": \"no\", \"heat\": false}}"));
        assertEquals(AsNether.ALL, read("{\"as_nether\": false}"));
    }
}
