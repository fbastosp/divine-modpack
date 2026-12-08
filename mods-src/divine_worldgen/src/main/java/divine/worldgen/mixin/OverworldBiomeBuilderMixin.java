package divine.worldgen.mixin;

import com.mojang.datafixers.util.Pair;
import divine.worldgen.VanillaLayout;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.OverworldBiomeBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Vanilla's layout as this builder makes it carries the biomes mods add to it in code (Galosphere's caves); a biome
 * library rebuilds it for each dimension it lays out (TerraBlender's vanilla region, for one). While a dimension that
 * mustn't have some mods' biomes is laid out, or Minecraft's own definitions are built, the points of those biomes are
 * dropped on their way out (VanillaLayout).
 */
@Mixin(OverworldBiomeBuilder.class)
public abstract class OverworldBiomeBuilderMixin {
    @ModifyVariable(method = "addBiomes", at = @At("HEAD"), argsOnly = true)
    private Consumer<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> divine$onlyAllowedBiomes(Consumer<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> out) {
        Predicate<String> keep = VanillaLayout.filter();
        if (keep == null) return out;
        return p -> { if (keep.test(p.getSecond().location().getNamespace())) out.accept(p); };
    }
}
