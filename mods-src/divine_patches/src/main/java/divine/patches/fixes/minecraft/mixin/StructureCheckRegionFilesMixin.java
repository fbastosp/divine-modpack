package divine.patches.fixes.minecraft.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.patches.DivinePatches;
import divine.patches.fixes.minecraft.MinecraftFixes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.ChunkScanAccess;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.io.File;
import java.nio.file.Path;

/**
 * A structure search asks the spots of a structure's grid ring by ring. At a spot in land it doesn't know yet, the game
 * first reads the disk (StructureCheck.tryLoadFromStorage): it opens the spot's region file, and makes an empty one where
 * there is none (RegionFileStorage opens its files with CREATE). Far from explored land that is a file opened and made per
 * spot: one search through all 100 rings of a grid took 111 s and left 42,825 empty files (2026-12-20, vanilla with our
 * mods). Here the read is skipped where no region file holds any land: nothing was ever saved there, and a chunk made in
 * this session is already in the search's own memory (StructureCheck.loadedChunks gets every chunk that reaches its
 * structure starts, made or loaded; it is asked before this read). The answer is then the game's own for "nothing on
 * disk": null. Where the file holds land, the game reads it as before. Switch: minecraft_search_empty_region_files.
 * Threads: the server thread for the game's own searches, a search mod's own threads (Async Locator). The level's region
 * folder is found once and kept; a region file's size is read per spot (one file-system call, no file opened or made).
 */
@Mixin(StructureCheck.class)
public abstract class StructureCheckRegionFilesMixin {
    @Shadow @Final private ChunkScanAccess storageAccess;

    /** this level's region folder; null when its storage isn't the game's own (the fix then steps aside) */
    @Unique private volatile Path divine$folder;
    /** whether divine$folder was looked for */
    @Unique private volatile boolean divine$looked;
    @Unique private static volatile boolean divine$loggedOn;
    @Unique private static volatile boolean divine$loggedAside;

    /** Around the game's read of the disk in checkStart, so another mod's hook on the same call chains with it (C-17). */
    @WrapOperation(method = "checkStart", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/StructureCheck;tryLoadFromStorage(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/levelgen/structure/Structure;ZJ)Lnet/minecraft/world/level/levelgen/structure/StructureCheckResult;"))
    private StructureCheckResult divine$skipLandNeverMade(StructureCheck self, ChunkPos pos, Structure structure, boolean skipKnown, long chunk,
                                                         Operation<StructureCheckResult> original) {
        if (DivinePatches.on(MinecraftFixes.SEARCH_EMPTY_REGION_FILES)) {
            Path folder = divine$regionFolder();
            if (folder != null && new File(folder.toFile(), "r." + pos.getRegionX() + "." + pos.getRegionZ() + ".mca").length() == 0) {
                if (!divine$loggedOn) {
                    divine$loggedOn = true;
                    DivinePatches.LOG.info("divine_patches: a structure search skips the disk where no land was ever made, and makes no empty region files there (minecraft_search_empty_region_files)");
                }
                return null; // the game's own answer for a chunk with nothing on disk
            }
        }
        return original.call(self, pos, structure, skipKnown, chunk);
    }

    /** The folder of this level's region files, found through the game's own storage the first time it is asked. */
    @Unique
    private Path divine$regionFolder() {
        if (divine$looked) return divine$folder;
        Path found = null;
        if (storageAccess instanceof IOWorker worker) found = ((RegionFileStorageAccessor) (Object) ((IOWorkerAccessor) worker).divine$storage()).divine$folder();
        divine$folder = found;
        divine$looked = true;
        if (found == null && !divine$loggedAside) {
            divine$loggedAside = true;
            DivinePatches.LOG.info("divine_patches: a level's chunk storage isn't the game's own ({}); structure searches read the disk there as the game does (minecraft_search_empty_region_files steps aside)",
                    storageAccess == null ? "none" : storageAccess.getClass().getName());
        }
        return found;
    }
}
