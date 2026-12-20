package divine.worldgen;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a structure search leaves out (D-081): only what can't exist in the dimension right now. */
class SearchesTest {
    @Test
    void aLockedStructureIsLeftOut() {
        assertTrue(Searches.cantExist(true, false, false, false));
    }

    @Test
    void aStructureAtZeroIsLeftOutOnlyWhileNoneWasEverPlaced() {
        assertTrue(Searches.cantExist(false, true, true, false), "at 0, none ever placed: it can't stand anywhere");
        assertFalse(Searches.cantExist(false, true, false, false), "at 0 now, some placed under an earlier stage: those are searched");
    }

    @Test
    void aStructureAboveZeroIsSearchedEvenIfNoneWasPlacedYet() {
        assertFalse(Searches.cantExist(false, false, true, false), "a stage just brought it in: the search must find it in new land");
    }

    @Test
    void aStructureAModSwitchesOffHereIsLeftOut() {
        assertTrue(Searches.cantExist(false, false, false, true));
    }

    @Test
    void anIncompleteRecordNeverSaysNonePlaced() {
        assertFalse(Searches.nonePlaced(false, Set.of(), "minecraft:mansion"), "a world from before the record: it may hold some");
        assertTrue(Searches.nonePlaced(true, Set.of("minecraft:igloo"), "minecraft:mansion"));
        assertFalse(Searches.nonePlaced(true, Set.of("minecraft:mansion"), "minecraft:mansion"));
    }
}
