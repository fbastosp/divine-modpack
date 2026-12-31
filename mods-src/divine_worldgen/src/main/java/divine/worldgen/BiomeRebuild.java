package divine.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.common.world.ModifiableBiomeInfo;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * A biome as Forge would have built it without some mods: its spawns, features and carvers. Forge builds every
 * biome at server start by applying all biome modifiers, in registry order and in phases, to the biome's original
 * definition; this replays that, skipping the given mods' modifiers.
 * <p>
 * A copy starts from its own mods' definition when it has one (Shadows). Otherwise, two starting points: the original as the datapacks loaded it (the main overworld: "as if these mods weren't
 * installed"), or, for overworld copies, <b>pristine vanilla</b>: Minecraft's own definition built from its code,
 * which no mod's edit of vanilla's files can reach (Terralith rewrites 35 vanilla biomes as files; Caverns & Chasms
 * rewrites vanilla's azalea tree). Modifiers still see the real biome, so tags and ids match as usual.
 * <p>
 * Results never go stale (the modifiers don't change while the server runs), so they're kept per set of mods.
 */
final class BiomeRebuild {
    private record Key(boolean pristine, Set<String> skip, Shadows.Shadow own, Set<String> inCode, Set<String> without) { }

    private static final Map<Key, Map<Holder<Biome>, ModifiableBiomeInfo.BiomeInfo>> CACHE = new ConcurrentHashMap<>();
    private static final Object LOCK = new Object();
    /** Forge's biome modifiers in the order Forge applied them */
    private static volatile List<Holder.Reference<BiomeModifier>> modifiers = List.of();
    private static volatile Set<String> owners = Set.of();
    private static volatile HolderLookup.RegistryLookup<Biome> vanilla;
    /** Minecraft's own definitions, all kinds (the biomes above come from it) */
    private static volatile HolderLookup.Provider vanillaAll;
    /** the game's registries: the definitions biome modifiers name */
    private static volatile HolderLookup.Provider game;

    /** a definition to start from, and the set of definitions its features and carvers belong to (null: the game's own) */
    private record Start(ModifiableBiomeInfo.BiomeInfo info, HolderLookup.Provider from) { }
    /** pristine vanilla could not be built (a mod's code broke Minecraft's own definitions): copies fall back to the loaded biomes */
    private static volatile boolean noVanilla;

    static final LongAdder REBUILDS = new LongAdder(), NANOS = new LongAdder();

    private BiomeRebuild() { }

    /** Reads Forge's biome modifiers once at server start, after Forge applied them. Returns a summary. */
    static String index(MinecraftServer server) {
        List<Holder.Reference<BiomeModifier>> all = server.registryAccess().registryOrThrow(ForgeRegistries.Keys.BIOME_MODIFIERS).holders().toList();
        Set<String> ns = new TreeSet<>();
        for (Holder.Reference<BiomeModifier> h : all) ns.add(h.key().location().getNamespace());
        modifiers = all;
        game = server.registryAccess();
        owners = Set.copyOf(ns);
        vanilla = null;
        vanillaAll = null;
        noVanilla = false;
        CACHE.clear();
        return all.size() + " biome modifier(s) from " + ns.size() + " mod(s)";
    }

    /** The mods (namespaces) that own biome modifiers. */
    static Set<String> owners() { return owners; }

    /** The biome rebuilt without these mods' modifiers, from its loaded original or from pristine vanilla; with what the mods of `inCode` add to it in code, and without any feature of the mods of `without`. */
    static ModifiableBiomeInfo.BiomeInfo of(Holder<Biome> biome, Set<String> skip, boolean pristine, Shadows.Shadow own, Set<String> inCode, Set<String> without) {
        Map<Holder<Biome>, ModifiableBiomeInfo.BiomeInfo> byBiome = CACHE.computeIfAbsent(new Key(pristine, skip, own, inCode, without), k -> new ConcurrentHashMap<>());
        ModifiableBiomeInfo.BiomeInfo info = byBiome.get(biome);
        if (info != null) return info;
        synchronized (LOCK) { // other mods' modifier code, run one at a time as Forge does at start
            info = byBiome.get(biome);
            if (info != null) return info;
            long t0 = System.nanoTime();
            // starting points, best first: the copy's own mods' definition, pristine vanilla, the biome as the datapacks loaded it
            List<Start> starts = new java.util.ArrayList<>();
            if (own != null && biome.unwrapKey().isPresent()) starts.add(new Start(own.biome(biome.unwrapKey().get()), own.lookup()));
            if (pristine) starts.add(new Start(pristineOrNull(biome), vanillaAll));
            starts.add(new Start(biome.value().modifiableBiomeInfo().getOriginalBiomeInfo(), null));
            for (Start start : starts) {
                if (start.info() == null) continue;
                try {
                    ModifiableBiomeInfo.BiomeInfo.Builder b = ModifiableBiomeInfo.BiomeInfo.Builder.copyOf(start.info());
                    // A modifier that removes a feature names the game's definition of it. A copy's own definitions and
                    // pristine vanilla's are other objects with the same ids, so the removal found nothing (Caverns &
                    // Chasms' removal of vanilla's gold and dirt ores did nothing in a copy). The lists go through the
                    // modifiers as the game's definitions and come back as the start's own, id by id.
                    if (start.from() != null) translate(b, game);
                    for (BiomeModifier.Phase phase : BiomeModifier.Phase.values())
                        for (Holder.Reference<BiomeModifier> m : modifiers)
                            if (!skip.contains(m.key().location().getNamespace())) m.value().modify(biome, phase, b);
                    if (!inCode.isEmpty()) addWhatCodeAdded(biome.value(), b, inCode);
                    if (!without.isEmpty())
                        for (var step : net.minecraft.world.level.levelgen.GenerationStep.Decoration.values())
                            b.getGenerationSettings().getFeatures(step).removeIf(h -> h.unwrapKey().filter(k -> without.contains(k.location().getNamespace())).isPresent());
                    if (start.from() != null) translate(b, start.from());
                    info = b.build();
                    break;
                } catch (RuntimeException ex) {
                    DivineWorldgen.LOG.warn("divine_worldgen: could not rebuild {} without {} from one of its definitions; trying the next", biome.unwrapKey().map(k -> k.location()).orElse(null), skip, ex);
                }
            }
            if (info == null) info = biome.value().modifiableBiomeInfo().get();
            NANOS.add(System.nanoTime() - t0);
            REBUILDS.increment();
            byBiome.put(biome, info);
            return info;
        }
    }

    /**
     * Some mods change other biomes in code once the game has loaded them (BetterNether's ores and fireflies in vanilla's
     * Nether biomes): no file and no modifier says it, so a biome rebuilt from its files comes without. What these mods have
     * in the biome as it is in the game, and the rebuilt one lacks, is added at the end of its step or list.
     */
    private static void addWhatCodeAdded(Biome live, ModifiableBiomeInfo.BiomeInfo.Builder b, Set<String> mods) {
        var steps = live.getGenerationSettings().features();
        for (var step : net.minecraft.world.level.levelgen.GenerationStep.Decoration.values()) {
            if (step.ordinal() >= steps.size()) break;
            var list = b.getGenerationSettings().getFeatures(step);
            Set<ResourceKey<?>> has = new java.util.HashSet<>();
            for (var h : list) h.unwrapKey().ifPresent(has::add);
            for (var h : steps.get(step.ordinal()))
                if (h.unwrapKey().filter(k -> mods.contains(k.location().getNamespace()) && has.add(k)).isPresent()) list.add(h);
        }
        for (var category : net.minecraft.world.entity.MobCategory.values()) {
            var list = b.getMobSpawnSettings().getSpawner(category);
            for (var d : live.getMobSettings().getMobs(category).unwrap()) {
                var id = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getKey(d.type);
                if (id != null && mods.contains(id.getNamespace()) && list.stream().noneMatch(o -> o.type == d.type)) list.add(d);
            }
        }
    }

    /** Swaps every feature and carver in the lists for the same id's definition in another set, where that set has one. */
    private static void translate(ModifiableBiomeInfo.BiomeInfo.Builder b, HolderLookup.Provider to) {
        if (to == null) return;
        HolderLookup.RegistryLookup<net.minecraft.world.level.levelgen.placement.PlacedFeature> features = to.lookup(Registries.PLACED_FEATURE).orElse(null);
        HolderLookup.RegistryLookup<net.minecraft.world.level.levelgen.carver.ConfiguredWorldCarver<?>> carvers = to.lookup(Registries.CONFIGURED_CARVER).orElse(null);
        if (features != null)
            for (net.minecraft.world.level.levelgen.GenerationStep.Decoration step : net.minecraft.world.level.levelgen.GenerationStep.Decoration.values())
                b.getGenerationSettings().getFeatures(step).replaceAll(h -> swap(h, features));
        if (carvers != null)
            for (net.minecraft.world.level.levelgen.GenerationStep.Carving step : net.minecraft.world.level.levelgen.GenerationStep.Carving.values())
                b.getGenerationSettings().getCarvers(step).replaceAll(h -> swap(h, carvers));
    }

    private static <T> Holder<T> swap(Holder<T> h, HolderLookup.RegistryLookup<T> in) {
        Optional<ResourceKey<T>> key = h.unwrapKey();
        if (key.isEmpty()) return h;
        Optional<Holder.Reference<T>> there = in.get(key.get());
        return there.isPresent() ? there.get() : h;
    }

    /** Minecraft's own definition of a vanilla biome, built from its code; null for a biome vanilla doesn't have. */
    private static ModifiableBiomeInfo.BiomeInfo pristineOrNull(Holder<Biome> biome) {
        Optional<ResourceKey<Biome>> key = biome.unwrapKey();
        if (key.isEmpty() || !"minecraft".equals(key.get().location().getNamespace())) return null;
        if (noVanilla) return null;
        HolderLookup.RegistryLookup<Biome> v = vanilla;
        if (v == null) {
            long t0 = System.nanoTime();
            try {
                // mods add biomes to vanilla's layout in code (Galosphere's caves); Minecraft's own definitions don't have
                // those biomes, so building them with that layout fails ("Unreferenced key")
                HolderLookup.Provider all = VanillaLayout.vanillaOnly(VanillaRegistries::createLookup);
                v = all.lookupOrThrow(Registries.BIOME);
                vanillaAll = all;
            } catch (RuntimeException ex) {
                noVanilla = true;
                DivineWorldgen.LOG.error("divine_worldgen: Minecraft's own biome definitions could not be built; copies use the biomes as the datapacks loaded them", ex);
                return null;
            }
            vanilla = v;
            DivineWorldgen.LOG.info("divine_worldgen: pristine vanilla definitions built in {} ms", (System.nanoTime() - t0) / 1_000_000);
        }
        return v.get(key.get()).map(h -> h.value().modifiableBiomeInfo().getOriginalBiomeInfo()).orElse(null);
    }
}
