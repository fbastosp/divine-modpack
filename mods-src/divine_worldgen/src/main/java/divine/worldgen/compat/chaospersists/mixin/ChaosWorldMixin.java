package divine.worldgen.compat.chaospersists.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import divine.worldgen.HookCounts;
import divine.worldgen.ModScope;
import divine.worldgen.Rules;
import divine.worldgen.compat.chaospersists.ChaosPersistsCompat;
import divine.worldgen.compat.chaospersists.Generator;
import divine.worldgen.compat.chaospersists.Generator.Kind;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Random;

/**
 * Chaos Persists' generator (ChaosWorld, 0.9.2), the old OreSpawn way: after a chunk is made, its own code decorates
 * it from its own queue (generate), and that code only knows the overworld by name.
 * <ul>
 * <li>generate (D-028): where the rules keep Chaos Persists out (a dimension that leaves it out, or a stage lock), the
 * generator doesn't run at all, so not even the vanilla blocks it places appear; in a copy that allows it, the copy
 * answers "the overworld" to its code while the generator runs (ModScope). The dimension is read as it really is, also
 * for a chunk its structures have decorated from inside another's.</li>
 * <li>Its parts (D-049): before a part runs, Generator says whether to skip it; after, how many more times to run it.</li>
 * </ul>
 */
@Pseudo
@Mixin(targets = "com.astryxion.chaospersists.core.ChaosWorld", remap = false)
public abstract class ChaosWorldMixin {
    @Unique private static final ResourceLocation divine$WORLD_GENERATOR = new ResourceLocation(ChaosPersistsCompat.MOD, "world_generator");

    @Unique private static final HookCounts.Hook divine$STRAWBERRIES = Generator.part(Kind.CROPS, "addStrawberries");
    @Unique private static final HookCounts.Hook divine$CORN = Generator.part(Kind.CROPS, "addCorn");
    @Unique private static final HookCounts.Hook divine$TOMATOES = Generator.part(Kind.CROPS, "addTomatoes");
    @Unique private static final HookCounts.Hook divine$VEGGIES = Generator.part(Kind.CROPS, "addVeggies");
    @Unique private static final HookCounts.Hook divine$BUTTERFLIES = Generator.part(Kind.PLANTS, "addButterfliesAndMoths");
    @Unique private static final HookCounts.Hook divine$MOSQUITOS = Generator.part(Kind.PLANTS, "addMosquitos");
    @Unique private static final HookCounts.Hook divine$NETHER_MOSQUITOS = Generator.part(Kind.PLANTS, "addNetherMosquitos");
    @Unique private static final HookCounts.Hook divine$ANTS = Generator.part(Kind.HILLS, "addAnts");
    @Unique private static final HookCounts.Hook divine$NETHER_ANTS = Generator.part(Kind.HILLS, "addNetherAnts");
    @Unique private static final HookCounts.Hook divine$ROCKS = Generator.part(Kind.ROCKS, "addRocks");
    @Unique private static final HookCounts.Hook divine$EGG_ORES = Generator.part(Kind.EGG_ORES, "generateOres");
    @Unique private static final HookCounts.Hook divine$ORES = Generator.part(Kind.ORES, "generateOres");
    @Unique private static final HookCounts.Hook divine$NETHER_ORES = Generator.part(Kind.ORES, "generateNether");

    @Shadow(remap = false) public abstract void addStrawberries(Level level, RandomSource random, int chunkX, int chunkZ);
    @Shadow(remap = false) public abstract void addCorn(Level level, RandomSource random, int chunkX, int chunkZ);
    @Shadow(remap = false) public abstract void addTomatoes(Level level, RandomSource random, int chunkX, int chunkZ);
    @Shadow(remap = false) public abstract void addVeggies(Level level, RandomSource random, int chunkX, int chunkZ);
    @Shadow(remap = false) public abstract void addButterfliesAndMoths(Level level, RandomSource random, int chunkX, int chunkZ);
    @Shadow(remap = false) public abstract void addMosquitos(Level level, RandomSource random, int chunkX, int chunkZ);
    @Shadow(remap = false) public abstract void addNetherMosquitos(Level level, RandomSource random, int chunkX, int chunkZ);
    @Shadow(remap = false) public abstract void addAnts(Level level, RandomSource random, int chunkX, int chunkZ, int redfreq);
    @Shadow(remap = false) public abstract void addNetherAnts(Level level, RandomSource random, int chunkX, int chunkZ);
    @Shadow(remap = false) public abstract void addRocks(Level level, RandomSource random, int chunkX, int chunkZ);
    @Shadow(remap = false) public abstract void generateOres(Level level, Random random, int chunkX, int chunkZ, LevelChunk chunk);
    @Shadow(remap = false) private void generateNether(Level level, Random random, int chunkX, int chunkZ, LevelChunk chunk) { throw new AssertionError(); }

