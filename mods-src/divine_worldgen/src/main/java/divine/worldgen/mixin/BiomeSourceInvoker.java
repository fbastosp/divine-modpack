package divine.worldgen.mixin;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.stream.Stream;

/**
 * The biomes a map can answer, worked out again from its lists (biome values in the lists, ListValues): a map keeps them once
 * worked out, and an edit of its list in place must not leave a biome listed that can no longer occur (the game's
 * searches would look for it out to their limit, rule T-28).
 */
@Mixin(BiomeSource.class)
public interface BiomeSourceInvoker {
    @Invoker("collectPossibleBiomes")
    Stream<Holder<Biome>> divine$collectPossibleBiomes();
}
