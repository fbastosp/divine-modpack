package divine.unlocks;

import divine.stage.Content;
import divine.unlocks.mixin.AdvancementAccessor;
import divine.unlocks.mixin.AdvancementRewardsAccessor;
import divine.unlocks.mixin.CommandFunctionAccessor;
import divine.unlocks.mixin.PlayerAdvancementsAccessor;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.Criterion;
import net.minecraft.commands.CommandFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.ServerFunctionLibrary;
import net.minecraft.server.ServerFunctionManager;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * What a mod does by commands, by absence: the functions of a mod that doesn't exist yet do nothing. A datapack has no
 * code. It acts through functions the game runs when it loads, 20 times a second, or when an advancement is earned, and
 * with those alone it can make a boss of any zombie (Ultris). Taking its recipes, loot and structures away leaves all of that.
 * <p>
 * The rules, which go by the function's own id as everything does (Content). They are applied when the world loads and when a
 * stage changes, in the game's own objects (in place: T-26); nothing is asked while anybody plays (D-033):
 * 1. a function whose stage is closed has nothing in it. Whoever runs it (the game's own lists, another function, a timer, an
 *    advancement, an operator) runs zero commands;
 * 2. an advancement that runs such a function asks for nothing, so the game doesn't watch for it and nobody can earn it yet.
 *    Datapacks use them to notice what a player does, and their function takes the advancement back so that it can happen
 *    again: earned while the function does nothing, it would never happen again;
 * 3. when its stage opens both are put back, and what it runs on loading is run once, as if the datapack had just been added:
 *    at the start of the next tick, before what runs on every tick, where the game does it at every start and every /reload
 *    from then on. (Not at once: a stage can open in the middle of another function, which would only put these after itself.)
 *    At a start nobody is in the world yet, so what such functions write in the chat ("Successfully loaded ...") is never
 *    read; run while people play it would tell them what opened (D-031). So in that one tick no system line reaches a
 *    player's chat: neither from what runs on loading, nor the greeting many packs give a player they haven't met yet, by
 *    what they run on every tick or by an advancement.
 * Server thread only: functions run nowhere else.
 */
public final class Functions {
    private static final ResourceLocation ON_LOADING = new ResourceLocation("load");
    private static final CommandFunction.Entry[] NOTHING = {};

    /** What an advancement asks for, as the data has it. */
    private record Goals(Map<String, Criterion> criteria, String[][] requirements) { }

    /** The functions with nothing in them now, and what they had; the advancements that ask for nothing now, and what they asked. */
    private static final Map<CommandFunction, CommandFunction.Entry[]> EMPTIED = new IdentityHashMap<>();
    private static final Map<Advancement, Goals> UNASKED = new IdentityHashMap<>();
    /** The functions both belong to: a datapack reload brings new objects. */
    private static ServerFunctionLibrary readFrom;
    /** The functions a stage just gave back; what of them runs on loading runs at the next tick. */
    private static final Set<ResourceLocation> OPENED = new TreeSet<>();
    /** The tick in which what a stage brought loads and runs for the first time: nothing is written in a player's chat. */
    private static boolean quiet;
    private static String last = "nothing worked out yet";

    private Functions() { }

    /** Asked for each system line for a player's chat (mixin/ServerPlayerMixin): a flag. */
    public static boolean quiet() { return quiet; }

