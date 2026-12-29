package divine.worldgen.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.CustomSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/** The mobs' own spawners a level runs each tick (phantoms, patrols, ...): the game settles the list when it makes the level (AsOverworld). */
@Mixin(ServerLevel.class)
public interface LevelSpawnersAccessor {
    @Accessor("customSpawners")
    List<CustomSpawner> divine$customSpawners();

    @Mutable
    @Accessor("customSpawners")
    void divine$setCustomSpawners(List<CustomSpawner> spawners);
}
