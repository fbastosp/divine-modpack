package divine.worldgen.mixin;

import com.mojang.datafixers.util.Pair;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.OverworldBiomeBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.function.Consumer;

/** Vanilla's overworld biome layout as the game builds it, with what mods add to it in code. */
@Mixin(OverworldBiomeBuilder.class)
public interface OverworldBiomeBuilderInvoker {
    @Invoker("addBiomes")
    void divine$addBiomes(Consumer<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> out);
}
