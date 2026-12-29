package divine.scaling.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.scaling.WorldAge;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The same as LevelMixin for the mobs placed while land is made (a monument's guardians, a mansion's illagers): there the
 * game counts only the world's days, since nobody has been in new land, and so does this. World-generation threads: reads
 * one number.
 */
@Mixin(WorldGenRegion.class)
public abstract class WorldGenRegionMixin {
    @WrapOperation(method = "getCurrentDifficultyAt", at = @At(value = "NEW", target = "net/minecraft/world/DifficultyInstance"))
    private DifficultyInstance divine$worldAge(Difficulty difficulty, long days, long lived, float moon, Operation<DifficultyInstance> original) {
        return original.call(difficulty, WorldAge.days(days), lived, moon);
    }
}
