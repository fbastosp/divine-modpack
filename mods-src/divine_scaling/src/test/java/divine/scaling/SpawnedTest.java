package divine.scaling;

import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What a mob's current health becomes with its new maximum, and what its stat would be without the game's limit. */
class SpawnedTest {
    @Test
    void aFullMobStaysFull() {
        assertEquals(40, Spawned.healthAfter(20, 20, 40, false));
        assertEquals(10, Spawned.healthAfter(20, 20, 10, false));
        assertEquals(10, Spawned.healthAfter(25, 20, 10, false), "above its maximum counts as full");
    }

    @Test
    void aWoundedMobKeepsItsShare() {
        assertEquals(10, Spawned.healthAfter(5, 20, 40, false));
        assertEquals(2.5F, Spawned.healthAfter(5, 20, 10, false));
    }

    /** The Wither is summoned with 100 of 300 and gains 220 while it charges: whatever its maximum, it must be full after it. */
    @Test
    void oneThatFillsUpAsItIsBornMissesTheSameAmount() {
        assertEquals(400, Spawned.healthAfter(100, 300, 600, true));
        assertEquals(50, Spawned.healthAfter(100, 300, 150, true), "with less health than it would miss: its share");
    }

    /** The game's own sum: what is added, then what is a share of the base, then what multiplies everything. */
    @Test
    void theSumWithoutTheLimit() {
        List<AttributeModifier> on = List.of(new AttributeModifier("a", 10, Operation.ADDITION), new AttributeModifier("b", 0.5, Operation.MULTIPLY_BASE),
                new AttributeModifier("c", 1, Operation.MULTIPLY_TOTAL), new AttributeModifier("d", 0.5, Operation.MULTIPLY_TOTAL));
        assertEquals((100 + 10) * 1.5 * 2 * 1.5, Spawned.withoutLimit(100, on), 1e-9);
    }
}
