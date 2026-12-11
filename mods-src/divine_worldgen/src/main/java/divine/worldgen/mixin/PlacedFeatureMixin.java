package divine.worldgen.mixin;

import divine.worldgen.FeatureRuns;
import divine.worldgen.Rates;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Consumer;

/**
 * Feature amounts by stage (step 6). placeWithBiomeCheck is how a chunk's decoration places each feature of its biomes
 * (ores, plants, mods' decorations and the buildings some mods place as features); a feature with a rate in this
 * dimension is placed through FeatureRuns instead: its own placement run as many times as the rate asks, each place it
 * picks kept with the rest of the chance. Everything else (commands, saplings, features inside structures, nested
 * features) goes through place() and is untouched.
 */
@Mixin(PlacedFeature.class)
public abstract class PlacedFeatureMixin {
    @Inject(method = "placeWithBiomeCheck", at = @At("HEAD"), cancellable = true)
    private void divine$rate(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (!Rates.hasFeatureRules() || !(level instanceof WorldGenRegion region)) return;
        PlacedFeature self = (PlacedFeature) (Object) this;
        Rates.FeatureRate rate = Rates.feature(region.getLevel().dimension(), self);
        if (rate != null) cir.setReturnValue(FeatureRuns.place(self, rate, level, generator, random, pos));
    }

    /**
     * The places a run picked: kept with their chance when FeatureRuns started the run, as the game does otherwise. Only
     * what each place is handed to changes (one argument of the game's own loop), so another mod changing the same
     * argument chains with it (C-17). World generation threads.
     */
    @ModifyArg(method = "placeWithContext", index = 0, at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;forEach(Ljava/util/function/Consumer;)V"))
    private Consumer<? super BlockPos> divine$keep(Consumer<? super BlockPos> place) {
        return FeatureRuns.keeping(place);
    }
}
