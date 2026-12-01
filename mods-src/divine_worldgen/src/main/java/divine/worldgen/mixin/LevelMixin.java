package divine.worldgen.mixin;

import divine.worldgen.ModScope;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * "Which dimension is this?": a copy answers "the overworld" to the code of the mods it answers so to (ModScope).
 * One flag is read on every call; the rest runs only while some copy may have to answer that way.
 */
@Mixin(Level.class)
public abstract class LevelMixin {
    @Shadow @Final private ResourceKey<Level> dimension;

    @Redirect(method = "dimension", at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/Level;dimension:Lnet/minecraft/resources/ResourceKey;"))
    private ResourceKey<Level> divine$view(Level self) {
        return ModScope.viewing ? ModScope.view(this.dimension) : this.dimension;
    }
}
