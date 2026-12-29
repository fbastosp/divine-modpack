package divine.tools.testkit;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementList;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAdvancementsPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * What a player's game shows of the advancements (step 8 of the stages, divine_unlocks): the tabs, what hangs in them
 * and under what, which are ticked, and the pop-ups and chat lines that came since the last look. The same answer for
 * a person's game (client/AdvancementEyes reads the real one) and for a test player (Seen: the packets it is sent,
 * applied the way ClientAdvancements applies them).
 * <p>
 * What is expected is never read from our mods: whether an advancement has something to show, and how Minecraft's own
 * should hang, come from the data files (docs/guides/test-tools.md, "Advancements").
 */
public final class AdvancementLook {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private AdvancementLook() { }

    // ------------------------------------------------------------------ a test player's game, modelled

    /**
     * What a test player's game would hold. Its connection (TestPlayers) only notes what it is sent, with what counted as
     * earned at that moment: that runs inside whatever is being timed. A look takes it all in, on the server thread.
     */
    static final class Seen {
        private record Told(Object packet, Set<ResourceLocation> done) { }

        private final java.util.Queue<Told> waiting = new java.util.concurrent.ConcurrentLinkedQueue<>();
        final AdvancementList list = new AdvancementList();
        final Set<ResourceLocation> earned = new HashSet<>();
        final List<String> popups = new ArrayList<>(), chat = new ArrayList<>();
        /** The chat's other lines, until asked for (testkit heard). */
        final List<String> heard = new ArrayList<>();
        final MinecraftServer server;
        /** How long the last message that starts from nothing took to take in: what a stage opening asks of the player's game. */
        double takenAnewMs;

        Seen(MinecraftServer server) { this.server = server; }

        void received(Object packet) {
            if (packet instanceof ClientboundUpdateAdvancementsPacket p) {
                Set<ResourceLocation> done = new HashSet<>();
                p.getProgress().forEach((id, progress) -> { if (progress.isDone()) done.add(id); });
                waiting.add(new Told(p, done));
            } else if (packet instanceof ClientboundSystemChatPacket c && !c.overlay()) waiting.add(new Told(c, Set.of()));
        }

        /** What waits, taken as the player's own game takes it (ClientAdvancements.update; the chat's system messages). */
        void take() {
            for (Told t; (t = waiting.poll()) != null; ) {
                if (t.packet() instanceof ClientboundUpdateAdvancementsPacket p) {
                    long t0 = System.nanoTime();
                    if (p.shouldReset()) { list.clear(); earned.clear(); }
                    list.remove(p.getRemoved());
                    list.add(p.getAdded());
                    for (ResourceLocation id : p.getProgress().keySet()) {
                        Advancement adv = list.get(id);
                        if (adv == null) continue;
                        if (!t.done().contains(id)) { earned.remove(id); continue; }
                        earned.add(id);
                        if (!p.shouldReset() && adv.getDisplay() != null && adv.getDisplay().shouldShowToast()) popups.add(id.toString());
                    }
                    if (p.shouldReset()) takenAnewMs = Math.round((System.nanoTime() - t0) / 1e4) / 100.0;
                } else if (t.packet() instanceof ClientboundSystemChatPacket c) {
                    String about = chatLine(server, c.content());
                    if (about != null) chat.add(about);
                    else heard.add(c.content().getString());
                }
            }
        }
    }

    private static final Map<String, Seen> SEEN = new ConcurrentHashMap<>();

    static Seen begin(MinecraftServer server, String name) { Seen s = new Seen(server); SEEN.put(name, s); return s; }

    static void forget() { SEEN.clear(); }