    // ------------------------------------------------------------------ the generator (D-028)
    /**
     * Around the whole of generate (Chaos Persists 0.9.2): kept out, it doesn't run; otherwise the scope and the chunk's
     * frame are closed whatever leaves the method (C-06). The thread its generator runs on (the server's).
     */
    @WrapMethod(method = "generate", remap = false, require = 0, expect = 1)
    private void divine$whileGenerating(Random random, int chunkX, int chunkZ, Level level, LevelChunk chunk, Object chunkGenerator, Object chunkProvider,
                                        Operation<Void> original) {
        ResourceKey<Level> dim = ModScope.realDimension(level);
        if (!level.isClientSide() && Rules.active() && Rules.blocked(Rules.Kind.FEATURE, dim, divine$WORLD_GENERATOR, List::of, false)) {
            Generator.keptOut(dim);
            return;
        }
        Generator.CHUNK.start();
        ModScope.enterScope(dim, ChaosPersistsCompat.MOD);
        Generator.chunkStarts(level, dim, chunkX, chunkZ);
        try {
            original.call(random, chunkX, chunkZ, level, chunk, chunkGenerator, chunkProvider);
        } finally {
            Generator.chunkEnds();
            ModScope.exitScope();
            Generator.CHUNK.end();
        }
    }

