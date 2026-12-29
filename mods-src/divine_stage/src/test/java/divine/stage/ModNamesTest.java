package divine.stage;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What else a mod's things are called (ModNames), and that a rule on the mod reaches them (StageConfig.otherNames), as pure
 * logic (D-054). The mods are the old instance's: Ultris and Towns and Towers carry names of their own, the others show
 * what must not be taken for one.
 */
class ModNamesTest {
    private static ModNames.Brings file(String mod, String... names) { return new ModNames.Brings(Set.of(mod), Set.of(names)); }

    private static final Map<String, Set<String>> OLD_PACK = ModNames.work(List.of(
            file("minecraft", "minecraft"),
            file("quark", "quark", "minecraft"),
            file("ultris_mr", "1_splatus"),
            file("t_and_t", "kaisyn", "towns_and_towers", "minecraft"),
            file("betternether", "betternether", "techreborn"),
            file("biomeswevegone", "biomeswevegone", "repurposed_structures"),
            file("waystones", "waystones", "repurposed_structures")));

    @AfterEach
    void nothingInForce() {
        Content.setRules(List.of());
        Content.setOpen(Set.of());
    }

    @Test
    void aDatapackOfferedAsAModKeepsItsOwnName() {
        assertEquals(Set.of("1_splatus"), OLD_PACK.get("ultris_mr"));
        assertEquals(Set.of("kaisyn", "towns_and_towers"), OLD_PACK.get("t_and_t"), "a mod can have more than one");
    }

    @Test
    void anInstalledModsNameIsNeverAnothers() {
        assertFalse(OLD_PACK.containsKey("quark"), "what Quark brings under minecraft: is Minecraft's");
        assertEquals(Set.of("quark"), ModNames.work(List.of(file("addon", "addon", "quark"))).get("addon"), "without Quark installed, only the add-on has things of that name");
        assertTrue(ModNames.work(List.of(file("addon", "addon", "quark"), file("quark", "quark"))).isEmpty(), "with Quark they are Quark's");
    }

    @Test
    void aNameTwoModsBringBelongsToNeither() {
        assertFalse(OLD_PACK.containsKey("biomeswevegone"));
        assertFalse(OLD_PACK.containsKey("waystones"));
        assertEquals(Set.of("techreborn"), OLD_PACK.get("betternether"), "one only it brings is its own: recipes for a mod that isn't there");
    }

    /** As the config is read: the design's rules, then what the mods' other names add. */
    private static void design(String... stageAndText) {
        List<Content.Rule> rules = new ArrayList<>();
        for (int i = 0; i < stageAndText.length; i += 2) rules.add(Content.Rule.parse(stageAndText[i], stageAndText[i + 1]));
        rules.addAll(StageConfig.otherNames(rules, mod -> OLD_PACK.getOrDefault(mod, Set.of())));
        Content.setRules(rules);
    }

    private static boolean locked(String id) { return Content.locked(ResourceLocation.tryParse(id)); }

    @Test
    void lockingTheModLocksEverythingItBrings() {
        design("bosses", "ultris_mr", "towns", "t_and_t");
        assertTrue(locked("1_splatus:ultris/root"));
        assertTrue(locked("towns_and_towers:village_swamp"));
        assertTrue(locked("kaisyn:village_common"));
        assertFalse(locked("quark:crab"));
        Content.setOpen(Set.of("bosses"));
        assertFalse(locked("1_splatus:ultris/root"), "open with its mod's stage");
        assertTrue(locked("kaisyn:village_common"), "the other mod's stage is still closed");
    }

    @Test
    void whatTheDesignSaysOfThatVeryNameWins() {
        design("bosses", "ultris_mr", "later", "1_splatus", "bosses", "1_splatus:ultris/root");
        Content.setOpen(Set.of("bosses"));
        assertTrue(locked("1_splatus:ultris/giant"), "the design places the name itself in a later stage");
        assertFalse(locked("1_splatus:ultris/root"), "one id is more precise than any name");
        design("bosses", "ultris_mr", null, "1_splatus");
        Content.setOpen(Set.of());
        assertFalse(locked("1_splatus:ultris/giant"), "\"always\" on the name keeps it open");
    }

    @Test
    void onlyARuleOnAWholeModDoesThis() {
        design("bosses", "ultris_mr:something", "bosses", "ultris*:x");
        assertFalse(locked("1_splatus:ultris/root"));
    }
}
