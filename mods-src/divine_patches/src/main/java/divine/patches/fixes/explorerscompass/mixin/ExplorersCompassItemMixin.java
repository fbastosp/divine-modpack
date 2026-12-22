package divine.patches.fixes.explorerscompass.mixin;

import com.chaosthedude.explorerscompass.worker.SearchWorkerManager;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import divine.patches.DivinePatches;
import divine.patches.fixes.explorerscompass.ExplorersCompassFixes;
import divine.patches.search.Compasses;
import divine.patches.search.SearchThread;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * Our hooks on Explorer's Compass 1.4.0's item, one fix each (ExplorersCompassFixes; with a switch off, each hands
 * back what the mod wrote).
 * <ul>
 * <li><b>What a search writes into the compass</b> (explorerscompass_search_off_thread): found (with the place), not
 * found or the next kind of placement to try (fail), and how far it has looked. The search workers call these three
 * methods; a search on our thread must not change an item the server thread may be saving or sending at that moment, so
 * there each call is sent to the server thread (SearchThread.onServerThread: dropped once the search was stopped or the
 * server stops). Called on the server thread they run at once.</li>
 * <li><b>A search of its own for each compass</b> (explorerscompass_search_per_compass): the item keeps one list of
 * search workers (its field workerManager) for every compass on the server. Wherever the item's code reads that field
 * for a compass, it is given that compass's own list instead (Compasses.own), made at its first search. On the client
 * (in single player the client's right-click runs on the same item object) the field is left as it is: the one list of
 * the item, which then never holds a search.</li>
 * <li><b>Notes at the start of a search</b> (for the next two): the dimension, and a "search for next" with what it is
 * the next of (Compasses.begins).</li>
 * <li><b>A search begun again when its player joins</b> (explorerscompass_search_resumes; Compasses.Resumable): a
 * compass that says "Searching" has no search behind it then; the same search is asked for again through the item's
 * own methods, from where the player stands, and the levels it costs are given back.</li>
 * </ul>
 * Every hook wraps or changes a value, so another mod's hook at the same place chains (C-17). Optional hooks into
 * another mod (require = 0), counted by our test tools (expect). Threads: the server thread, a search thread for the
 * three writes, and the client's thread for a right-click in single player.
 */
@Pseudo
@Mixin(targets = "com.chaosthedude.explorerscompass.items.ExplorersCompassItem", remap = false)
public abstract class ExplorersCompassItemMixin implements Compasses.Resumable {
    private static final String WORKERS = "Lcom/chaosthedude/explorerscompass/items/ExplorersCompassItem;workerManager:Lcom/chaosthedude/explorerscompass/worker/SearchWorkerManager;";

    @Shadow
    public abstract void searchForStructure(ServerLevel level, Player player, BlockPos pos, ResourceLocation structureOrGroup, boolean group, ItemStack stack);

    @Shadow
    public abstract void searchForNextStructure(ServerLevel level, Player player, BlockPos pos, ItemStack stack);

    // ------------------------------------------------------------------ what a search writes

    @WrapMethod(method = "succeed", remap = false, require = 0, expect = 1)
    private void divine$foundOnServerThread(ItemStack stack, ResourceLocation structure, boolean group, int x, int z, List<BlockPos> found, int samples,
                                            boolean showCoordinates, Operation<Void> original) {
        SearchThread.onServerThread(() -> {
            original.call(stack, structure, group, x, z, found, samples, showCoordinates);
            Compasses.forgetOwn(stack); // found: the compass's list of workers is empty again
        });
    }

    @WrapMethod(method = "fail", remap = false, require = 0, expect = 1)
    private void divine$notFoundOnServerThread(ItemStack stack, ResourceLocation structure, int radius, int samples, Operation<Void> original) {
        SearchThread.onServerThread(() -> {
            original.call(stack, structure, radius, samples);
            CompoundTag tag = stack.getTag(); // still searching: the next kind of placement was started
            if (tag == null || tag.getInt("State") != ExplorersCompassFixes.STATE_SEARCHING) Compasses.forgetOwn(stack);
        });
    }

    @WrapMethod(method = "setSearchRadius", remap = false, require = 0, expect = 1)
    private void divine$radiusOnServerThread(ItemStack stack, int radius, Player player, Operation<Void> original) {
        SearchThread.onServerThread(() -> original.call(stack, radius, player));
    }

    // ------------------------------------------------------------------ a search of its own for each compass

    /** The item's one list of workers, read for a compass: that compass's own list (made here at its first search). The server thread. */
    @ModifyExpressionValue(method = {"searchForStructure", "searchForNextStructure"},
            at = @At(value = "FIELD", target = WORKERS, opcode = Opcodes.GETFIELD, remap = false), remap = false, require = 0, expect = 6)
    private SearchWorkerManager divine$itsOwnSearch(SearchWorkerManager shared, @Local(argsOnly = true) ItemStack stack) {
        if (!ExplorersCompassFixes.ownSearch()) return shared;
        if (Compasses.own(stack) instanceof SearchWorkerManager own) return own;
        SearchWorkerManager made = new SearchWorkerManager();
        Compasses.setOwn(stack, made);
        ExplorersCompassFixes.gotItsOwn();
        return made;
    }

    /**
     * The same where a search's answer is written (found; not found, and on to the compass's next kind of placement):
     * the compass's own list, which exists while its search runs. A compass with none (its player left a moment ago)
     * gets the item's one list, empty with this fix on: nothing is started for it and nothing is kept.
     */
    @ModifyExpressionValue(method = {"succeed", "fail"},
            at = @At(value = "FIELD", target = WORKERS, opcode = Opcodes.GETFIELD, remap = false), remap = false, require = 0, expect = 3)
    private SearchWorkerManager divine$itsOwnSearchAnswered(SearchWorkerManager shared, @Local(argsOnly = true) ItemStack stack) {
        if (!ExplorersCompassFixes.ownSearch()) return shared;
        return Compasses.own(stack) instanceof SearchWorkerManager own ? own : shared;
    }

    /**
     * A sneaking right-click stops "the" search: on the server, the search of the compass in that hand (none: the
     * item's one list, which is empty); on the client's thread nothing of the server's is touched. The method is the
     * game's own Item.use, which the mod's jar holds under the game's runtime name: both names are given.
     */
    @ModifyExpressionValue(method = {"use", "m_7203_"},
            at = @At(value = "FIELD", target = WORKERS, opcode = Opcodes.GETFIELD, remap = false), remap = false, require = 0, expect = 2)
    private SearchWorkerManager divine$itsOwnSearchStopped(SearchWorkerManager shared, @Local(argsOnly = true) Level level, @Local(argsOnly = true) Player player,
                                                           @Local(argsOnly = true) InteractionHand hand) {
        if (level.isClientSide() || !ExplorersCompassFixes.ownSearch()) return shared;
        return Compasses.own(player.getItemInHand(hand)) instanceof SearchWorkerManager own ? own : shared;
    }

    // ------------------------------------------------------------------ notes at the start of a search

    @WrapMethod(method = "searchForStructure", remap = false, require = 0, expect = 1)
    private void divine$searchBegins(ServerLevel level, Player player, BlockPos pos, ResourceLocation structureOrGroup, boolean group, ItemStack stack,
                                     Operation<Void> original) {
        ExplorersCompassFixes.begins(stack, level, null);
        original.call(level, player, pos, structureOrGroup, group, stack);
    }

    /** "Search for next" reads what the compass found from its data and then writes the group over it: what it read is noted first. */
    @WrapMethod(method = "searchForNextStructure", remap = false, require = 0, expect = 1)
    private void divine$searchForNextBegins(ServerLevel level, Player player, BlockPos pos, ItemStack stack, Operation<Void> original) {
        CompoundTag tag = stack.getTag();
        String found = tag == null ? "" : tag.getString("StructureKey");
        if (!found.isEmpty()) ExplorersCompassFixes.begins(stack, level, found);
        original.call(level, player, pos, stack);
    }

    // ------------------------------------------------------------------ a search begun again

    /**
     * The player has joined carrying this compass. One that says "Searching" is asked to search again: the same
     * structure or group, or the same "search for next" (with what it was the next of put back, as the compass had it
     * when that search began). A compass whose search can't be begun again (begun in another dimension than the player
     * is in now, or for something no longer in the game) is set idle, so it never says "Searching" with nothing behind it.
     */
    @Override
    public void divine$resume(ServerPlayer player, ItemStack compass) {
        if (!ExplorersCompassFixes.searchResumes()) return;
        CompoundTag tag = compass.getTag();
        if (tag == null || tag.getInt("State") != ExplorersCompassFixes.STATE_SEARCHING) return;
        ServerLevel level = player.serverLevel();
        boolean next = tag.getBoolean(Compasses.NEXT);
        String what = tag.getString(next ? Compasses.NEXT_OF : "StructureKey");
        ResourceLocation id = what.isEmpty() ? null : ResourceLocation.tryParse(what);
        if (id == null || Compasses.elsewhere(compass, level)) {
            tag.putInt("State", ExplorersCompassFixes.STATE_INACTIVE);
            return;
        }
        int levels = player.experienceLevel, total = player.totalExperience;
        float progress = player.experienceProgress;
        try {
            if (next) {
                tag.putString("StructureKey", what);
                this.searchForNextStructure(level, player, player.blockPosition(), compass);
            } else {
                this.searchForStructure(level, player, player.blockPosition(), id, tag.getBoolean("IsGroup"), compass);
            }
            ExplorersCompassFixes.resumed(player.getGameProfile().getName(), what);
        } catch (RuntimeException | LinkageError error) {
            tag.putInt("State", ExplorersCompassFixes.STATE_INACTIVE);
            DivinePatches.LOG.error("divine_patches: Explorer's Compass: {}'s search for {} could not be begun again; the compass is set idle",
                    player.getGameProfile().getName(), what, error);
        } finally {
            player.experienceLevel = levels; // the search was paid for when it was first asked
            player.totalExperience = total;
            player.experienceProgress = progress;
        }
    }
}
