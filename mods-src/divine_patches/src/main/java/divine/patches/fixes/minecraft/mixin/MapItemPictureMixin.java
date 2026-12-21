package divine.patches.fixes.minecraft.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.patches.fixes.minecraft.MapPictures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A new map's picture, worked out off the server thread (minecraft_map_picture_off_thread; why and how: MapPictures).
 * Three hooks in the game's method that draws it (MapItem.renderBiomePreviewMap, called once for each treasure or
 * explorer map made): around the whole method, where the picture is taken over (its 16,384 biome answers worked out by
 * the game's worker threads; the method itself run later, on the server thread, by MapPictures); and around the two
 * calls that make up one answer (the biome at a place, and whether that biome is water on a map), which while the
 * method is replayed give the answer already worked out instead of asking. Everything else in the method, the colours
 * and what another mod changes in it, runs as the game wrote it. Each wraps, so another mod's hook on the same method
 * or calls chains (C-17); with the switch off, and off the server thread, each runs the game's own.
 * Threads: the server thread (maps are made there).
 */
@Mixin(MapItem.class)
public abstract class MapItemPictureMixin {
    /** The whole method: taken over, or the game's own drawing now. */
    @WrapMethod(method = "renderBiomePreviewMap")
    private static void divine$pictureOffTheServerThread(ServerLevel level, ItemStack map, Operation<Void> original) {
        if (!MapPictures.take(level, map, (l, m) -> original.call(l, m))) original.call(level, map);
    }

    /** The biome at one of the picture's places: not asked while the method is replayed (its answer is there already; a stand-in biome is given). */
    @WrapOperation(method = "renderBiomePreviewMap", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;getBiome(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;"))
    private static Holder<Biome> divine$biomeNotAskedAgain(ServerLevel level, BlockPos place, Operation<Holder<Biome>> original) {
        return MapPictures.replaying() ? MapPictures.standInBiome() : original.call(level, place);
    }

    /** Whether that biome is water on a map: while the method is replayed, the answer worked out off the server thread, in the order the method asks. */
    @WrapOperation(method = "renderBiomePreviewMap", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/Holder;is(Lnet/minecraft/tags/TagKey;)Z"))
    private static boolean divine$waterFromThePicture(Holder<Biome> biome, TagKey<Biome> water, Operation<Boolean> original) {
        return MapPictures.replaying() ? MapPictures.nextIsWater() : original.call(biome, water);
    }
}
