package divine.worldgen;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;

/** Which dimension a chunk generator belongs to (structure placement only sees the generator). Each level has its own. */
public final class Dimensions {
    private static final Map<ChunkGenerator, ResourceKey<Level>> BY_GENERATOR = Collections.synchronizedMap(new IdentityHashMap<>());

    private Dimensions() { }

    static void register(ServerLevel level) { BY_GENERATOR.put(level.getChunkSource().getGenerator(), level.dimension()); }

    static void unregister(ServerLevel level) { BY_GENERATOR.remove(level.getChunkSource().getGenerator()); }

    public static ResourceKey<Level> of(ChunkGenerator generator) { return BY_GENERATOR.get(generator); }
}
