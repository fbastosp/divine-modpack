package divine.worldgen.compat.explorerscompass.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import divine.worldgen.compat.explorerscompass.ExplorersCompassCompat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * Explorer's Compass 1.4.0's list (D-083): the structures a compass offers, gathered on the server at every right-click
 * (StructureUtils.getAllowedStructureKeys: every structure of the game but its settings' blacklist) and sent to the
 * player's screen. What comes back is cut down to the structures that can exist in that player's dimension right now
 * (ExplorersCompassCompat.listed), so a structure a stage still keeps out is not in the list (D-031). The same method
 * feeds the rest of what the compass sends (each structure's dimensions, its cost), so those follow. It changes the
 * value the method gives back, and chains with another mod doing the same (C-17). An optional hook into another mod
 * (require = 0, C-19), counted by our test tools (expect = 1).
 * Threads: the server thread.
 */
@Pseudo
@Mixin(targets = "com.chaosthedude.explorerscompass.util.StructureUtils", remap = false)
public abstract class StructureUtilsMixin {
    @ModifyReturnValue(method = "getAllowedStructureKeys", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private static List<ResourceLocation> divine$onlyWhatCanExistHere(List<ResourceLocation> gathered, ServerLevel level) {
        return ExplorersCompassCompat.listed(level, gathered);
    }
}
