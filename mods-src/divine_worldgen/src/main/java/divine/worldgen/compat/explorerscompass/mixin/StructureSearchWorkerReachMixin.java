package divine.worldgen.compat.explorerscompass.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import divine.worldgen.Reach;
import divine.worldgen.compat.explorerscompass.ExplorersCompassCompat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

import java.util.List;

/**
 * Explorer's Compass 1.4.0's search workers and the reach (Reach, D-083). A worker goes on while hasWork() says so:
 * not stopped, within the compass's own radius (its setting maxRadius, 10,000 blocks) and its own number of spots
 * (maxSamples). Where the design sets a reach for what the worker searches for, that reach stands in for the radius
 * (the farthest among the structures searched together; one with none set counts for the compass's own), the number of
 * spots no longer cuts it short, and the search ends once the design's time is up (the safety stop): the worker is
 * ended there as it ends itself when it finds nothing (its own fail(), which tells the compass "not found" and starts
 * the group's next worker), and hasWork() says no. It is ended by us, at that one place, because the worker only ends
 * itself inside doWork(): were hasWork() just to turn false by the clock, between the worker's own last look and the
 * loop's, the loop would drop it with the compass still on "searching". A search on the server thread keeps the
 * compass's own limits (ExplorersCompassCompat.reach). The two values are changed where the method reads
 * them (the first read after each setting's own field, so another read added to the method can't be taken for them:
 * C-18), and chain with another mod doing the same (C-17). The stronghold's worker has a hasWork() of its own with no
 * radius, and looks at every one of its spots anyway. Optional hooks into another mod (require = 0, C-19), counted by
 * our test tools (expect = 1).
 * Threads: the thread the search runs on (the server thread, or divine_patches' search thread); what it reads of ours
 * are finished tables (C-04), and its own two fields here are that worker's alone.
 */
@Pseudo
@Mixin(targets = "com.chaosthedude.explorerscompass.worker.StructureSearchWorker", remap = false)
public abstract class StructureSearchWorkerReachMixin {
    @Shadow protected ServerLevel level;
    @Shadow protected List<Structure> structureSet;

    /** The worker's own end when it finds nothing. */
    @Shadow protected abstract void fail();

    /** This search's reach from the design: null until first asked; [0] blocks (-1: none set), [1] 1 when some structure has none set. */
    @Unique private int[] divine$reach;
    /** When this search was first asked for its work (System.nanoTime), for the safety stop. */
    @Unique private long divine$started;

    @Unique
    private int[] divine$reach() {
        int[] reach = this.divine$reach;
        if (reach == null) {
            this.divine$started = System.nanoTime();
            this.divine$reach = reach = ExplorersCompassCompat.reach(this.level, this.structureSet);
        }
        return reach;
    }

    /** The radius: the design's reach where one is set. */
    @ModifyExpressionValue(method = "hasWork", remap = false, require = 0, expect = 1,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/common/ForgeConfigSpec$IntValue;get()Ljava/lang/Object;", ordinal = 0, remap = false),
            slice = @Slice(from = @At(value = "FIELD", remap = false,
                    target = "Lcom/chaosthedude/explorerscompass/config/ConfigHandler$General;maxRadius:Lnet/minecraftforge/common/ForgeConfigSpec$IntValue;")))
    private Object divine$radiusFromTheDesign(Object own) {
        int[] reach = this.divine$reach();
        if (reach[0] <= 0) return own;
        return reach[1] == 1 && own instanceof Integer compass ? (Object) Integer.valueOf(Math.max(reach[0], compass)) : (Object) Integer.valueOf(reach[0]);
    }

    /** The number of spots: no limit of the compass's own where a reach is set. */
    @ModifyExpressionValue(method = "hasWork", remap = false, require = 0, expect = 1,
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/common/ForgeConfigSpec$IntValue;get()Ljava/lang/Object;", ordinal = 0, remap = false),
            slice = @Slice(from = @At(value = "FIELD", remap = false,
                    target = "Lcom/chaosthedude/explorerscompass/config/ConfigHandler$General;maxSamples:Lnet/minecraftforge/common/ForgeConfigSpec$IntValue;")))
    private Object divine$spotsFromTheDesign(Object own) {
        return this.divine$reach()[0] > 0 ? (Object) Integer.valueOf(Integer.MAX_VALUE) : own;
    }

    /** The safety stop: once the design's time is up, a search whose reach is set is ended as "not found" and has no more work. */
    @ModifyReturnValue(method = "hasWork", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private boolean divine$untilItsTimeIsUp(boolean work) {
        if (!work || this.divine$reach()[0] <= 0 || !Reach.timeUp(this.divine$started)) return work;
        ExplorersCompassCompat.timeUp(this.level, this.structureSet, this.divine$started);
        this.fail(); // the worker's own end: it sets finished, so asked again hasWork() says no by itself (work was true: not finished yet)
        return false;
    }
}
