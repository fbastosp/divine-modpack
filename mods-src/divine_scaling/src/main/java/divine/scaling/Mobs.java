package divine.scaling;

import divine.stage.Stages;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * What each kind of mob gets when it spawns, worked out before any does (E-02): which lines of the design name which
 * kind, when the settings or the #tags load; which of their numbers are in force in each dimension, again when a stage
 * opens. A mob that spawns only looks its kind up (Spawned). docs/systems/scaling.md, section 4.1.
 * <p>
 * Kinds: every living creature but the player and the armour stand. Threads: worked out and asked on the server thread;
 * the tables are finished before they are put in place (C-04).
 */
final class Mobs {
    /** One stat of a kind of mob, and what the game adds to it. The game never changes a modifier: all mobs of the kind share it. */
    record Gift(Attribute stat, AttributeModifier modifier) { }

    /**
     * What a kind of mob gets in a dimension: on its stats ({@code gifts}), and to carry for what it does ({@code deeds}, by the
     * design's word). Both are empty when nothing in force changes it: it is here all the same, because some stage does, and a
     * mob keeps what it spawned with. {@code from}: every number in force, with its line.
     */
    record Strength(List<Gift> gifts, Map<String, Change> deeds, Map<String, Strengths.Number> from) {
        boolean nothing() { return gifts.isEmpty() && deeds.isEmpty(); }
    }

    /** A kind of mob some line names, whatever its stage: those lines, by section. */
    private record Named(EntityType<? extends LivingEntity> type, ResourceLocation id, Map<Strengths.Section, List<Strengths.Rule>> lines) { }

    private static List<Strengths.Section> sections = List.of();
    /** null: to work out again (new settings, new #tags) */
    private static List<Named> named;
    /** Per dimension, what each named kind gets. Empty when the design names no mob. */
    private static volatile Map<ResourceKey<Level>, Map<EntityType<?>, Strength>> tables = Map.of();
    private static String lastChange = "never";

    private Mobs() { }

    // ------------------------------------------------------------------ following the design, the tags and the stages
    /** New settings: what they name is worked out at the next follow(). */
    static void settings(List<Strengths.Section> mobs) {
        sections = mobs;
        named = null;
        CUT.clear();
    }

    /** The #tags may name other mobs now. */
    static void tagsChanged() { named = null; }

    /** The stages were read or changed, or the settings or tags are new: what each named kind gets now. */
    static void follow(MinecraftServer server, String why) {
        long t0 = System.nanoTime();
        if (named == null) named = name();
        long t1 = System.nanoTime();
        List<Strengths.Section> active = Strengths.active(sections, Stages.order());
        Map<ResourceKey<Level>, Map<EntityType<?>, Strength>> next = new HashMap<>();
        if (!named.isEmpty()) {
            Map<BitSet, Map<EntityType<?>, Strength>> same = new HashMap<>(); // dimensions that the same lines reach share one table
            for (ResourceKey<Level> dim : dimensions(server)) next.put(dim, same.computeIfAbsent(reaching(dim), k -> table(active, dim)));
        }
        tables = Map.copyOf(next);
        int most = 0;
        for (Map<EntityType<?>, Strength> t : next.values()) most = Math.max(most, (int) t.values().stream().filter(s -> !s.nothing()).count());
        lastChange = named.size() + " kind(s) of mob named by the design, " + most + " of them changed now, worked out in "
                + tenths(System.nanoTime() - t0) + " ms, " + tenths(t1 - t0) + " of them to find who is named (" + why + ")";
        if (!sections.isEmpty()) DivineScaling.LOG.info("divine_scaling: {}", lastChange);
    }

    /** Every dimension of the world. The stages are read as the overworld is made, before the others are: the world's own list has them all. */
    private static Set<ResourceKey<Level>> dimensions(MinecraftServer server) {
        Set<ResourceKey<Level>> out = new HashSet<>(server.levelKeys());
        for (ResourceKey<LevelStem> d : server.registryAccess().registryOrThrow(Registries.LEVEL_STEM).registryKeySet()) out.add(Registries.levelStemToLevel(d));
        return out;
    }

    /** The server stopped: nothing of this world is kept (C-08). The settings are read again with the next. */
    static void forget() {
        tables = Map.of();
        named = null;
        CUT.clear();
        lastChange = "never";
    }

    private static String tenths(long nanos) { return String.valueOf(Math.round(nanos / 1e5) / 10.0); }

