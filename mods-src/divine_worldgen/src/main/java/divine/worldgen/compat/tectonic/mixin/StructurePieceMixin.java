package divine.worldgen.compat.tectonic.mixin;

import divine.worldgen.compat.tectonic.TectonicCompat;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** An ocean monument's starting box, where a mod's code-side depth change doesn't belong (TectonicCompat). */
@Mixin(StructurePiece.class)
public abstract class StructurePieceMixin {
    @ModifyVariable(method = "<init>(Lnet/minecraft/world/level/levelgen/structure/pieces/StructurePieceType;ILnet/minecraft/world/level/levelgen/structure/BoundingBox;)V",
            at = @At("HEAD"), ordinal = 0, argsOnly = true)
    private static BoundingBox divine$monumentDepth(BoundingBox box, StructurePieceType type) {
        return type == StructurePieceType.OCEAN_MONUMENT_BUILDING ? TectonicCompat.monument(box) : box;
    }
}
