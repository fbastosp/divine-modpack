package divine.worldgen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** A copy's list of things to switch off, read from its settings: what it has of the overworld (AsOverworld) or of the Nether (AsNether). Pure (unit tested through both). */
final class Switches {
    private Switches() { }

    /**
     * The parts that are on: every one unless the copy's list, `key` in its entry, says false by its name. What can't be read
     * is said in the log and left on; the rest of the list still counts.
     */
    static <P extends Enum<P>> Set<P> read(String id, JsonObject copy, String key, Class<P> parts, Function<P, String> name) {
        EnumSet<P> on = EnumSet.allOf(parts);
        if (!copy.has(key)) return Collections.unmodifiableSet(on);
        List<String> names = Arrays.stream(parts.getEnumConstants()).map(name).toList();
        if (!copy.get(key).isJsonObject()) {
            DivineWorldgen.LOG.error("divine_worldgen: copy '{}': \"{}\" must be a list of names with true or false, like {\"{}\": false}; everything stays on", id, key, names.get(0));
            return Collections.unmodifiableSet(on);
        }
        for (Map.Entry<String, JsonElement> e : copy.getAsJsonObject(key).entrySet()) {
            int which = names.indexOf(e.getKey());
            JsonElement v = e.getValue();
            if (which < 0) DivineWorldgen.LOG.error("divine_worldgen: copy '{}': \"{}\" has no \"{}\"; it knows {}", id, key, e.getKey(), names);
            else if (!v.isJsonPrimitive() || !v.getAsJsonPrimitive().isBoolean()) DivineWorldgen.LOG.error("divine_worldgen: copy '{}': \"{}\" is true or false, not {}; it stays on", id, e.getKey(), v);
            else if (!v.getAsBoolean()) on.remove(parts.getEnumConstants()[which]);
        }
        return Collections.unmodifiableSet(on);
    }
}
