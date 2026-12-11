package divine.tools.testkit;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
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
 * <li><b>The real stand</b> (D-055, the hook at a stand's start): a brewing stand block placed in the world with a
 * bottle, an ingredient and fuel, left to the game's own tick; every server tick the watch reads whether its arrow is
 * running, and the report says how much fuel it has left and what its bottle is now. With "bench" the stand's own tick
 * is timed on a stand that is ready to brew but has no fuel (nothing changes, so every round asks the same).</li>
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

    /** the real stand being watched, or null */
    private static ServerLevel standLevel;
    private static BlockPos standAt;
    private static int standTicks, standRunning, standGone;

    private AuditChecks() { }

    static String brewStandStart(ServerLevel level, BlockPos at, ItemStack bottle, ItemStack with) {
        standAt = null;
        BrewingStandBlockEntity stand = place(level, at);
        if (stand == null) return "brewing stand: could not place one at " + at.toShortString();
        stand.setItem(0, bottle.copy());
        stand.setItem(3, with.copy());
        stand.setItem(4, new ItemStack(Items.BLAZE_POWDER));
        standLevel = level;
        standAt = at;
        standTicks = standRunning = standGone = 0;
        return "brewing stand placed at " + at.toShortString() + " with " + describe(bottle) + ", " + describe(with) + " and one blaze powder";
    }

    static String brewStandReport() {
        if (standAt == null) return "brewing stand: not started";
        String state = "the stand is gone";
        if (standLevel.getBlockEntity(standAt) instanceof BrewingStandBlockEntity stand) {
            CompoundTag tag = stand.saveWithoutMetadata();
            state = (stand.getItem(4).isEmpty() ? "fuel left " + tag.getByte("Fuel") + " of 20" : "it never took its fuel (did it tick?)")
                    + ", bottle now: " + describe(stand.getItem(0)) + ", ingredients left: " + stand.getItem(3).getCount();
        }
        return "brewing stand: " + standTicks + " ticks watched, its arrow was running in " + standRunning + " of them, " + state
                + (standGone > 0 ? ", not found in " + standGone + " ticks" : "");
    }

    /**
     * The game's own tick of a stand that holds a bottle and an ingredient but no fuel, called again and again: such a
     * stand asks every tick whether it could brew and changes nothing, so every round costs the same.
     */
    static String brewStandBench(ServerLevel level, BlockPos at, ItemStack bottle, ItemStack with, int rounds) {
        standAt = null;
        BrewingStandBlockEntity stand = place(level, at);
        if (stand == null) return "brewing stand bench: could not place one at " + at.toShortString();
        stand.setItem(0, bottle.copy());
        stand.setItem(3, with.copy());
        for (int i = 0; i < Math.max(100, rounds / 10); i++) BrewingStandBlockEntity.serverTick(level, at, level.getBlockState(at), stand);
        BlockState state = level.getBlockState(at);
        long start = System.nanoTime();
        for (int i = 0; i < rounds; i++) BrewingStandBlockEntity.serverTick(level, at, state, stand);
        long ns = (System.nanoTime() - start) / rounds;
        boolean still = stand.saveWithoutMetadata().getShort("BrewTime") == 0 && ItemStack.matches(stand.getItem(0), bottle);
        stand.clearContent();
        level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        return "brewing stand bench: a stand holding " + describe(bottle) + " and " + describe(with) + " without fuel, ticked " + rounds + " times: "
                + ns + " ns per tick" + (still ? "" : " (it changed while being timed: the number is not of a waiting stand)");
    }

    /** A new, empty stand at that place; what an older one held goes with it, nothing is dropped. */
    private static BrewingStandBlockEntity place(ServerLevel level, BlockPos at) {
        if (level.getBlockEntity(at) instanceof BrewingStandBlockEntity old) old.clearContent();
        level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(at, Blocks.BREWING_STAND.defaultBlockState());
        return level.getBlockEntity(at) instanceof BrewingStandBlockEntity stand ? stand : null;
    }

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
        if (standAt != null) {
            if (standLevel.getBlockEntity(standAt) instanceof BrewingStandBlockEntity stand) {
                standTicks++;
                if (stand.saveWithoutMetadata().getShort("BrewTime") > 0) standRunning++;
            } else standGone++;
        }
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
        standAt = null;
        standLevel = null;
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
