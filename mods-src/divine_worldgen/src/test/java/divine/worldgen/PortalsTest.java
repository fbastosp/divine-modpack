package divine.worldgen;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The copies' portal settings compared between a server and a joining client (C-13), as pure logic (D-054). */
class PortalsTest {
    @Test
    void theSameSettingsSayNothing() {
        assertNull(Portals.difference(List.of(), List.of()));
        assertNull(Portals.difference(List.of("plain minecraft:stone minecraft:flint #C8A064"), List.of("plain minecraft:stone minecraft:flint #C8A064")));
    }

    @Test
    void aDifferenceNamesWhatEachSideHasAlone() {
        String said = Portals.difference(List.of("plain minecraft:stone minecraft:flint #C8A064", "same a b #000000"),
                List.of("plain minecraft:dirt minecraft:flint #C8A064", "same a b #000000"));
        assertTrue(said.contains("here only: [plain minecraft:stone minecraft:flint #C8A064]"), said);
        assertTrue(said.contains("on the server only: [plain minecraft:dirt minecraft:flint #C8A064]"), said);
        assertTrue(Portals.difference(List.of(), List.of("plain a b #000000")).contains("here only: []"));
    }
}
