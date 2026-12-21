package divine.patches.fixes.minecraft.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import divine.patches.fixes.minecraft.StructureTables;
import divine.patches.testing.TablesWitness;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/**
 * Every read and write of a level's structure tables (StructureCheck.loadedChunks and featureChecks) under one lock per
 * level, and nothing else: the slow parts (the disk read, the prediction of a structure's spot) stay outside it, so a
 * search off the server thread and the server thread never meet inside a table, and the server thread never waits on a
 * search (minecraft_search_tables_lock; why and how: StructureTables). Each hook wraps the game's own call or method, so
 * another mod's hook on the same spot chains with it (C-17); with the switch off each runs the game's call as it is.
 * The tables are touched in five places, all here: checkStart (the remembered chunk, and a structure's predictions map),
 * checkStructureInfo (reads a chunk's entry), storeFullResults (a chunk's real starts recorded; its predictions dropped),
 * incrementReference (a map search counting a structure it points at); a structure's predictions map itself is made a
 * locked one (StructureTables.LockedChecks), which keeps the prediction outside the lock and leaves the hooks of other
 * mods on that call (divine_worldgen's rarity draw) running before it, as they do without the fix.
 * Threads: the server thread (new chunks' starts, its own searches); a search mod's threads (Async Locator).
 */
@Mixin(StructureCheck.class)
public abstract class StructureCheckTablesMixin {
    /** This level's lock over its tables. */
    @Unique private final ReentrantLock divine$lock = new ReentrantLock();
    /** The test's witness: how many threads are inside this level's tables right now (TablesWitness, our tests only). */
    @Unique private final AtomicInteger divine$inside = new AtomicInteger();
    /** Makes a structure's predictions map, locked (the game's own makes a plain one); one per level, so nothing is made per call. */
    @Unique private final Function<Object, Object> divine$newChecks = structure -> StructureTables.lockedChecks(this.divine$lock, this.divine$inside);

    /** checkStart: the chunk's remembered structure starts. */
    @WrapOperation(method = "checkStart", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;get(J)Ljava/lang/Object;", remap = false))
    private Object divine$rememberedLocked(Long2ObjectMap<?> loaded, long chunk, Operation<Object> original) {
        boolean on = StructureTables.on();
        if (on) StructureTables.lock(divine$lock);
        try {
            TablesWitness.enter(divine$inside);
            try { return original.call(loaded, chunk); } finally { TablesWitness.exit(divine$inside); }
        } finally { if (on) divine$lock.unlock(); }
    }

    /** checkStart: a structure's predictions map, made if it's the structure's first (locked when the fix is on). */
    @WrapOperation(method = "checkStart", at = @At(value = "INVOKE",
            target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;", remap = false))
    private Object divine$checksLocked(Map<Object, Object> checks, Object structure, Function<Object, Object> make, Operation<Object> original) {
        boolean on = StructureTables.on();
        if (on) StructureTables.lock(divine$lock);
        try {
            TablesWitness.enter(divine$inside);
            try { return original.call(checks, structure, on ? divine$newChecks : make); } finally { TablesWitness.exit(divine$inside); }
        } finally { if (on) divine$lock.unlock(); }
    }

    /** A chunk's entry read (the remembered starts of a chunk, or the ones just read from disk). */
    @WrapMethod(method = "checkStructureInfo")
    private StructureCheckResult divine$infoLocked(Object2IntMap<Structure> starts, Structure structure, boolean skipKnown,
                                                   Operation<StructureCheckResult> original) {
        boolean on = StructureTables.on();
        if (on) StructureTables.lock(divine$lock);
        try {
            TablesWitness.enter(divine$inside);
            try { return original.call(starts, structure, skipKnown); } finally { TablesWitness.exit(divine$inside); }
        } finally { if (on) divine$lock.unlock(); }
    }

    /** A chunk's real structure starts recorded, and its predictions dropped from every structure's map. */
    @WrapMethod(method = "storeFullResults")
    private void divine$storeLocked(long chunk, Object2IntMap<Structure> starts, Operation<Void> original) {
        boolean on = StructureTables.on();
        if (on) StructureTables.lock(divine$lock);
        try {
            TablesWitness.enter(divine$inside);
            try { original.call(chunk, starts); } finally { TablesWitness.exit(divine$inside); }
        } finally { if (on) divine$lock.unlock(); }
    }

    /** A map search counting the structure it points at (skip-known searches: treasure maps, explorer maps, trades). */
    @WrapMethod(method = "incrementReference")
    private void divine$referenceLocked(ChunkPos pos, Structure structure, Operation<Void> original) {
        boolean on = StructureTables.on();
        if (on) StructureTables.lock(divine$lock);
        try {
            TablesWitness.enter(divine$inside);
            try { original.call(pos, structure); } finally { TablesWitness.exit(divine$inside); }
        } finally { if (on) divine$lock.unlock(); }
    }
}