    /**
     * testkit waits LABEL: what divine_unlocks says each advancement with something to show waits for (its /divine why), all of them,
     * to LABEL-waits.json: for checking that it reads right what the mods' files ask for.
     */
    static String waits(MinecraftServer server, String label) {
        JsonObject out = new JsonObject();
        try {
            java.lang.reflect.Method why = Class.forName("divine.unlocks.Advancements").getDeclaredMethod("why", ResourceLocation.class);
            why.setAccessible(true);
            for (Map.Entry<ResourceLocation, Boolean> e : faces(server).entrySet())
                if (e.getValue() && why.invoke(null, e.getKey()) instanceof String said) out.addProperty(e.getKey().toString(), said);
        } catch (ReflectiveOperationException ex) {
            return "divine_unlocks can't be asked: " + ex;
        }
        write(label + "-waits", out);
        return "what " + out.size() + " advancements wait for: " + label + "-waits-advancements.json";
    }

    /**
     * The names a mod's advancements can carry: its id, and any other its own file brings some under that is no installed
     * mod's (a datapack offered as a mod: "ultris_mr", its things "1_splatus:..."). Read from the files here, not asked of
     * divine_stage: with the id alone this look passed while Ultris, locked, showed its tab (2026-12-29).
     */
    private static List<String> namesOf(String mod) {
        List<String> out = new ArrayList<>(List.of(mod));
        var file = ModList.get().getModFileById(mod);
        if (file == null) return out;
        Path data = file.getFile().findResource("data");
        if (!Files.isDirectory(data)) return out;
        try (java.util.stream.Stream<Path> names = Files.list(data)) {
            names.filter(n -> Files.isDirectory(n.resolve("advancements"))).map(n -> n.getFileName().toString().replace("/", ""))
                    .filter(n -> !ModList.get().isLoaded(n)).forEach(out::add);
        } catch (java.io.IOException ex) { throw new java.io.UncheckedIOException(ex); }
        return out;
    }

    /** testkit heard PLAYER: what the test player was told in the chat since the last time, besides advancements. */
    static String heard(ServerPlayer player) {
        Seen s = SEEN.get(player.getGameProfile().getName());
        if (s == null) return "nothing recorded for " + player.getGameProfile().getName();
        s.take();
        String out = "heard " + s.heard.size() + " line(s): " + s.heard;
        s.heard.clear();
        return out;
    }

    /**
     * testkit look PLAYER LABEL [KEY=VALUE ...]: what the test player's game shows, written to LABEL-advancements.json, and whether it
     * is as expected. Two short forms for many mods (the remote console takes some 1,400 letters at a time): absent=MOD,MOD:
     * nothing of theirs shows or was announced; complete=MOD,MOD: all their files have to show is there, unannounced.
     */
    static String look(ServerPlayer player, String label, String expected) {
        Seen s = SEEN.get(player.getGameProfile().getName());
        if (s == null) return "nothing recorded for " + player.getGameProfile().getName() + " (a person's game is read by the client script's \"advancements\" step)";
        s.take();
        JsonObject look = describe(player.getServer(), s.list.getAllAdvancements(), a -> s.earned.contains(a.getId()), s.popups, s.chat, "");
        if (s.takenAnewMs > 0) look.addProperty("takenAnewMs", s.takenAnewMs);
        s.popups.clear();
        s.chat.clear();
        write(label, look);
        List<String> wrong = new ArrayList<>();
        for (String one : expected.trim().split("\\s+")) {
            int eq = one.indexOf('=');
            if (eq <= 0) continue;
            String key = one.substring(0, eq), value = one.substring(eq + 1);
            if (key.equals("absent") || key.equals("complete"))
                for (String mod : value.split(",")) for (String name : namesOf(mod)) for (String k : new String[] { key.equals("absent") ? "shown." : "missing.", "popups.", "chat." }) check(look, k + name, "0", wrong);
            else check(look, key, value, wrong);
        }
        return "look " + label + ": " + line(look) + (expected.isBlank() ? "" : wrong.isEmpty() ? " - AS EXPECTED" : " - WRONG: " + String.join("; ", wrong));
    }

    // ------------------------------------------------------------------ the look itself

