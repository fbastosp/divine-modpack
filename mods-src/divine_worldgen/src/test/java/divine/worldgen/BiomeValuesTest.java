package divine.worldgen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Biome values (D-058 to D-060): what a design's shares and patch sizes come to, as pure logic (D-054). */
class BiomeValuesTest {
    private static JsonObject json(String s) { return JsonParser.parseString(s).getAsJsonObject(); }

    @Test
    void aWeightIsThePacksTimesTheScale() {
        assertEquals(8, BiomeValues.scaled(8, 1, 1));
        assertEquals(800, BiomeValues.scaled(8, 100, 1)); // a world made before D-060 may count in hundredths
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
        var d = new BiomeValues.Design(BiomeValues.Shares.NONE, Map.of("", 2.0, "cells", 4.0, "cells_land", 8.0));
        assertEquals(8.0, d.patch("cells_land"));
        assertEquals(4.0, d.patch("cells_void"));
        assertEquals(4.0, d.patch("cells"));
        assertEquals(2.0, d.patch("regions"));
        assertEquals(1.0, BiomeValues.Design.NONE.patch("regions"));
    }

    @Test
    void sharesAreReadAsWritten() {
        List<String> said = new ArrayList<>();
        var s = BiomeValues.Shares.read(json("{\"mods\": {\"terralith\": 0.3}, \"biome\": {\"minecraft:desert\": 0, \"#minecraft:is_jungle\": 0.5}, \"only\": [\"minecraft\", \"biomesoplenty\"], \"share_cell\": 2048}"), "here", said);
        assertEquals(Map.of("terralith", 0.3), s.mods());
        assertEquals(Map.of("minecraft:desert", 0.0, "#minecraft:is_jungle", 0.5), s.biomes());
        assertEquals(List.of("minecraft", "biomesoplenty"), s.only());
        assertEquals(2048, s.cell());
        assertTrue(said.isEmpty(), said.toString());
        assertFalse(s.isEmpty());
    }

    @Test
    void whatIsNotAShareIsLeftOutOrBroughtBackAndSaid() {
        List<String> said = new ArrayList<>();
        var s = BiomeValues.Shares.read(json("{\"mods\": {\"a\": 3, \"b\": -1, \"c\": \"much\", \"d\": 0.5}, \"share_cell\": 8}"), "here", said);
        assertEquals(Map.of("a", 1.0, "d", 0.5), s.mods()); // above 1: a biome can't be made commoner; below 0 and not a number: left out
        assertEquals(BiomeValues.CELL_MIN, s.cell());
        assertEquals(4, said.size(), said.toString());
    }

    @Test
    void noSharesIsTheSameAsNothingWritten() {
        List<String> said = new ArrayList<>();
        assertSame(BiomeValues.Shares.NONE, BiomeValues.Shares.read(json("{}"), "here", said));
        assertSame(BiomeValues.Shares.NONE, BiomeValues.Shares.read(json("{\"patch_size\": 2, \"share_cell\": 512}"), "here", said)); // a cell width alone sets no share
        assertSame(BiomeValues.Shares.NONE, BiomeValues.Shares.read(null, "here", said));
        assertEquals(0, BiomeValues.Shares.NONE.json().size());
    }

    @Test
    void sharesComeBackFromTheRecordAsTheyWent() {
        List<String> said = new ArrayList<>();
        var s = BiomeValues.Shares.read(json("{\"mods\": {\"terralith\": 0.3}, \"biome\": {\"a:b\": 0}, \"only\": [\"x\"], \"share_cell\": 512}"), "here", said);
        assertEquals(s, BiomeValues.Shares.read(s.json(), "the record", said)); // the record writes "cell", the settings "share_cell"
    }

    @Test
    void theDesignIsReadFromTheSettings() {
        String said = BiomeValues.load(json(
                "{\"biomes\": {\"minecraft:overworld\": {\"patch_size\": 2, \"mods\": {\"a\": 0.5}}, \"minecraft:the_nether\": {\"patch_size\": {\"cells\": 0.5}, \"biome\": {\"a:b\": 0.3, \"a:c\": -1}, \"only\": [\"a\"]}}}"));
        assertTrue(said.startsWith("5 biome value(s) for 2 dimension(s)"), said); // a share below 0 isn't one
        assertEquals("no biome values", BiomeValues.load(json("{}")));
    }
}
