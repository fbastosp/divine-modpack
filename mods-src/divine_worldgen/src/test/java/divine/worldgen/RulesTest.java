package divine.worldgen;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What an entry of a dimension's list, a rate or a search's reach names (Rules.Matcher), as pure logic (D-054). */
class RulesTest {
    private static boolean names(Rules.Matcher m, String id) { return m.matches(ResourceLocation.tryParse(id), List::of); }

    @Test
    void aWholeModNamesWhatCarriesItsId() {
        Rules.Matcher quark = Rules.Matcher.parse("quark");
        assertTrue(names(quark, "quark:crab"));
        assertFalse(names(quark, "minecraft:quark"));
        assertEquals(1, quark.rank());
    }

    @Test
    void aDatapackOfferedAsAModIsNamedByItsModToo() {
        Rules.Matcher ultris = Rules.Matcher.mod("ultris_mr", Set.of("1_splatus"));
        assertTrue(names(ultris, "1_splatus:sanctum"), "its things carry the datapack's own name");
        assertTrue(names(ultris, "ultris_mr:anything"));
        assertFalse(names(ultris, "minecraft:village_plains"));
        assertEquals(1, ultris.rank(), "still a rule on a whole mod: anything more precise wins");
    }
}
