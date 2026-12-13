package divine.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

/**
 * Mods that generate in code, outside the game's world generation (D-027). Two general mechanisms, for any mod:
 *
 * <b>Keeping a mod out.</b> In a dimension that leaves a mod out, or while a stage locks it, that mod's own blocks and creatures can't appear,
 * however its code places them (a chunk-load routine, a timer). What matters is what is placed, not how. Left alone:
 * what a player or a command does, a block next to one of its own mod (growth, spread, multi-block things), a block
 * changing state, babies, creatures arriving through a portal, anything loaded from disk, and what the copies' portals
 * are made of (the portal library's own blocks: Portals.isLibrarys).
 *
 * <b>Letting a mod work in a copy.</b> Mods ask "is this the overworld?" in code and a copy isn't. To the mods a copy
 * allows, the copy answers that it is: only to calls made from that mod's own code (found by looking at the caller),
 * and only while one of the mod's features, structures or spawn checks runs. (Tried and dropped: answering so all
 * the time for chosen mods. Chaos Persists notes the dimension's name when a chunk loads and later asks the server
 * for the level of that name, so its work went to the real overworld; and looking at the caller on every question
 * cost about 4.5 microseconds.)
 * <p>
 * Threads: every thread keeps its own frames and by-hand count (world generation threads, the server thread); the
 * answers remembered per dimension sit in maps safe for several threads, replaced when the rules change. Every note
 * opened here is closed by a wrapper around the method that opened it (C-06; docs/systems/worldgen.md, section 17).
 */
public final class ModScope {
    private ModScope() { }

    // ------------------------------------------------------------------ what the rules say, remembered
    private static volatile int rulesVersion = -1;
    private static volatile Map<ResourceKey<Level>, Map<Object, Boolean>> excluded = new ConcurrentHashMap<>();

    private static Map<Object, Boolean> byDimension(ResourceKey<Level> dim) {
        if (rulesVersion != Rules.version) {
            synchronized (ModScope.class) {
                if (rulesVersion != Rules.version) { excluded = new ConcurrentHashMap<>(); rulesVersion = Rules.version; }
            }
        }
        return excluded.computeIfAbsent(dim, d -> new ConcurrentHashMap<>());
    }

    /** Whether the rules keep this block or entity type out of this dimension now: its mod is left out there, or locked behind a stage (never vanilla). */
    private static boolean leftOut(ResourceKey<Level> dim, Object thing, ResourceLocation id) {
        Map<Object, Boolean> m = byDimension(dim);
        Boolean b = m.get(thing);
        if (b == null) {
            b = id != null && !"minecraft".equals(id.getNamespace()) && !Portals.isLibrarys(id.getNamespace())
                    && (thing instanceof net.minecraft.world.entity.EntityType<?> type ? SpawnFilter.blocked(type, dim, false)
                    : Rules.blocked(Rules.Kind.FEATURE, dim, id, java.util.List::of, false));
            m.put(thing, b);
        }
        return b;
    }

    // ------------------------------------------------------------------ keeping a mod out
    private static final ThreadLocal<int[]> BY_HAND = ThreadLocal.withInitial(() -> new int[1]);
    private static final Map<ResourceKey<Level>, Map<String, LongAdder>> REFUSED = new ConcurrentHashMap<>();

    private static void refused(ResourceKey<Level> dim, String kind, String mod) {
        Map<String, LongAdder> m = REFUSED.computeIfAbsent(dim, d -> new ConcurrentHashMap<>());
        LongAdder n = m.get(mod);
        if (n == null) n = m.computeIfAbsent(mod, k -> new LongAdder());
        n.increment();
    }
    private static final LongAdder BLOCK_NANOS = new LongAdder(), BLOCK_TIMED = new LongAdder();
    private static long blockChecks;

    /** A player's interaction, a command or a trip through a portal starts on this thread: what it places is left alone. */
    public static void enterByHand() { BY_HAND.get()[0]++; }

    public static void exitByHand() { int[] d = BY_HAND.get(); if (d[0] > 0) d[0]--; }

    /** Whether this block may be put here; false for a left-out mod's block appearing on its own. */
    public static boolean mayPlace(LevelChunk chunk, BlockPos pos, BlockState now) {
        if (!Rules.active()) return true;
        long n = ++blockChecks; // a plain counter: an exact count isn't worth a lock on every block
        if ((n & 1023) != 0) return mayPlace0(chunk, pos, now);
        long t0 = System.nanoTime(); // time one check in 1024: the clock costs as much as the check
        boolean ok = mayPlace0(chunk, pos, now);
        BLOCK_NANOS.add(System.nanoTime() - t0);
        BLOCK_TIMED.increment();
        return ok;
    }

