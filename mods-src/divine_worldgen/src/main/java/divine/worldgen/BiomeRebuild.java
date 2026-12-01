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
    private record Key(boolean pristine, Set<String> skip, Shadows.Shadow own) { }

    private static final Map<Key, Map<Holder<Biome>, ModifiableBiomeInfo.BiomeInfo>> CACHE = new ConcurrentHashMap<>();
    private static final Object LOCK = new Object();
    /** Forge's biome modifiers in the order Forge applied them */
    private static volatile List<Holder.Reference<BiomeModifier>> modifiers = List.of();
    private static volatile Set<String> owners = Set.of();
    private static volatile HolderLookup.RegistryLookup<Biome> vanilla;

    static final LongAdder REBUILDS = new LongAdder(), NANOS = new LongAdder();

    private BiomeRebuild() { }

    /** Reads Forge's biome modifiers once at server start, after Forge applied them. Returns a summary. */
    static String index(MinecraftServer server) {
        List<Holder.Reference<BiomeModifier>> all = server.registryAccess().registryOrThrow(ForgeRegistries.Keys.BIOME_MODIFIERS).holders().toList();
        Set<String> ns = new TreeSet<>();
        for (Holder.Reference<BiomeModifier> h : all) ns.add(h.key().location().getNamespace());
        modifiers = all;
        owners = Set.copyOf(ns);
        vanilla = null;
        CACHE.clear();
        return all.size() + " biome modifier(s) from " + ns.size() + " mod(s)";
    }

    /** The mods (namespaces) that own biome modifiers. */
    static Set<String> owners() { return owners; }

    /** The biome rebuilt without these mods' modifiers, from its loaded original or from pristine vanilla. */
    static ModifiableBiomeInfo.BiomeInfo of(Holder<Biome> biome, Set<String> skip, boolean pristine, Shadows.Shadow own) {
        Map<Holder<Biome>, ModifiableBiomeInfo.BiomeInfo> byBiome = CACHE.computeIfAbsent(new Key(pristine, skip, own), k -> new ConcurrentHashMap<>());
        ModifiableBiomeInfo.BiomeInfo info = byBiome.get(biome);
        if (info != null) return info;
        synchronized (LOCK) { // other mods' modifier code, run one at a time as Forge does at start
            info = byBiome.get(biome);
            if (info != null) return info;
            long t0 = System.nanoTime();
            // starting points, best first: the copy's own mods' definition, pristine vanilla, the biome as the datapacks loaded it
            List<ModifiableBiomeInfo.BiomeInfo> starts = new java.util.ArrayList<>();
            if (own != null && biome.unwrapKey().isPresent()) starts.add(own.biome(biome.unwrapKey().get()));
            if (pristine) starts.add(pristineOrNull(biome));
            starts.add(biome.value().modifiableBiomeInfo().getOriginalBiomeInfo());
            for (ModifiableBiomeInfo.BiomeInfo start : starts) {
                if (start == null) continue;
                try {
                    ModifiableBiomeInfo.BiomeInfo.Builder b = ModifiableBiomeInfo.BiomeInfo.Builder.copyOf(start);
                    for (BiomeModifier.Phase phase : BiomeModifier.Phase.values())
                        for (Holder.Reference<BiomeModifier> m : modifiers)
                            if (!skip.contains(m.key().location().getNamespace())) m.value().modify(biome, phase, b);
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

    /** Minecraft's own definition of a vanilla biome, built from its code; null for a biome vanilla doesn't have. */
    private static ModifiableBiomeInfo.BiomeInfo pristineOrNull(Holder<Biome> biome) {
        Optional<ResourceKey<Biome>> key = biome.unwrapKey();
        if (key.isEmpty() || !"minecraft".equals(key.get().location().getNamespace())) return null;
        HolderLookup.RegistryLookup<Biome> v = vanilla;
        if (v == null) {
            long t0 = System.nanoTime();
            v = VanillaRegistries.createLookup().lookupOrThrow(Registries.BIOME);
            vanilla = v;
            DivineWorldgen.LOG.info("divine_worldgen: pristine vanilla definitions built in {} ms", (System.nanoTime() - t0) / 1_000_000);
        }
        return v.get(key.get()).map(h -> h.value().modifiableBiomeInfo().getOriginalBiomeInfo()).orElse(null);
    }
}
