package divine.stage;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What belongs to a stage (Content), as pure logic (D-054): how a rule is read, what it names, which rule wins, and
 * what counts as locked as stages open. Nothing here needs a running game: ids are plain names, and no item or tag
 * registry is asked (rules by #tag are judged through the "is it in this tag" question the caller passes).
 */
class ContentTest {
    /** a thing that has no tags (a recipe id, a potion) */
    private static final java.util.function.Predicate<String> NO_TAGS = null;

    private static ResourceLocation id(String s) { return ResourceLocation.tryParse(s); }

    private static List<Content.Rule> rules(String... stageAndText) {
        Content.Rule[] out = new Content.Rule[stageAndText.length / 2];
        for (int i = 0; i < out.length; i++) out[i] = Content.Rule.parse(stageAndText[2 * i], stageAndText[2 * i + 1]);
        return List.of(out);
    }

    @BeforeEach
    void nothingInForce() {
        Content.setRules(List.of());
        Content.setOpen(Set.of());
    }

    @Test
    void aRuleIsReadByItsShape() {
        assertEquals(1, Content.Rule.parse("s", "alexsmobs").weight(), "a whole mod");
        assertEquals(2, Content.Rule.parse("s", "#minecraft:beds").weight(), "a tag");
        assertEquals(3, Content.Rule.parse("s", "minecraft:golden_*").weight(), "a pattern");
        assertEquals(4, Content.Rule.parse("s", "minecraft:diamond_sword").weight(), "one id");
        assertEquals("minecraft:beds", Content.Rule.parse("s", " #minecraft:beds ").tag(), "spaces around a rule don't count");
    }

    @Test
    void aRuleNamesWhatItSays() {
        assertTrue(Content.Rule.parse("s", "alexsmobs").matches(id("alexsmobs:banana"), null));
        assertFalse(Content.Rule.parse("s", "alexsmobs").matches(id("minecraft:alexsmobs"), null), "a mod rule goes by the namespace only");
        assertTrue(Content.Rule.parse("s", "minecraft:diamond_sword").matches(id("minecraft:diamond_sword"), null));
        assertFalse(Content.Rule.parse("s", "minecraft:diamond_sword").matches(id("minecraft:diamond_swords"), null));
        Content.Rule golden = Content.Rule.parse("s", "minecraft:golden_*");
        assertTrue(golden.matches(id("minecraft:golden_apple"), null));
        assertFalse(golden.matches(id("minecraft:gold_ingot"), null));
        assertFalse(golden.matches(id("other:golden_apple"), null));
        // only the star is a wildcard: a dot in a pattern is a dot
        assertFalse(Content.Rule.parse("s", "mod:a.b*").matches(id("mod:axb"), null));
        assertTrue(Content.Rule.parse("s", "mod:a.b*").matches(id("mod:a.bc"), null));
        Content.Rule beds = Content.Rule.parse("s", "#minecraft:beds");
        assertTrue(beds.matches(id("minecraft:red_bed"), "minecraft:beds"::equals));
        assertFalse(beds.matches(id("minecraft:red_bed"), "minecraft:planks"::equals));
        assertFalse(beds.matches(id("minecraft:red_bed"), null), "a thing without tags is in no tag");
    }

    @Test
    void theMostSpecificRuleWins() {
        Content.setRules(rules("late", "mod", "early", "mod:sword_*", null, "mod:sword_of_all", "mid", "#forge:swords"));
        assertEquals("late", Content.stageOf(id("mod:shield"), NO_TAGS), "only the mod's rule names it");
        assertEquals("early", Content.stageOf(id("mod:sword_iron"), "forge:swords"::equals), "a pattern over a tag and the mod");
        assertEquals("mid", Content.stageOf(id("mod:blade"), "forge:swords"::equals), "a tag over the mod");
        assertNull(Content.stageOf(id("mod:sword_of_all"), "forge:swords"::equals), "an id under 'always' over everything: never locked");
        assertNull(Content.stageOf(id("minecraft:stone"), NO_TAGS), "what no rule names is always there");
    }

    @Test
    void lockedUntilItsStageOpens() {
        Content.setRules(rules("first", "mod", "second", "mod:late_thing", null, "mod:free_thing"));
        assertTrue(Content.anyLocked());
        assertTrue(Content.locked(id("mod:thing")));
        assertTrue(Content.locked(id("mod:late_thing")));
        assertFalse(Content.locked(id("mod:free_thing")));
        assertFalse(Content.locked(id("minecraft:stone")));
        assertTrue(Content.modLocked("mod"));
        assertFalse(Content.modLocked("minecraft"));

        Content.setOpen(Set.of("first"));
        assertFalse(Content.locked(id("mod:thing")));
        assertTrue(Content.locked(id("mod:late_thing")), "its own stage is still closed");
        assertFalse(Content.modLocked("mod"));
        assertTrue(Content.anyLocked());
        assertEquals("first", Content.openSignature());

        Content.setOpen(Set.of("second", "first"));
        assertFalse(Content.locked(id("mod:late_thing")));
        assertFalse(Content.anyLocked());
        assertEquals("first,second", Content.openSignature(), "sorted, whatever order they opened in");

        Content.setOpen(Set.of());
        assertTrue(Content.locked(id("mod:thing")), "a stage locked again locks what belongs to it");
    }

    @Test
    void withNoRulesNothingIsLocked() {
        assertFalse(Content.anyLocked());
        assertFalse(Content.hasRules());
        assertFalse(Content.locked(id("mod:thing")));
    }

    /** E-03: what was worked out is kept until the rules really change; the same rules again must not forget it. */
    @Test
    void theSameRulesAgainForgetNothing() {
        Content.setRules(rules("first", "mod", "first", "minecraft:golden_*"));
        int epoch = Content.epoch(), signature = Content.rulesSignature();
        Content.setRules(rules("first", "mod", "first", "minecraft:golden_*"));
        assertEquals(epoch, Content.epoch(), "the same rules again: nothing to work out again");
        Content.setOpen(Set.of("first"));
        assertEquals(epoch, Content.epoch(), "a stage opening doesn't change which stage a thing belongs to");
        Content.setRules(rules("first", "mod"));
        assertNotEquals(epoch, Content.epoch(), "other rules: worked out again");
        assertNotEquals(signature, Content.rulesSignature());
    }

    @Test
    void aStageNameIsLowerCaseLettersDigitsAndUnderscores() {
        assertTrue(Stages.validName("first_blood2"));
        assertFalse(Stages.validName("First"));
        assertFalse(Stages.validName("two words"));
        assertFalse(Stages.validName(""));
        assertFalse(Stages.validName(null));
        assertFalse(Stages.validName("a".repeat(65)));
    }
}