    /** An advancement whose tab has a face is on the screen; one with nothing to draw is only known. */
    public static JsonObject describe(MinecraftServer server, Collection<Advancement> all, Predicate<Advancement> earned,
                                      List<String> popups, List<String> chat, String openTab) {
        JsonObject out = new JsonObject(), shown = new JsonObject(), faceless = new JsonObject();
        JsonArray tabs = new JsonArray();
        Map<String, Advancement> sorted = new TreeMap<>();
        for (Advancement a : all) sorted.put(a.getId().toString(), a);
        Map<String, Integer> known = new TreeMap<>();
        for (Advancement a : sorted.values()) {
            DisplayInfo d = a.getDisplay();
            if (d == null || a.getRoot().getDisplay() == null) { known.merge(a.getId().getNamespace(), 1, Integer::sum); continue; }
            if (a.getParent() == null) tabs.add(a.getId().toString());
            JsonObject o = new JsonObject();
            o.addProperty("under", a.getParent() == null ? "" : a.getParent().getId().toString());
            o.addProperty("earned", earned.test(a));
            o.addProperty("title", d.getTitle().getString());
            o.addProperty("picture", String.valueOf(BuiltInRegistries.ITEM.getKey(d.getIcon().getItem())));
            o.addProperty("x", d.getX());
            o.addProperty("y", d.getY());
            shown.add(a.getId().toString(), o);
        }
        known.forEach(faceless::addProperty);
        // what the mods' files put on the screen and this player's game doesn't, by mod
        JsonObject missing = new JsonObject();
        for (ResourceLocation each : onScreen(server)) {
            String mod = each.getNamespace(), id = each.toString();
            if (shown.has(id) || server.getAdvancements().getAdvancement(each) == null) continue;
            if (!missing.has(mod)) missing.add(mod, new JsonArray());
            missing.getAsJsonArray(mod).add(id);
        }
        out.add("tabs", tabs);
        out.addProperty("openTab", openTab);
        out.add("popups", array(popups));
        out.add("chat", array(chat));
        out.add("vanilla", vanilla(server, sorted));
        out.add("faceless", faceless);
        out.add("missing", missing);
        out.add("shown", shown);
        return out;
    }

    private static JsonArray array(List<String> l) { JsonArray a = new JsonArray(); l.forEach(a::add); return a; }

    /** In one line: the tabs, how many of each mod show, the news since the last look. */
    public static String line(JsonObject look) {
        Map<String, Integer> byMod = new TreeMap<>();
        for (String id : look.getAsJsonObject("shown").keySet()) byMod.merge(id.substring(0, id.indexOf(':')), 1, Integer::sum);
        JsonObject v = look.getAsJsonObject("vanilla");
        return look.getAsJsonArray("tabs").size() + " tabs " + look.getAsJsonArray("tabs") + ", shown by mod " + byMod + ", pop-ups " + look.getAsJsonArray("popups") + ", chat lines "
                + look.getAsJsonArray("chat") + "; Minecraft's own: " + v.get("shown").getAsInt() + " of " + v.get("of").getAsInt() + " shown, " + v.getAsJsonArray("wrong").size()
                + " not as in the game's files" + (v.getAsJsonArray("wrong").isEmpty() ? "" : " " + v.getAsJsonArray("wrong")) + ", " + v.getAsJsonArray("goalsChanged").size() + " whose goals a mod changed"
                + (look.get("openTab").getAsString().isEmpty() ? "" : "; the open tab: " + look.get("openTab").getAsString())
                + (look.has("takenAnewMs") ? "; all " + (look.getAsJsonObject("shown").size() + look.getAsJsonObject("faceless").entrySet().stream().mapToInt(e -> e.getValue().getAsInt()).sum())
                        + " it knows taken anew in " + look.get("takenAnewMs").getAsString() + " ms" + (look.has("messageKB") ? " (" + look.get("messageKB").getAsString() + " KB)" : "") : "");
    }

