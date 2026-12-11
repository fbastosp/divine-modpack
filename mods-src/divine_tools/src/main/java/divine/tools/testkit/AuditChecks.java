package divine.tools.testkit;

import net.minecraft.Util;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.brewing.BrewingRecipeRegistry;
import net.minecraftforge.event.ForgeEventFactory;

import java.util.concurrent.CompletableFuture;

/**
 * Checks made for the code audit of 2026-12-09 (docs/systems/code-audit-plan.md), kept as regression tests.
 * <ul>
 * <li><b>The brewing watch</b> (finding U-2): every server tick it asks the game what a brewing stand asks, "does this
 * bottle with this ingredient brew into something?", for one pair that a stage keeps locked, and counts the ticks in
 * which the answer was yes, and the errors the question threw (the lists being rewritten under it). In those ticks it
 * also does what a stand does when its brewing time ends (Forge's event before the brew, the brew, the event after) and
 * counts the ticks in which the bottle came out changed. Server thread.</li>
 * <li><b>The planted note</b> (finding W-1): the negative control of /divineworldgen pairs. On a world generation
 * worker thread it opens a scope frame, a working-for note and one start of the structure pair and never ends them, as
 * a hook whose end was skipped would; the pairs report must then show all three (T-15). Reaches divine_worldgen by
 * name, so the test kit still loads without it.</li>
 * </ul>
 */
final class AuditChecks {
    private static ItemStack input = ItemStack.EMPTY, ingredient = ItemStack.EMPTY;
    private static boolean watching;
    private static int ticks, brewable, cameOut, errors;
    private static String firstError, firstOut;
    /** a brewing stand's three bottle slots, as the stand itself names them to Forge */
    private static final int[] BOTTLES = { 0, 1, 2 };

    private AuditChecks() { }

    static String brewWatchStart(ItemStack bottle, ItemStack with) {
        input = bottle;
        ingredient = with;
        ticks = brewable = cameOut = errors = 0;
        firstError = firstOut = null;
        watching = true;
        return "brewing watch: asking every tick whether " + describe(bottle) + " brews with " + describe(with) + "; now: " + (ask() ? "yes" : "no")
                + ", and a finished brew gives " + (finish() ? "it" : "nothing");
    }

    /** End of a server tick. */
    static void tick() {
        if (!watching) return;
        ticks++;
        try {
            if (ask()) {
                brewable++;
                if (finish()) cameOut++;
            }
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
        return "brewing watch: " + ticks + " ticks watched, a stand could have started it in " + brewable + " of them, a finished brew gave something in "
                + cameOut + " of them" + (firstOut == null ? "" : " (" + firstOut + ")") + ", the question failed in " + errors
                + " of them" + (firstError == null ? "" : " (first: " + firstError + ")");
    }

    /**
     * What a brewing stand does when its brewing time ends, with one bottle and the ingredient: Forge's event before
     * the brew (a mod may cancel it or do the brew itself), the brew, Forge's event after. True when the bottle came
     * out changed. The same three calls as BrewingStandBlockEntity.doBrew, without a block in the world.
     */
    private static boolean finish() {
        NonNullList<ItemStack> items = NonNullList.withSize(5, ItemStack.EMPTY);
        items.set(0, input.copy());
        items.set(3, ingredient.copy());
        if (!ForgeEventFactory.onPotionAttemptBrew(items)) {
            BrewingRecipeRegistry.brewPotions(items, items.get(3), BOTTLES);
            ForgeEventFactory.onPotionBrewed(items);
        }
        boolean changed = !ItemStack.matches(items.get(0), input);
        if (changed && firstOut == null) firstOut = describe(items.get(0));
        return changed;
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
