package divine.tools.probe;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.locale.Language;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModFileInfo;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * English display names. A dedicated server only knows vanilla's en_us, so this reads every mod file's
 * assets/<namespace>/lang/en_us.json directly (Fabric mods running through Connector included).
 */
final class Lang {
    private final Map<String, String> names = new HashMap<>();
    int files;

    Lang() {
        for (IModFileInfo info : ModList.get().getModFiles()) {
            try {
                Path assets = info.getFile().findResource("assets");
                if (!Files.isDirectory(assets)) continue;
                try (DirectoryStream<Path> spaces = Files.newDirectoryStream(assets)) {
                    for (Path ns : spaces) {
                        Path file = ns.resolve("lang").resolve("en_us.json");
                        if (Files.isRegularFile(file)) load(file);
                    }
                }
            } catch (Throwable t) {
                DivineProbe.LOG.debug("divine_probe: no lang from {}: {}", info.getFile().getFileName(), t.toString());
            }
        }
    }

    private void load(Path file) {
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(r);
            if (!root.isJsonObject()) return;
            JsonObject o = root.getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                String k = e.getKey();
                if (e.getValue().isJsonPrimitive() && (k.startsWith("entity.") || k.startsWith("item.") || k.startsWith("block.")))
                    names.putIfAbsent(k, e.getValue().getAsString().replaceAll("§.", "").trim());
            }
            files++;
        } catch (Throwable ignored) {
            // malformed lang file in some mod: skip it
        }
    }

    /** Display name for a translation key, or null when no language file knows it. */
    String name(String key) {
        String n = names.get(key);
        if (n != null) return n;
        Language vanilla = Language.getInstance();
        return vanilla.has(key) ? vanilla.getOrDefault(key) : null;
    }
}
