package divine.worldgen.compat.chaospersists;

import divine.worldgen.Copies;
import divine.worldgen.HookCounts;
import divine.worldgen.Rates;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Chaos Persists' generator, part by part (D-049). Its generator decorates one chunk at a time (ChaosWorld.generate);
 * for each chunk this keeps what each kind of it does there, asked of the general code once per kind and chunk
 * (Rates.runs: 0, 1, or more runs). The hooks (mixin/ChaosWorldMixin and the two gates) then skip a part, let it run, or
 * run it again at once with the same random source (a new roll).
 * <ul>
 * <li>Parts that are methods of their own (crops, plants, hills, rocks): skipped at their start, or run again at their end.</li>
 * <li>Parts written inside one method: the overworld's ores and egg ores (generateOres) are each switched by Chaos
 * Persists' own setting check (ChaosPackConfig.allowOverworldDriedOre and allowOverworldDriedEggs), and run again by
 * calling the method again with only the kinds due another run; the Nether's ores (generateNether) by its ore veins
 * (ChunkOreGenerator.generateBlockOre), and the same way again.</li>
 * </ul>
 * What its plants and hills release afterwards, its own dimensions' decoration (left out of this version: the knobs
 * apply in every other dimension) and its buildings (D-047) stay as the mod makes them. Chaos Persists draws a chunk's
 * parts from one random stream, so a part skipped or run again moves what the parts after it in that chunk land on, as
 * another seed would. Its generator can decorate a neighbouring chunk from inside another's (its structures have the
 * chunks they cover decorated first): a chunk's decisions are kept in a stack.
 */
public final class Generator {
    private Generator() { }

    /** The kinds of its generator a design names under features: "chaospersists:generator/KIND". */
    public enum Kind {
        /** its five ores (uranium, titanium, amethyst, salt, ruby), its ant and termite ores, and the extra vanilla ores it adds, as its own setting groups them; the Nether's lava foam and ruby */
        ORES("ores"),
        /** the ores that hold its creatures' eggs */
        EGG_ORES("egg_ores"),
        /** strawberries, corn, tomatoes, vegetables */
        CROPS("crops"),
        /** the plants that release butterflies, moths, fireflies and mosquitos */
        PLANTS("plants"),
        /** the ant and termite hills */
        HILLS("hills"),
        /** its rocks (creatures it places in rivers, windswept hills and deserts) */
        ROCKS("rocks");

        public final ResourceLocation id;

        Kind(String path) { this.id = new ResourceLocation(ChaosPersistsCompat.MOD, "generator/" + path); }
    }

    private static final int UNDECIDED = Integer.MIN_VALUE, AS_THE_MOD = -1;
    static final int CALLED = 0, SKIPPED = 1, AGAIN = 2;

    /** The generator's own hook (D-028): ran, kept out by the rules, ran in a copy that allows it. */
    public static final HookCounts.Hook GENERATE = HookCounts.hook(ChaosPersistsCompat.MOD + "|generate", "ran", "keptOut", "inCopy");
    public static final HookCounts.Hook RELIGHT = HookCounts.hook(ChaosPersistsCompat.MOD + "|queueChunkRelight", "realName");
    /** The notes its hooks open at a method's start and close at its end, counted (Pairs). */
    public static final divine.worldgen.Pairs.Pair CHUNK = divine.worldgen.Pairs.of(ChaosPersistsCompat.MOD + " generator (generate)"),
            RELIGHT_NAME = divine.worldgen.Pairs.of(ChaosPersistsCompat.MOD + " relight (queueChunkRelight)");

    /** A part's hook: called (where a knob applies), skipped, run again. Named after its kind, so a test knows its factor. */
    public static HookCounts.Hook part(Kind k, String method) { return HookCounts.hook(k.id + "|" + method, "called", "skipped", "again"); }

    /** One chunk the generator decorates on this thread. */
    private static final class Frame {
        boolean knobs;
        ResourceKey<Level> dim;
        Level level;
        int chunkX, chunkZ;
        long seed;
        final int[] runs = new int[Kind.values().length];
        Holder<Biome> biome;
        /** a part's own extra run under way */
        boolean extraRun;
        /** the pass of generateOres / generateNether under way: 0 none, 1 the first, 2 and up its extra runs */
        int oresPass, netherPass;
    }

