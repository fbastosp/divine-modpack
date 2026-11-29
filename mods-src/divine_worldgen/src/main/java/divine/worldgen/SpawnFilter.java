package divine.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.random.WeightedRandomList;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.common.world.ModifiableBiomeInfo;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * Spawn lists as if locked mods weren't installed. A biome's list is a set of mobs with weights ("cow 8, sheep 12,
 * seal 20..."); the game picks one at random in proportion to the weights. Mods edit these lists at server start
 * with Forge's biome modifiers: they add their own mobs, and some add or remove vanilla ones too (Naturalist removes
 * pigs from forests and adds foxes and rabbits; Environmental keeps pigs and chickens out of most biomes). So:
 * <ol>
 *   <li>While a whole mod is locked, the biome's lists are <b>rebuilt the way Forge built them, skipping that mod's
 *       biome modifiers</b>: its additions and its removals both disappear, whatever kind of rule they used.</li>
 *   <li>Locked mobs (a whole mod, single ids, globs or tags) then leave the list, so the pick lands on the mobs
 *       that remain.</li>
 * </ol>
 * The result is the list the game would have with those mods uninstalled. Each list is worked out once and reused
 * until the rules or the unlocked stages change, so the spawning loop pays two map lookups.
 */
public final class SpawnFilter {
    /**
     * dimension -> the game's list -> what to hand out instead. After Forge's biome modifiers run at server start every
     * biome has its own list object per category, so the list object identifies biome and category. Replaced, not
     * cleared, when the rules change: a list worked out under the old rules can only land in the discarded map.
     */
    private static volatile Map<Object, Map<WeightedRandomList<SpawnerData>, Result>> cache = new ConcurrentHashMap<>();
    /** dimension -> the mods owning biome modifiers that are locked as a whole there (replaced like the cache) */
    private static volatile Map<Object, Set<String>> lockedOwners = new ConcurrentHashMap<>();
    /** mods skipped -> biome -> its spawn settings rebuilt without them (never stale: the modifiers don't change) */
    private static final Map<Set<String>, Map<Holder<Biome>, MobSpawnSettings>> REBUILT = new ConcurrentHashMap<>();
    private static final Object REBUILD_LOCK = new Object();
    /** Forge's biome modifiers in the order Forge applied them */
    private static volatile List<Holder.Reference<BiomeModifier>> modifiers = List.of();
    private static volatile Set<String> modifierOwners = Set.of();

    /** Evidence for the survey: lists handed out changed, how many of those had mobs given back, and rebuild cost. */
    static final LongAdder CHANGED = new LongAdder(), RESTORED = new LongAdder(), REBUILDS = new LongAdder(), REBUILD_NANOS = new LongAdder();

    private record Result(WeightedRandomList<SpawnerData> list, boolean changed, boolean restored) { }

    private SpawnFilter() { }

    static void clear() {
        cache = new ConcurrentHashMap<>();
        lockedOwners = new ConcurrentHashMap<>();
    }

    /** Reads Forge's biome modifiers once at server start, after Forge applied them. Returns a summary. */
    static String indexModifiers(MinecraftServer server) {
        List<Holder.Reference<BiomeModifier>> all = server.registryAccess().registryOrThrow(ForgeRegistries.Keys.BIOME_MODIFIERS).holders().toList();
        Set<String> owners = new TreeSet<>();
        for (Holder.Reference<BiomeModifier> h : all) owners.add(h.key().location().getNamespace());
        modifiers = all;
        modifierOwners = Set.copyOf(owners);
        REBUILT.clear();
        clear();
        return all.size() + " biome modifier(s) from " + owners.size() + " mod(s)";
    }

