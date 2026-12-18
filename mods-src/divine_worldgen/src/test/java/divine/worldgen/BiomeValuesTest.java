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

/** Biome values (D-058, D-061 to D-063): what a design's wishes and patch sizes come to, as pure logic (D-054). */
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
        var d = new BiomeValues.Design(BiomeValues.Wishes.NONE, Map.of("", 2.0, "cells", 4.0, "cells_land", 8.0), BiomeValues.MEASURE_STEP, BiomeValues.MEASURE_HALF);
        assertEquals(8.0, d.patch("cells_land"));
        assertEquals(4.0, d.patch("cells_void"));
        assertEquals(4.0, d.patch("cells"));
        assertEquals(2.0, d.patch("regions"));
        assertEquals(1.0, BiomeValues.Design.NONE.patch("regions"));
    }

    @Test
    void wishesAreReadAsWritten() {
        List<String> said = new ArrayList<>();
        var w = BiomeValues.Wishes.read(json("{\"never\": [\"minecraft:dark_forest\"], \"times\": {\"terralith:lavender_valley\": 2, \"biomeswevegone\": 1.5},"
                + " \"land\": {\"foolish:aspen_forest\": 0.5}, \"only\": [\"biomeswevegone\", \"#minecraft:is_jungle\"], \"heirs\": {\"minecraft:dark_forest\": \"minecraft:forest\"}}"), "here", said);
        assertEquals(List.of("minecraft:dark_forest"), w.never());
        assertEquals(Map.of("terralith:lavender_valley", 2.0, "biomeswevegone", 1.5), w.times());
        assertEquals(Map.of("foolish:aspen_forest", 0.5), w.land());
        assertEquals(List.of("biomeswevegone", "#minecraft:is_jungle"), w.only());
        assertEquals(Map.of("minecraft:dark_forest", "minecraft:forest"), w.heirs());
        assertTrue(said.isEmpty(), said.toString());
        assertFalse(w.isEmpty());
    }

    /** Biome values are parked (D-066): off unless the settings say "biome_values": "on"; any other value is off, and said. */
    @Test
    void biomeValuesAreOffUnlessTheSettingsSayOn() {
        List<String> said = new ArrayList<>();
        assertFalse(BiomeValues.switchOn(json("{}"), said));
        assertFalse(BiomeValues.switchOn(json("{\"biome_values\": \"off\", \"biomes\": {\"minecraft:overworld\": {\"never\": [\"minecraft:dark_forest\"]}}}"), said));
        assertTrue(said.isEmpty(), said.toString());
        assertTrue(BiomeValues.switchOn(json("{\"biome_values\": \"on\"}"), said));
        assertFalse(BiomeValues.switchOn(json("{\"biome_values\": \"yes\"}"), said));
        assertFalse(BiomeValues.switchOn(json("{\"biome_values\": true}"), said));
        assertEquals(2, said.size(), said.toString());
    }

    @Test
    void whenTheServerStopsItsSwitchIsNotKept() {
        BiomeValues.load(json("{\"biome_values\": \"on\"}"));
        assertTrue(BiomeValues.isOn(null), "the switch as the settings last read say");
        BiomeValues.forget();
        assertFalse(BiomeValues.isOn(null), "after a server stops, biome values aren't on until the next server reads its own settings (C-08)");
    }

    /**
     * The wishes keep the design's order, which decides who goes first where wishes ask the same land: kept in a map whose
     * order Java draws afresh in every process (Map.copyOf), the owner's example decided its five commoner biomes in
     * another order at every start, and two worlds made the same way came out different (2026-12-15: cypress wetlands
     * took 13 entries in one and none in the other). Twenty names, so that a drawn order can't match by chance.
     */
    @Test
    void wishesKeepTheDesignsOrder() {
        List<String> names = new ArrayList<>();
        StringBuilder times = new StringBuilder(), land = new StringBuilder(), heirs = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            String n = "mod:biome_" + (char) ('t' - i % 7) + i;
            names.add(n);
            String sep = i == 0 ? "" : ", ";
            times.append(sep).append('"').append(n).append("\": ").append(1 + i);
            land.append(sep).append('"').append(n).append("\": 0.").append(1 + i);
            heirs.append(sep).append('"').append(n).append("\": \"mod:heir").append(i).append('"');
        }
        List<String> said = new ArrayList<>();
        var w = BiomeValues.Wishes.read(json("{\"times\": {" + times + "}, \"land\": {" + land + "}, \"heirs\": {" + heirs + "}}"), "here", said);
        assertTrue(said.isEmpty(), said.toString());
        assertEquals(names, new ArrayList<>(w.times().keySet()));
        assertEquals(names, new ArrayList<>(w.land().keySet()));
        assertEquals(names, new ArrayList<>(w.heirs().keySet()));
    }

    @Test
    void whatIsNotAWishIsLeftOutAndSaidAndSharesWordsAreRefused() {
        List<String> said = new ArrayList<>();
        var w = BiomeValues.Wishes.read(json("{\"times\": {\"a:b\": 0, \"a:c\": -1, \"a:d\": \"much\", \"a:e\": 3},"
                + " \"land\": {\"a:f\": 150, \"a\": 1, \"#a:g\": 1, \"a:h\": 2}, \"mods\": {\"x\": 0.3}, \"biome\": {\"x:y\": 0}, \"share_cell\": 512}"), "here", said);
        assertEquals(Map.of("a:e", 3.0), w.times()); // 0 is "never", below 0 and not a number: left out
        assertEquals(Map.of("a:h", 2.0), w.land()); // over 100%, a whole mod, a tag: left out (a share of the ground names one biome)
        assertEquals(9, said.size(), said.toString());
        assertTrue(said.stream().filter(s -> s.contains("deleted (D-062)")).count() == 3, said.toString());
    }

    @Test
    void noWishesIsTheSameAsNothingWritten() {
        List<String> said = new ArrayList<>();
        assertSame(BiomeValues.Wishes.NONE, BiomeValues.Wishes.read(json("{}"), "here", said));
        assertSame(BiomeValues.Wishes.NONE, BiomeValues.Wishes.read(json("{\"patch_size\": 2}"), "here", said));
        assertSame(BiomeValues.Wishes.NONE, BiomeValues.Wishes.read(null, "here", said));
        assertEquals(0, BiomeValues.Wishes.NONE.json().size());
    }

    @Test
    void wishesComeBackFromTheRecordAsTheyWent() {
        List<String> said = new ArrayList<>();
        var w = BiomeValues.Wishes.read(json("{\"never\": [\"a:b\"], \"times\": {\"a:c\": 2}, \"land\": {\"a:d\": 0.5}, \"only\": [\"a\"], \"heirs\": {\"a:b\": \"a:c\"}}"), "here", said);
        assertEquals(w, BiomeValues.Wishes.read(w.json(), "the record", said));
        assertTrue(said.isEmpty(), said.toString());
    }

    @Test
    void theDesignIsReadFromTheSettings() {
        String design = "\"biomes\": {\"minecraft:overworld\": {\"patch_size\": 2, \"never\": [\"a:b\"], \"times\": {\"a\": 0.5}}, \"minecraft:the_nether\": {\"patch_size\": {\"cells\": 0.5}, \"land\": {\"a:b\": 1, \"a:c\": -1}, \"only\": [\"a\"]}}";
        String said = BiomeValues.load(json("{\"biome_values\": \"on\", " + design + "}"));
        assertTrue(said.startsWith("6 biome value(s) for 2 dimension(s)"), said); // a share of the ground below 0 isn't one
        assertEquals("biome values on, none set", BiomeValues.load(json("{\"biome_values\": \"on\"}")));
        // without the switch the design is still read (the commands show it) but not used (D-066)
        said = BiomeValues.load(json("{" + design + "}"));
        assertTrue(said.startsWith("biome values off (6 value(s) in the settings, not used"), said);
        assertEquals("biome values off", BiomeValues.load(json("{}")));
        assertEquals(BiomeValues.MEASURE_STEP, BiomeValues.designFor("minecraft:overworld").measureStep());
        BiomeValues.load(json("{\"biomes\": {\"minecraft:overworld\": {\"measure\": {\"step\": 96, \"half\": 24000}}}}"));
        assertEquals(96, BiomeValues.designFor("minecraft:overworld").measureStep());
        assertEquals(24000, BiomeValues.designFor("minecraft:overworld").measureHalf());
    }
}
