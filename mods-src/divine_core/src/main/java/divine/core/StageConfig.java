package divine.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * What the design says about each stage: config/divine_core.json, generated from the design file
 * (tools\progression.ps1); nobody edits it by hand.
 * <p>
 * A stage opens when any player earns a hidden advancement tied to it (step 2 of docs/proposals/divine-core.md).
 * Those advancements are written from the config into a datapack of our own, offered to the server with the other
 * packs: they have no display, so no toast, no chat line and no place in the advancement screen (D-031).
 */
final class StageConfig {
    /** `requires`: stages that must be open first. `criteria`: the hidden advancement's body, or null. `advancements`: existing advancements that also fire it. `commands`: run once when it opens. */
    record Stage(String id, List<String> requires, JsonObject criteria, List<ResourceLocation> advancements, List<String> commands) { }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile Map<String, Stage> stages = Map.of();
    private static volatile String problem;
    /** quiet viewer (option D of docs/proposals/recipe-viewer-update-options.md): on, unless the config says "quiet_viewer": false */
    private static volatile boolean quietViewer = true;

    static boolean quietViewer() { return quietViewer; }

    private StageConfig() { }

    static Path file() { return FMLPaths.CONFIGDIR.get().resolve("divine_core.json"); }

    static Map<String, Stage> stages() { return stages; }

    static Stage get(String id) { return stages.get(id); }

    /** The advancement that opens this stage. */
    static ResourceLocation trigger(String stage) { return new ResourceLocation(DivineCore.MOD_ID, "stage/" + stage); }

    /** Reads the config. Returns a one-line summary; a broken file keeps the previous stages. */
    static String load() {
        Path file = file();
        if (!Files.exists(file)) { stages = Map.of(); Content.setRules(List.of()); problem = null; return "no " + file.getFileName() + ": stages open by command only"; }
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
            Map<String, Stage> out = new LinkedHashMap<>();
            List<Content.Rule> rules = new ArrayList<>();
            for (String s : strings(root, "always")) rules.add(Content.Rule.parse(null, s)); // never locked, whatever their mod's stage
            if (root.has("stages")) for (JsonElement e : root.getAsJsonArray("stages")) {
                JsonObject o = e.getAsJsonObject();
                String id = o.get("id").getAsString();
                if (!Stages.validName(id)) throw new IllegalArgumentException("not a stage name: " + id);
                if (out.containsKey(id)) throw new IllegalArgumentException("stage listed twice: " + id);
                List<ResourceLocation> advancements = new ArrayList<>();
                for (String s : strings(o, "advancements")) advancements.add(new ResourceLocation(s));
                for (String s : strings(o, "content")) rules.add(Content.Rule.parse(id, s)); // what this stage opens
                out.put(id, new Stage(id, List.copyOf(strings(o, "requires")), o.has("unlock") ? o.getAsJsonObject("unlock") : null,
                        List.copyOf(advancements), List.copyOf(strings(o, "commands"))));
            }
            for (Stage s : out.values())
                for (String need : s.requires()) if (!out.containsKey(need)) throw new IllegalArgumentException(s.id() + " requires an unknown stage: " + need);
            stages = Map.copyOf(out);
            quietViewer = !root.has("quiet_viewer") || root.get("quiet_viewer").getAsBoolean();
            Content.setRules(rules);
            problem = null;
            long withTrigger = out.values().stream().filter(s -> s.criteria() != null || !s.advancements().isEmpty()).count();
            return out.size() + " stage(s), " + withTrigger + " with a trigger, " + rules.size() + " rule(s) on what belongs to them" + (quietViewer ? "" : ", quiet viewer off");
        } catch (Exception ex) {
            problem = ex.getMessage();
            DivineCore.LOG.error("divine_core: could not read {}; keeping the previous stages", file, ex);
            return "error: " + ex.getMessage() + " (previous stages kept)";
        }
    }

    static String problem() { return problem; }

    private static List<String> strings(JsonObject o, String key) {
        List<String> out = new ArrayList<>();
        if (o.has(key)) for (JsonElement e : o.getAsJsonArray(key)) out.add(e.getAsString());
        return out;
    }

    // ------------------------------------------------------------------ the hidden advancements, as a datapack

    /** Offered whenever the server builds its datapack list: the config is read and the pack written just before. */
    static RepositorySource packSource() {
        return add -> {
            DivineCore.LOG.info("divine_core: {}", load());
            Path dir = writePack();
            if (dir == null) return;
            Pack pack = Pack.readMetaAndCreate("divine_core_triggers", Component.literal("Divine Core: stage triggers"), true,
                    id -> new PathPackResources(id, dir, false), PackType.SERVER_DATA, Pack.Position.TOP, PackSource.BUILT_IN);
            if (pack != null) add.accept(pack);
        };
    }

    /** Writes one advancement per stage that has criteria. Returns the pack's folder, or null when there is none to offer. */
    static Path writePack() {
        Path root = FMLPaths.GAMEDIR.get().resolve(DivineCore.MOD_ID).resolve("trigger-pack");
        try {
            if (Files.exists(root)) try (Stream<Path> walk = Files.walk(root)) {
                for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
            Set<String> written = new TreeSet<>();
            for (Stage s : stages.values()) {
                if (s.criteria() == null) continue;
                JsonObject adv = new JsonObject(); // no "display", no "parent": nothing of it is ever shown
                adv.add("criteria", s.criteria().get("criteria"));
                if (s.criteria().has("requirements")) adv.add("requirements", s.criteria().get("requirements"));
                Path file = root.resolve("data").resolve(DivineCore.MOD_ID).resolve("advancements").resolve("stage").resolve(s.id() + ".json");
                Files.createDirectories(file.getParent());
                Files.writeString(file, GSON.toJson(adv), StandardCharsets.UTF_8);
                written.add(s.id());
            }
            if (written.isEmpty()) return null;
            JsonObject meta = new JsonObject(), pack = new JsonObject();
            pack.addProperty("description", "Divine Core: stage triggers");
            pack.addProperty("pack_format", 15);
            meta.add("pack", pack);
            Files.writeString(root.resolve("pack.mcmeta"), GSON.toJson(meta), StandardCharsets.UTF_8);
            return root;
        } catch (IOException | RuntimeException ex) {
            DivineCore.LOG.error("divine_core: could not write the stage triggers; stages open by command only", ex);
            return null;
        }
    }

    /** For a JsonArray of strings in generated files. */
    static JsonArray array(Iterable<String> values) { JsonArray a = new JsonArray(); for (String v : values) a.add(v); return a; }
}
