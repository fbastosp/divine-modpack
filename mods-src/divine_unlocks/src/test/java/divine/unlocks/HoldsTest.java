package divine.unlocks;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Every way something can be had, from what is always needed and what is a choice (Holds.Builder.ways), as pure logic (D-054). */
class HoldsTest {
    private static Holds.Builder needs(String... always) {
        Holds.Builder b = new Holds.Builder(null);
        b.all.addAll(List.of(always));
        return b;
    }

    @SafeVarargs
    private static List<Set<String>> anyOf(Set<String>... options) { return new ArrayList<>(List.of(options)); }

    @Test
    void withoutAChoiceThereIsOneWay() {
        assertEquals(List.of(Set.of()), needs().ways(), "asks for nothing: one way, that waits for nothing");
        assertEquals(List.of(Set.of("a", "b")), needs("a", "b").ways());
    }

    @Test
    void aChoiceMakesAWayOfEachOption() {
        Holds.Builder b = needs("a");
        b.choice(anyOf(Set.of("fire"), Set.of("ice")));
        assertEquals(Set.of(Set.of("a", "fire"), Set.of("a", "ice")), Set.copyOf(b.ways()));
        b.choice(anyOf(Set.of("sword"), Set.of("bow")));
        assertEquals(4, b.ways().size(), "two choices: every pair");
    }

    @Test
    void anOptionThatWaitsForNothingFreesTheChoice() {
        Holds.Builder b = needs("a");
        b.choice(anyOf(Set.of("fire"), Set.of()));
        assertEquals(List.of(Set.of("a")), b.ways());
    }

    /** A mod's object that fails when it is looked into: what was found stands, and the failure is kept for the log (C-33). */
    @Test
    void whatCannotBeLookedIntoIsSaid() {
        Holds.Builder b = needs("a");
        Holds.search(new Object() {
            final java.util.Collection<String> breaks = new java.util.AbstractList<>() {
                @Override public String get(int i) { throw new IllegalStateException("not here"); }
                @Override public int size() { throw new IllegalStateException("not here"); }
            };
        }, b, null, null);
        assertEquals("not here", b.unread == null ? null : b.unread.getMessage());
        assertEquals(List.of(Set.of("a")), b.ways());
        assertEquals(null, needs("a").unread);
    }

    /** Two hundred blocks of one mod are one way, not two hundred. */
    @Test
    void manyThingsOfOneStageAreOneWay() {
        Holds.Builder b = needs();
        List<Set<String>> blocks = new ArrayList<>();
        for (int i = 0; i < 200; i++) blocks.add(Set.of("mod"));
        b.choice(blocks);
        b.choice(new ArrayList<>(blocks));
        assertEquals(List.of(Set.of("mod")), b.ways());
    }

    /** Ten choices of three stages each would be 59,049 ways: it waits for all it names instead, late rather than early. */
    @Test
    void tooManyWaysWaitForEverything() {
        Holds.Builder b = needs("a");
        for (int i = 0; i < 10; i++) b.choice(anyOf(Set.of("x" + i), Set.of("y" + i), Set.of("z" + i)));
        assertEquals(1, b.ways().size());
        assertEquals(31, b.ways().get(0).size());
    }
}
