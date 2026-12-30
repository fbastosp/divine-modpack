package divine.scaling;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * This mod's settings: config/divine_scaling.json, written by the generator from the design file (D-041) and never by
 * hand. Read when a server starts and by /divine reload. A missing file is written with nothing in it: then everything is
 * as its mod made it. A file that can't be read keeps the last good settings (C-12).
 */
final class ScalingConfig {
    private static final String DEFAULT = """
            {
              "_about": [
                "divine_scaling: how strong mobs, items and the player are (docs/systems/scaling.md).",
                "Written from the design file by tools/progression.ps1; without it, everything is as its mod made it.",
                "Reload in game: /divine reload"
              ]
            }
            """;

    private ScalingConfig() { }

    static Path file() { return FMLPaths.CONFIGDIR.get().resolve("divine_scaling.json"); }

    /** Reads the file and hands its lines on. Returns a one-line summary for the log. Server thread. */
    static String load() {
        Path file = file();
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, DEFAULT, StandardCharsets.UTF_8);
            }
            JsonObject root;
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { root = JsonParser.parseReader(r).getAsJsonObject(); }
            return apply(root);
        } catch (Exception ex) {
            DivineScaling.LOG.error("divine_scaling: could not read {}; keeping the previous settings", file, ex);
            return "error: " + ex.getMessage() + " (previous settings kept)";
        }
    }

    /** Hands each part of the file to its class. A file wrong in one of them is refused whole, before any of it is taken (C-12). */
    static String apply(JsonObject root) {
        JsonObject mobs = part(root, "mobs"), ages = part(root, "world_age"), player = part(root, "player");
        JsonElement items = root.get("items");
        if (items != null && !items.isJsonArray()) throw new IllegalArgumentException("\"items\" must be a list of lines, got " + items);
        List<String> problems = new ArrayList<>(), onMobs = new ArrayList<>(), onItems = new ArrayList<>(), onPlayer = new ArrayList<>();
        List<Strengths.Section> sections = Strengths.read(mobs, onMobs);
        Mobs.settings(sections);
        WorldAge.settings(ages, problems);
        Items.settings(items, onItems);
        Players.settings(player, onPlayer);
        for (String p : onMobs) problems.add("mobs, " + p);
        for (String p : onItems) problems.add("items, " + p);
        for (String p : onPlayer) problems.add("player, " + p);
        for (String p : problems) DivineScaling.LOG.warn("divine_scaling: {} (left out)", p);
        int onThem = items == null ? 0 : items.getAsJsonArray().size(), lines = 0;
        for (Strengths.Section s : sections) lines += s.rules().size();
        return (lines + onThem == 0 ? "the design says nothing on how strong mobs and items are" : lines + " line(s) on mobs in " + sections.size() + " section(s), " + onThem + " on items")
                + (problems.isEmpty() ? "" : "; " + problems.size() + " thing(s) not read (above)");
    }

    /** A part of the file, or null when it isn't there. */
    private static JsonObject part(JsonObject root, String name) {
        JsonElement e = root.get(name);
        if (e != null && !e.isJsonObject()) throw new IllegalArgumentException("\"" + name + "\" must hold names and what each gets, got " + e);
        return e == null ? null : e.getAsJsonObject();
    }
}