    /**
     * One thing of a look, by its key: "tabs", "tabs.MOD", "shown.MOD", "earned.MOD" (shown and ticked), "popups", "chat" (since the last look),
     * the same with ".MOD" or ".ID"; "missing.MOD": how many of that mod's files have something to show that this game doesn't; "state.ID": absent, there or earned; "under.ID": the id it hangs from ("" for a tab's first
     * one, "absent"); "picture.ID"; "openTab"; "vanilla.shown", "vanilla.missing", "vanilla.wrong", "vanilla.goalsChanged".
     */
    public static String value(JsonObject look, String key) {
        int dot = key.indexOf('.');
        String kind = dot < 0 ? key : key.substring(0, dot), which = dot < 0 ? "" : key.substring(dot + 1);
        JsonObject shown = look.getAsJsonObject("shown");
        switch (kind) {
            case "openTab": return look.get("openTab").getAsString();
            case "tabs": case "popups": case "chat": {
                int n = 0;
                for (JsonElement e : look.getAsJsonArray(kind)) if (matches(e.getAsString(), which)) n++;
                return String.valueOf(n);
            }
            case "shown": case "earned": {
                int n = 0;
                for (Map.Entry<String, JsonElement> e : shown.entrySet())
                    if (matches(e.getKey(), which) && (kind.equals("shown") || e.getValue().getAsJsonObject().get("earned").getAsBoolean())) n++;
                return String.valueOf(n);
            }
            case "missing": return String.valueOf(look.getAsJsonObject("missing").has(which) ? look.getAsJsonObject("missing").getAsJsonArray(which).size() : 0);
            case "state": return !shown.has(which) ? "absent" : shown.getAsJsonObject(which).get("earned").getAsBoolean() ? "earned" : "there";
            case "under": case "picture": return !shown.has(which) ? "absent" : shown.getAsJsonObject(which).get(kind).getAsString();
            case "vanilla": {
                JsonObject v = look.getAsJsonObject("vanilla");
                return which.equals("shown") ? v.get("shown").getAsString() : which.equals("missing") ? String.valueOf(v.get("of").getAsInt() - v.get("shown").getAsInt())
                        : String.valueOf(v.getAsJsonArray(which).size());
            }
            default: return "no such thing as \"" + key + "\"";
        }
    }

    private static boolean matches(String ids, String which) {
        for (String id : ids.split("\\|")) if (!which.isEmpty() && !(which.indexOf(':') < 0 ? id.startsWith(which + ":") : id.equals(which))) return false;
        return true;
    }

    /** `expected`: a number with an optional comparison in front, or a text to equal. What is wrong is added to `wrong`. */
    public static void check(JsonObject look, String key, String expected, List<String> wrong) {
        String got = value(look, key);
        boolean ok;
        try { ok = holds(Double.parseDouble(got), expected); }
        catch (NumberFormatException ex) { ok = got.equals(expected); }
        if (!ok) wrong.add(key + " is " + (got.isEmpty() ? "nothing" : got) + ", expected " + (expected.isEmpty() ? "nothing" : expected));
    }

    private static boolean holds(double actual, String e) {
        if (e.startsWith("<=")) return actual <= Double.parseDouble(e.substring(2));
        if (e.startsWith(">=")) return actual >= Double.parseDouble(e.substring(2));
        if (e.startsWith("<")) return actual < Double.parseDouble(e.substring(1));
        if (e.startsWith(">")) return actual > Double.parseDouble(e.substring(1));
        return actual == Double.parseDouble(e);
    }

    /** divine_testkit/LABEL-advancements.json: everything, for reading afterwards and for comparing two runs. */
    public static void write(String label, JsonObject look) {
        try {
            Path dir = FMLPaths.GAMEDIR.get().resolve(DivineTestkit.NAME);
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(label.replaceAll("[^A-Za-z0-9_.-]", "_") + "-advancements.json"), GSON.toJson(look), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            DivineTestkit.LOG.error("divine_testkit: could not write the look {}", label, ex);
        }
    }

