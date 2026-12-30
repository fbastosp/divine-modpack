package divine.scaling;

import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What an item's stats become (D-039, D-108): in the numbers its tooltip shows. */
class ItemNumbersTest {
    private static final UUID MAIN = UUID.randomUUID();

    private static AttributeModifier main(double amount) { return new AttributeModifier(MAIN, "Weapon modifier", amount, Operation.ADDITION); }
    private static AttributeModifier other(double amount, Operation op) { return new AttributeModifier(UUID.randomUUID(), "extra", amount, op); }
    private static Change times(double f) { return new Change(false, f); }
    private static Change plus(double n) { return new Change(true, n); }

    private static double[] amounts(List<AttributeModifier> l) { return l.stream().mapToDouble(AttributeModifier::getAmount).toArray(); }
    private static double first(Change c, double base, AttributeModifier... given) { return amounts(ItemNumbers.changed(List.of(given), c, base, MAIN))[0]; }

    /** A diamond sword holds +6 and shows 7: the player's own 1 counts. One and a half times what it shows is 10.5. */
    @Test
    void aWeaponsDamageIsWhatItShows() {
        assertEquals(10.5, 1 + first(times(1.5), 1, main(6)), 1e-9);
        assertEquals(9, 1 + first(plus(2), 1, main(6)), 1e-9);
        assertEquals(0, 1 + first(times(0), 1, main(6)), 1e-9);
    }

    /** A sword holds -2.4 and shows 1.6: twice -2.4 would be slower, not faster. */
    @Test
    void aFasterWeaponIsFaster() {
        assertEquals(1.92, 4 + first(times(1.2), 4, main(-2.4)), 1e-9);
        assertEquals(0.8, 4 + first(times(0.5), 4, main(-2.4)), 1e-9);
    }

    @Test
    void armourHasNothingBehindIt() {
        assertEquals(4, first(times(0.5), 0, other(8, Operation.ADDITION)), 1e-9);
        assertEquals(10, first(plus(2), 0, other(8, Operation.ADDITION)), 1e-9);
    }

    @Test
    void whatElseItGivesOfTheStatFollows() {
        assertEquals(List.of(9.5, 3.0, 0.3), java.util.Arrays.stream(amounts(ItemNumbers.changed(
                List.of(main(6), other(2, Operation.ADDITION), other(0.2, Operation.MULTIPLY_BASE)), times(1.5), 1, MAIN))).mapToObj(d -> Math.round(d * 1e6) / 1e6).toList());
        assertEquals(List.of(8.0, 2.0), java.util.Arrays.stream(amounts(ItemNumbers.changed(List.of(main(6), other(2, Operation.ADDITION)), plus(2), 1, MAIN))).boxed().toList(), "added once");
    }

    /** The game finds a stat's modifiers again by their id when the item is put away: everything but the amount stays. */
    @Test
    void onlyTheAmountChanges() {
        AttributeModifier was = main(6), is = ItemNumbers.changed(List.of(was), times(2), 1, MAIN).get(0);
        assertEquals(was.getId(), is.getId());
        assertEquals(was.getName(), is.getName());
        assertEquals(was.getOperation(), is.getOperation());
    }

    /** Twice nothing is nothing; something can be added to nothing, and the item then needs a modifier of its own for it. */
    @Test
    void anItemWithoutTheStat() {
        assertTrue(ItemNumbers.changed(List.of(), times(2), 0, MAIN).isEmpty());
        assertTrue(ItemNumbers.changed(List.of(), plus(3), 0, MAIN).isEmpty());
        List<AttributeModifier> share = List.of(other(0.1, Operation.MULTIPLY_TOTAL));
        assertSame(share.get(0), ItemNumbers.changed(share, plus(3), 0, MAIN).get(0), "a share isn't what is added to");
    }

    @Test
    void durability() {
        assertEquals(500, ItemNumbers.durability(250, times(2)));
        assertEquals(1, ItemNumbers.durability(250, times(0.001)), "one use at the least");
        assertEquals(1, ItemNumbers.durability(250, plus(-300)));
        assertEquals(350, ItemNumbers.durability(250, plus(100)));
        assertEquals(0, ItemNumbers.durability(0, plus(100)), "what doesn't wear out still doesn't");
        assertEquals(Integer.MAX_VALUE, ItemNumbers.durability(2_000_000_000, times(10)));
    }
}
