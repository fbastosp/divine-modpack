package divine.patches.fixes.minecraft.mixin;

import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.nio.file.Path;

/** The folder a level's region files live in, for StructureCheckRegionFilesMixin (minecraft_search_empty_region_files). */
@Mixin(RegionFileStorage.class)
public interface RegionFileStorageAccessor {
    @Accessor("folder")
    Path divine$folder();
}
