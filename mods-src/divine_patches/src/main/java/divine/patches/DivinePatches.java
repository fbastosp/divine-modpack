package divine.patches;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Fixes and tweaks to other mods, unrelated to stages (D-040, D-046; docs/systems/patches.md). Every fix has a switch
 * in config/divine_patches.json ("fixes": its id, true or false), on unless switched off there; a missing file is
 * written with every fix on. A fix aimed at a mod that isn't installed does nothing. Read when the game starts.
 */
@Mod(DivinePatches.MOD_ID)
public final class DivinePatches {
    public static final String MOD_ID = "divine_patches";
    public static final Logger LOG = LogUtils.getLogger();

    /** Chaos Persists: a world stopping while it relights a chunk waits forever at "Saving world(s)". */
    public static final String CHAOSPERSISTS_SAVING_WORLD = "chaospersists_saving_world_freeze";

    /** Every fix: its switch, and what it does (written into the settings file). */
    private static final Map<String, String> FIXES = new LinkedHashMap<>();
    static {
        FIXES.put(CHAOSPERSISTS_SAVING_WORLD, "Chaos Persists 0.9.2: a server or a single-player world that stops while it relights a chunk waits forever at "
                + "'Saving world(s)'. While stopping, that relight's last step (marking the chunk, sending it to players) is left out.");
    }

    private static volatile Map<String, Boolean> switches = Map.of();

    public DivinePatches() {
        load(FMLPaths.CONFIGDIR.get().resolve(MOD_ID + ".json"));
    }

    /** Whether a fix is on (every fix is, unless its switch says false). */
    public static boolean on(String fix) {
        return switches.getOrDefault(fix, true);
    }

    private static void load(Path file) {
        Map<String, Boolean> read = new LinkedHashMap<>();
        try {
            if (Files.exists(file)) {
                JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                JsonObject fixes = root.has("fixes") ? root.getAsJsonObject("fixes") : new JsonObject();
                for (Map.Entry<String, JsonElement> e : fixes.entrySet()) {
                    if (!FIXES.containsKey(e.getKey())) LOG.warn("divine_patches: {} names a fix that doesn't exist: {}", file.getFileName(), e.getKey());
                    else read.put(e.getKey(), e.getValue().getAsBoolean());
                }
            } else {
                JsonObject root = new JsonObject();
                root.addProperty("_about", "divine_patches: fixes to other mods (docs/systems/patches.md). Each fix is on unless set to false here; restart the game to apply.");
                JsonObject fixes = new JsonObject(), what = new JsonObject();
                FIXES.forEach((id, text) -> { fixes.addProperty(id, true); what.addProperty(id, text); });
                root.add("fixes", fixes);
                root.add("_what_each_does", what);
                Files.createDirectories(file.getParent());
                Files.writeString(file, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root) + "\n", StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            LOG.error("divine_patches: could not read {} ({}); every fix stays on", file, e.toString());
        }
        switches = Map.copyOf(read);
        StringBuilder s = new StringBuilder();
        FIXES.keySet().forEach(id -> s.append(s.length() == 0 ? "" : ", ").append(id).append(on(id) ? " on" : " OFF"));
        LOG.info("divine_patches: {} fix(es): {}", FIXES.size(), s);
    }
}
