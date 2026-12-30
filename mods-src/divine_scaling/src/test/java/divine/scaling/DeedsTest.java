package divine.scaling;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What a hit's amount becomes with its dealer's number. Who dealt it needs the game: tools\strength-test.ps1. */
class DeedsTest {
    @Test
    void aHitIsMultipliedOrAddedToAndNeverBelowNothing() {
        assertEquals(12, Deeds.changed(8, new Change(false, 1.5)));
        assertEquals(12, Deeds.changed(8, new Change(true, 4)));
        assertEquals(0, Deeds.changed(8, new Change(true, -10)));
        assertEquals(0, Deeds.changed(8, new Change(false, 0)));
    }

    /** Certain death is written as the largest number there is: twice that is still a number (the game's sums break on "infinite"). */
    @Test
    void certainDeathStaysANumber() {
        assertEquals(Float.MAX_VALUE, Deeds.changed(Float.MAX_VALUE, new Change(false, 2)));
        assertEquals(Float.MAX_VALUE, Deeds.changed(3e38F, new Change(false, 5)));
        assertEquals(Float.POSITIVE_INFINITY, Deeds.changed(Float.POSITIVE_INFINITY, new Change(false, 0.5)), "a mod's own infinite hit is left as it is");
    }

    /** Some mods hurt by nothing to make a creature flinch: adding would turn that into a hit. */
    @Test
    void aHitOfNothingStaysNothing() { assertEquals(0, Deeds.changed(0, new Change(true, 4))); }
}
