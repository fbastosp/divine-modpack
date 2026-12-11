package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import divine.worldgen.CopyTags;
import divine.worldgen.Rates;
import it.unimi.dsi.fastutil.longs.Long2BooleanFunction;
import it.unimi.dsi.fastutil.longs.Long2BooleanMap;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * /locate, explorer maps, eyes of ender and dolphins predict a structure's spots before generating them. In a copy, with
 * vanilla's own tags (CopyTags). With rarity by stage (step 6), a spot in land not decided yet that the structure would
 * give up is answered "not here" at once, so a search doesn't generate land only to find it empty; land already decided
 * answers from what it holds, as before.
 */
@Mixin(StructureCheck.class)
public abstract class StructureCheckMixin {
    @Shadow @Final private ResourceKey<Level> dimension;
    @Shadow @Final private long seed;

    /** Around the game's read of the structure's biomes, so another mod wrapping the same read chains with it (C-17). */
    @WrapOperation(method = "canCreateStructure", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/Structure;biomes()Lnet/minecraft/core/HolderSet;"))
    private HolderSet<Biome> divine$copyBiomes(Structure structure, Operation<HolderSet<Biome>> original) {
        return CopyTags.structureBiomes(this.dimension, structure, original.call(structure));
    }

    /**
     * The biome prediction is remembered per chunk for good; the rarity draw is applied on top of it every time, so a
     * stage changing a structure's rate never leaves a stale answer behind.
     */
    @WrapOperation(method = "checkStart", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/longs/Long2BooleanMap;computeIfAbsent(JLit/unimi/dsi/fastutil/longs/Long2BooleanFunction;)Z", remap = false))
    private boolean divine$rarity(Long2BooleanMap map, long key, Long2BooleanFunction predict, Operation<Boolean> original,
                                  @Local(argsOnly = true) ChunkPos pos, @Local(argsOnly = true) Structure structure) {
        boolean possible = original.call(map, key, predict); // the game's own remembered prediction, and whatever another mod wrapped around it (C-17)
        if (!possible || !Rates.hasStructureRules()) return possible;
        Rates.StructureRate rate = Rates.structure(this.dimension, structure);
        return rate == null || Rates.available(rate, this.seed, pos);
    }
}
