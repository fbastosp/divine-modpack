package divine.worldgen.mixin;

import com.mojang.datafixers.util.Pair;
import divine.worldgen.TerraBlenderCompat;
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
 * TerraBlender's vanilla region (and its "modified vanilla" regions) rebuild vanilla's layout with this builder,
 * which carries the biomes mods add to it in code (Galosphere's caves). While TerraBlender lays out a dimension that
 * mustn't have some mods' biomes, the points of those biomes are dropped on their way out.
 */
@Mixin(OverworldBiomeBuilder.class)
public abstract class OverworldBiomeBuilderMixin {
    @ModifyVariable(method = "addBiomes", at = @At("HEAD"), argsOnly = true)
    private Consumer<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> divine$onlyAllowedBiomes(Consumer<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> out) {
        Predicate<String> keep = TerraBlenderCompat.biomeFilter();
        if (keep == null) return out;
        return p -> { if (keep.test(p.getSecond().location().getNamespace())) out.accept(p); };
    }
}
