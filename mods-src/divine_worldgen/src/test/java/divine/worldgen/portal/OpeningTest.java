package divine.worldgen.portal;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Which openings a portal fills: every one the nether portal does, and any other closed shape, on drawn frames (# frame, . empty, p portal, x something else; blank: nothing of the frame). */
class OpeningTest {
    /** The shape found from a place counted from the drawing's lower left corner. */
    private static Opening.Shape find(int x, int up, String... rowsFromTheTop) {
        return Opening.find((a, u) -> {
            int column = x + a, row = rowsFromTheTop.length - 1 - (up + u);
            char c = row < 0 || row >= rowsFromTheTop.length || column < 0 || column >= rowsFromTheTop[row].length() ? ' ' : rowsFromTheTop[row].charAt(column);
            return c == '#' ? Opening.Cell.FRAME : c == '.' ? Opening.Cell.EMPTY : c == 'p' ? Opening.Cell.PORTAL : c == ' ' ? Opening.Cell.EMPTY : Opening.Cell.OTHER;
        });
    }

    /** A closed frame around an opening this wide and high. */
    private static String[] frame(int width, int height, char inside) {
        String[] rows = new String[height + 2];
        for (int i = 0; i < rows.length; i++) rows[i] = i == 0 || i == rows.length - 1 ? "#".repeat(width + 2) : "#" + String.valueOf(inside).repeat(width) + "#";
        return rows;
    }

    @Test void everySizeVanillaAllowsFromEveryPlaceInIt() {
        for (int w = 2; w <= 21; w++) for (int h = 3; h <= 21; h++) {
            String[] rows = frame(w, h, '.');
            for (int x = 1; x <= w; x += Math.max(1, w - 1)) for (int up = 1; up <= h; up += Math.max(1, h - 1)) {
                Opening.Shape s = find(x, up, rows);
                assertEquals(Opening.Shape.rectangle(1 - x, 1 - up, w, h, 0), s, w + "x" + h + " from " + x + ", " + up);
            }
        }
    }

    @Test void tooSmallOrTooLargeIsNone() {
        assertNull(find(1, 1, frame(1, 1, '.')), "no room for a person");
        assertNull(find(1, 1, frame(5, 1, '.')), "nor here, however wide");
        assertNull(find(1, 1, frame(22, 3, '.')));
        assertNull(find(22, 1, frame(22, 3, '.')));
        assertNull(find(1, 1, frame(2, 22, '.')));
        assertNull(find(1, 22, frame(2, 22, '.')));
    }

    @Test void theCornersAreNotNeeded() {
        assertEquals(Opening.Shape.rectangle(0, 0, 2, 3, 0), find(1, 1, " ## ", "#..#", "#..#", "#..#", " ## "));
    }

    @Test void aHoleInTheFrameIsNone() {
        assertNull(find(1, 1, "####", "#..#", "#...", "#..#", "####"));
        assertNull(find(1, 1, "#.##", "#..#", "#..#", "#..#", "####"));
        assertNull(find(1, 1, "####", "#..#", "#..#", "#..#", "#.##"));
        assertNull(find(2, 1, "####", "#..#", "#..#", "#..#", "#.##"));
    }

    /** Land that isn't there reads as air: an opening is only ever found when all of it was read (OtherSide asks for more land until then). */
    @Test void aPortalCutOffByMissingLandIsNone() {
        String[] whole = frame(21, 5, 'p');
        for (int there = 2; there < 23; there++) {
            String[] cut = new String[whole.length];
            for (int i = 0; i < cut.length; i++) cut[i] = whole[i].substring(0, there);
            assertNull(find(1, 1, cut), there + " columns there");
        }
        assertEquals((1 << 21) - 1, find(1, 1, whole).rows().get(0));
    }

    @Test void anyClosedShape() {
        assertEquals(Opening.Shape.rectangle(0, 0, 1, 2, 0), find(1, 1, frame(1, 2, '.')), "a door for one");
        String[] ring = { "  ###  ", " #...# ", "#.....#", "#.....#", "#.....#", " #...# ", "  ###  " };
        for (int[] from : new int[][] { { 3, 1 }, { 1, 3 }, { 5, 5 - 1 }, { 3, 5 } })
            assertEquals(List.of(0b01110, 0b11111, 0b11111, 0b11111, 0b01110), find(from[0], from[1], ring).rows(), "the same from everywhere");
        assertEquals(List.of(0b11111, 0b00001, 0b00001), find(5, 1, "###", "#.#", "#.#####", "#.....#", "#######").rows(), "an L");
        assertNull(find(3, 1, "  ###  ", " #...# ", "#.....#", "#......", "#.....#", " #...# ", "  ###  "), "open at one place");
        assertNull(find(3, 3, "  ###  ", " #...# ", "#.....#", "#..x..#", "#.....#", " #...# ", "  ###  "), "something in it");
        assertNotNull(find(1, 1, "#####", "#...#", "#.#.#", "#...#", "#####"), "a block of the frame inside is an edge like the others");
    }

    @Test void whoComesOutStandsOnTheFrame() {
        assertEquals(new Opening.Part(0, 0, 21, 21), Opening.standing(Opening.Shape.rectangle(0, 0, 21, 21, 0).rows()), "all of a rectangle, as in vanilla");
        assertEquals(new Opening.Part(1, 0, 3, 5), Opening.standing(List.of(0b01110, 0b11111, 0b11111, 0b11111, 0b01110)), "a ring: its middle");
        assertEquals(new Opening.Part(0, 0, 1, 3), Opening.standing(List.of(0b11111, 0b00001, 0b00001)), "an L: where it is high enough");
        assertEquals(new Opening.Part(2, 0, 1, 3), Opening.standing(List.of(0b00100, 0b11111, 0b11111)), "a hole in the floor is stood in");
    }

    @Test void somethingInsideIsNone() {
        assertNull(find(1, 1, "####", "#..#", "#.x#", "#..#", "####"));
        assertNull(find(2, 2, "####", "#..#", "#.x#", "#..#", "####"));
    }

    @Test void litBlocksAreCounted() {
        assertEquals(6, find(1, 1, frame(2, 3, 'p')).lit());
        assertEquals(5, find(1, 1, "####", "#p.#", "#pp#", "#pp#", "####").lit());
    }
}
