package divine.worldgen;

import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraftforge.common.world.ModifiableBiomeInfo;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A copy's own versions of what decorates its land. The game keeps one definition of each biome, feature and carver
 * for every dimension, so a mod that rewrites vanilla's (Terralith re-decorates 35 vanilla biomes and some of
 * vanilla's trees and caves) changes them everywhere or nowhere. Here those four kinds are loaded once more, from the
 * copy's own data stack (vanilla plus its allowed mods), into registries only that copy uses: its biomes keep their
 * names, but what is planted in them, their caves and their spawn lists are its own mods' versions.
 *
 * These versions aren't in the game's registries, so the rules can't look their ids up there: they're kept here.
 * A biome's colours and weather stay the game's one definition (the client has only that).
 */
public final class Shadows {
    private static final Set<ResourceKey<?>> KINDS = Set.of(Registries.CONFIGURED_CARVER, Registries.CONFIGURED_FEATURE, Registries.PLACED_FEATURE, Registries.BIOME);

    static final class Shadow {
        private final Registry<Biome> biomes;
        private final RegistryAccess.Frozen all;

        private Shadow(Registry<Biome> biomes, RegistryAccess.Frozen all) { this.biomes = biomes; this.all = all; }

        /** Every definition of this stack (biomes, features, carvers). */
        net.minecraft.core.HolderLookup.Provider lookup() { return all; }

        /** This stack's definition of the biome, or null if it has none. */
        ModifiableBiomeInfo.BiomeInfo biome(ResourceKey<Biome> key) {
            Biome b = biomes.get(key);
            return b == null ? null : b.modifiableBiomeInfo().getOriginalBiomeInfo();
        }
    }

    private static final Map<ResourceManager, Optional<Shadow>> BY_STACK = new ConcurrentHashMap<>();
    private static final Map<Object, ResourceLocation> IDS = Collections.synchronizedMap(new IdentityHashMap<>());

    private Shadows() { }

    static void newRun() {
        BY_STACK.clear();
        IDS.clear();
    }

    /** The copy's own definitions, or null (not a copy, or they couldn't be loaded: the copy then uses vanilla's). */
    static Shadow of(ResourceKey<Level> dim) {
        ResourceManager stack = Copies.stackOf(dim);
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (stack == null || server == null) return null;
        return BY_STACK.computeIfAbsent(stack, s -> Optional.ofNullable(load(s, server, dim))).orElse(null);
    }

    /** The id of a feature (placed or configured) that belongs to a copy's own definitions, or null. */
    public static ResourceLocation idOf(Object feature) { return IDS.get(feature); }

    private static Shadow load(ResourceManager stack, MinecraftServer server, ResourceKey<Level> dim) {
        long t0 = System.nanoTime();
        try {
            List<RegistryDataLoader.RegistryData<?>> kinds = RegistryDataLoader.WORLDGEN_REGISTRIES.stream().filter(d -> KINDS.contains(d.key())).toList();
            // everything else these definitions point to (blocks, other worldgen data) is the game's own
            RegistryAccess.Frozen own = RegistryDataLoader.load(stack, server.registryAccess(), kinds);
            own.registryOrThrow(Registries.PLACED_FEATURE).entrySet().forEach(e -> IDS.put(e.getValue(), e.getKey().location()));
            own.registryOrThrow(Registries.CONFIGURED_FEATURE).entrySet().forEach(e -> IDS.put(e.getValue(), e.getKey().location()));
            Registry<Biome> biomes = own.registryOrThrow(Registries.BIOME);
            DivineWorldgen.LOG.info("divine_worldgen: {}'s own decorations loaded in {} ms: {} biomes, {} placed and {} configured features, {} carvers",
                    dim.location(), (System.nanoTime() - t0) / 1_000_000, biomes.size(), own.registryOrThrow(Registries.PLACED_FEATURE).size(),
                    own.registryOrThrow(Registries.CONFIGURED_FEATURE).size(), own.registryOrThrow(Registries.CONFIGURED_CARVER).size());
            return new Shadow(biomes, own);
        } catch (RuntimeException ex) {
            DivineWorldgen.LOG.error("divine_worldgen: could not load {}'s own decorations from its mods' data; its biomes use vanilla's own definitions", dim.location(), ex);
            return null;
        }
    }
}