    // ------------------------------------------------------------------ who is named
    /** Every kind of living creature some line names. Lines that name nobody, or give a stat nobody has, are said: a typo, or a mod that isn't there. */
    @SuppressWarnings({"unchecked", "deprecation"})
    private static List<Named> name() {
        List<Named> out = new ArrayList<>();
        Map<Strengths.Rule, Set<String>> used = new IdentityHashMap<>(); // a line that names somebody -> the stats of it that somebody has
        if (sections.stream().allMatch(s -> s.rules().isEmpty())) return out;
        for (EntityType<?> kind : ForgeRegistries.ENTITY_TYPES) {
            if (!DefaultAttributes.hasSupplier(kind) || kind == EntityType.PLAYER || kind == EntityType.ARMOR_STAND) continue;
            EntityType<? extends LivingEntity> type = (EntityType<? extends LivingEntity>) kind;
            ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(type);
            Set<String> tags = type.builtInRegistryHolder().tags().map(t -> t.location().toString()).collect(Collectors.toSet());
            AttributeSupplier has = DefaultAttributes.getSupplier(type);
            Map<Strengths.Section, List<Strengths.Rule>> lines = new IdentityHashMap<>();
            for (Strengths.Section s : sections) {
                List<Strengths.Rule> naming = s.naming(id, tags::contains);
                if (naming.isEmpty()) continue;
                lines.put(s, naming);
                for (Strengths.Rule r : naming)
                    for (String stat : r.gives().keySet())
                        if (Strengths.DEEDS.contains(stat) || hasStat(has, stat)) used.computeIfAbsent(r, k -> new java.util.TreeSet<>()).add(stat);
                        else used.computeIfAbsent(r, k -> new java.util.TreeSet<>());
            }
            if (!lines.isEmpty()) out.add(new Named(type, id, lines));
        }
        for (Strengths.Section s : sections) for (Strengths.Rule r : s.rules()) {
            Set<String> stats = used.get(r);
            if (stats == null) {
                DivineScaling.LOG.warn("divine_scaling: mobs, {}, {}: no creature is called that{}", s.from(), r.text(), missing(r));
                continue;
            }
            for (String stat : r.gives().keySet())
                if (!stats.contains(stat) && !(stat.equals(Strengths.FLYING) && r.gives().containsKey(Strengths.WALKING))) // "speed" is either
                    DivineScaling.LOG.warn("divine_scaling: mobs, {}, {}: none of the creatures it names has {}{}", s.from(), r.text(), stat,
                            statOf(stat) != null ? "" : " (the game knows no such stat)");
        }
        return out;
    }

    /** Why a line may name nobody: " (somemod isn't installed)", or nothing (a typo). */
    static String missing(Strengths.Rule r) {
        String text = r.text(), mod = r.target().rule().ns() != null ? r.target().rule().ns() : text.contains(":") ? text.substring(text.startsWith("#") ? 1 : 0, text.indexOf(':')) : "";
        return mod.isEmpty() || mod.contains("*") || ModList.get().isLoaded(mod) ? "" : " (" + mod + " isn't installed)";
    }

    /** The game's stat of this id, or null. */
    static Attribute statOf(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key == null ? null : ForgeRegistries.ATTRIBUTES.getValue(key);
    }

    private static boolean hasStat(AttributeSupplier has, String stat) {
        Attribute a = statOf(stat);
        return a != null && has.hasAttribute(a);
    }

    // ------------------------------------------------------------------ what each gets
    /** Which of the lines that depend on the dimension reach this one. */
    private static BitSet reaching(ResourceKey<Level> dim) {
        BitSet out = new BitSet();
        int i = 0;
        for (Strengths.Section s : sections)
            for (Strengths.Rule r : s.rules()) if (r.limited()) out.set(i++, r.reaches(dim.location().toString()));
        return out;
    }

    private static Map<EntityType<?>, Strength> table(List<Strengths.Section> active, ResourceKey<Level> dim) {
        Map<EntityType<?>, Strength> out = new IdentityHashMap<>();
        for (Named n : named) {
            Map<String, Strengths.Number> from = Strengths.inForce(active, s -> n.lines().getOrDefault(s, List.of()), dim.location().toString());
            AttributeSupplier has = DefaultAttributes.getSupplier(n.type());
            List<Gift> gifts = new ArrayList<>();
            Map<String, Change> deeds = new HashMap<>();
            from.forEach((what, number) -> {
                if (number.change().nothing()) return;
                if (Strengths.DEEDS.contains(what)) deeds.put(what, number.change());
                else if (hasStat(has, what)) {
                    Gift gift = new Gift(statOf(what), number.change().modifier());
                    gifts.add(gift);
                    limit(n.id(), gift, has.getBaseValue(gift.stat()));
                }
            });
            out.put(n.type(), new Strength(List.copyOf(gifts), Map.copyOf(deeds), from));
        }
        return Collections.unmodifiableMap(out);
    }

    /** "minecraft:warden, minecraft:generic.max_health" -> what the design asks of a creature as its kind is made, and the most the game allows */
    private static final Map<String, String> CUT = new TreeMap<>();

    /** Whether the game's limits cut what the design gives: said once per kind and stat, here where the work is done and not as one spawns. */
    private static void limit(ResourceLocation id, Gift gift, double base) {
        if (!(gift.stat() instanceof RangedAttribute r)) return;
        double wanted = Spawned.withoutLimit(base, List.of(gift.modifier()));
        if (wanted <= r.getMaxValue() * (1 + 1e-9)) return;
        String what = id + ", " + ForgeRegistries.ATTRIBUTES.getKey(r), how = Change.plain(wanted) + " wanted, " + Change.plain(r.getMaxValue()) + " allowed";
        if (CUT.put(what, how) == null)
            DivineScaling.LOG.warn("divine_scaling: {}: {} by the game (a mod can lift its limits: docs/mods/attribute-limits.md)", what, how);
    }

    /** What a mob of this kind that spawns in this dimension now gets, or null when no line of the design ever names it. */
    static Strength of(EntityType<?> type, ResourceKey<Level> dim) {
        Map<ResourceKey<Level>, Map<EntityType<?>, Strength>> t = tables;
        if (t.isEmpty()) return null;
        Map<EntityType<?>, Strength> here = t.get(dim);
        if (here == null) { // a dimension made while the world runs, by a mod
            Map<ResourceKey<Level>, Map<EntityType<?>, Strength>> more = new HashMap<>(t);
            more.put(dim, here = table(Strengths.active(sections, Stages.order()), dim));
            tables = Map.copyOf(more);
        }
        return here.get(type);
    }

    static String summary() {
        List<String> cut = new ArrayList<>();
        CUT.forEach((what, how) -> cut.add(what + ": " + how));
        return lastChange + "; cut by the game's limits: " + (cut.isEmpty() ? "nothing" : String.join(", ", cut));
    }
}