    // ------------------------------------------------------------------ chat lines

    /**
     * Which advancement a chat line announces, or null for any other line. The line carries the title as that advancement
     * writes it (Ice and Fire's "Suit Up" isn't Minecraft's), so that is looked for first, then the bare text; where several
     * are still possible all are named ("a|b"), and a mod is only held to it when all are its own.
     */
    public static String chatLine(MinecraftServer server, Component message) {
        if (message == null || !(message.getContents() instanceof TranslatableContents t) || !t.getKey().startsWith("chat.type.advancement.") || t.getArgs().length < 2) return null;
        Object said = t.getArgs()[1];
        String text = said instanceof Component c ? c.getString() : String.valueOf(said);
        List<String> ids = new ArrayList<>();
        for (Advancement a : server.getAdvancements().getAllAdvancements()) if (a.getChatComponent().equals(said)) ids.add(a.getId().toString());
        if (ids.isEmpty()) for (Advancement a : server.getAdvancements().getAllAdvancements()) if (a.getChatComponent().getString().equals(text)) ids.add(a.getId().toString());
        ids.sort(null);
        return ids.isEmpty() ? "?:" + text : String.join("|", ids);
    }

    // ------------------------------------------------------------------ what the data files say

    /** Minecraft's own advancements against the game's own files: where each hangs, its title, picture and frame; and whose goals a mod changed. */
    private static JsonObject vanilla(MinecraftServer server, Map<String, Advancement> held) {
        JsonObject out = new JsonObject();
        JsonArray wrong = new JsonArray(), goals = new JsonArray();
        int shown = 0, of = 0;
        for (Map.Entry<ResourceLocation, JsonObject> e : vanillaFiles(server).entrySet()) {
            JsonObject file = e.getValue();
            of++;
            Advancement a = held.get(e.getKey().toString());
            if (a == null || a.getDisplay() == null || a.getRoot().getDisplay() == null) continue;
            shown++;
            DisplayInfo d = a.getDisplay();
            JsonObject face = file.getAsJsonObject("display");
            String under = a.getParent() == null ? "" : a.getParent().getId().toString(), title = d.getTitle().getContents() instanceof TranslatableContents t ? t.getKey() : d.getTitle().getString();
            List<String> diff = new ArrayList<>();
            differs(diff, "hangs from", under, file.has("parent") ? file.get("parent").getAsString() : "");
            differs(diff, "title", title, face.getAsJsonObject("title").get("translate").getAsString());
            differs(diff, "picture", String.valueOf(BuiltInRegistries.ITEM.getKey(d.getIcon().getItem())), face.getAsJsonObject("icon").get("item").getAsString());
            differs(diff, "frame", d.getFrame().getName(), face.has("frame") ? face.get("frame").getAsString() : "task");
            if (!diff.isEmpty()) wrong.add(e.getKey() + ": " + String.join(", ", diff));
            if (!a.getCriteria().keySet().equals(file.getAsJsonObject("criteria").keySet())) goals.add(e.getKey().toString());
        }
        out.addProperty("of", of);
        out.addProperty("shown", shown);
        out.add("wrong", wrong);
        out.add("goalsChanged", goals);
        return out;
    }

    private static void differs(List<String> out, String what, String got, String file) { if (!got.equals(file)) out.add(what + " " + (got.isEmpty() ? "nothing" : got) + " instead of " + (file.isEmpty() ? "nothing" : file)); }

    private static volatile ResourceManager readFor;
    private static volatile Map<ResourceLocation, JsonObject> vanillaFiles = Map.of();
    private static volatile Map<ResourceLocation, Boolean> faces = Map.of();
    private static volatile Set<ResourceLocation> onScreen = Set.of();

