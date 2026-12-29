package divine.unlocks;

import divine.unlocks.AdvancementTree.Node;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static divine.unlocks.AdvancementTree.GOES_WITH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which advancements are there and what they hang from (step 8), as pure logic (D-054), on trees like those of real mods. */
class AdvancementTreeTest {
    /** mod -> the stage its rule names; a mod not in here is in no stage. */
    private static final Map<String, String> MODS = Map.of("dragons", "late", "copper", "late", "naga", "late", "sky", "late", "addon", "early");

    private static Node own(String id, Node above) { return new Node("minecraft:" + id, "minecraft", true, true, above); }

    /** Asks for nothing of its mod (being in the world, a vanilla item, the mod's own code). */
    private static Node plain(String mod, String id, Node above) { return new Node(mod + ":" + id, mod, false, true, above); }

    /** Asks for something of its mod that belongs to this stage, and shows its picture. */
    private static Node about(String mod, String id, Node above, String stage) {
        Node n = plain(mod, id, above);
        n.picture = Set.of(stage);
        n.goals = List.of(List.of(Set.of(stage)));
        n.byItself = true;
        return n;
    }

    private static void settle(Node first, String... open) {
        Set<String> o = Set.of(open);
        AdvancementTree.settle(first, o::contains, mod -> !MODS.containsKey(mod) || o.contains(MODS.get(mod)));
    }

    /** The tab as a player sees it: "id" for each one there, with what hangs from it in brackets. */
    private static String seen(Node n) {
        if (!n.there) return "-";
        List<String> below = new ArrayList<>();
        for (Node b : n.holds) below.add(seen(b));
        String name = n.id.substring(n.id.indexOf(':') + 1);
        return below.isEmpty() ? name : name + "(" + String.join(" ", below) + ")";
    }

    @Test
    void aLockedModsTabIsGoneAndComesBackWhole() {
        Node root = plain("dragons", "root", null);
        Node book = about("dragons", "book", root, "late");
        about("dragons", "troll", book, "late");
        settle(root);
        assertEquals("-", seen(root));
        for (Node n : List.of(root, book)) assertTrue(n.holds.isEmpty(), "nothing hangs from what isn't there");
        settle(root, "late");
        assertEquals("root(book(troll))", seen(root));
        assertNull(root.borrows);
    }

    @Test
    void inMinecraftsOwnTabOnlyTheModsOnesGo() {
        Node adventure = own("adventure", null);
        own("trade", adventure);
        plain("copper", "smelt", adventure);
        own("sniper", adventure);
        settle(adventure);
        assertEquals("adventure(trade sniper)", seen(adventure));
        settle(adventure, "late");
        assertEquals("adventure(trade smelt sniper)", seen(adventure), "back in its place, in the data's order");
    }

    /** Caverns and Chasms hangs two of Minecraft's own under one of its own: they stay, where Minecraft has them. */
    @Test
    void minecraftsOwnUnderALockedOneHangsFromTheNextAbove() {
        Node adventure = own("adventure", null);
        Node smelt = plain("copper", "smelt", adventure);
        Node parrot = own("parrot", smelt);
        plain("copper", "golem", smelt);
        own("rod", smelt);
        settle(adventure);
        assertEquals("adventure(parrot rod)", seen(adventure));
        assertSame(adventure, parrot.hangsFrom);
        settle(adventure, "late");
        assertEquals("adventure(smelt(parrot golem rod))", seen(adventure));
    }

    @Test
    void ofAModOpenInPartOnlyThatPartShows() {
        Node root = plain("dragons", "root", null);
        root.picture = Set.of("late");
        Node book = about("dragons", "book", root, "late");
        Node horse = about("dragons", "horse", book, "early");
        about("dragons", "troll", book, "late");
        settle(root, "early");
        assertEquals("root(horse)", seen(root), "the tab is there for the open part, which hangs from what is there");
        assertSame(horse, root.borrows, "the tab doesn't show a picture of what isn't there yet");
        assertFalse(root.exists);
        settle(root, "early", "late");
        assertEquals("root(book(horse troll))", seen(root));
        assertNull(root.borrows);
    }

    /** The other way around: a boss that comes later than the rest of its mod. */
    @Test
    void aPartThatStaysAwayLongerDoesntHoldTheRest() {
        Node root = plain("sky", "root", null);
        Node boss = about("sky", "boss", root, "last");
        plain("sky", "steal_from_the_boss", boss);  // given by the mod's code, says nothing of what it is about: goes with the one above it
        about("sky", "sword", boss, "late");
        settle(root, "late");
        assertEquals("root(sword)", seen(root));
        settle(root, "late", "last");
        assertEquals("root(boss(steal_from_the_boss sword))", seen(root));
    }

    /** Twilight Forest's first one: be in its dimension, or make its portal (its code says so and names nothing). */
    @Test
    void aWayThatNamesNothingGoesWithTheMod() {
        Node root = plain("naga", "root", null);
        root.byItself = true;
        root.goals = List.of(Arrays.asList(Set.of("late"), Set.of(GOES_WITH)));
        settle(root);
        assertEquals("-", seen(root));
        settle(root, "late");
        assertEquals("root", seen(root));
    }

    @Test
    void anyOneOfSeveralIsEnoughAndEveryGoalIsNeeded() {
        Node root = plain("other", "root", null); // a mod in no stage
        Node any = plain("other", "a_dragon", root);
        any.byItself = true;
        any.goals = List.of(Arrays.asList(Set.of("fire"), Set.of("ice")));
        Node all = plain("other", "every_dragon", root);
        all.byItself = true;
        all.goals = List.of(List.of(Set.of("fire")), List.of(Set.of("ice")));
        settle(root);
        assertEquals("root", seen(root));
        settle(root, "ice");
        assertEquals("root(a_dragon)", seen(root));
        settle(root, "ice", "fire");
        assertEquals("root(a_dragon every_dragon)", seen(root));
    }

    /** An add-on's advancements in the tab of a mod that isn't there: without that mod they couldn't load. */
    @Test
    void whatHangsInALockedModsTabGoesWithIt() {
        Node root = plain("sky", "root", null);
        Node addon = about("addon", "obelisk", root, "early");
        settle(root, "early");
        assertEquals("-", seen(root));
        assertFalse(addon.there);
        settle(root, "early", "late");
        assertEquals("root(obelisk)", seen(root));
    }

    @Test
    void oneWithNothingToShowStaysAndSaysNothing() {
        Node root = plain("sky", "root", null);
        Node hidden = new Node("sky:step", "sky", true, false, root);
        plain("sky", "given", hidden);
        settle(root);
        assertFalse(root.there);
        assertTrue(hidden.there, "it has no face to hide");
        settle(root, "late");
        assertEquals("root(step(given))", seen(root));
    }
}
