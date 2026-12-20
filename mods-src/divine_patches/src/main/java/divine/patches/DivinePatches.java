package divine.patches;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Fixes and tweaks to other mods, and to the game itself, that we'd want even if our progression didn't exist (D-040,
 * D-046, D-050, D-081; docs/systems/patches.md). Each fix lives in a folder named after the mod it fixes (fixes/MOD/,
 * fixes/minecraft/ for the game's own: its hooks and what
 * they need), declares itself when the game loads (add, from that folder's own class, found by Forge like any event
 * subscriber), and has a switch in config/divine_patches.json ("fixes": its id, true or false), on unless switched off
 * there; a missing file is written with every fix on. A fix aimed at a mod that isn't installed does nothing. Read at
 * mod setup. This class names no mod.
 */
@Mod(DivinePatches.MOD_ID)
public final class DivinePatches {
    public static final String MOD_ID = "divine_patches";
    public static final Logger LOG = LogUtils.getLogger();

    /** Every fix declared: its switch's id, and what it does (written into the settings file). */
    private static final Map<String, String> FIXES = new TreeMap<>();

    private static volatile Map<String, Boolean> switches = Map.of();

    public DivinePatches() {
        // the folders declare their fixes as the mods are built (FMLConstructModEvent); the switches are read once
        // every fix is known
        FMLJavaModLoadingContext.get().getModEventBus().addListener(EventPriority.LOWEST, (FMLCommonSetupEvent e) -> load(FMLPaths.CONFIGDIR.get().resolve(MOD_ID + ".json")));
    }

    /** A fix's folder declares it: its switch's id and, in a sentence or two, what goes wrong and what the fix does. */
    public static synchronized void add(String id, String what) {
        if (FIXES.putIfAbsent(id, what) != null) LOG.warn("divine_patches: the fix {} is declared twice", id);
    }

    /** Whether a fix is on (every fix is, unless its switch says false). */
    public static boolean on(String fix) {
        return switches.getOrDefault(fix, true);
    }

    private static synchronized void load(Path file) {
        Map<String, Boolean> read = new LinkedHashMap<>();
        try {
            JsonObject root = Files.exists(file) ? JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject() : null;
            JsonObject fixes = root != null && root.has("fixes") ? root.getAsJsonObject("fixes") : new JsonObject();
            for (Map.Entry<String, JsonElement> e : fixes.entrySet()) {
                if (!FIXES.containsKey(e.getKey())) LOG.warn("divine_patches: {} names a fix that doesn't exist: {}", file.getFileName(), e.getKey());
                else read.put(e.getKey(), e.getValue().getAsBoolean());
            }
            // a missing file is written with every fix on; a file from before a fix existed gets that fix added, on
            java.util.List<String> added = FIXES.keySet().stream().filter(id -> !fixes.has(id)).toList();
            if (root == null || !added.isEmpty()) {
                JsonObject out = new JsonObject(), what = new JsonObject(), on = new JsonObject();
                out.addProperty("_about", "divine_patches: fixes to other mods and to the game itself (docs/systems/patches.md). Each fix is on unless set to false here; restart the game to apply.");
                FIXES.forEach((id, text) -> { on.addProperty(id, read.getOrDefault(id, true)); what.addProperty(id, text); });
                out.add("fixes", on);
                out.add("_what_each_does", what);
                Files.createDirectories(file.getParent());
                Files.writeString(file, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(out) + "\n", StandardCharsets.UTF_8);
                if (root != null) LOG.info("divine_patches: {} gets the switch of the new fix(es) {}, on", file.getFileName(), added);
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
