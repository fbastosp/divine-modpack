package divine.worldgen.mixin;

import com.mojang.datafixers.util.Pair;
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

import java.util.Arrays;
import java.util.Comparator;

/**
 * Blueprint (the library behind Atmospheric, Environmental and the other Abnormals biome mods) picks a dimension's
 * biome slice by walking its slices in list order, and builds that list in a hash order that changes every time the
 * game starts. So the same world got a different slice layout after each restart, and new land could meet old land
 * at a seam. The slices are put in a fixed order (by id) as soon as the biome source is made; nothing before that
 * depends on their order.
 * <p>
 * Blueprint also lays its slices out from the world seed and the dimension's name. A copy has another name and may
 * have its own seed, so a mod's biomes fell in other places than in the mod's own overworld (D-030). A copy's slices
 * are laid out from the copy's seed and the overworld's name: the same seed gives the same biome layout.
 */
@Pseudo
@Mixin(targets = "com.teamabnormals.blueprint.common.world.modification.ModdedBiomeSource", remap = false)
public abstract class BlueprintSliceOrderMixin {
    private static volatile boolean divine$logged;

    @Shadow(remap = false) @Final private Pair[] slices;
    @Shadow(remap = false) @Final @Mutable private long slicesSeed;
    @Shadow(remap = false) @Final @Mutable private long slicesZoomSeed;

    @Inject(method = "<init>", at = @At("RETURN"), remap = false, require = 0)
    private void divine$fixedSliceOrder(CallbackInfo ci) {
        Arrays.sort(this.slices, Comparator.comparing(p -> String.valueOf(((Pair<?, ?>) p).getFirst())));
        if (!divine$logged) {
            divine$logged = true;
            com.mojang.logging.LogUtils.getLogger().info("divine_worldgen: Blueprint's biome slices put in a fixed order (by id), so their layout no longer changes between restarts");
        }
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