    /**
     * True when this mob may not spawn naturally here and now. {@code refusal}: true when a mob was already picked
     * and is being turned away (counted as a refusal), false when it's only being trimmed from a list.
     */
    @SuppressWarnings("deprecation")
    public static boolean blocked(EntityType<?> type, ResourceKey<Level> dim, boolean refusal) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(type);
        var holder = type.builtInRegistryHolder();
        return Rules.blocked(Rules.Kind.SPAWN, dim, id, () -> holder.tags().map(t -> t.location().toString()).toList(), refusal);
    }

    /**
     * The list to hand to the pick instead of {@code list} (the same object when nothing changes). {@code biome}: the
     * biome the list belongs to, so it can be rebuilt without locked mods; null for a structure's own list.
     */
    public static WeightedRandomList<SpawnerData> filtered(WeightedRandomList<SpawnerData> list, ResourceKey<Level> dim, Holder<Biome> biome, MobCategory category) {
        Result r = lookup(list, dim, biome, category);
        if (r == null) return list;
        if (r.changed()) {
            CHANGED.increment();
            if (r.restored()) RESTORED.increment();
        }
        return r.list();
    }

    /** A biome's list after the rules, not counted in the statistics: for the survey and the command. */
    static WeightedRandomList<SpawnerData> biomeList(Holder<Biome> biome, MobCategory category, ResourceKey<Level> dim) {
        WeightedRandomList<SpawnerData> list = biome.value().getMobSettings().getMobs(category);
        Result r = lookup(list, dim, biome, category);
        return r == null ? list : r.list();
    }

    /** null when spawns aren't being filtered at all */
    private static Result lookup(WeightedRandomList<SpawnerData> list, ResourceKey<Level> dim, Holder<Biome> biome, MobCategory category) {
        if (!Rules.active() || !Rules.filterSpawns()) return null;
        var c = cache;
        Object dimKey = dim == null ? Rules.NO_DIMENSION : dim;
        Map<WeightedRandomList<SpawnerData>, Result> byList = c.get(dimKey);
        if (byList == null) byList = c.computeIfAbsent(dimKey, k -> new ConcurrentHashMap<>());
        Result r = byList.get(list);
        if (r == null) {
            r = build(list, dim, biome, category); // outside the map's lock: it may run other mods' code
            Result first = byList.putIfAbsent(list, r);
            if (first != null) r = first;
        }
        return r;
    }

    private static Result build(WeightedRandomList<SpawnerData> list, ResourceKey<Level> dim, Holder<Biome> biome, MobCategory category) {
        List<SpawnerData> source = list.unwrap();
        if (biome != null) {
            Set<String> skip = lockedOwners(dim);
            if (!skip.isEmpty()) source = rebuilt(biome, skip).getMobs(category).unwrap();
        }
        List<SpawnerData> keep = new ArrayList<>();
        for (SpawnerData d : source) if (!blocked(d.type, dim, false)) keep.add(d);
        if (sameEntries(keep, list.unwrap())) return new Result(list, false, false);
        boolean restored = false;
        for (SpawnerData d : keep) if (!containsSame(list.unwrap(), d)) { restored = true; break; }
        return new Result(WeightedRandomList.create(keep), true, restored);
    }

    private static Set<String> lockedOwners(ResourceKey<Level> dim) {
        var m = lockedOwners;
        Object dimKey = dim == null ? Rules.NO_DIMENSION : dim;
        Set<String> s = m.get(dimKey);
        if (s == null) {
            Set<String> out = new TreeSet<>();
            for (String ns : modifierOwners) if (modLocked(ns, dim)) out.add(ns);
            s = Set.copyOf(out);
            m.putIfAbsent(dimKey, s);
        }
        return s;
    }

    /** True when a whole mod's spawns are locked here (a rule naming the mod, or a "mod:*" glob), not just some of them. */
    private static boolean modLocked(String ns, ResourceKey<Level> dim) {
        return Rules.blocked(Rules.Kind.SPAWN, dim, new ResourceLocation(ns, "divine_whole_mod_probe"), List::of, false);
    }

    /** The biome's spawn settings as Forge would have built them without these mods' biome modifiers. */
    private static MobSpawnSettings rebuilt(Holder<Biome> biome, Set<String> skip) {
        Map<Holder<Biome>, MobSpawnSettings> byBiome = REBUILT.computeIfAbsent(skip, k -> new ConcurrentHashMap<>());
        MobSpawnSettings s = byBiome.get(biome);
        if (s != null) return s;
        synchronized (REBUILD_LOCK) { // other mods' modifier code, run one at a time as Forge does at start
            s = byBiome.get(biome);
            if (s != null) return s;
            long t0 = System.nanoTime();
            try {
                ModifiableBiomeInfo.BiomeInfo.Builder b = ModifiableBiomeInfo.BiomeInfo.Builder.copyOf(biome.value().modifiableBiomeInfo().getOriginalBiomeInfo());
                for (BiomeModifier.Phase phase : BiomeModifier.Phase.values())
                    for (Holder.Reference<BiomeModifier> m : modifiers)
                        if (!skip.contains(m.key().location().getNamespace())) m.value().modify(biome, phase, b);
                s = b.build().mobSpawnSettings();
            } catch (RuntimeException ex) {
                DivineWorldgen.LOG.warn("divine_worldgen: could not rebuild the spawns of {} without {}; using its normal list", biome.unwrapKey().map(k -> k.location()).orElse(null), skip, ex);
                s = biome.value().getMobSettings();
            }
            REBUILD_NANOS.add(System.nanoTime() - t0);
            REBUILDS.increment();
            byBiome.put(biome, s);
            return s;
        }
    }

    private static boolean sameEntry(SpawnerData a, SpawnerData b) {
        return a == b || (a.type == b.type && a.getWeight().asInt() == b.getWeight().asInt() && a.minCount == b.minCount && a.maxCount == b.maxCount);
    }

    private static boolean containsSame(List<SpawnerData> list, SpawnerData d) {
        for (SpawnerData e : list) if (sameEntry(e, d)) return true;
        return false;
    }

    private static boolean sameEntries(List<SpawnerData> a, List<SpawnerData> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!sameEntry(a.get(i), b.get(i))) return false;
        return true;
    }

    // ------------------------------------------------------------------ inspection (command and survey)

    /** What ordinary spawning picks from at this spot right now: the generator's list (biome or structure), then Forge's event. */
    static WeightedRandomList<SpawnerData> effectiveAt(ServerLevel level, BlockPos pos, MobCategory category) {
        return ForgeEventFactory.getPotentialSpawns(level, category, pos,
                level.getChunkSource().getGenerator().getMobsAt(level.getBiome(pos), level.structureManager(), category, pos));
    }

    /** "minecraft:sheep 12, minecraft:pig 10 (given back), ..." for the command. */
    static String describe(WeightedRandomList<SpawnerData> list, Holder<Biome> biome, MobCategory category, ResourceKey<Level> dim) {
        if (list.isEmpty()) return "nothing";
        List<SpawnerData> now = biome.value().getMobSettings().getMobs(category).unwrap();
        List<SpawnerData> after = biomeList(biome, category, dim).unwrap();
        StringBuilder sb = new StringBuilder();
        for (SpawnerData d : list.unwrap()) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(ForgeRegistries.ENTITY_TYPES.getKey(d.type)).append(' ').append(d.getWeight().asInt());
            if (!containsSame(now, d) && containsSame(after, d)) sb.append(" (given back)");
        }
        return sb.toString();
    }
}
