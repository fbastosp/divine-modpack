package divine.patches.fixes.minecraft.mixin;

import divine.patches.fixes.minecraft.SearchesOffThread;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A structure search off the server thread stops with its server, whoever walks its spots
 * (minecraft_search_stops_with_server; why and how: SearchesOffThread). The game's own search is looked at before each
 * spot (ChunkGeneratorSearchStopMixin); a mod's own loop over a structure's spots (a compass mod's search on our search
 * thread, a library's search added to the game's) doesn't pass there, but every such loop asks the game's check for
 * each spot, here. Only a thread listed as a search off the server thread is ever stopped; for any other thread this is
 * one lookup. Threads: any thread that searches.
 */
@Mixin(StructureCheck.class)
public abstract class StructureCheckSearchStopMixin {
    @Inject(method = "checkStart", at = @At("HEAD"))
    private void divine$stopWithServer(ChunkPos spot, Structure structure, boolean skipKnown, CallbackInfoReturnable<StructureCheckResult> cir) {
        SearchesOffThread.checkStoppingHere();
    }
}
