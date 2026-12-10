package divine.tools.testkit;

import net.minecraft.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.brewing.BrewingRecipeRegistry;

import java.util.concurrent.CompletableFuture;

/**
 * Checks made for the code audit of 2026-12-09 (docs/systems/code-audit-plan.md), kept as regression tests.
 * <ul>
 * <li><b>The brewing watch</b> (finding U-2): every server tick it asks the game what a brewing stand asks, "does this
 * bottle with this ingredient brew into something?", for one pair that a stage keeps locked, and counts the ticks in
 * which the answer was yes, and the errors the question threw (the lists being rewritten under it). Server thread.</li>
 * <li><b>The planted note</b> (finding W-1): the negative control of /divineworldgen pairs. On a world generation
 * worker thread it opens a scope frame, a working-for note and one start of the structure pair and never ends them, as
 * a hook whose end was skipped would; the pairs report must then show all three (T-15). Reaches divine_worldgen by
 * name, so the test kit still loads without it.</li>
 * </ul>
 */
final class AuditChecks {
    private static ItemStack input = ItemStack.EMPTY, ingredient = ItemStack.EMPTY;
    private static boolean watching;
    private static int ticks, brewable, errors;
    private static String firstError;

    private AuditChecks() { }

    static String brewWatchStart(ItemStack bottle, ItemStack with) {
        input = bottle;
        ingredient = with;
        ticks = brewable = errors = 0;
        firstError = null;
        watching = true;
        return "brewing watch: asking every tick whether " + describe(bottle) + " brews with " + describe(with) + "; now: " + (ask() ? "yes" : "no");
    }

    /** End of a server tick. */
    static void tick() {
        if (!watching) return;
        ticks++;
        try {
            if (ask()) brewable++;
        } catch (RuntimeException ex) {
            errors++;
            if (firstError == null) {
                firstError = ex.toString();
                DivineTestkit.LOG.error("{}: the brewing question failed (the potion recipes changing under it?)", DivineTestkit.NAME, ex);
            }
        }
    }

    static String brewWatchReport() {
        if (!watching) return "brewing watch: not started";
        watching = false;
        return "brewing watch: " + ticks + " ticks watched, it could be brewed in " + brewable + " of them, the question failed in " + errors
                + " of them" + (firstError == null ? "" : " (first: " + firstError + ")");
    }

    static void forget() {
        watching = false;
        input = ingredient = ItemStack.EMPTY;
    }

    private static boolean ask() { return BrewingRecipeRegistry.hasOutput(input, ingredient); }

    private static String describe(ItemStack stack) { return stack.getItem() + (stack.hasTag() ? stack.getTag().toString() : ""); }

    /** Opens notes on a worker thread and never ends them: what /divineworldgen pairs must be able to see. */
    static String plantUnended() {
        try {
            return CompletableFuture.supplyAsync(() -> {
                try {
                    Class<?> scope = Class.forName("divine.worldgen.ModScope");
                    scope.getMethod("enterScope", net.minecraft.resources.ResourceKey.class, String.class).invoke(null, null, null);
                    Class<?> workingFor = Class.forName("divine.worldgen.WorkingFor");
                    @SuppressWarnings({"unchecked", "rawtypes"})
                    Object placing = Enum.valueOf((Class<Enum>) Class.forName("divine.worldgen.WorkingFor$Doing"), "PLACING");
                    workingFor.getMethod("enter", net.minecraft.resources.ResourceKey.class, placing.getClass()).invoke(null, null, placing);
                    Object pair = Class.forName("divine.worldgen.Pairs").getField("STRUCTURE").get(null);
                    pair.getClass().getMethod("start").invoke(pair);
                    return "planted on " + Thread.currentThread().getName() + ": one scope frame, one working-for note and one start of the structure pair, none of them ended";
                } catch (ReflectiveOperationException | RuntimeException ex) {
                    return "could not plant (is divine_worldgen installed?): " + ex;
                }
            }, Util.backgroundExecutor()).join();
        } catch (RuntimeException ex) {
            return "could not plant: " + ex;
        }
    }
}