    /** the six directions, copied once: values() makes a new array at every call (C-25) */
    private static final Direction[] DIRECTIONS = Direction.values();

    private static boolean mayPlace0(LevelChunk chunk, BlockPos pos, BlockState now) {
        Level level = chunk.getLevel();
        Block block = now.getBlock();
        ResourceKey<Level> dim = level.dimension();
        Map<Object, Boolean> m = rulesVersion == Rules.version ? excluded.get(dim) : null;
        Boolean known = m == null ? null : m.get(block);
        if (known != null ? !known : !leftOut(dim, block, ForgeRegistries.BLOCKS.getKey(block))) return true;
        if (BY_HAND.get()[0] > 0) return true;
        if (chunk.getBlockState(pos).getBlock() == block) return true;
        String ns = ForgeRegistries.BLOCKS.getKey(block).getNamespace();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Direction d : DIRECTIONS) {
            at.setWithOffset(pos, d);
            LevelChunk c = (at.getX() >> 4) == chunk.getPos().x && (at.getZ() >> 4) == chunk.getPos().z ? chunk
                    : level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
            if (c == null) continue;
            ResourceLocation neighbour = ForgeRegistries.BLOCKS.getKey(c.getBlockState(at).getBlock());
            if (neighbour != null && ns.equals(neighbour.getNamespace())) return true;
        }
        refused(dim, "block", ns);
        return false;
    }

    /** Whether this entity may join the level; false for a left-out mod's creature appearing on its own. */
    public static boolean mayJoin(Level level, Entity entity, boolean loadedFromDisk) {
        if (loadedFromDisk || !Rules.active() || !(entity instanceof Mob)) return true;
        ResourceKey<Level> dim = level.dimension();
        if (!leftOut(dim, entity.getType(), ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()))) return true;
        if (BY_HAND.get()[0] > 0 || (entity instanceof AgeableMob a && a.isBaby())) return true;
        refused(dim, "creature", ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()).getNamespace());
        return false;
    }

    // ------------------------------------------------------------------ keeping a mod out of new land (D-029)
    /**
     * Whether world generation may put this block here. A left-out or locked mod's block is refused whoever places it:
     * a library's nameless feature working for the mod (Zeta for Quark), a piece a mod adds to a vanilla structure.
     */
    public static boolean mayGenerate(ResourceKey<Level> dim, BlockState state) {
        Block block = state.getBlock();
        Map<Object, Boolean> m = rulesVersion == Rules.version ? excluded.get(dim) : null;
        Boolean known = m == null ? null : m.get(block);
        if (known != null ? !known : !leftOut(dim, block, ForgeRegistries.BLOCKS.getKey(block))) return true;
        refused(dim, "block", ForgeRegistries.BLOCKS.getKey(block).getNamespace());
        return false;
    }

    /** The same for a creature placed with new land (a structure's inhabitants). */
    public static boolean mayGenerate(ResourceKey<Level> dim, Entity entity) {
        if (!(entity instanceof Mob) || !leftOut(dim, entity.getType(), ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()))) return true;
        refused(dim, "creature", ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()).getNamespace());
        return false;
    }

    private static final ThreadLocal<ResourceKey<Level>> LAYOUT = new ThreadLocal<>();

    /** A structure is being laid out for this dimension on this thread (its pieces are picked from pools now). */
    public static void enterLayout(ResourceKey<Level> dim) {
        if (dim != null && LAYOUT.get() != null) LAYOUT_OVER.increment(); // the one before never ended (for /divineworldgen pairs)
        LAYOUT.set(dim);
    }

    private static final LongAdder LAYOUT_OVER = new LongAdder();

    public static void exitLayout() { LAYOUT.remove(); }

    public static ResourceKey<Level> layoutDimension() { return LAYOUT.get(); }

    /** Whether the rules keep this whole mod's structure pieces out of this dimension now. */
    public static boolean piecesLeftOut(ResourceKey<Level> dim, String mod) {
        if ("minecraft".equals(mod)) return false;
        Map<Object, Boolean> m = byDimension(dim);
        String key = "pieces:" + mod;
        Boolean b = m.get(key);
        if (b == null) { b = Rules.blocked(Rules.Kind.STRUCTURE, dim, new ResourceLocation(mod, "divine_pool_piece"), java.util.List::of, false); m.put(key, b); }
        return b;
    }

    // ------------------------------------------------------------------ a copy answering as the overworld
    private static final class Frames {
        int depth;
        /** the deepest this thread's stack has been (for /divineworldgen pairs) */
        int deepest;
        final Object[] dim = new Object[16];
        final String[] mod = new String[16];
    }

    /** Every thread's frames, by thread (weak: a thread that ended takes its frames with it), for /divineworldgen pairs. */
    private static final Map<Thread, Frames> ALL_FRAMES = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final ThreadLocal<Frames> FRAMES = ThreadLocal.withInitial(() -> {
        Frames f = new Frames();
        ALL_FRAMES.put(Thread.currentThread(), f);
        return f;
    });
    /** frames a new server tick found still open on the server thread: each is an end that never ran */
    private static final LongAdder CLEARED_AT_TICK = new LongAdder();
    private static final AtomicInteger SCOPED = new AtomicInteger();
    private static volatile Map<String, String> modOfModule;
    private static final StackWalker WALKER = StackWalker.getInstance(Set.of(StackWalker.Option.RETAIN_CLASS_REFERENCE), 6);
    private static final LongAdder VIEW_WALKS = new LongAdder(), VIEW_NANOS = new LongAdder(), VIEW_ANSWERED = new LongAdder();

    /** Read by Level.dimension() on every call: false unless some copy may have to answer as the overworld right now. */
    public static volatile boolean viewing;

    /**
     * Something of this mod (a feature, a structure, a spawn check) starts to run for this dimension on this thread.
     * Always paired with exitScope; a null or vanilla mod, or a dimension that isn't a copy allowing it, pushes an
     * empty frame.
     */
    @SuppressWarnings("unchecked")
    public static void enterScope(ResourceKey<Level> dim, String mod) {
        Frames f = FRAMES.get();
        int top = Math.min(f.depth, f.dim.length) - 1;
        if (mod == null && top >= 0 && f.dim[top] != null) { // a nameless part of something (an inline sub-feature): still its parent's
            dim = (ResourceKey<Level>) f.dim[top];
            mod = f.mod[top];
        }
        boolean real = dim != null && mod != null && !"minecraft".equals(mod) && Copies.isCopy(dim) && !Rules.dimensionExcludes(dim, mod);
        if (f.depth < f.dim.length) { f.dim[f.depth] = real ? dim : null; f.mod[f.depth] = real ? mod : null; }
        f.depth++;
        if (f.depth > f.deepest) f.deepest = f.depth;
        if (real) { SCOPED.incrementAndGet(); viewing = true; }
    }

    /** Inside a scope, a stretch where the dimension must be the real one again (paired with exitScope). */
    public static void suspendScope() {
        Frames f = FRAMES.get();
        if (f.depth < f.dim.length) { f.dim[f.depth] = null; f.mod[f.depth] = null; }
        f.depth++;
        if (f.depth > f.deepest) f.deepest = f.depth;
    }

    /**
     * The dimension a level really is, whatever a copy answers to the code asking: for a hook that runs inside another
     * mod's code (it would be told "the overworld" there, in a copy that allows that mod).
     */
    public static ResourceKey<Level> realDimension(Level level) {
        if (!viewing) return level.dimension();
        suspendScope();
        try { return level.dimension(); } finally { exitScope(); }
    }

    /** A new server tick: nothing can still be running on this thread, whatever an error left behind. */
    public static void newTick() {
        Frames f = FRAMES.get();
        if (f.depth > 0) CLEARED_AT_TICK.add(f.depth);
        while (f.depth > 0) exitScope();
    }

    /**
     * For /divineworldgen pairs: each thread's scope frames. Read from another thread without a lock, so it is exact
     * only while nothing generates (the test waits for that); a frame still open then is an end that never ran.
     */
    static String framesSummary() {
        int threads = 0, deepest = 0, left = 0;
        java.util.StringJoiner where = new java.util.StringJoiner(", ");
        synchronized (ALL_FRAMES) {
            for (Map.Entry<Thread, Frames> e : ALL_FRAMES.entrySet()) {
                Frames f = e.getValue();
                threads++;
                deepest = Math.max(deepest, f.deepest);
                if (f.depth > 0) { left += f.depth; where.add(e.getKey().getName() + " " + f.depth); }
            }
        }
        return "scope frames: " + threads + " threads, deepest " + deepest + " of " + new Frames().dim.length + ", left open now " + left
                + (left > 0 ? " (" + where + ")" : "") + ", found open at a server tick " + CLEARED_AT_TICK.sum() + ", copy scopes open " + SCOPED.get()
                + ", layout notes set over one left behind " + LAYOUT_OVER.sum();
    }

    public static void exitScope() {
        Frames f = FRAMES.get();
        if (f.depth == 0) return;
        f.depth--;
        if (f.depth < f.dim.length && f.dim[f.depth] != null) {
            f.dim[f.depth] = null;
            if (SCOPED.decrementAndGet() == 0) viewing = false;
        }
    }

    /** The dimension a level says it is: the overworld, for a copy asked by the code of a mod it answers so to. */
    public static ResourceKey<Level> view(ResourceKey<Level> real) {
        Frames f = FRAMES.get();
        int top = Math.min(f.depth, f.dim.length) - 1;
        String scoped = top >= 0 && f.dim[top] == real ? f.mod[top] : null;
        if (scoped == null) return real;
        long t0 = System.nanoTime();
        Class<?> caller = WALKER.walk(s -> s.map(StackWalker.StackFrame::getDeclaringClass)
                .filter(c -> c != ModScope.class && !Level.class.isAssignableFrom(c)).findFirst().orElse(null));
        String mod = caller == null ? null : modOf(caller);
        VIEW_WALKS.increment();
        VIEW_NANOS.add(System.nanoTime() - t0);
        if (!actsFor(scoped, mod)) return real;
        VIEW_ANSWERED.increment();
        return Level.OVERWORLD;
    }

    private static final Map<String, Set<String>> REQUIRES = new ConcurrentHashMap<>();

    /** Whether this code works for the scoped mod: the mod's own, or a library the mod requires (Quark generates through Zeta). */
    private static boolean actsFor(String scoped, String caller) {
        if (caller == null) return false;
        if (scoped.equals(caller)) return true;
        if ("minecraft".equals(caller) || "forge".equals(caller)) return false;
        return REQUIRES.computeIfAbsent(scoped, s -> DataStacks.withDependencies(Set.of(s))).contains(caller);
    }

    /** The mod whose jar this class is in, or null. */
    public static String modOfClass(Class<?> c) { return modOf(c); }

    /** The mod whose jar this class is in, or null. */
    private static String modOf(Class<?> c) {
        Map<String, String> m = modOfModule;
        if (m == null) {
            m = new ConcurrentHashMap<>();
            for (var file : ModList.get().getModFiles())
                for (var mod : file.getMods()) m.putIfAbsent(file.moduleName(), mod.getModId());
            modOfModule = m;
        }
        String module = c.getModule().getName();
        return module == null ? null : m.get(module);
    }

    // ------------------------------------------------------------------ what it costs, and what it did
    /**
     * For /divineworldgen cost: what one check costs once Java has warmed the code up, measured here and now on the
     * block at this position (millions of repeats; the counts from play above include the game's cold start).
     */
    public static String benchmark(LevelChunk chunk, BlockPos pos) {
        Level level = chunk.getLevel();
        BlockState state = chunk.getBlockState(pos);
        long sink = 0;
        double place = 0, ask = 0;
        for (int round = 0; round < 3; round++) { // the last round counts
            long t0 = System.nanoTime();
            for (int i = 0; i < 2_000_000; i++) if (mayPlace0(chunk, pos, state)) sink++;
            place = (System.nanoTime() - t0) / 2_000_000.0;
            t0 = System.nanoTime();
            for (int i = 0; i < 5_000_000; i++) sink += level.dimension().hashCode();
            ask = (System.nanoTime() - t0) / 5_000_000.0;
        }
        return String.format(java.util.Locale.ROOT, "warmed up: %.1f ns per block placed, %.1f ns per \"which dimension is this\" (%d)", place, ask, sink & 1);
    }

    /** For /divineworldgen cost. */
    public static String cost() {
        long timed = Math.max(1, BLOCK_TIMED.sum()), walks = Math.max(1, VIEW_WALKS.sum());
        Map<String, Long> refused = new TreeMap<>();
        REFUSED.forEach((dim, m) -> m.forEach((mod, v) -> refused.put(mod + " in " + dim.location(), v.sum())));
        return "block checks " + blockChecks + ", about " + BLOCK_NANOS.sum() / timed + " ns each; overworld answers: looked at the caller "
                + VIEW_WALKS.sum() + " times, about " + VIEW_NANOS.sum() / walks + " ns each, answered overworld " + VIEW_ANSWERED.sum()
                + " times; kept out " + refused;
    }
}
