package divine.unlocks;

import divine.stage.Content;
import divine.unlocks.mixin.AdvancementAccessor;
import divine.unlocks.mixin.PlayerAdvancementsAccessor;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.advancements.Criterion;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.advancements.TreeNodePosition;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.protocol.game.ClientboundSelectAdvancementsTabPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAdvancementsPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Advancements that don't exist yet (step 8, D-103). While its stage is closed, an advancement has nothing to show and hangs
 * from nothing: the game's own code then draws no tab and no picture for it, pops nothing up and writes nothing in the
 * chat, for any mod's way of giving it, and nothing is checked during play. It is still there to be earned: mods made with
 * MCreator ask for theirs by name and use the answer without looking, which stops the game if there is none, and some mods
 * keep their own progress in them. What was earned meanwhile is simply ticked once its stage opens, without a word.
 * <p>
 * Which are there, and what each hangs from: AdvancementTree. What each waits for: what its picture shows and what it asks
 * for (Holds.goal), worked out when the rules or the tags load; when a stage opens only names of stages are compared.
 * The game's objects are changed in place, never replaced (T-26): players' progress and other mods hold on to them.
 * Server thread.
 */
final class Advancements {
    /** One advancement of a tab that has something to judge: the game's object, and what the data gives it to show. */
    private static final class Piece extends AdvancementTree.Node {
        final Advancement adv;
        final DisplayInfo face;
        /** For a tab that is there for a part of its mod (AdvancementTree, rule 4): its face with another's picture, and whose. */
        private DisplayInfo lent;
        private AdvancementTree.Node lentBy;

        Piece(Advancement adv, boolean always, Piece above) {
            super(adv.getId().toString(), adv.getId().getNamespace(), always, adv.getDisplay() != null, above);
            this.adv = adv;
            this.face = adv.getDisplay();
        }

        /** What it shows now: nothing, its own face, or its own with the picture of something that exists. */
        DisplayInfo shows() {
            if (!there || face == null) return null;
            if (borrows == null) return face;
            if (lentBy != borrows) {
                ItemStack picture = ((Piece) borrows).face.getIcon();
                lent = new DisplayInfo(picture, face.getTitle(), face.getDescription(), face.getBackground(), face.getFrame(), face.shouldShowToast(), face.shouldAnnounceChat(), face.isHidden());
                lentBy = borrows;
            }
            return lent;
        }

        Advancement under() { return hangsFrom == null ? null : ((Piece) hangsFrom).adv; }
    }

    /** The first advancement of every tab with one to judge, as the data has them; read once per datapack load, for this manager. */
    private static List<Piece> tabs = List.of();
    private static ServerAdvancementManager readFrom;
    /** Content.epoch() when what each waits for was worked out. */
    private static int judgedAt = -1;
    private static String last = "nothing worked out yet";

    private Advancements() { }

    /**
     * Follows the stages. `tell`: also the players online; not after a datapack reload, when the game itself reads their
     * advancements again right after and tells them.
     */
    static void apply(MinecraftServer server, String why, boolean tell) {
        if (!Content.hasRules() && tabs.isEmpty()) return; // no stages: the game's advancements are left alone
        long t0 = System.nanoTime();
        ServerAdvancementManager manager = server.getAdvancements();
        if (readFrom != manager) { tabs = read(server, manager); readFrom = manager; judgedAt = -1; }
        if (judgedAt != Content.epoch()) {
            Map<String, Throwable> unread = new TreeMap<>();
            for (Piece t : tabs) judge(t, server.registryAccess(), unread);
            judgedAt = Content.epoch();
            // a gap here could show one too early, and nobody would know (C-33): said once per load, with the first cause
            if (!unread.isEmpty()) DivineUnlocks.LOG.warn("divine_unlocks: advancements: a goal of {} of them couldn't be read to the end; each goes by what was found: {}. The first cause:",
                    unread.size(), unread.keySet(), unread.values().iterator().next());
        }
        long t1 = System.nanoTime();
        List<Piece> changed = new ArrayList<>();
        for (Piece t : tabs) {
            AdvancementTree.settle(t, Content::isOpen, mod -> !Content.modLocked(mod));
            if (!inPlace(t)) changed.add(t);
        }
        List<ServerPlayer> players = tell && !changed.isEmpty() ? List.copyOf(server.getPlayerList().getPlayers()) : List.of();
        // what a player earned a moment ago (the kill that opens a stage is often an advancement too) goes out first, with its pop-up
        for (ServerPlayer p : players) p.getAdvancements().flushDirty(p);
        long t2 = System.nanoTime();
        for (Piece t : changed) {
            put(t);
            // laid out anew: no gap where one is missing. In single player the player's own game holds the same faces and reads
            // where they sit, but only as it draws a tab from the message that follows (C-02)
            if (t.adv.getDisplay() != null) TreeNodePosition.run(t.adv);
        }
        long t3 = System.nanoTime();
        for (ServerPlayer p : players) tell(p);
        long t4 = System.nanoTime();
        last = String.format(java.util.Locale.ROOT, "%s; read and judged in %.1f ms, put in place in %.1f ms (%d of %d tabs changed), %d player(s) told in %.1f ms (%s)", counts(),
                (t1 - t0) / 1e6, (t2 - t1 + t3 - t2) / 1e6, changed.size(), tabs.size(), players.size(), (t4 - t3) / 1e6, why);
        DivineUnlocks.LOG.info("divine_unlocks: advancements: {}", last);
    }

