package divine.scaling;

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
            List<String> problems = new ArrayList<>();
            List<Strengths.Section> mobs = Strengths.read(root.getAsJsonObject("mobs"), problems);
            problems.replaceAll(p -> "mobs, " + p);
            WorldAge.settings(root.getAsJsonObject("world_age"), problems);
            Mobs.settings(mobs);
            for (String p : problems) DivineScaling.LOG.warn("divine_scaling: {} (left out)", p);
            int lines = 0;
            for (Strengths.Section s : mobs) lines += s.rules().size();
            return (lines == 0 ? "the design says nothing on how strong mobs are" : lines + " line(s) on mobs in " + mobs.size() + " section(s)")
                    + (problems.isEmpty() ? "" : "; " + problems.size() + " thing(s) not read (above)");
        } catch (Exception ex) {
            DivineScaling.LOG.error("divine_scaling: could not read {}; keeping the previous settings", file, ex);
            return "error: " + ex.getMessage() + " (previous settings kept)";
        }
    }
}
