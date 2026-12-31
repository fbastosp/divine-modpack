package divine.worldgen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * What a copy of the Nether has of the Nether beyond its land (D-112): each a setting of the copy ("as_nether" in its
 * entry), on unless it says false, as AsOverworld is for the overworld's copies. All but one are the game's own switches
 * in a dimension's type, so they are written into the copy's before the world loads and nothing is asked during play;
 * whether a nether portal can be lit is asked by BaseFireBlockMixin. They change at a restart. Pure (unit tested).
 */
public final class AsNether {
    /** What can be switched, by its name in the settings; `off`: what the copy's dimension type says without it, null when it isn't there. */
    public enum Part {
        /** 1 block here is 8 outside */
        ONE_FOR_EIGHT("one_for_eight", type -> type.addProperty("coordinate_scale", 1.0)),
        /** water dries up, ice and wet sponges too, and lava flows fast and far: one switch in the game */
        HEAT("heat", type -> type.addProperty("ultrawarm", false)),
        /** without it a bed doesn't explode; nobody can sleep in it either (the game asks another switch, which moves compasses too) */
        BEDS_EXPLODE("beds_explode", type -> type.addProperty("bed_works", true)),
        RESPAWN_ANCHORS("respawn_anchors", type -> type.addProperty("respawn_anchor_works", false)),
        /** piglins and hoglins stay what they are; without it they turn, as in the overworld */
        PIGLINS_SAFE("piglins_safe", type -> type.addProperty("piglin_safe", false)),
        NETHER_PORTALS("nether_portals", null);

        final String key;
        private final Consumer<JsonObject> off;

        Part(String key, Consumer<JsonObject> off) { this.key = key; this.off = off; }
    }

    static final String KEY = "as_nether";
    static final Set<Part> ALL = Collections.unmodifiableSet(EnumSet.allOf(Part.class));

    private AsNether() { }

    /** A copy's "as_nether" entry: every part is on unless the entry says false. What can't be read is said and left on. */
    static Set<Part> parse(String id, JsonObject copy) {
        if (!copy.has(KEY)) return ALL;
        if (!copy.get(KEY).isJsonObject()) {
            DivineWorldgen.LOG.error("divine_worldgen: copy '{}': \"{}\" must be a list of names with true or false, like {\"heat\": false}; everything stays on", id, KEY);
            return ALL;
        }
        EnumSet<Part> out = EnumSet.allOf(Part.class);
        for (Map.Entry<String, JsonElement> e : copy.getAsJsonObject(KEY).entrySet()) {
            Part part = Arrays.stream(Part.values()).filter(p -> p.key.equals(e.getKey())).findFirst().orElse(null);
            JsonElement v = e.getValue();
            if (part == null) DivineWorldgen.LOG.error("divine_worldgen: copy '{}': \"{}\" has no \"{}\"; it knows {}", id, KEY, e.getKey(), names());
            else if (!v.isJsonPrimitive() || !v.getAsJsonPrimitive().isBoolean()) DivineWorldgen.LOG.error("divine_worldgen: copy '{}': \"{}\" is true or false, not {}; it stays on", id, part.key, v);
            else if (!v.getAsBoolean()) out.remove(part);
        }
        return Collections.unmodifiableSet(out);
    }

    /** The copy's dimension type with what is switched off taken out; the same object when nothing is. */
    static JsonObject type(JsonObject type, Set<Part> on) {
        if (on.equals(ALL)) return type;
        JsonObject out = type.deepCopy();
        for (Part p : Part.values()) if (p.off != null && !on.contains(p)) p.off.accept(out);
        return out;
    }

    private static List<String> names() { return Arrays.stream(Part.values()).map(p -> p.key).toList(); }
}