    /** The server stopped: the next world reads its own. */
    static void forget() {
        tabs = List.of();
        readFrom = null;
        judgedAt = -1;
        last = "nothing worked out yet";
    }

    // ------------------------------------------------------------------ reading

    /** Every tab with an advancement that isn't always there. The recipes' trees have nothing to show and are never looked into. */
    private static List<Piece> read(MinecraftServer server, ServerAdvancementManager manager) {
        PackResources vanilla = server.getResourceManager().listPacks().filter(p -> p.packId().equals("vanilla")).findFirst().orElse(null);
        List<Piece> out = new ArrayList<>();
        for (Advancement a : manager.getAllAdvancements()) if (a.getParent() == null && judgeable(a, vanilla)) out.add(piece(a, null, vanilla));
        return out;
    }

    private static boolean judgeable(Advancement a, PackResources vanilla) {
        if (!always(a, vanilla)) return true;
        for (Advancement b : a.getChildren()) if (judgeable(b, vanilla)) return true;
        return false;
    }

    private static Piece piece(Advancement a, Piece above, PackResources vanilla) {
        Piece p = new Piece(a, always(a, vanilla), above);
        for (Advancement b : a.getChildren()) piece(b, p, vanilla);
        return p;
    }

    /** Nothing to show, or Minecraft's own: the game's own data has it (a mod may add others under Minecraft's name). */
    private static boolean always(Advancement a, PackResources vanilla) {
        ResourceLocation id = a.getId();
        return a.getDisplay() == null || id.getNamespace().equals("minecraft")
                && (vanilla == null || vanilla.getResource(PackType.SERVER_DATA, id.withPath(path -> "advancements/" + path + ".json")) != null);
    }

    /**
     * What an advancement and those below it wait for: what its picture shows, what it asks for, and its own id where the
     * design names it. `unread`: gets those with a goal that couldn't be read to the end, and why.
     */
    private static void judge(Piece p, RegistryAccess registries, Map<String, Throwable> unread) {
        if (!p.always) {
            Set<String> picture = new TreeSet<>();
            Content.stagesOf(p.face.getIcon(), picture);
            Content.Rule rule = Content.ruleFor(p.adv.getId(), null);
            boolean named = rule != null && rule.weight() > 1; // by its id or a pattern; a rule on its whole mod says nothing of it in particular
            if (named && rule.stage() != null) picture.add(rule.stage());
            List<List<Set<String>>> goals = new ArrayList<>();
            boolean ofItsMod = false;
            for (String[] goal : Functions.requirements(p.adv)) {
                List<Set<String>> ofMod = new ArrayList<>(), others = new ArrayList<>();
                for (String way : goal) {
                    Criterion c = Functions.criteria(p.adv).get(way);
                    Holds.Builder asks = Holds.goal(c == null ? null : c.getTrigger(), p.mod, registries);
                    (asks.namesOwn ? ofMod : others).addAll(asks.ways());
                    if (asks.unread != null) unread.putIfAbsent(p.id, asks.unread);
                }
                if (!ofMod.isEmpty()) { // beside a way that names its mod's things, one that names none is its mod's doing too
                    ofItsMod = true;
                    for (Set<String> way : others) way.add(AdvancementTree.GOES_WITH);
                    others.addAll(ofMod);
                }
                // a way that waits for nothing meets the goal; one without any way (a slip in the data) says nothing of what it waits for
                if (!others.isEmpty() && others.stream().noneMatch(Set::isEmpty)) goals.add(others);
            }
            p.picture = picture;
            p.goals = goals;
            p.byItself = named || ofItsMod;
        }
        for (AdvancementTree.Node b : p.below) judge((Piece) b, registries, unread);
    }