    // ------------------------------------------------------------------ crops
    @Inject(method = "addStrawberries", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$strawberries(Level level, RandomSource random, int x, int z, CallbackInfo ci) { if (!Generator.partStarts(Kind.CROPS, divine$STRAWBERRIES)) ci.cancel(); }

    @Inject(method = "addStrawberries", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$strawberriesAgain(Level level, RandomSource random, int x, int z, CallbackInfo ci) {
        int more = Generator.partMore(Kind.CROPS, divine$STRAWBERRIES);
        if (more <= 0) return;
        Generator.extraRun(true);
        try { for (int i = 0; i < more; i++) this.addStrawberries(level, random, x, z); } finally { Generator.extraRun(false); }
    }

    @Inject(method = "addCorn", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$corn(Level level, RandomSource random, int x, int z, CallbackInfo ci) { if (!Generator.partStarts(Kind.CROPS, divine$CORN)) ci.cancel(); }

    @Inject(method = "addCorn", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$cornAgain(Level level, RandomSource random, int x, int z, CallbackInfo ci) {
        int more = Generator.partMore(Kind.CROPS, divine$CORN);
        if (more <= 0) return;
        Generator.extraRun(true);
        try { for (int i = 0; i < more; i++) this.addCorn(level, random, x, z); } finally { Generator.extraRun(false); }
    }

    @Inject(method = "addTomatoes", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$tomatoes(Level level, RandomSource random, int x, int z, CallbackInfo ci) { if (!Generator.partStarts(Kind.CROPS, divine$TOMATOES)) ci.cancel(); }

    @Inject(method = "addTomatoes", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$tomatoesAgain(Level level, RandomSource random, int x, int z, CallbackInfo ci) {
        int more = Generator.partMore(Kind.CROPS, divine$TOMATOES);
        if (more <= 0) return;
        Generator.extraRun(true);
        try { for (int i = 0; i < more; i++) this.addTomatoes(level, random, x, z); } finally { Generator.extraRun(false); }
    }

    @Inject(method = "addVeggies", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$veggies(Level level, RandomSource random, int x, int z, CallbackInfo ci) { if (!Generator.partStarts(Kind.CROPS, divine$VEGGIES)) ci.cancel(); }

    @Inject(method = "addVeggies", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$veggiesAgain(Level level, RandomSource random, int x, int z, CallbackInfo ci) {
        int more = Generator.partMore(Kind.CROPS, divine$VEGGIES);
        if (more <= 0) return;
        Generator.extraRun(true);
        try { for (int i = 0; i < more; i++) this.addVeggies(level, random, x, z); } finally { Generator.extraRun(false); }
    }

    // ------------------------------------------------------------------ plants
    @Inject(method = "addButterfliesAndMoths", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$butterflies(Level level, RandomSource random, int x, int z, CallbackInfo ci) { if (!Generator.partStarts(Kind.PLANTS, divine$BUTTERFLIES)) ci.cancel(); }

    @Inject(method = "addButterfliesAndMoths", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$butterfliesAgain(Level level, RandomSource random, int x, int z, CallbackInfo ci) {
        int more = Generator.partMore(Kind.PLANTS, divine$BUTTERFLIES);
        if (more <= 0) return;
        Generator.extraRun(true);
        try { for (int i = 0; i < more; i++) this.addButterfliesAndMoths(level, random, x, z); } finally { Generator.extraRun(false); }
    }

    @Inject(method = "addMosquitos", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$mosquitos(Level level, RandomSource random, int x, int z, CallbackInfo ci) { if (!Generator.partStarts(Kind.PLANTS, divine$MOSQUITOS)) ci.cancel(); }

    @Inject(method = "addMosquitos", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$mosquitosAgain(Level level, RandomSource random, int x, int z, CallbackInfo ci) {
        int more = Generator.partMore(Kind.PLANTS, divine$MOSQUITOS);
        if (more <= 0) return;
        Generator.extraRun(true);
        try { for (int i = 0; i < more; i++) this.addMosquitos(level, random, x, z); } finally { Generator.extraRun(false); }
    }

    @Inject(method = "addNetherMosquitos", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$netherMosquitos(Level level, RandomSource random, int x, int z, CallbackInfo ci) { if (!Generator.partStarts(Kind.PLANTS, divine$NETHER_MOSQUITOS)) ci.cancel(); }

    @Inject(method = "addNetherMosquitos", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$netherMosquitosAgain(Level level, RandomSource random, int x, int z, CallbackInfo ci) {
        int more = Generator.partMore(Kind.PLANTS, divine$NETHER_MOSQUITOS);
        if (more <= 0) return;
        Generator.extraRun(true);
        try { for (int i = 0; i < more; i++) this.addNetherMosquitos(level, random, x, z); } finally { Generator.extraRun(false); }
    }

    // ------------------------------------------------------------------ hills
    @Inject(method = "addAnts", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$ants(Level level, RandomSource random, int x, int z, int redfreq, CallbackInfo ci) { if (!Generator.partStarts(Kind.HILLS, divine$ANTS)) ci.cancel(); }

    @Inject(method = "addAnts", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$antsAgain(Level level, RandomSource random, int x, int z, int redfreq, CallbackInfo ci) {
        int more = Generator.partMore(Kind.HILLS, divine$ANTS);
        if (more <= 0) return;
        Generator.extraRun(true);
        try { for (int i = 0; i < more; i++) this.addAnts(level, random, x, z, redfreq); } finally { Generator.extraRun(false); }
    }

    @Inject(method = "addNetherAnts", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$netherAnts(Level level, RandomSource random, int x, int z, CallbackInfo ci) { if (!Generator.partStarts(Kind.HILLS, divine$NETHER_ANTS)) ci.cancel(); }

    @Inject(method = "addNetherAnts", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$netherAntsAgain(Level level, RandomSource random, int x, int z, CallbackInfo ci) {
        int more = Generator.partMore(Kind.HILLS, divine$NETHER_ANTS);
        if (more <= 0) return;
        Generator.extraRun(true);
        try { for (int i = 0; i < more; i++) this.addNetherAnts(level, random, x, z); } finally { Generator.extraRun(false); }
    }

    // ------------------------------------------------------------------ rocks
    @Inject(method = "addRocks", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$rocks(Level level, RandomSource random, int x, int z, CallbackInfo ci) { if (!Generator.partStarts(Kind.ROCKS, divine$ROCKS)) ci.cancel(); }

    @Inject(method = "addRocks", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$rocksAgain(Level level, RandomSource random, int x, int z, CallbackInfo ci) {
        int more = Generator.partMore(Kind.ROCKS, divine$ROCKS);
        if (more <= 0) return;
        Generator.extraRun(true);
        try { for (int i = 0; i < more; i++) this.addRocks(level, random, x, z); } finally { Generator.extraRun(false); }
    }

    // ------------------------------------------------------------------ the overworld's egg ores and ores (one method)
    @Inject(method = "generateOres", at = @At("HEAD"), cancellable = true, remap = false, require = 0, expect = 1)
    private void divine$ores(Level level, Random random, int x, int z, LevelChunk chunk, CallbackInfo ci) {
        if (!Generator.oresStarts(divine$EGG_ORES, divine$ORES)) ci.cancel();
    }

    @Inject(method = "generateOres", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$oresAgain(Level level, Random random, int x, int z, LevelChunk chunk, CallbackInfo ci) {
        if (Generator.oresPass() != 1) return; // not ours, or one of the extra passes below
        int passes = Generator.oresPasses(divine$EGG_ORES, divine$ORES);
        try {
            for (int p = 2; p <= passes; p++) {
                Generator.setOresPass(p); // the kinds with fewer runs than p are kept out of this pass (ChaosPackConfigMixin)
                this.generateOres(level, random, x, z, chunk);
            }
        } finally {
            Generator.setOresPass(0);
        }
    }

    // ------------------------------------------------------------------ the Nether's ores (inside generateNether)
    @Inject(method = "generateNether", at = @At("HEAD"), remap = false, require = 0, expect = 1)
    private void divine$nether(Level level, Random random, int x, int z, LevelChunk chunk, CallbackInfo ci) {
        Generator.netherStarts(divine$NETHER_ORES);
    }

    @Inject(method = "generateNether", at = @At("RETURN"), remap = false, require = 0, expect = 1)
    private void divine$netherAgain(Level level, Random random, int x, int z, LevelChunk chunk, CallbackInfo ci) {
        if (Generator.netherPass() != 1) return;
        int passes = Generator.netherPasses(divine$NETHER_ORES);
        try {
            for (int p = 2; p <= passes; p++) {
                Generator.setNetherPass(p); // only its ore veins in this pass (ChunkOreGeneratorMixin); its plants and hills ran in the first
                this.generateNether(level, random, x, z, chunk);
            }
        } finally {
            Generator.setNetherPass(0);
        }
    }
}