    /** Follows the stages: when the world loads, when a stage or the rules change, and after a datapack reload. */
    static void apply(MinecraftServer server, String why) {
        if (!Content.hasRules() && EMPTIED.isEmpty() && UNASKED.isEmpty()) return; // no stages: every datapack is left alone
        long t0 = System.nanoTime();
        // from what was just loaded: after a reload the game hands it to its function manager a moment later
        ServerFunctionLibrary library = server.getServerResources().managers().getFunctionLibrary();
        if (readFrom != library) { EMPTIED.clear(); UNASKED.clear(); OPENED.clear(); readFrom = library; }
        for (CommandFunction f : library.getFunctions().values()) {
            if (Content.locked(f.getId())) {
                if (EMPTIED.containsKey(f)) continue;
                EMPTIED.put(f, f.getEntries());
                ((CommandFunctionAccessor) f).divine$setEntries(NOTHING);
                OPENED.remove(f.getId());
            } else {
                CommandFunction.Entry[] had = EMPTIED.remove(f);
                if (had == null) continue;
                ((CommandFunctionAccessor) f).divine$setEntries(had);
                OPENED.add(f.getId());
            }
        }
        for (Advancement a : server.getAdvancements().getAllAdvancements()) {
            CommandFunction.CacheableFunction runs = ((AdvancementRewardsAccessor) a.getRewards()).divine$function();
            if (runs == CommandFunction.CacheableFunction.NONE || runs.getId() == null) continue;
            if (Content.locked(runs.getId())) {
                if (UNASKED.containsKey(a)) continue;
                UNASKED.put(a, new Goals(a.getCriteria(), a.getRequirements()));
                ask(server, a, Map.of(), new String[0][]);
            } else {
                Goals had = UNASKED.remove(a);
                if (had != null) ask(server, a, had.criteria(), had.requirements());
            }
        }
        last = String.format(java.util.Locale.ROOT, "%d of %d functions have nothing in them now, and %d advancement(s) that run one ask for nothing; %.1f ms (%s)",
                EMPTIED.size(), library.getFunctions().size(), UNASKED.size(), (System.nanoTime() - t0) / 1e6, why);
        DivineUnlocks.LOG.info("divine_unlocks: commands: {}", last);
    }

    /** Sets what an advancement asks for, and has the game watch the players online for just that. Whoever joins later is watched by the game itself. */
    private static void ask(MinecraftServer server, Advancement a, Map<String, Criterion> criteria, String[][] requirements) {
        ((AdvancementAccessor) a).divine$setCriteria(criteria);
        ((AdvancementAccessor) a).divine$setRequirements(requirements);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            PlayerAdvancements own = p.getAdvancements();
            own.getOrStartProgress(a).update(criteria, requirements);
            ((PlayerAdvancementsAccessor) own).divine$watch(a);
        }
    }

    /** What an advancement asks for by the data, also while it asks for nothing (Advancements judges by it). */
    static Map<String, Criterion> criteria(Advancement a) { Goals g = UNASKED.get(a); return g == null ? a.getCriteria() : g.criteria(); }

    static String[][] requirements(Advancement a) { Goals g = UNASKED.get(a); return g == null ? a.getRequirements() : g.requirements(); }

    /** A tick starts, before the game runs what runs on every tick: what a stage just brought and runs on loading goes first, once, in the game's own order. */
    static void tickStarts(MinecraftServer server) {
        quiet = false; // the tick after an opening is over
        if (OPENED.isEmpty()) return;
        quiet = true;
        List<ResourceLocation> ran = new ArrayList<>();
        try {
            ServerFunctionManager functions = server.getFunctions();
            for (CommandFunction f : functions.getTag(ON_LOADING))
                if (OPENED.contains(f.getId())) { functions.execute(f, functions.getGameLoopSender()); ran.add(f.getId()); }
        } catch (RuntimeException ex) { // it runs again at the next start or /reload; the tick goes on (C-31)
            DivineUnlocks.LOG.error("divine_unlocks: commands: what the opened stage runs on loading could not run", ex);
        }
        OPENED.clear();
        if (!ran.isEmpty()) DivineUnlocks.LOG.info("divine_unlocks: commands: a stage opened, run as on loading: {}", ran);
    }

    /** The server stopped: the next world starts from nothing (C-08). */
    static void forget() {
        EMPTIED.clear();
        UNASKED.clear();
        OPENED.clear();
        readFrom = null;
        quiet = false;
        last = "nothing worked out yet";
    }

    static String summary() { return last; }
}
