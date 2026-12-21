package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import divine.worldgen.CopyTags;
import divine.worldgen.Rates;
import divine.worldgen.Reach;
import it.unimi.dsi.fastutil.longs.Long2BooleanFunction;
import it.unimi.dsi.fastutil.longs.Long2BooleanMap;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * /locate, explorer maps, eyes of ender, dolphins and other mods' compasses predict a structure's spots before generating
 * them. In a copy, with vanilla's own tags (CopyTags). With rarity by stage (step 6), a spot in land not decided yet that
 * the structure gives up is answered "not here" at once, before the game's own prediction (its generation point and
 * biome: for a village its whole layout), so a search pays a lookup there, not the prediction, and doesn't generate land
 * only to find it empty. Land already decided answers from what it holds, as before (the game reads it first).
 * Threads: the server thread for the game's searches; a mod moving searches off it (Async Locator) runs this on its own
 * thread. Both read only the finished tables of Rates (C-04).
 */
@Mixin(StructureCheck.class)
public abstract class StructureCheckMixin {
    @Shadow @Final private ResourceKey<Level> dimension;
    @Shadow @Final private long seed;

    /**
     * Each spot a search checks, whoever walks the spots (the game's own search, a mod's own loop through the game's
     * check): a search whose reach the design sets stops here once its time is up (Reach, D-083). One thread-local read
     * for any other search.
     */
    @Inject(method = "checkStart", at = @At("HEAD"))
    private void divine$searchTimeUp(ChunkPos pos, Structure structure, boolean skipKnown, CallbackInfoReturnable<StructureCheckResult> cir) {
        Reach.checkTime();
    }

    /** Around the game's read of the structure's biomes, so another mod wrapping the same read chains with it (C-17). */
    @WrapOperation(method = "canCreateStructure", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/Structure;biomes()Lnet/minecraft/core/HolderSet;"))
    private HolderSet<Biome> divine$copyBiomes(Structure structure, Operation<HolderSet<Biome>> original) {
        return CopyTags.structureBiomes(this.dimension, structure, original.call(structure));
    }

    /**
     * The rarity draw first: a spot the structure gives up is "not here" without the game's prediction, and the answer
     * isn't remembered (the call that would remember it is skipped), so a stage that later keeps the spot predicts it
     * then. A spot it keeps gets the game's own prediction, remembered per chunk for good as the game does; the draw
     * is asked again every time, so a stage changing a structure's rate never leaves a stale answer behind (D-045).
     */
    @WrapOperation(method = "checkStart", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/longs/Long2BooleanMap;computeIfAbsent(JLit/unimi/dsi/fastutil/longs/Long2BooleanFunction;)Z", remap = false))
    private boolean divine$rarity(Long2BooleanMap map, long key, Long2BooleanFunction predict, Operation<Boolean> original,
                                  @Local(argsOnly = true) ChunkPos pos, @Local(argsOnly = true) Structure structure) {
        if (Rates.hasStructureRules()) {
            Rates.StructureRate rate = Rates.structure(this.dimension, structure);
            if (rate != null && !Rates.available(rate, this.seed, pos)) return false;
        }
        return original.call(map, key, predict); // the game's own remembered prediction, and whatever another mod wrapped around it (C-17)
    }
}
