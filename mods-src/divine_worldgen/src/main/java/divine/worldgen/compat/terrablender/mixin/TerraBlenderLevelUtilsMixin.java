package divine.worldgen.compat.terrablender.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.worldgen.compat.terrablender.TerraBlenderCompat;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Marks the level stem TerraBlender is setting up, so its region list can be narrowed for a copy, and once it has built
 * the dimension's trees (one per region), has the dimension's biome values put into them (TerraBlenderCompat). Checked
 * against TerraBlender 3.0.1.10.
 */
@Pseudo
@Mixin(targets = "terrablender.util.LevelUtils", remap = false)
public abstract class TerraBlenderLevelUtilsMixin {
    /**
     * Around the whole of initializeBiomes: the mark is taken back whatever leaves the method (C-06). Server thread,
     * while the levels are made (at "about to start", before any level exists).
     */
    @WrapMethod(method = "initializeBiomes", remap = false, require = 0, expect = 1)
    private static void divine$whileLayingOut(RegistryAccess access, Holder<DimensionType> type, ResourceKey<LevelStem> stem, ChunkGenerator generator, long seed,
                                              Operation<Void> original) {
        TerraBlenderCompat.enter(stem);
        try {
            original.call(access, type, stem, generator, seed);
            TerraBlenderCompat.afterSetUp(access, type, stem, generator); // its trees are built: the biome values go in now
        } finally {
            TerraBlenderCompat.exit();
        }
    }
}
