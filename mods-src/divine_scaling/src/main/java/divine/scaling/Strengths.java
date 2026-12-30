package divine.scaling;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The design's lines on how strong mobs and items are, and which of their numbers is in force (docs/systems/scaling.md,
 * section 2). Lines come in sections: from the world's start, and from each stage on (mobs only: an item's stats never
 * change, D-039). A number is always against what the mod gives, never against an earlier stage's (D-044).
 * <p>
 * Each number stands on its own (D-108). For one stat of one mob: within a section, the line that names the mob most
 * precisely among those that say this stat (an id, a pattern, a #tag, a whole mod, "*:*"; then one for some dimensions
 * before one for all; then the one written later); over the sections, the last one that says it, the start's first and
 * then each open stage's in the order they opened. For mobs, "*:*" without dimensions of its own reaches the three vanilla
 * dimensions and the overworld copies (D-079); for items it is every item.
 * <p>
 * Pure logic: no world, no registry; a stat is its id as text.
 */
final class Strengths {
    static final String HEALTH = "minecraft:generic.max_health", WALKING = "minecraft:generic.movement_speed",
            FLYING = "minecraft:generic.flying_speed", SIGHT = "minecraft:generic.follow_range", ATTACK = "minecraft:generic.attack_damage",
            READY = "minecraft:generic.attack_speed", ARMOR = "minecraft:generic.armor", TOUGHNESS = "minecraft:generic.armor_toughness",
            FIRM = "minecraft:generic.knockback_resistance", DURABILITY = "durability";

    /** What a mob or an item does, beside its stats (Deeds): words of the design that are no stat of the game. */
    static final Set<String> DEEDS = Set.of(Deeds.DAMAGE, Deeds.EFFECTS, Deeds.HEALING, Deeds.EXPLOSION, Deeds.POWER, Deeds.COOLDOWN);

    /** The design's words for one kind of thing, and what each stands for: stats of the game, or itself. Any other stat is written by its id. */
    record Words(Map<String, List<String>> all) {
        private static Words of(Object... pairs) {
            Map<String, List<String>> m = new LinkedHashMap<>();
            for (int i = 0; i < pairs.length; i += 2) m.put((String) pairs[i], stats((String) pairs[i + 1]));
            return new Words(m);
        }

        private static List<String> stats(String joined) { return List.of(joined.split(" ")); }
    }

    /** A mob has the speed it uses, walking or flying, or both. */
    static final Words MOBS = Words.of("health", HEALTH, "armor", ARMOR, "toughness", TOUGHNESS, "speed", WALKING + " " + FLYING, "knockback_resistance", FIRM, "sight", SIGHT,
            Deeds.DAMAGE, Deeds.DAMAGE, Deeds.EFFECTS, Deeds.EFFECTS, Deeds.HEALING, Deeds.HEALING, Deeds.EXPLOSION, Deeds.EXPLOSION);
    static final Words PLAYER = Words.of("health", HEALTH, "armor", ARMOR, "toughness", TOUGHNESS, "speed", WALKING, "attack_speed", READY, "knockback_resistance", FIRM,
            Deeds.DAMAGE, Deeds.DAMAGE);
    /** An item's `damage` is its plain hit, a stat; what else it does is its power. */
    static final Words ITEMS = Words.of("damage", ATTACK, "attack_speed", READY, "armor", ARMOR, "toughness", TOUGHNESS, "knockback_resistance", FIRM, DURABILITY, DURABILITY,
            Deeds.POWER, Deeds.POWER, Deeds.COOLDOWN, Deeds.COOLDOWN, Deeds.EFFECTS, Deeds.EFFECTS, Deeds.HEALING, Deeds.HEALING);

    /** One line. {@code gives}: stat id, or deed, to number. {@code order}: its place in the section. */
    record Rule(String text, Target target, Set<String> dimensions, Map<String, Change> gives, int order) {
        boolean before(Rule other) {
            if (target.rank() != other.target.rank()) return target.rank() > other.target.rank();
            if (dimensions.isEmpty() != other.dimensions.isEmpty()) return other.dimensions.isEmpty();
            return order > other.order;
        }

