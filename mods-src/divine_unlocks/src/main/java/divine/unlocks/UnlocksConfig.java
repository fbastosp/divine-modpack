package divine.unlocks;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * divine_unlocks' own settings: config/divine_unlocks.json. What belongs to each stage is divine_stage's
 * (config/divine_stage.json), not here. This file holds how loot changes as stages open ("loot_by_stage",
 * LootByStage), written by the generator from the design file (D-041), and how this mod does its work
 * ("quiet_viewer"; a key that is missing keeps its default). When the file is missing the mod writes its defaults.
 * Read when the server starts and by /divine reload.
 */
final class UnlocksConfig {
    /** quiet viewer (option D of docs/archive/core-recipe-viewer-options.md): on, unless the config says "quiet_viewer": false */
    private static volatile boolean quietViewer = true;

    private static final String DEFAULT = """
            {
              "_about": [
                "divine_unlocks: what a player can make, find, trade and look up follows the stages (docs/systems/unlocks.md).",
                "What belongs to each stage is in divine_stage.json, generated from the design file; this file is only how this mod works.",
                "quiet_viewer: true (default) = the recipe viewer (JEI) shows what a stage opens without restarting;",
                "  false = the game sends the new recipe list and the viewer restarts (a pause of seconds in a large pack).",
                "Reload in game: /divine reload"
              ],
              "quiet_viewer": true
            }
            """;

    private UnlocksConfig() { }

    static boolean quietViewer() { return quietViewer; }

    static Path file() { return FMLPaths.CONFIGDIR.get().resolve("divine_unlocks.json"); }

    /** Reads the file, writing the defaults first when it is missing. Returns a one-line summary; a broken file keeps the previous settings. */
    static String load() {
        Path file = file();
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, DEFAULT, StandardCharsets.UTF_8);
            }
            JsonObject root;
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { root = JsonParser.parseReader(r).getAsJsonObject(); }
            quietViewer = !root.has("quiet_viewer") || root.get("quiet_viewer").getAsBoolean();
            String byStage = LootByStage.setRules(root.has("loot_by_stage") && root.get("loot_by_stage").isJsonObject() ? root.getAsJsonObject("loot_by_stage") : null);
            return "quiet viewer " + (quietViewer ? "on" : "off") + "; " + byStage;
        } catch (Exception ex) {
            DivineUnlocks.LOG.error("divine_unlocks: could not read {}; keeping the previous settings", file, ex);
            return "error: " + ex.getMessage() + " (previous settings kept)";
        }
    }
}
