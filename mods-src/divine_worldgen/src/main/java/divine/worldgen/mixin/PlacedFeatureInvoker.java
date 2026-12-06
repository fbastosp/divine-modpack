package divine.worldgen.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** A feature's own placement, run more than once when its rate asks for it (FeatureRuns). */
@Mixin(PlacedFeature.class)
public interface PlacedFeatureInvoker {
    @Invoker("placeWithContext")
    boolean divine$placeWithContext(PlacementContext context, RandomSource random, BlockPos pos);
}
