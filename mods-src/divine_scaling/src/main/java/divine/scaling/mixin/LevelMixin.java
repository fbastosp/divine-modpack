package divine.scaling.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.scaling.WorldAge;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla's local difficulty at a place (D-109): the game's own sum, given the world's age by the design instead of the
 * days played and the time somebody has been there (WorldAge). Everything that asks for it follows: what mobs wear, zombie
 * leaders, phantoms, mods' mobs that go by it. The server thread's; a client asks for nothing with it but its own count.
 */
@Mixin(Level.class)
public abstract class LevelMixin {
    @WrapOperation(method = "getCurrentDifficultyAt", at = @At(value = "NEW", target = "net/minecraft/world/DifficultyInstance"))
    private DifficultyInstance divine$worldAge(Difficulty difficulty, long days, long lived, float moon, Operation<DifficultyInstance> original) {
        return original.call(difficulty, WorldAge.days(days), WorldAge.lived(lived), moon);
    }
}
