package divine.worldgen.compat.naturescompass.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import divine.worldgen.Reach;
import divine.worldgen.compat.naturescompass.NaturesCompassCompat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Nature's Compass 1.12.0's search worker, what can't be found and the reach (Reach, D-083). The worker goes on while
 * hasWork() says so: not stopped, within its own radius and its own number of points (both fixed when it is made, from
 * the compass's settings: 10,000 blocks, 50,000 points). Here: a biome the dimension can't hold has no work from the
 * start, so the compass answers "not found" at once; where the design sets a reach for the biome, that reach stands in
 * for the radius, the number of points no longer cuts it short, and once the design's time is up (the safety stop) the
 * worker is ended as it ends itself when it finds nothing (its own fail()). A search on the server thread keeps the
 * compass's own limits (NaturesCompassCompat.search). The two limits are changed where the method reads the worker's own fields (C-18), and chain with
 * another mod doing the same (C-17). Optional hooks into another mod (require = 0, C-19), counted by our test tools
 * (expect = 1).
 * Threads: the thread the search runs on (the server thread, or divine_patches' search thread); what it reads of ours
 * are finished tables (C-04), and its own fields here are that worker's alone.
 */
@Pseudo
@Mixin(targets = "com.chaosthedude.naturescompass.util.BiomeSearchWorker", remap = false)
public abstract class BiomeSearchWorkerReachMixin {
    @Shadow private ServerLevel level;
    @Shadow private ResourceLocation biomeKey;

    /** What this search may do: null until first asked; [0] 1 when the dimension can hold the biome, [1] its reach in blocks (-1: none set). */
    @Unique private int[] divine$search;
    /** When this search was first asked for its work (System.nanoTime), for the safety stop. */
    @Unique private long divine$started;

    /** The worker's own end when it finds nothing (it tells the compass "not found"). */
    @Shadow
    private void fail() { throw new AssertionError("a shadow of Nature's Compass's BiomeSearchWorker.fail()"); }

    @Unique
    private int[] divine$search() {
        int[] search = this.divine$search;
        if (search == null) {
            this.divine$started = System.nanoTime();
            this.divine$search = search = NaturesCompassCompat.search(this.level, this.biomeKey);
        }
        return search;
    }

    /** The radius: the design's reach where one is set. */
    @ModifyExpressionValue(method = "hasWork", remap = false, require = 0, expect = 1,
            at = @At(value = "FIELD", target = "Lcom/chaosthedude/naturescompass/util/BiomeSearchWorker;maxRadius:I", remap = false))
    private int divine$radiusFromTheDesign(int own) {
        int reach = this.divine$search()[1];
        return reach > 0 ? reach : own;
    }

    /** The number of points: no limit of the compass's own where a reach is set. */
    @ModifyExpressionValue(method = "hasWork", remap = false, require = 0, expect = 1,
            at = @At(value = "FIELD", target = "Lcom/chaosthedude/naturescompass/util/BiomeSearchWorker;maxSamples:I", remap = false))
    private int divine$pointsFromTheDesign(int own) {
        return this.divine$search()[1] > 0 ? Integer.MAX_VALUE : own;
    }

    /** No work for a biome the dimension can't hold; and the safety stop for a search whose reach is set. */
    @ModifyReturnValue(method = "hasWork", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private boolean divine$onlyWhatCanBeFound(boolean work) {
        if (!work) return false;
        int[] search = this.divine$search();
        if (search[0] == 0) return false;
        if (search[1] <= 0 || !Reach.timeUp(this.divine$started)) return true;
        // the time is up: the worker is ended here as it ends itself when it finds nothing. It only does that inside
        // doWork(): were hasWork() just to turn false by the clock, between the worker's own last look and the loop's,
        // the loop would drop it with the compass still on "searching". fail() sets finished, so asked again
        // hasWork() says no by itself (work was true: not finished yet)
        NaturesCompassCompat.timeUp(this.level, this.biomeKey, this.divine$started);
        this.fail();
        return false;
    }
}
