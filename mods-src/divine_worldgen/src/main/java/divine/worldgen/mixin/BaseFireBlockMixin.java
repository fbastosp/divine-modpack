package divine.worldgen.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import divine.worldgen.AsOverworld;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Fire in an obsidian frame lights a nether portal in the overworld and the Nether; in an overworld copy too, unless its
 * settings say no (AsOverworld, D-094). Another mod widening the same answer chains with this (C-17).
 */
@Mixin(BaseFireBlock.class)
public abstract class BaseFireBlockMixin {
    @ModifyReturnValue(method = "inPortalDimension", at = @At("RETURN"))
    private static boolean divine$copiesToo(boolean lights, Level level) {
        return lights || AsOverworld.has(level.dimension(), AsOverworld.Part.NETHER_PORTALS);
    }
}