        /** {@code dimension}: null for an item, which is nowhere. */
        boolean reaches(String dimension) {
            if (dimension == null) return dimensions.isEmpty();
            if (!dimensions.isEmpty()) return dimensions.contains(dimension);
            return !target.everything() || dimension.equals("minecraft:overworld") || dimension.equals("minecraft:the_nether")
                    || dimension.equals("minecraft:the_end") || dimension.startsWith("divine_worldgen:");
        }

        /** Whether where it applies depends on the dimension. */
        boolean limited() { return !dimensions.isEmpty() || target.everything(); }
    }

    /**
     * The lines from the world's start (stage null), or from a stage on. {@code byId}, {@code byMod}: those that name one
     * thing or one mod, found at once (a design has hundreds, a pack thousands of items); {@code rest}: patterns, #tags,
     * everything, which are asked one by one.
     */
    record Section(String stage, List<Rule> rules, Map<String, List<Rule>> byId, Map<String, List<Rule>> byMod, List<Rule> rest) {
        static Section of(String stage, List<Rule> rules) {
            Map<String, List<Rule>> byId = new HashMap<>(), byMod = new HashMap<>();
            List<Rule> rest = new ArrayList<>();
            for (Rule r : rules) {
                String id = r.target().rule().exact(), mod = r.target().rule().ns();
                if (id != null) byId.computeIfAbsent(id, k -> new ArrayList<>()).add(r);
                else if (mod == null) rest.add(r);
                else {
                    byMod.computeIfAbsent(mod, k -> new ArrayList<>()).add(r);
                    for (String other : r.target().otherNames()) byMod.computeIfAbsent(other, k -> new ArrayList<>()).add(r);
                }
            }
            return new Section(stage, List.copyOf(rules), byId, byMod, rest);
        }

        /** The lines that name this mob or item, whatever they give and wherever. */
        List<Rule> naming(ResourceLocation id, Predicate<String> inTag) {
            List<Rule> out = new ArrayList<>(byId.getOrDefault(id.toString(), List.of()));
            out.addAll(byMod.getOrDefault(id.getNamespace(), List.of()));
            for (Rule r : rest) if (r.target().matches(id, inTag)) out.add(r);
            return out;
        }

        String from() { return stage == null ? "the start" : stage; }
    }

    /** A number in force, and the line it comes from. */
    record Number(Change change, Section from, Rule rule) { }

    private Strengths() { }

    /** Reads {"from_start": x, "by_stage": {stage: x}} (null: nothing): what is said by whom, in order; "" is the start. For mobs, the player and the world's age alike. */
    static Map<String, JsonElement> said(JsonObject o, List<String> problems) {
        Map<String, JsonElement> out = new LinkedHashMap<>();
        if (o == null) return out;
        if (o.has("from_start")) out.put("", o.get("from_start"));
        JsonElement byStage = o.get("by_stage");
        if (byStage != null && byStage.isJsonObject()) byStage.getAsJsonObject().entrySet().forEach(e -> out.put(e.getKey(), e.getValue()));
        else if (byStage != null) problems.add("by_stage must hold stages, each with what it says, got " + byStage);
        return out;
    }

    /** Reads the lines on mobs: a list of them from the start and by stage. A line, or a number, that can't be read is left out and said in {@code problems}. */
    static List<Section> read(JsonObject mobs, List<String> problems) {
        List<Section> out = new ArrayList<>();
        said(mobs, problems).forEach((stage, lines) -> out.add(section(stage.isEmpty() ? null : stage, lines, MOBS, problems)));
        return List.copyOf(out);
    }

    /** Reads the lines on items: one list, for the whole game (null: none). */
    static Section items(JsonElement lines, List<String> problems) { return lines == null ? Section.of(null, List.of()) : section(null, lines, ITEMS, problems); }

