package divine.unlocks;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Which advancements are there now, and what each one hangs from (step 8): the rules alone, on the names of stages, with
 * no game object (Advancements reads the game's into it and puts the answer back). In words, docs/systems/unlocks.md,
 * section 3.3:
 * <ol>
 * <li>Minecraft's own are always there.</li>
 * <li>Another one is there once what its picture shows and what it asks for exist. One that asks for nothing of its own
 * mod goes with the one above it, and a tab's first one with its mod.</li>
 * <li>One that is there hangs from the nearest one above it that is; with none, it isn't there either (what a mod adds
 * to a locked mod's tab: without that mod it couldn't load).</li>
 * <li>A tab's first one is there too while something of its own mod in the tab is: it is what the tab is drawn from.</li>
 * </ol>
 * Server thread.
 */
final class AdvancementTree {
    /** In the stages a goal's way waits for: "and what this advancement goes with" (rule 2). No stage has an empty name. */
    static final String GOES_WITH = "";

    private AdvancementTree() { }

    /** One advancement, with what the data says of it and, after settle, where it stands now. */
    static class Node {
        final String id, mod;
        /** Minecraft's own, or with nothing to show: never judged, always there. */
        final boolean always;
        /** Whether it has something to show. */
        final boolean face;
        /** The one it hangs from, and those that hang from it, as the data has them. */
        final Node above;
        final List<Node> below = new ArrayList<>();

        /** The stages its picture waits for (and its own id, where the design names it): all of them. */
        Set<String> picture = Set.of();
        /** What it asks for: for each goal, the ways to meet it, each as the stages it waits for (GOES_WITH among them). */
        List<List<Set<String>>> goals = List.of();
        /** It asks for something of its own mod, or the design names it: it stands by itself (rule 2). */
        boolean byItself;

        /** By what it shows and asks for (rules 1 and 2). */
        boolean exists;
        /** Shown now; what it hangs from (null: a tab's first one) and what hangs from it, in the data's order. */
        boolean there;
        Node hangsFrom;
        List<Node> holds = List.of();
        /** A tab's first one that is there for the others (rule 4) and whose own picture isn't: the one whose picture it shows meanwhile. */
        Node borrows;

        Node(String id, String mod, boolean always, boolean face, Node above) {
            this.id = id;
            this.mod = mod;
            this.always = always;
            this.face = face;
            this.above = above;
            if (above != null) above.below.add(this);
        }
    }

    /** Works out where every advancement of a tab stands with these stages open. `modOpen`: whether a mod as a whole is. */
    static void settle(Node first, Predicate<String> open, Predicate<String> modOpen) {
        judge(first, open, modOpen);
        first.borrows = null;
        first.there = first.exists;
        if (!first.there) {
            Node other = firstOf(first, first.mod);
            first.there = other != null;
            if (other != null && !allOpen(first.picture, open, false)) first.borrows = other;
        }
        first.hangsFrom = null;
        first.holds = new ArrayList<>();
        for (Node n : first.below) place(n, first.there ? first : null);
    }

    private static void judge(Node n, Predicate<String> open, Predicate<String> modOpen) {
        n.exists = n.always || exists(n, open, modOpen);
        for (Node b : n.below) judge(b, open, modOpen);
    }

    private static boolean exists(Node n, Predicate<String> open, Predicate<String> modOpen) {
        if (!allOpen(n.picture, open, false)) return false;
        Node with = n.above;
        while (with != null && !with.face) with = with.above; // one with nothing to show says nothing of what it is about
        boolean goesWith = with != null && !with.always && with.mod.equals(n.mod) ? with.exists : modOpen.test(n.mod);
        if (!n.byItself && !goesWith) return false;
        goals:
        for (List<Set<String>> goal : n.goals) {
            for (Set<String> way : goal) if (allOpen(way, open, goesWith)) continue goals;
            return false;
        }
        return true;
    }

    private static boolean allOpen(Set<String> stages, Predicate<String> open, boolean goesWith) {
        for (String s : stages) if (!(s.equals(GOES_WITH) ? goesWith : open.test(s))) return false;
        return true;
    }

    /** The first one below, in the data's order, that exists, has something to show and is of this mod; or null. */
    private static Node firstOf(Node n, String mod) {
        for (Node b : n.below) {
            if (b.exists && b.face && b.mod.equals(mod)) return b;
            Node deeper = firstOf(b, mod);
            if (deeper != null) return deeper;
        }
        return null;
    }

    private static void place(Node n, Node holder) {
        n.borrows = null;
        n.holds = new ArrayList<>();
        n.there = n.always || n.exists && holder != null;
        n.hangsFrom = n.there ? holder : null;
        if (n.there && holder != null) holder.holds.add(n);
        for (Node b : n.below) place(b, n.there ? n : holder);
    }
}
