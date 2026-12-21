package divine.worldgen.compat.explorerscompass.mixin;

import divine.worldgen.compat.explorerscompass.ExplorersCompassCompat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/**
 * Explorer's Compass 1.4.0's searches (D-081, D-083): every search begins in SearchWorkerManager.createWorkers, which
 * makes a worker for each kind of placement the structures asked for have in the dimension. The structures that can't
 * exist there right now (locked by a stage, at 0 and never placed, switched off by a mod: Searches) are taken out of
 * what it is given, so nothing is walked for them: with no worker left the compass answers "not found" at once, as the
 * game's own search does. It changes the method's own argument, as the hook on the game's search does. An optional hook
 * into another mod (require = 0, C-19), counted by our test tools (expect = 1).
 * Threads: the server thread.
 */
@Pseudo
@Mixin(targets = "com.chaosthedude.explorerscompass.worker.SearchWorkerManager", remap = false)
public abstract class SearchWorkerManagerMixin {
    @ModifyVariable(method = "createWorkers", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false, require = 0, expect = 1)
    private List<Structure> divine$onlyWhatCanExist(List<Structure> asked, ServerLevel level) {
        return ExplorersCompassCompat.searchable(level, asked);
    }
}