    private static final class Frames {
        int depth;
        final Frame[] f = new Frame[16];

        Frames() { for (int i = 0; i < f.length; i++) f[i] = new Frame(); }

        Frame top() { return depth > 0 && depth <= f.length ? f[depth - 1] : null; }
    }

    private static final ThreadLocal<Frames> FRAMES = ThreadLocal.withInitial(Frames::new);

    // ------------------------------------------------------------------ a chunk
    /** The generator starts on a chunk (the rules let it run here): {@code dim} is the level's real dimension. */
    public static void chunkStarts(Level level, ResourceKey<Level> dim, int chunkX, int chunkZ) {
        Frames fs = FRAMES.get();
        fs.depth++;
        Frame fr = fs.top();
        boolean server = !level.isClientSide();
        if (server) {
            GENERATE.count(dim, 0);
            if (Copies.isCopy(dim)) GENERATE.count(dim, 2);
        }
        if (fr == null) return; // nested deeper than kept: that chunk runs as the mod makes it
        // the knobs apply everywhere but in Chaos Persists' own dimensions (its own worlds' decoration: not in this version)
        fr.knobs = server && Rates.hasFeatureRules() && !ChaosPersistsCompat.MOD.equals(dim.location().getNamespace());
        fr.dim = dim;
        fr.level = level;
        fr.chunkX = chunkX;
        fr.chunkZ = chunkZ;
        fr.seed = level instanceof ServerLevel sl ? sl.getSeed() : 0;
        java.util.Arrays.fill(fr.runs, UNDECIDED);
        fr.biome = null;
        fr.extraRun = false;
        fr.oresPass = 0;
        fr.netherPass = 0;
    }

    public static void chunkEnds() {
        Frames fs = FRAMES.get();
        if (fs.depth > 0) fs.depth--;
    }

    /** The rules keep Chaos Persists out here: its generator didn't run on this chunk (D-028). */
    public static void keptOut(ResourceKey<Level> dim) { GENERATE.count(dim, 1); }

    /** A new server tick: nothing of the generator can still be under way on this thread. */
    static void newTick() { FRAMES.get().depth = 0; }

    /** How many times the kind's part runs in the chunk under way: AS_THE_MOD where no knob applies (no rate here). */
    private static int runs(Frame fr, Kind k) {
        int n = fr.runs[k.ordinal()];
        if (n == UNDECIDED) {
            Rates.KindRate r = Rates.kind(fr.dim, k.id);
            n = r == null ? AS_THE_MOD : Rates.runs(r, fr.seed, new ChunkPos(fr.chunkX, fr.chunkZ), r.byBiome() ? biome(fr) : null);
            fr.runs[k.ordinal()] = n;
        }
        return n;
    }

    /** The chunk's biome at its middle, on the land's surface: what a rule limited to biomes is decided by. */
    private static Holder<Biome> biome(Frame fr) {
        if (fr.biome == null) {
            int y = fr.level.getChunk(fr.chunkX, fr.chunkZ).getHeight(Heightmap.Types.WORLD_SURFACE, 8, 8);
            fr.biome = fr.level.getBiome(new BlockPos((fr.chunkX << 4) + 8, y, (fr.chunkZ << 4) + 8));
        }
        return fr.biome;
    }

    // ------------------------------------------------------------------ parts that are methods of their own
    /** A part is about to run (its method's start): false to skip it. */
    public static boolean partStarts(Kind k, HookCounts.Hook hook) {
        Frame fr = FRAMES.get().top();
        if (fr == null || !fr.knobs || fr.extraRun) return true; // no knob, or one of its own extra runs
        if (fr.netherPass > 1) return false; // an extra run of the Nether's ores: the other parts ran in the first
        hook.count(fr.dim, CALLED);
        if (runs(fr, k) != 0) return true;
        hook.count(fr.dim, SKIPPED);
        return false;
    }

    /** A part ran (its method's end): how many more times to run it now (0 but for its first run). */
    public static int partMore(Kind k, HookCounts.Hook hook) {
        Frame fr = FRAMES.get().top();
        if (fr == null || !fr.knobs || fr.extraRun || fr.netherPass > 1) return 0;
        int n = runs(fr, k);
        if (n <= 1) return 0;
        hook.add(fr.dim, AGAIN, n - 1);
        return n - 1;
    }