    private static Section section(String stage, JsonElement lines, Words words, List<String> problems) {
        String where = stage == null ? "from the start" : stage;
        List<Rule> rules = new ArrayList<>();
        if (!lines.isJsonArray()) problems.add(where + ": a list of lines was expected, got " + lines);
        else {
            JsonArray list = lines.getAsJsonArray();
            for (int i = 0; i < list.size(); i++) {
                try { rules.add(rule(list.get(i), where, i, words, problems)); }
                catch (RuntimeException ex) { problems.add(where + ": " + ex.getMessage()); }
            }
        }
        return Section.of(stage, rules);
    }

    private static Rule rule(JsonElement line, String where, int order, Words words, List<String> problems) {
        JsonObject o = line.isJsonObject() ? line.getAsJsonObject() : new JsonObject();
        if (!o.has("match") || !o.has("gives") || !o.get("gives").isJsonObject()) throw new IllegalArgumentException("a line needs \"match\" and \"gives\", got " + line);
        String match = o.get("match").getAsString();
        Set<String> dimensions = new TreeSet<>();
        if (o.has("dimensions") && words == ITEMS) throw new IllegalArgumentException(match + ": an item is the same in every dimension");
        if (o.has("dimensions")) for (JsonElement d : o.getAsJsonArray("dimensions")) dimensions.add(d.getAsString());
        return new Rule(match, Target.parse(match), Set.copyOf(dimensions), Map.copyOf(gives(o.getAsJsonObject("gives"), words, where + ", " + match, problems)), order);
    }

    /** Reads {thing: number}: stat id, or deed, to number. What can't be read is left out and said. */
    static Map<String, Change> gives(JsonObject things, Words words, String where, List<String> problems) {
        Map<String, Change> gives = new TreeMap<>();
        for (Map.Entry<String, JsonElement> e : things.entrySet()) {
            String word = e.getKey();
            try {
                Change change = Change.read(e.getValue());
                for (String stat : statsOf(word, words)) {
                    if (stat.equals(READY) && !change.adds() && change.amount() == 0) throw new IllegalArgumentException("a weapon would never be ready again");
                    if (stat.equals(HEALTH) && !change.adds() && change.amount() == 0) throw new IllegalArgumentException("nobody lives with no health");
                    gives.put(stat, change);
                }
            } catch (IllegalArgumentException ex) { problems.add(where + ", " + word + ": " + ex.getMessage()); }
        }
        return gives;
    }

    /** The stats (or the deed) a word of the design, or a stat's own id, stands for. */
    private static List<String> statsOf(String word, Words words) {
        List<String> stats = words.all().get(word);
        if (stats != null) return stats;
        if (word.indexOf(':') <= 0) throw new IllegalArgumentException("not one of " + String.join(", ", words.all().keySet()) + ", nor a stat's id");
        if (words != ITEMS && word.equals(ATTACK)) throw new IllegalArgumentException("what they deal is more than this stat: write damage");
        return List.of(word);
    }

    /** The sections in force, in the order they override each other: the start's, then each open stage's in the order it opened. */
    static List<Section> active(List<Section> sections, List<String> openInOrder) {
        List<Section> out = new ArrayList<>();
        for (Section s : sections) if (s.stage() == null) out.add(s);
        for (String stage : openInOrder) for (Section s : sections) if (stage.equals(s.stage())) out.add(s);
        return out;
    }

    /** The number in force for each stat and deed of one mob in one dimension. {@code naming}: a section's lines that name the mob. */
    static Map<String, Number> inForce(List<Section> active, Function<Section, List<Rule>> naming, String dimension) {
        Map<String, Number> out = new TreeMap<>();
        for (Section s : active) {
            Map<String, Rule> best = new HashMap<>();
            for (Rule r : naming.apply(s)) {
                if (!r.reaches(dimension)) continue;
                for (String stat : r.gives().keySet()) best.merge(stat, r, (known, other) -> other.before(known) ? other : known);
            }
            best.forEach((stat, r) -> out.put(stat, new Number(r.gives().get(stat), s, r))); // over what an earlier section said
        }
        return out;
    }
}