    /** Minecraft's own advancements that have something to show, as in the game's own data pack, whatever a mod put over them. */
    private static Map<ResourceLocation, JsonObject> vanillaFiles(MinecraftServer server) { read(server); return vanillaFiles; }

    /** Whether an advancement has something to show by its data file, whatever our mods made of it since. */
    static Map<ResourceLocation, Boolean> faces(MinecraftServer server) { read(server); return faces; }

    /**
     * The advancements the data files put on the screen: with something to show, in a tab that has. Blue Skies keeps four under one with
     * nothing to show: they only ever pop up.
     */
    private static Set<ResourceLocation> onScreen(MinecraftServer server) { read(server); return onScreen; }

    private static synchronized void read(MinecraftServer server) {
        ResourceManager rm = server.getResourceManager();
        if (readFor == rm) return;
        Map<ResourceLocation, JsonObject> own = new TreeMap<>();
        Map<ResourceLocation, Boolean> face = new TreeMap<>();
        Map<ResourceLocation, ResourceLocation> above = new TreeMap<>();
        for (Map.Entry<ResourceLocation, List<Resource>> e : rm.listResourceStacks("advancements", p -> p.getPath().endsWith(".json")).entrySet()) {
            String path = e.getKey().getPath();
            ResourceLocation id = new ResourceLocation(e.getKey().getNamespace(), path.substring("advancements/".length(), path.length() - ".json".length()));
            if (path.startsWith("advancements/recipes/")) continue;
            for (Resource r : e.getValue()) {
                try (Reader in = r.openAsReader()) {
                    JsonObject o = JsonParser.parseReader(in).getAsJsonObject();
                    if (o.has("advancements") && o.get("advancements").isJsonArray() && !o.getAsJsonArray("advancements").isEmpty()) // Forge's conditional form
                        o = o.getAsJsonArray("advancements").get(0).getAsJsonObject().getAsJsonObject("advancement");
                    face.merge(id, o != null && o.has("display"), (a, b) -> b);
                    if (o != null && o.has("parent")) above.put(id, new ResourceLocation(o.get("parent").getAsString()));
                    else above.remove(id);
                    if (r.sourcePackId().equals("vanilla") && o != null && o.has("display")) own.put(id, o);
                } catch (Exception ex) {
                    DivineTestkit.LOG.warn("divine_testkit: could not read {} of {}", e.getKey(), r.sourcePackId());
                }
            }
        }
        Set<ResourceLocation> screen = new java.util.TreeSet<>();
        for (ResourceLocation id : face.keySet()) {
            ResourceLocation first = id;
            for (int i = 0; i < 100 && above.containsKey(first); i++) first = above.get(first);
            if (face.get(id) && face.getOrDefault(first, false)) screen.add(id);
        }
        vanillaFiles = own;
        faces = face;
        onScreen = screen;
        readFor = rm;
    }

    /**
     * testkit earn PLAYER WHICH: the player meets every goal of every advancement that has something to show, of a mod or
     * whose id starts so; "mods": of every mod (never ours, whose hidden ones open stages). As if each had been done in play.
     */
    static String earn(ServerPlayer player, String which) {
        int n = 0, had = 0;
        for (Map.Entry<ResourceLocation, Boolean> e : faces(player.getServer()).entrySet()) {
            ResourceLocation id = e.getKey();
            if (!e.getValue() || id.getNamespace().startsWith("divine_")) continue;
            if (which.equals("mods") ? id.getNamespace().equals("minecraft") : !id.getNamespace().equals(which) && !id.toString().startsWith(which)) continue;
            Advancement a = player.getServer().getAdvancements().getAdvancement(id);
            if (a == null) continue;
            if (player.getAdvancements().getOrStartProgress(a).isDone()) { had++; continue; }
            for (String goal : List.copyOf(a.getCriteria().keySet())) player.getAdvancements().award(a, goal);
            n++;
        }
        return player.getGameProfile().getName() + " earned " + n + " advancement(s) of " + which + " (" + had + " it had)";
    }
}