    /** A part's extra runs start or end (its method called again by its hook). */
    public static void extraRun(boolean on) {
        Frame fr = FRAMES.get().top();
        if (fr != null) fr.extraRun = on;
    }

    // ------------------------------------------------------------------ the overworld's ores (generateOres)
    /** generateOres starts: false to skip it (neither of its kinds runs in this chunk). */
    public static boolean oresStarts(HookCounts.Hook egg, HookCounts.Hook ores) {
        Frame fr = FRAMES.get().top();
        if (fr == null || !fr.knobs || fr.oresPass > 0) return true; // no knob, or one of its own extra passes
        int e = runs(fr, Kind.EGG_ORES), o = runs(fr, Kind.ORES);
        egg.count(fr.dim, CALLED);
        ores.count(fr.dim, CALLED);
        if (e == 0) egg.count(fr.dim, SKIPPED);
        if (o == 0) ores.count(fr.dim, SKIPPED);
        if (passes(e, o) == 0) return false;
        fr.oresPass = 1;
        return true;
    }

    /** The pass of generateOres that just ended (0: none of ours). */
    public static int oresPass() {
        Frame fr = FRAMES.get().top();
        return fr == null || !fr.knobs ? 0 : fr.oresPass;
    }

    /** After its first pass: how many passes in all, counting the extra runs of each kind. */
    public static int oresPasses(HookCounts.Hook egg, HookCounts.Hook ores) {
        Frame fr = FRAMES.get().top();
        int e = runs(fr, Kind.EGG_ORES), o = runs(fr, Kind.ORES);
        if (e > 1) egg.add(fr.dim, AGAIN, e - 1);
        if (o > 1) ores.add(fr.dim, AGAIN, o - 1);
        return passes(e, o);
    }

    public static void setOresPass(int pass) {
        Frame fr = FRAMES.get().top();
        if (fr != null) fr.oresPass = pass;
    }

    private static int passes(int e, int o) { return Math.max(e < 0 ? 1 : e, o < 0 ? 1 : o); }

    /**
     * Chaos Persists asks its own setting whether the overworld's egg ores or ores may generate: true to keep that kind
     * out of the pass of generateOres under way (it has fewer runs here than this pass).
     */
    public static boolean gateOff(Kind k) {
        Frame fr = FRAMES.get().top();
        if (fr == null || !fr.knobs || fr.oresPass == 0) return false;
        int n = runs(fr, k);
        return (n < 0 ? 1 : n) < fr.oresPass;
    }

    // ------------------------------------------------------------------ the Nether's ores (generateNether)
    public static void netherStarts(HookCounts.Hook ores) {
        Frame fr = FRAMES.get().top();
        if (fr == null || !fr.knobs || fr.netherPass > 0) return;
        ores.count(fr.dim, CALLED);
        if (runs(fr, Kind.ORES) == 0) ores.count(fr.dim, SKIPPED);
        fr.netherPass = 1;
    }

    public static int netherPass() {
        Frame fr = FRAMES.get().top();
        return fr == null || !fr.knobs ? 0 : fr.netherPass;
    }

    /** After its first pass: how many passes in all (its ores' runs; its plants and hills ran in the first). */
    public static int netherPasses(HookCounts.Hook ores) {
        Frame fr = FRAMES.get().top();
        int o = runs(fr, Kind.ORES);
        if (o > 1) ores.add(fr.dim, AGAIN, o - 1);
        return Math.max(1, o);
    }

    public static void setNetherPass(int pass) {
        Frame fr = FRAMES.get().top();
        if (fr != null) fr.netherPass = pass;
    }

    /** An ore vein is about to be placed: true to leave it out (the Nether's ores have fewer runs here than this pass). */
    public static boolean netherVeinOff() {
        Frame fr = FRAMES.get().top();
        if (fr == null || !fr.knobs || fr.netherPass == 0) return false;
        int n = runs(fr, Kind.ORES);
        return (n < 0 ? 1 : n) < fr.netherPass;
    }
}
