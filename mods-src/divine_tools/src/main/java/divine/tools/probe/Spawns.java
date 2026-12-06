package divine.tools.probe;

import com.google.gson.JsonObject;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSpawnOverride;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Where each mob spawns naturally: biome spawn lists (after Forge biome modifiers) and structure spawn overrides
 * (fortress blazes, monument guardians...), mapped to the dimensions whose biome sources can place those biomes.
 * Mobs that only appear from spawners, summons or scripts have no entry. The balance analysis uses it to keep a
 * locked dimension's mob drops out of reach.
 */
final class Spawns {
    private Spawns() { }

    static JsonObject dump(MinecraftServer server) {
        Registry<Biome> biomes = server.registryAccess().registryOrThrow(Registries.BIOME);
        Map<ResourceLocation, Set<String>> biomeDims = new HashMap<>();
        for (ServerLevel lvl : server.getAllLevels()) {
            String dim = lvl.dimension().location().toString();
            for (Holder<Biome> h : lvl.getChunkSource().getGenerator().getBiomeSource().possibleBiomes())
                h.unwrapKey().ifPresent(k -> biomeDims.computeIfAbsent(k.location(), x -> new TreeSet<>()).add(dim));
        }
        Map<String, Set<String>> dims = new TreeMap<>(), biomeNames = new TreeMap<>(), structures = new TreeMap<>();
        for (Map.Entry<ResourceKey<Biome>, Biome> e : biomes.entrySet()) {
            ResourceLocation bid = e.getKey().location();
            Set<String> bd = biomeDims.getOrDefault(bid, Set.of());
            MobSpawnSettings ms = e.getValue().getMobSettings();
            for (MobCategory cat : MobCategory.values()) {
                for (MobSpawnSettings.SpawnerData sd : ms.getMobs(cat).unwrap()) {
                    String id = Stats.id(sd.type);
                    dims.computeIfAbsent(id, x -> new TreeSet<>()).addAll(bd);
                    biomeNames.computeIfAbsent(id, x -> new TreeSet<>()).add(bid.toString());
                }
            }
        }
        Registry<Structure> sreg = server.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (Map.Entry<ResourceKey<Structure>, Structure> e : sreg.entrySet()) {
            Set<String> sd = new TreeSet<>();
            for (Holder<Biome> h : e.getValue().biomes()) h.unwrapKey().ifPresent(k -> sd.addAll(biomeDims.getOrDefault(k.location(), Set.of())));
            for (StructureSpawnOverride ov : e.getValue().spawnOverrides().values()) {
                for (MobSpawnSettings.SpawnerData sp : ov.spawns().unwrap()) {
                    String id = Stats.id(sp.type);
                    dims.computeIfAbsent(id, x -> new TreeSet<>()).addAll(sd);
                    structures.computeIfAbsent(id, x -> new TreeSet<>()).add(e.getKey().location().toString());
                }
            }
        }
        JsonObject out = new JsonObject();
        for (Map.Entry<String, Set<String>> e : dims.entrySet()) {
            JsonObject o = new JsonObject();
            o.add("dimensions", Stats.arr(e.getValue()));
            o.addProperty("biomes", biomeNames.getOrDefault(e.getKey(), Set.of()).size());
            if (structures.containsKey(e.getKey())) o.add("structures", Stats.arr(structures.get(e.getKey())));
            out.add(e.getKey(), o);
        }
        JsonObject root = new JsonObject();
        root.add("mobs", out);
        JsonObject bd = new JsonObject();
        biomeDims.forEach((k, v) -> bd.add(k.toString(), Stats.arr(v)));
        root.add("biomeDimensions", bd);
        return root;
    }
}
