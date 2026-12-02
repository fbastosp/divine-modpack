package divine.worldgen.mixin;

import divine.worldgen.ModScope;
import divine.worldgen.Rules;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * New land is decorated through here: features and structure pieces place their blocks and creatures in a
 * WorldGenRegion. Whatever places them, a block or creature of a mod the rules keep out of this dimension (left out,
 * or locked behind a stage) doesn't go in (D-029). This catches what has no id of its own to gate: a library's
 * nameless feature working for a mod (Zeta for Quark), a block a mod adds to a vanilla structure. The ground itself
 * (terrain and biome surfaces) isn't placed through here.
 */
@Mixin(WorldGenRegion.class)
public abstract class WorldGenRegionMixin {
    @Shadow @Final private ServerLevel level;
    @Unique private ResourceKey<Level> divine$dim;

    @Unique
    private ResourceKey<Level> divine$dim() {
        ResourceKey<Level> d = divine$dim;
        if (d == null) divine$dim = d = level.dimension(); // asked from here, a copy answers with its real name
        return d;
    }

    @Inject(method = "setBlock", at = @At("HEAD"), cancellable = true)
    private void divine$keepOutBlock(BlockPos pos, BlockState state, int flags, int recursion, CallbackInfoReturnable<Boolean> cir) {
        if (Rules.active() && !ModScope.mayGenerate(divine$dim(), state)) cir.setReturnValue(false);
    }

    @Inject(method = "addFreshEntity", at = @At("HEAD"), cancellable = true)
    private void divine$keepOutCreature(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (Rules.active() && !ModScope.mayGenerate(divine$dim(), entity)) cir.setReturnValue(false);
    }
}
