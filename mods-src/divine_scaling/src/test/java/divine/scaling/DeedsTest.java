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

    @Test
    void timesAreInTicksAndPlusIsInSeconds() {
        assertEquals(280, Deeds.lasting(140, new Change(false, 2)));      // a cave spider's seven seconds
        assertEquals(70, Deeds.lasting(140, new Change(false, 0.5)));
        assertEquals(200, Deeds.lasting(140, new Change(true, 3)));       // three seconds more
        assertEquals(80, Deeds.lasting(140, new Change(true, -3)));
        assertEquals(1, Deeds.lasting(1, new Change(false, 0.1)), "what lasts still lasts a tick");
        assertEquals(Integer.MAX_VALUE, Deeds.lasting(Integer.MAX_VALUE - 5, new Change(false, 3)));
    }

    @Test
    void whatIsTakenAwayIsGoneAndWhatNeverEndsNeverEnds() {
        assertEquals(0, Deeds.lasting(140, new Change(false, 0)));
        assertEquals(0, Deeds.lasting(40, new Change(true, -3)), "less than nothing is nothing");
        assertEquals(-1, Deeds.lasting(-1, new Change(false, 0.5)), "without an end, as the game writes it");
        assertEquals(-1, Deeds.lasting(-1, new Change(true, -3)));
        assertEquals(0, Deeds.lasting(-1, new Change(false, 0)), "none at all is none at all");
        assertEquals(0, Deeds.lasting(0, new Change(true, 5)), "what lasts no time isn't given any");
    }

    @Test
    void burningIsInWholeSeconds() {
        assertEquals(10, Deeds.burning(5, new Change(false, 2)));
        assertEquals(3, Deeds.burning(5, new Change(false, 0.5)));        // 2.5
        assertEquals(1, Deeds.burning(1, new Change(false, 0.1)));
        assertEquals(8, Deeds.burning(5, new Change(true, 3)));
        assertEquals(0, Deeds.burning(5, new Change(false, 0)));
        assertEquals(0, Deeds.burning(0, new Change(true, 3)));
    }
}