    // ------------------------------------------------------------------ putting it in place

    /** Whether the game's objects of this tab already stand as worked out. */
    private static boolean inPlace(Piece p) {
        if (p.adv.getParent() != p.under() || p.adv.getDisplay() != p.shows()) return false;
        for (AdvancementTree.Node b : p.below) if (!inPlace((Piece) b)) return false;
        return true;
    }

    private static void put(Piece p) {
        AdvancementAccessor a = (AdvancementAccessor) p.adv;
        a.divine$setParent(p.under());
        a.divine$setDisplay(p.shows());
        Set<Advancement> below = a.divine$children();
        below.clear();
        for (AdvancementTree.Node n : p.holds) below.add(((Piece) n).adv);
        for (AdvancementTree.Node n : p.below) put((Piece) n);
    }

    /**
     * Tells a player's game everything it shows, from nothing, the way the game does when a player joins: with that
     * message no pop-up comes for what was earned before (D-103), and what moved is drawn where it hangs now.
     */
    private static void tell(ServerPlayer player) {
        PlayerAdvancements own = player.getAdvancements();
        PlayerAdvancementsAccessor a = (PlayerAdvancementsAccessor) own;
        boolean showedSome = !a.divine$visible().isEmpty();
        a.divine$visible().clear();
        for (Map.Entry<Advancement, AdvancementProgress> e : a.divine$progress().entrySet())
            if (e.getValue().isDone()) a.divine$rootsToUpdate().add(e.getKey().getRoot());
        a.divine$setFirstPacket(true);
        own.flushDirty(player);
        // with nothing left to show the game sends nothing at all, and the player's would keep what it had
        if (showedSome && a.divine$visible().isEmpty()) player.connection.send(new ClientboundUpdateAdvancementsPacket(true, List.of(), Set.of(), Map.of()));
        // someone who has the screen open stays on the tab they were on
        Advancement tab = a.divine$lastSelectedTab();
        if (tab != null) player.connection.send(new ClientboundSelectAdvancementsTabPacket(tab.getId()));
    }

    // ------------------------------------------------------------------ for the commands

    private static String counts() {
        int[] n = new int[3];
        for (Piece t : tabs) { count(t, n); if (t.borrows != null || t.there && !t.exists) n[2]++; }
        return n[0] + " of mods' " + n[1] + " advancements are there now" + (n[2] > 0 ? ", " + n[2] + " tab(s) for a part of their mod" : "");
    }

    private static void count(AdvancementTree.Node p, int[] n) {
        if (!p.always) { n[1]++; if (p.there) n[0]++; }
        for (AdvancementTree.Node b : p.below) count(b, n);
    }

    static String summary() { return last; }

    /** For /divine why: what this advancement waits for, whether it is there and what it hangs from; null when there is no such one to judge. */
    static String why(ResourceLocation id) {
        for (Piece t : tabs) {
            AdvancementTree.Node p = find(t, id.toString());
            if (p == null) continue;
            if (p.always) return p.face ? "Minecraft's own, always there" + under(p) : "has nothing to show";
            List<String> waits = new ArrayList<>();
            if (!p.picture.isEmpty()) waits.add("its picture or name for " + String.join(" and ", p.picture));
            for (List<Set<String>> goal : p.goals) {
                List<String> ways = new ArrayList<>();
                for (Set<String> way : goal) {
                    List<String> stages = new ArrayList<>();
                    for (String s : way) stages.add(s.equals(AdvancementTree.GOES_WITH) ? "what it goes with" : s);
                    ways.add(String.join(" and ", stages));
                }
                waits.add("a goal for " + String.join(", or ", ways));
            }
            if (!p.byItself) waits.add("it asks for nothing of its mod and goes with " + (p.above != null && p.above.face && !p.above.always && p.above.mod.equals(p.mod) ? p.above.id : "its mod"));
            return (waits.isEmpty() ? "waits for nothing" : "waits: " + String.join("; ", waits)) + (p.there ? "; there now" + (p.exists ? "" : ", for a part of its mod") + under(p) : "; not there yet");
        }
        return null;
    }

    private static String under(AdvancementTree.Node p) { return p.hangsFrom == null ? ", the first of its tab" : ", under " + p.hangsFrom.id; }

    private static AdvancementTree.Node find(AdvancementTree.Node p, String id) {
        if (p.id.equals(id)) return p;
        for (AdvancementTree.Node b : p.below) { AdvancementTree.Node f = find(b, id); if (f != null) return f; }
        return null;
    }
}
