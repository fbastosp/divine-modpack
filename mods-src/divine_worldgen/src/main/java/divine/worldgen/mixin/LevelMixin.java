package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import divine.worldgen.ModScope;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * "Which dimension is this?": a copy answers "the overworld" to the code of the mods it answers so to (ModScope).
 * One flag is read on every call; the rest runs only while some copy may have to answer that way.
 */
@Mixin(Level.class)
public abstract class LevelMixin {
    /**
     * What the method read from its field, adjusted: another mod adjusting the same read chains with this (C-17). The
     * game's most asked question: one read of a flag, and the value handed back. Any thread.
     */
    @ModifyExpressionValue(method = "dimension", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/Level;dimension:Lnet/minecraft/resources/ResourceKey;"))
    private ResourceKey<Level> divine$view(ResourceKey<Level> real) {
        return ModScope.viewing ? ModScope.view(real) : real;
    }
}
