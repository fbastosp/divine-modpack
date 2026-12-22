package divine.patches.fixes.naturescompass.mixin;

import com.chaosthedude.naturescompass.util.BiomeSearchWorker;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import divine.patches.DivinePatches;
import divine.patches.fixes.naturescompass.NaturesCompassFixes;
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
 * Our hooks on Nature's Compass 1.12.0's item, one fix each (NaturesCompassFixes; with a switch off, each hands back
 * what the mod wrote).
 * <ul>
 * <li><b>What a search writes into the compass</b> (naturescompass_search_off_thread): found (with the place), not
 * found, and how far it has looked. The search worker calls these three methods; a search on our thread must not change
 * an item the server thread may be saving or sending at that moment, so there each call is sent to the server thread
 * (SearchThread.onServerThread: dropped once the search was stopped or the server stops). Called on the server thread
 * they run at once.</li>
 * <li><b>A search of its own for each compass</b> (naturescompass_search_per_compass): the item keeps one search worker
 * (its field worker) for every compass on the server. Where the item's code makes a worker for a compass, that worker is
 * kept as that compass's own (Compasses.setOwn); where it reads the field for a compass (to stop the search before a
 * new one, to start the new one), it is given that compass's own instead. The field itself is still written as the mod
 * writes it and no longer read for anything. On the client (in single player the client's right-click runs on the same
 * item object) a read gives nothing, so the client's thread never touches a search of the server's.</li>
 * <li><b>Notes at the start of a search</b> (for the next two): the dimension, and whether it is a "search for next"
 * (Compasses.begins).</li>
 * <li><b>A search begun again when its player joins</b> (naturescompass_search_resumes; Compasses.Resumable): a compass
 * that says "Searching" has no search behind it then; the same search is asked for again through the item's own
 * methods, from where the player stands, and the levels it costs are given back.</li>
 * </ul>
 * Every hook wraps or changes a value, so another mod's hook at the same place chains (C-17). Optional hooks into
 * another mod (require = 0), counted by our test tools (expect). Threads: the server thread, a search thread for the
 * three writes, and the client's thread for a right-click in single player.
 */
@Pseudo
@Mixin(targets = "com.chaosthedude.naturescompass.items.NaturesCompassItem", remap = false)
public abstract class NaturesCompassItemMixin implements Compasses.Resumable {
    private static final String WORKER = "Lcom/chaosthedude/naturescompass/items/NaturesCompassItem;worker:Lcom/chaosthedude/naturescompass/util/BiomeSearchWorker;";

    @Shadow
    public abstract void searchForBiome(ServerLevel level, Player player, ResourceLocation biome, BlockPos pos, ItemStack stack);

    @Shadow
    public abstract void searchForNextBiome(ServerLevel level, Player player, BlockPos pos, ItemStack stack);

    // ------------------------------------------------------------------ what a search writes

    @WrapMethod(method = "succeed", remap = false, require = 0, expect = 1)
    private void divine$foundOnServerThread(ItemStack stack, Player player, ResourceLocation biome, int x, int z, List<BlockPos> found, int samples,
                                            boolean showCoordinates, Operation<Void> original) {
        SearchThread.onServerThread(() -> {
            original.call(stack, player, biome, x, z, found, samples, showCoordinates);
            Compasses.forgetOwn(stack);
        });
    }

    @WrapMethod(method = "fail", remap = false, require = 0, expect = 1)
    private void divine$notFoundOnServerThread(ItemStack stack, Player player, ResourceLocation biome, int radius, int samples, Operation<Void> original) {
        SearchThread.onServerThread(() -> {
            original.call(stack, player, biome, radius, samples);
            Compasses.forgetOwn(stack);
        });
    }

    @WrapMethod(method = "setSearchRadius", remap = false, require = 0, expect = 1)
    private void divine$radiusOnServerThread(ItemStack stack, int radius, Player player, Operation<Void> original) {
        SearchThread.onServerThread(() -> original.call(stack, radius, player));
    }

    // ------------------------------------------------------------------ a search of its own for each compass

    /** The worker the item makes for a compass's search: kept as that compass's own. The server thread. */
    @ModifyExpressionValue(method = {"searchForBiome", "searchForNextBiome"},
            at = @At(value = "NEW", target = "com/chaosthedude/naturescompass/util/BiomeSearchWorker", remap = false), remap = false, require = 0, expect = 2)
    private BiomeSearchWorker divine$itsOwnSearchMade(BiomeSearchWorker made, @Local(argsOnly = true) ItemStack stack) {
        if (NaturesCompassFixes.ownSearch()) {
            Compasses.setOwn(stack, made);
            NaturesCompassFixes.gotItsOwn();
        }
        return made;
    }

