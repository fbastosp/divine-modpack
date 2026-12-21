package divine.patches.fixes.minecraft;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A map's middle (minecraft_map_picture_off_thread, D-083): a picture worked out ahead for a target must be the one
 * the game then asks for when it makes the map, so the middle worked out here has to be the game's own
 * (MapItemSavedData.createFresh: floor((x + 64) / size) * size + size / 2 - 64, with size = 128 * 2^scale). Written
 * out again here with the game's own arithmetic (a division of doubles, floored), for targets on both sides of zero
 * and at the edges of a map's square, at every scale a map can have.
 */
class MapPicturesTest {
    private static int theGames(int target, int scale) {
        int size = 128 * (1 << scale);
        return (int) Math.floor((target + 64.0D) / (double) size) * size + size / 2 - 64;
    }

    @Test
    void aMapsMiddleIsTheGamesOwn() {
        for (int scale = 0; scale <= 4; scale++) {
            for (int target = -70_000; target <= 70_000; target += 37) {
                assertEquals(theGames(target, scale), MapPictures.middle(target, scale), "target " + target + " at scale " + scale);
            }
        }
    }

    @Test
    void theEdgesOfAMapsSquare() {
        // scale 0: squares of 128 blocks, laid out from -64: a target at -64 to 63 has its middle at 0
        assertEquals(0, MapPictures.middle(-64, 0));
        assertEquals(0, MapPictures.middle(63, 0));
        assertEquals(128, MapPictures.middle(64, 0));
        assertEquals(-128, MapPictures.middle(-65, 0));
        // scale 1 (a treasure map's zoom 1): squares of 256 blocks
        assertEquals(64, MapPictures.middle(0, 1));
        assertEquals(64, MapPictures.middle(191, 1));
        assertEquals(320, MapPictures.middle(192, 1));
        assertEquals(-192, MapPictures.middle(-65, 1));
    }
}
