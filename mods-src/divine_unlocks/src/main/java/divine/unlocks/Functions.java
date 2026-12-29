package divine.unlocks;

import divine.stage.Content;
import divine.unlocks.mixin.AdvancementRewardsAccessor;
import net.minecraft.advancements.Advancement;
import net.minecraft.commands.CommandFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.ServerFunctionManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * What a mod does by commands, by absence: the functions of a mod that doesn't exist yet don't run. A datapack has no
 * code. It acts through functions the game runs when it loads, 20 times a second, or when an advancement is earned, and
 * with those alone it can make a boss of any zombie (Ultris). Taking its recipes, loot and structures away leaves all of that.
 * <p>
 * The rules, which go by the function's own id as everything does (Content):
 * 1. a function whose stage is closed isn't run, whoever asks: the game's own lists, another function, a timer, an advancement;
 * 2. an advancement that runs such a function can't be earned yet. Datapacks use them to notice what a player does, and their
 *    function takes the advancement back so that it can happen again: earned with the function held, it would never happen again;
 * 3. when its stage opens, what it runs on loading is run once, as if the datapack had just been added: at the start of the
 *    next tick, before what runs on every tick, where the game does it at every start and every /reload from then on. (Not at
 *    once: a stage can open in the middle of another function, which would only put these after itself.) At a start nobody is in the world yet, so what such functions write in
 *    the chat ("Successfully loaded ...") is never read; run while people play it would tell them what opened (D-031), so
 *    here nothing they write reaches a player.
 * Server thread only: functions run nowhere else. The gate: mixin/ServerFunctionManagerMixin, PlayerAdvancementsMixin.
 */
public final class Functions {
    private static final ResourceLocation ON_LOADING = new ResourceLocation("load");
    /** The functions that were asked for and not run, since the server started; it can't outgrow the functions there are. */
    private static final Set<ResourceLocation> HELD = new TreeSet<>();

    /** While what a stage brought runs on loading: nothing is written in a player's chat. Server thread. */
    private static boolean quiet;
    /** A stage opened since what runs on loading was last looked at. Server thread. */
    private static boolean opened;

    private Functions() { }

    public static boolean quiet() { return quiet; }

    /** Whether this function doesn't run now: it belongs to a stage that isn't open. Asked at every call of a function: one lookup. */
    public static boolean held(ResourceLocation function) {
        if (function == null || !Content.anyLocked() || !Content.locked(function)) return false;
        HELD.add(function);
        return true;
    }

    /** Whether this advancement can't be earned yet: it would run a function that doesn't run now. */
    public static boolean waits(Advancement advancement) {
        CommandFunction.CacheableFunction runs = ((AdvancementRewardsAccessor) advancement.getRewards()).divine$function();
        return runs != CommandFunction.CacheableFunction.NONE && held(runs.getId());
    }

    /** The stages changed: what was held back may exist now. */
    static void stagesChanged() { opened = !HELD.isEmpty(); }

    /** The game is about to run what runs on every tick: what just came to exist and runs on loading goes first, once, in the game's own order. */
    public static void loadOpened(ServerFunctionManager functions) {
        if (!opened) return;
        opened = false;
        List<ResourceLocation> ran = new ArrayList<>();
        quiet = true;
        try {
            for (CommandFunction f : functions.getTag(ON_LOADING))
                if (HELD.contains(f.getId()) && !Content.locked(f.getId())) { functions.execute(f, functions.getGameLoopSender()); ran.add(f.getId()); }
        } catch (RuntimeException ex) { // it runs again at the next start or /reload; the tick goes on (C-31)
            DivineUnlocks.LOG.error("divine_unlocks: commands: what the opened stage runs on loading could not run", ex);
        } finally { quiet = false; }
        HELD.removeIf(id -> !Content.locked(id));
        if (!ran.isEmpty()) DivineUnlocks.LOG.info("divine_unlocks: commands: a stage opened, run as on loading: {}", ran);
    }

    /** The server stopped: the next world starts from nothing (C-08). */
    static void forget() { HELD.clear(); opened = false; }

    static String summary() { return HELD.isEmpty() ? "no function was held back" : HELD.size() + " function(s) asked for and not run, their stage being closed: " + HELD; }
}
