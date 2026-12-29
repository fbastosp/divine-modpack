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
 * The design's lines on how strong mobs are, and which of their numbers is in force (docs/systems/scaling.md, section 2).
 * Lines come in sections: from the world's start, and from each stage on. A number is always against what the mod gives,
 * never against an earlier stage's (D-044).
 * <p>
 * Each number stands on its own (D-108). For one stat of one mob: within a section, the line that names the mob most
 * precisely among those that say this stat (an id, a pattern, a #tag, a whole mod, "*:*"; then one for some dimensions
 * before one for all; then the one written later); over the sections, the last one that says it, the start's first and
 * then each open stage's in the order they opened. "*:*" without dimensions of its own reaches the three vanilla
 * dimensions and the overworld copies (D-079).
 * <p>
 * Pure logic: no world, no registry; a stat is its id as text.
 */
final class Strengths {
    static final String HEALTH = "minecraft:generic.max_health", WALKING = "minecraft:generic.movement_speed",
            FLYING = "minecraft:generic.flying_speed", SIGHT = "minecraft:generic.follow_range", ATTACK = "minecraft:generic.attack_damage";

    /** The design's words, and what the game calls them. Any other stat is written by its id. A mob has the speed it uses, or both. */
    static final Map<String, List<String>> WORDS = new LinkedHashMap<>();
    static {
        WORDS.put("health", List.of(HEALTH));
        WORDS.put("armor", List.of("minecraft:generic.armor"));
        WORDS.put("toughness", List.of("minecraft:generic.armor_toughness"));
        WORDS.put("speed", List.of(WALKING, FLYING));
        WORDS.put("knockback_resistance", List.of("minecraft:generic.knockback_resistance"));
        WORDS.put("sight", List.of(SIGHT));
    }

    /** The design's words for what a mob does, beside its stats (Deeds). Each is its own name. */
    static final Set<String> DEEDS = Set.of(Deeds.DAMAGE);

    /** One line. {@code gives}: stat id, or deed, to number. {@code order}: its place in the section. */
    record Rule(String text, Target target, Set<String> dimensions, Map<String, Change> gives, int order) {
        boolean before(Rule other) {
            if (target.rank() != other.target.rank()) return target.rank() > other.target.rank();
            if (dimensions.isEmpty() != other.dimensions.isEmpty()) return other.dimensions.isEmpty();
            return order > other.order;
        }

        boolean reaches(String dimension) {
            if (!dimensions.isEmpty()) return dimensions.contains(dimension);
            return !target.everything() || dimension.equals("minecraft:overworld") || dimension.equals("minecraft:the_nether")
                    || dimension.equals("minecraft:the_end") || dimension.startsWith("divine_worldgen:");
        }

        /** Whether where it applies depends on the dimension. */
        boolean limited() { return !dimensions.isEmpty() || target.everything(); }
    }

    /** The lines from the world's start (stage null), or from a stage on. */
    record Section(String stage, List<Rule> rules) {
        /** The lines that name this mob, whatever they give and wherever. */
        List<Rule> naming(ResourceLocation id, Predicate<String> inTag) {
            List<Rule> out = new ArrayList<>();
            for (Rule r : rules) if (r.target().matches(id, inTag)) out.add(r);
            return out;
        }

        String from() { return stage == null ? "the start" : stage; }
    }

    /** A number in force, and the line it comes from. */
    record Number(Change change, Section from, Rule rule) { }

    private Strengths() { }

    /** Reads {"from_start": [lines], "by_stage": {stage: [lines]}}. A line, or a number, that can't be read is left out and said in {@code problems}. */
    static List<Section> read(JsonObject mobs, List<String> problems) {
        List<Section> out = new ArrayList<>();
        if (mobs == null) return out;
        if (mobs.has("from_start")) out.add(section(null, mobs.get("from_start"), problems));
        JsonElement byStage = mobs.get("by_stage");
        if (byStage != null && byStage.isJsonObject())
            for (Map.Entry<String, JsonElement> e : byStage.getAsJsonObject().entrySet()) out.add(section(e.getKey(), e.getValue(), problems));
        else if (byStage != null) problems.add("by_stage must hold stages, each with its list of lines, got " + byStage);
        return List.copyOf(out);
    }

    private static Section section(String stage, JsonElement lines, List<String> problems) {
        String where = stage == null ? "from the start" : stage;
        List<Rule> rules = new ArrayList<>();
        if (!lines.isJsonArray()) problems.add(where + ": a list of lines was expected, got " + lines);
        else {
            JsonArray list = lines.getAsJsonArray();
            for (int i = 0; i < list.size(); i++) {
                try { rules.add(rule(list.get(i), where, i, problems)); }
                catch (RuntimeException ex) { problems.add(where + ": " + ex.getMessage()); }
            }
        }
        return new Section(stage, List.copyOf(rules));
    }

    private static Rule rule(JsonElement line, String where, int order, List<String> problems) {
        JsonObject o = line.isJsonObject() ? line.getAsJsonObject() : new JsonObject();
        if (!o.has("match") || !o.has("gives") || !o.get("gives").isJsonObject()) throw new IllegalArgumentException("a line needs \"match\" and \"gives\", got " + line);
        String match = o.get("match").getAsString();
        Set<String> dimensions = new TreeSet<>();
        if (o.has("dimensions")) for (JsonElement d : o.getAsJsonArray("dimensions")) dimensions.add(d.getAsString());
        Map<String, Change> gives = new TreeMap<>();
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("gives").entrySet()) {
            String word = e.getKey();
            try {
                Change change = Change.read(e.getValue());
                for (String stat : statsOf(word)) {
                    if (stat.equals(HEALTH) && !change.adds() && change.amount() == 0) throw new IllegalArgumentException("a mob with no health can't live");
                    gives.put(stat, change);
                }
            } catch (IllegalArgumentException ex) { problems.add(where + ", " + match + ", " + word + ": " + ex.getMessage()); }
        }
        return new Rule(match, Target.parse(match), Set.copyOf(dimensions), Map.copyOf(gives), order);
    }

    /** The stats (or the deed) a word of the design, or a stat's own id, stands for. */
    private static List<String> statsOf(String word) {
        List<String> stats = WORDS.get(word);
        if (stats != null) return stats;
        if (DEEDS.contains(word)) return List.of(word);
        if (word.indexOf(':') <= 0) throw new IllegalArgumentException("not one of " + String.join(", ", WORDS.keySet()) + ", " + String.join(", ", new TreeSet<>(DEEDS)) + ", nor a stat's id");
        if (word.equals(ATTACK)) throw new IllegalArgumentException("a mob's damage is more than this stat: write damage");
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
