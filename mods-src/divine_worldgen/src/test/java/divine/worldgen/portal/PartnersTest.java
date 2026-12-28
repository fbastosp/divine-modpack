package divine.worldgen.portal;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Which portal leads to which. */
class PartnersTest {
    private static final String WORLD = "minecraft:overworld", COPY = "divine_worldgen:copy";

    private static Partners.End end(String dim, int x, int y, int z) { return new Partners.End(dim, new BlockPos(x, y, z)); }

    private final Partners.End a = end(WORLD, 0, 70, 0), b = end(COPY, 500, 80, 40), c = end(COPY, 900, 66, 0), a2 = end(WORLD, -3, 70, 1);

    @Test void eachLeadsToTheOther() {
        Partners p = new Partners();
        assertNull(p.of(a));
        p.join(a, b);
        assertEquals(b, p.of(a));
        assertEquals(a, p.of(b));
    }

    @Test void aNewPartnerLetsTheOldOneGo() {
        Partners p = new Partners();
        p.join(a, b);
        p.join(a, c);
        assertEquals(c, p.of(a));
        assertEquals(a, p.of(c));
        assertNull(p.of(b));
    }

    @Test void onlyTheOneThatNoLongerStandsIsReplaced() {
        Partners p = new Partners();
        p.join(a, b);
        assertEquals(a, p.inPlaceOf(a2, COPY, 16, e -> false));
        assertNull(p.inPlaceOf(a2, COPY, 16, e -> true));                       // it stands: two portals side by side
        assertNull(p.inPlaceOf(end(WORLD, 40, 70, 0), COPY, 16, e -> false));   // too far
        assertNull(p.inPlaceOf(a2, "divine_worldgen:other", 16, e -> false));   // another copy's
        p.join(a2, p.of(a));
        assertEquals(b, p.of(a2));
        assertEquals(a2, p.of(b));
        assertNull(p.of(a));
    }
}
