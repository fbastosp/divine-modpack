package divine.patches.fixes.minecraft.mixin;

import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The region file storage behind a level's chunk I/O, for StructureCheckRegionFilesMixin (minecraft_search_empty_region_files). */
@Mixin(IOWorker.class)
public interface IOWorkerAccessor {
    @Accessor("storage")
    RegionFileStorage divine$storage();
}
