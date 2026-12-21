package divine.worldgen.compat.naturescompass.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import divine.worldgen.compat.naturescompass.NaturesCompassCompat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/**
 * Nature's Compass 1.12.0's list (D-083): the biomes a compass offers, gathered on the server at every right-click
 * (BiomeUtils.getAllowedBiomeKeys: every biome of the game but its settings' blacklist) and sent to the player's
 * screen. What comes back is cut down to the biomes that player's dimension can hold (NaturesCompassCompat.listed).
 * The same method feeds the rest of what the compass sends (each biome's dimensions, its cost), so those follow. Only
 * on the server: the client calls nothing here that we change. It changes the value the method gives back, and chains
 * with another mod doing the same (C-17). An optional hook into another mod (require = 0, C-19), counted by our test
 * tools (expect = 1).
 * Threads: the server thread.
 */
@Pseudo
@Mixin(targets = "com.chaosthedude.naturescompass.util.BiomeUtils", remap = false)
public abstract class BiomeUtilsMixin {
    @ModifyReturnValue(method = "getAllowedBiomeKeys", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private static List<ResourceLocation> divine$onlyWhatThisDimensionHolds(List<ResourceLocation> gathered, Level level) {
        return level instanceof ServerLevel server ? NaturesCompassCompat.listed(server, gathered) : gathered;
    }
}
