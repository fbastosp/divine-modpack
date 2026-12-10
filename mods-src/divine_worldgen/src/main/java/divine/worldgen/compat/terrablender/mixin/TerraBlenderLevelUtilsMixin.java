package divine.worldgen.compat.terrablender.mixin;

import divine.worldgen.compat.terrablender.TerraBlenderCompat;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Marks the level stem TerraBlender is setting up, so its region list can be narrowed for a copy (TerraBlenderCompat). */
@Pseudo
@Mixin(targets = "terrablender.util.LevelUtils", remap = false)
public abstract class TerraBlenderLevelUtilsMixin {
    @Inject(method = "initializeBiomes", at = @At("HEAD"), remap = false, require = 0, expect = 1)
    private static void divine$enter(RegistryAccess access, Holder<DimensionType> type, ResourceKey<LevelStem> stem, ChunkGenerator generator, long seed, CallbackInfo ci) {
        TerraBlenderCompat.enter(stem);
    }

    @Inject(method = "initializeBiomes", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private static void divine$exit(RegistryAccess access, Holder<DimensionType> type, ResourceKey<LevelStem> stem, ChunkGenerator generator, long seed, CallbackInfo ci) {
        TerraBlenderCompat.exit();
    }
}
