package divine.worldgen.mixin;

import divine.worldgen.Copies;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Blueprint (the library behind Atmospheric, Environmental and the other Abnormals biome mods) lays its biome slices
 * out from the world seed and the dimension's name. A copy has another name and may have its own seed, so a mod's
 * biomes fell in other places than in the mod's own overworld (D-030). A copy's slices are laid out from the copy's
 * seed and the overworld's name: the same seed gives the same biome layout. (Blueprint's slices in an order that
 * changes between restarts is a bug of Blueprint's own, fixed in divine_patches: D-050.)
 */
@Pseudo
@Mixin(targets = "com.teamabnormals.blueprint.common.world.modification.ModdedBiomeSource", remap = false)
public abstract class BlueprintCopySlicesMixin {
    @Shadow(remap = false) @Final @Mutable private long slicesSeed;
    @Shadow(remap = false) @Final @Mutable private long slicesZoomSeed;

    @Inject(method = "<init>", at = @At("RETURN"), remap = false, require = 0)
    private void divine$copyLayout(CallbackInfo ci) {
        // Blueprint: slicesSeed = world seed + 1791510900 + the dimension id's hash; slicesZoomSeed = world seed - 771160217 + that hash
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        long worldSeed = server.getWorldData().worldGenOptions().seed();
        ResourceKey<Level> copy = Copies.copyWithIdHash(this.slicesSeed - 1791510900L - worldSeed);
        if (copy == null) return;
        long seed = Copies.seedFor(copy, worldSeed);
        long overworld = Level.OVERWORLD.location().hashCode();
        this.slicesSeed = seed + 1791510900L + overworld;
        this.slicesZoomSeed = seed - 771160217L + overworld;
        com.mojang.logging.LogUtils.getLogger().info("divine_worldgen: Blueprint's biome slices in {} laid out as in an overworld with the copy's seed", copy.location());
    }
}
