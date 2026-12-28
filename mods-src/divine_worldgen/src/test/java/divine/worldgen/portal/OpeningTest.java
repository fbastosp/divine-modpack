package divine.worldgen.portal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Which openings a portal fills: vanilla's rules for the nether portal, on drawn frames (# frame, . empty, p portal, x something else; blank: nothing of the frame). */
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
                assertEquals(new Opening.Shape(1 - x, 1 - up, w, h, 0), s, w + "x" + h + " from " + x + ", " + up);
            }
        }
    }

    @Test void tooSmallOrTooLargeIsNone() {
        assertNull(find(1, 1, frame(1, 3, '.')));
        assertNull(find(1, 1, frame(2, 2, '.')));
        assertNull(find(1, 1, frame(22, 3, '.')));
        assertNull(find(22, 1, frame(22, 3, '.')));
        assertNull(find(1, 1, frame(2, 22, '.')));
        assertNull(find(1, 22, frame(2, 22, '.')));
    }

    @Test void theCornersAreNotNeeded() {
        assertEquals(new Opening.Shape(0, 0, 2, 3, 0), find(1, 1, " ## ", "#..#", "#..#", "#..#", " ## "));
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
        assertEquals(21, find(1, 1, whole).width());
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