    /** The item's one worker, read for a compass: that compass's own (none: nothing to stop). The server thread. */
    @ModifyExpressionValue(method = {"searchForBiome", "searchForNextBiome"},
            at = @At(value = "FIELD", target = WORKER, opcode = Opcodes.GETFIELD, remap = false), remap = false, require = 0, expect = 6)
    private BiomeSearchWorker divine$itsOwnSearch(BiomeSearchWorker shared, @Local(argsOnly = true) ItemStack stack) {
        if (!NaturesCompassFixes.ownSearch()) return shared;
        return Compasses.own(stack) instanceof BiomeSearchWorker own ? own : null;
    }

    /**
     * A sneaking right-click stops "the" search: on the server, the search of the compass in that hand; on the client's
     * thread, none. The method is the game's own Item.use, which the mod's jar holds under the game's runtime name:
     * both names are given.
     */
    @ModifyExpressionValue(method = {"use", "m_7203_"},
            at = @At(value = "FIELD", target = WORKER, opcode = Opcodes.GETFIELD, remap = false), remap = false, require = 0, expect = 2)
    private BiomeSearchWorker divine$itsOwnSearchStopped(BiomeSearchWorker shared, @Local(argsOnly = true) Level level, @Local(argsOnly = true) Player player,
                                                         @Local(argsOnly = true) InteractionHand hand) {
        if (!NaturesCompassFixes.ownSearch()) return shared;
        if (level.isClientSide()) return null;
        return Compasses.own(player.getItemInHand(hand)) instanceof BiomeSearchWorker own ? own : null;
    }

    // ------------------------------------------------------------------ notes at the start of a search

    @WrapMethod(method = "searchForBiome", remap = false, require = 0, expect = 1)
    private void divine$searchBegins(ServerLevel level, Player player, ResourceLocation biome, BlockPos pos, ItemStack stack, Operation<Void> original) {
        NaturesCompassFixes.begins(stack, level, null);
        original.call(level, player, biome, pos, stack);
    }

    @WrapMethod(method = "searchForNextBiome", remap = false, require = 0, expect = 1)
    private void divine$searchForNextBegins(ServerLevel level, Player player, BlockPos pos, ItemStack stack, Operation<Void> original) {
        CompoundTag tag = stack.getTag();
        String found = tag == null ? "" : tag.getString("BiomeKey");
        if (!found.isEmpty()) NaturesCompassFixes.begins(stack, level, found);
        original.call(level, player, pos, stack);
    }

    // ------------------------------------------------------------------ a search begun again

    /**
     * The player has joined carrying this compass. One that says "Searching" is asked to search again: the same biome,
     * or the same "search for next" (the compass's data still holds what that needs). A compass whose search can't be
     * begun again (begun in another dimension than the player is in now, or with nothing usable in its data) is set
     * idle, so it never says "Searching" with nothing behind it.
     */
    @Override
    public void divine$resume(ServerPlayer player, ItemStack compass) {
        if (!NaturesCompassFixes.searchResumes()) return;
        CompoundTag tag = compass.getTag();
        if (tag == null || tag.getInt("State") != NaturesCompassFixes.STATE_SEARCHING) return;
        ServerLevel level = player.serverLevel();
        String what = tag.getString("BiomeKey");
        ResourceLocation id = what.isEmpty() ? null : ResourceLocation.tryParse(what);
        if (id == null || Compasses.elsewhere(compass, level)) {
            tag.putInt("State", NaturesCompassFixes.STATE_INACTIVE);
            return;
        }
        int levels = player.experienceLevel, total = player.totalExperience;
        float progress = player.experienceProgress;
        try {
            if (tag.getBoolean(Compasses.NEXT)) this.searchForNextBiome(level, player, player.blockPosition(), compass);
            else this.searchForBiome(level, player, id, player.blockPosition(), compass);
            NaturesCompassFixes.resumed(player.getGameProfile().getName(), what);
        } catch (RuntimeException | LinkageError error) {
            tag.putInt("State", NaturesCompassFixes.STATE_INACTIVE);
            DivinePatches.LOG.error("divine_patches: Nature's Compass: {}'s search for {} could not be begun again; the compass is set idle",
                    player.getGameProfile().getName(), what, error);
        } finally {
            player.experienceLevel = levels; // the search was paid for when it was first asked
            player.totalExperience = total;
            player.experienceProgress = progress;
        }
    }
}
