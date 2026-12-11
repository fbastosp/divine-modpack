package divine.worldgen;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Biome rates (D-058, D-059): what a design's factors and patch sizes come to, as pure logic (D-054). */
class BiomeValuesTest {
    @Test
    void aWeightIsThePacksTimesTheScaleAndTheFactor() {
        assertEquals(8, BiomeValues.scaled(8, 1, 1));
        assertEquals(800, BiomeValues.scaled(8, 100, 1));
        assertEquals(200, BiomeValues.scaled(8, 100, 0.25));
        assertEquals(50, BiomeValues.scaled(1, 100, 0.5)); // half of a weight of 1 isn't lost, counted in hundredths
        assertEquals(0, BiomeValues.scaled(8, 100, 0));
        assertEquals(Integer.MAX_VALUE / 4096, BiomeValues.scaled(Integer.MAX_VALUE, 100, 10)); // a draw's total can't overflow
    }

    @Test
    void aPatchSizeMovesASizeByDoublings() {
        assertEquals(3, BiomeValues.doubled(3, 1, 0, 8));
        assertEquals(4, BiomeValues.doubled(3, 2, 0, 8));
        assertEquals(2, BiomeValues.doubled(3, 0.5, 0, 8));
        assertEquals(5, BiomeValues.doubled(3, 4, 0, 8));
        assertEquals(5, BiomeValues.doubled(3, 3, 0, 8)); // 3 is nearer two doublings than one
        assertEquals(8, BiomeValues.doubled(3, 1000, 0, 8)); // within the library's limits
        assertEquals(1, BiomeValues.doubled(3, 0.01, 1, 16));
        assertEquals(3, BiomeValues.doubled(3, 0, 0, 8)); // no size at all changes nothing
    }

    @Test
    void aKindTakesItsOwnPatchSizeThenItsFamilysThenTheDimensions() {
        var d = new BiomeValues.Design(Map.of(), Map.of(), Map.of("", 2.0, "cells", 4.0, "cells_land", 8.0));
        assertEquals(8.0, d.patch("cells_land"));
        assertEquals(4.0, d.patch("cells_void"));
        assertEquals(4.0, d.patch("cells"));
        assertEquals(2.0, d.patch("regions"));
        assertEquals(1.0, BiomeValues.Design.NONE.patch("regions"));
    }

    @Test
    void onlyAFactorOtherThanOneAsksForAScale() {
        assertFalse(new BiomeValues.Design(Map.of("a", 1.0), Map.of(), Map.of("", 2.0)).anyFactor());
        assertTrue(new BiomeValues.Design(Map.of("a", 0.5), Map.of(), Map.of()).anyFactor());
        assertTrue(new BiomeValues.Design(Map.of(), Map.of("a:b", 0.0), Map.of()).anyFactor());
    }

    @Test
    void theDesignIsReadFromTheSettings() {
        String said = BiomeValues.load(JsonParser.parseString(
                "{\"biomes\": {\"minecraft:overworld\": {\"patch_size\": 2, \"mods\": {\"a\": 0.5}}, \"minecraft:the_nether\": {\"patch_size\": {\"cells\": 0.5}, \"biome\": {\"a:b\": 3, \"a:c\": -1}}}}").getAsJsonObject());
        assertTrue(said.startsWith("4 biome value(s) for 2 dimension(s)"), said); // a factor below 0 isn't one
        assertEquals("no biome rates", BiomeValues.load(JsonParser.parseString("{}").getAsJsonObject()));
    }
}
