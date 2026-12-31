package divine.tools.testkit.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import divine.tools.testkit.DivineTestkit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Drives a game client from a script, with nobody at the keyboard (docs/guides/test-tools.md). Active only when the game
 * folder holds divine_testkit/script.json, which tools\client-test.ps1 puts there; in any other game it does nothing.
 * It waits for the title screen, makes a new world (fixed seed, cheats on), or opens one the game folder holds ("world": {"open": its folder's name}), runs the script's steps one after the
 * other, writes divine_testkit/result.json and closes the game.
 * <p>
 * The steps (each a JSON object with one of these keys):
 * <ul>
 * <li>"wait": ticks</li>
 * <li>"leave": true; back to the title screen, which stops the world's server, and into the same world again, as a player who saves and quits does</li>
 * <li>"waitFor": "jei" (until JEI is running) or "jeiRestart" (until JEI has started again since the last command step began: after a "reload"),
 * "dimension:ID" (until the player is in that dimension with no screen in the way) or "swirl:0.9" (until a portal's swirl is that strong), with "timeout": ticks</li>
 * <li>"command": a server command, run with full rights at the player's place; its answer goes to the report. With
 * "expect": text the answer must contain, and "expectNot": text it must not. The test player commands work for the
 * person too ("testkit kill - minecraft:zombie").</li>
 * <li>"mark": a label; frame times are summed up from each mark to the next. With "maxFrameMs" on a later
 * "expectFrames": {"mark": label, "maxFrameMs": n}, the longest frame after that mark must not exceed n.</li>
 * <li>"sleep": "start", then "sleep": "stop" with "name": a night slept through, watched tick by tick (SleepWatch).</li>
 * <li>"trip": "start" with "name", then "trip": "stop" with "expect": a trip through a portal watched tick by tick, on the player's screen and
 * on the server (TripWatch): the swirl, freezes, how long it took, where it ended.</li>
 * <li>"walk": "forward" (or back, left, right, jump, sneak; two joined by +) for "ticks": the key held down.</li>
 * <li>"use": [x, y, z] with "face": the held item used on that face of that block, through the client's own click.</li>
 * <li>"screenshot": a name (saved as screenshots/NAME.png); the report gives its mean colour</li>
 * <li>"open": "inventory", or "advancements" with an optional "tab": the id of the tab's first advancement; and "close": true</li>
 * <li>"advancements": a name; what the player's game shows of the advancements, with the pop-ups and chat lines since the last such step
 * (AdvancementLook), is written to divine_testkit/NAME-advancements.json and summed up. With "expect": {"shown.MOD": "=0", "state.ID": "earned", ...}: AdvancementLook.value.</li>
 * <li>"click": true; the held item used in the air, through the client's own click; with "ticks", the key held down that long. "ready": an item's id; whether this game lets it be used
 * again ("yes", or "not yet" and how much of the wait is left), with "expect"</li>
 * <li>"hover": the number of a slot of the open screen: the mouse put over it (in the inventory: 5 to 8 the armour, 36 to 44 the hotbar), for a screenshot of its tooltip</li>
 * <li>"tooltip": an item's id; its tooltip as this game draws it, uses included, then what it gives ("attack_damage 10.5"), for a mod may draw that as pictures. "me": true; the player's health, armour,
 * attack speed and walking speed as this game has them. With "expect": a text, or a list of texts found one after the other; with "expectAll": a list, in any order.</li>
 * <li>"jeiSearch": text typed in JEI's search box</li>
 * <li>"jei": a name; everything JEI shows is written to divine_testkit/jei-NAME.json and summed up in the report.
 * With "expect": {"entries.MOD": "&lt;=1", "pages.CATEGORY": "&gt;0", "pages.CATEGORY.MOD": "=0", "hidden.CATEGORY": "&gt;0",
 * "blank": "=0" (pages shown with a slot that has nothing left to show), "blank.CATEGORY", "starts": "=1"}; a value is a number with an optional =, &lt;, &lt;=, &gt; or &gt;= in front.</li>
 * </ul>
 */
public final class ClientDriver {
    private enum Phase { BOOT, LOADING, STEPS, DONE }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static Path dir;
    private static JsonObject script;
    private static JsonArray steps;
    private static Phase phase = Phase.BOOT;
    private static int ticks, phaseTicks, index, stepTicks;
    private static CompletableFuture<List<String>> pending;
    private static final List<String> REPORT = new ArrayList<>(), FAILURES = new ArrayList<>(), SCREENSHOTS = new ArrayList<>();
    private static boolean worldAsked;
    /** the saved world to open instead of making one: the script's, or the one just left ("leave") */
    private static String saved;
    private static int startsBefore;
    private static String tripName = "trip";

    private ClientDriver() { }

    /** Called once when the game starts, on a client. */
    public static void start() {
        dir = FMLPaths.GAMEDIR.get().resolve(DivineTestkit.NAME);
        Path file = dir.resolve("script.json");
        if (!Files.exists(file)) return; // an ordinary game: nothing to do
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            script = JsonParser.parseReader(r).getAsJsonObject();
            steps = script.has("steps") ? script.getAsJsonArray("steps") : new JsonArray();
        } catch (Exception ex) {
            DivineTestkit.LOG.error("divine_testkit: could not read {}", file, ex);
            return;
        }
        DivineTestkit.LOG.info("divine_testkit: a scripted run: {} step(s)", steps.size());
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> { if (e.phase == TickEvent.Phase.END) tick(); });
        MinecraftForge.EVENT_BUS.addListener((TickEvent.RenderTickEvent e) -> { if (e.phase == TickEvent.Phase.START) Frames.frame(); });
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent e) -> TripWatch.serverTick(e)); // the server thread
        AdvancementEyes.start();
    }

    private static void tick() {
        if (phase == Phase.DONE) return;
        ticks++;
        phaseTicks++;
        int limit = script.has("timeoutTicks") ? script.get("timeoutTicks").getAsInt() : 20 * 60 * 8;
        if (ticks > limit) { fail("the script did not finish in " + limit + " ticks (stopped in phase " + phase + ", step " + index + ")"); finish("timed out"); return; }
        Minecraft mc = Minecraft.getInstance();
        TripWatch.clientTick(mc);
        SleepWatch.clientTick(mc);
        try {
            switch (phase) {
                case BOOT -> boot(mc);
                case LOADING -> loading(mc);
                case STEPS -> steps(mc);
                default -> { }
            }
        } catch (RuntimeException ex) {
            DivineTestkit.LOG.error("divine_testkit: the script failed", ex);
            fail("error in phase " + phase + ", step " + index + ": " + ex);
            finish("error");
        }
    }

    /** Waits for the title screen, then makes the world (or goes straight to the steps when the script wants none). */
    private static void boot(Minecraft mc) {
        if (mc.getOverlay() != null || !(mc.screen instanceof TitleScreen)) return;
        if (phaseTicks < 20) return; // let the title screen settle
        boolean wantsWorld = !script.has("world") || !script.get("world").isJsonPrimitive() || script.get("world").getAsBoolean();
        if (!wantsWorld) { REPORT.add("title screen reached after " + ticks + " ticks"); next(Phase.STEPS); return; }
        if (worldAsked) return;
        worldAsked = true;
        JsonObject w = script.has("world") && script.get("world").isJsonObject() ? script.getAsJsonObject("world") : new JsonObject();
        if (saved == null && w.has("open")) saved = w.get("open").getAsString();
        if (saved != null) {
            REPORT.add("opening the saved world \"" + saved + "\"");
            mc.createWorldOpenFlows().loadLevel(mc.screen, saved);
            next(Phase.LOADING);
            return;
        }
        String seedText = w.has("seed") ? w.get("seed").getAsString() : "divine"; // the test server's seed: the same land
        long seed = WorldOptions.parseSeed(seedText).orElse((long) seedText.hashCode());
        GameType mode = w.has("mode") && w.get("mode").getAsString().equalsIgnoreCase("survival") ? GameType.SURVIVAL : GameType.CREATIVE;
        String name = "testkit";
        LevelSettings settings = new LevelSettings(name, mode, false, Difficulty.NORMAL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
        REPORT.add("making a new world (seed " + seedText + ", " + mode.getName() + ")");
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(seed, true, false), WorldPresets::createNormalWorldDimensions);
        next(Phase.LOADING);
    }

    /** Waits until the player is in the world and no screen is in the way. */
    private static void loading(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
        if (mc.screen != null) {
            if (phaseTicks > 20 * 30 && stepTicks++ > 100) { stepTicks = 0; mc.setScreen(null); } // a mod's welcome screen: closed
            return;
        }
        REPORT.add("in the world after " + ticks + " ticks");
        Frames.mark("joined the world");
        next(Phase.STEPS);
    }

    private static void next(Phase p) { phase = p; phaseTicks = 0; stepTicks = 0; }

    private static void steps(Minecraft mc) {
        if (index >= steps.size()) { finish("finished"); return; }
        JsonObject step = steps.get(index).getAsJsonObject();
        stepTicks++;
        if (run(mc, step)) { index++; stepTicks = 0; pending = null; }
    }

    /** Out of the world and, from the title screen, into it again: what the pause menu's own button does. */
    private static void leave(Minecraft mc) {
        if (mc.level == null || mc.getSingleplayerServer() == null) { fail("no world to leave"); return; }
        saved = mc.getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).normalize().getFileName().toString();
        mc.level.disconnect();
        mc.clearLevel(new net.minecraft.client.gui.screens.GenericDirtMessageScreen(Component.translatable("menu.savingLevel")));
        mc.setScreen(new TitleScreen());
        REPORT.add("left the world");
        worldAsked = false;
        next(Phase.BOOT);
    }

    /** Does one step, or a part of it. Returns true when the step is over. */
    private static boolean run(Minecraft mc, JsonObject step) {
        if (step.has("wait")) return stepTicks > step.get("wait").getAsInt();
        if (step.has("leave")) { leave(mc); return true; }
        if (step.has("waitFor")) {
            String what = step.get("waitFor").getAsString();
            int timeout = step.has("timeout") ? step.get("timeout").getAsInt() : 20 * 120;
            // "dimension:ID": the player is there and no screen is in the way; "swirl:0.9": a portal's swirl is at least that strong
            boolean seen = mc.player != null && mc.level != null && (what.startsWith("dimension:") ? mc.screen == null && mc.level.dimension().location().toString().equals(what.substring(10))
                    : what.startsWith("swirl:") && mc.player.spinningEffectIntensity >= Float.parseFloat(what.substring(6)));
            if (seen) { REPORT.add(what + " after " + stepTicks + " ticks"); return true; }
            boolean hasJei = ModList.get().isLoaded("jei");
            // "jei": JEI is running. "jeiRestart": JEI has started again since the last command step began, and is running
            // (a reload command only returns when the server has finished reloading, and JEI may restart before the next tick)
            boolean there = hasJei && JeiProbe.ready() && (what.equals("jei") || (what.equals("jeiRestart") && JeiProbe.starts() > startsBefore));
            if (there) { REPORT.add(what + " ready after " + stepTicks + " ticks"); return true; }
            if (stepTicks > timeout) { fail("waited " + timeout + " ticks for " + what + " in vain"); return true; }
            return false;
        }
        if (step.has("command")) return command(mc, step);
        if (step.has("compass")) {
            String saw = CompassLook.tick(mc, step.get("compass").getAsString(), stepTicks);
            if (saw == null) return false;
            REPORT.add("compass: " + saw);
            if (step.has("expect") && !saw.contains(step.get("expect").getAsString())) fail("the compass should show \"" + step.get("expect").getAsString() + "\"; it showed: " + saw);
            if (step.has("expectNot") && saw.contains(step.get("expectNot").getAsString())) fail("the compass should not show \"" + step.get("expectNot").getAsString() + "\"; it showed: " + saw);
            return true;
        }
        if (step.has("trip")) return trip(step);
        if (step.has("sleep")) {
            if (step.get("sleep").getAsString().equals("start")) SleepWatch.start();
            else REPORT.add(SleepWatch.stop(step.has("name") ? step.get("name").getAsString() : "sleep"));
            return true;
        }
        if (step.has("walk")) return walk(mc, step);
        if (step.has("use")) { useOnBlock(mc, step); return true; }
        if (step.has("mark")) { Frames.mark(step.get("mark").getAsString()); return true; }
        if (step.has("expectFrames")) {
            JsonObject e = step.getAsJsonObject("expectFrames");
            Frames.Span span = Frames.span(e.get("mark").getAsString());
            if (span == null) fail("no mark called " + e.get("mark").getAsString());
            else if (span.longestMs() > e.get("maxFrameMs").getAsDouble())
                fail(String.format(java.util.Locale.ROOT, "the longest frame after \"%s\" was %.0f ms (at most %s allowed)", span.label, span.longestMs(), e.get("maxFrameMs").getAsString()));
            return true;
        }
        if (step.has("screenshot")) {
            String name = step.get("screenshot").getAsString().replaceAll("[^A-Za-z0-9_.-]", "_") + ".png";
            Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), c -> { });
            REPORT.add("screenshot " + name + ": " + meanColour(mc));
            SCREENSHOTS.add("screenshots/" + name);
            return true;
        }
        if (step.has("open")) {
            if (mc.player != null && step.get("open").getAsString().equals("inventory")) mc.setScreen(new InventoryScreen(mc.player));
            if (mc.player != null && step.get("open").getAsString().equals("advancements")) AdvancementEyes.open(mc, step.has("tab") ? step.get("tab").getAsString() : null);
            return true;
        }
        if (step.has("close")) { mc.setScreen(null); return true; }
        if (step.has("click")) { // the held item used in the air, through the client's own click; with "ticks", the key held down that long (a bow, a staff that charges)
            if (step.has("ticks")) {
                boolean down = stepTicks <= step.get("ticks").getAsInt();
                mc.options.keyUse.setDown(down);
                return !down;
            }
            if (mc.player != null && mc.gameMode != null) REPORT.add("used " + mc.player.getMainHandItem() + " in the air: " + mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND));
            return true;
        }
        if (step.has("ready")) { seen(step, "ready to be used again: " + step.get("ready").getAsString(), ready(mc, step.get("ready").getAsString())); return true; }
        if (step.has("hover")) { hover(mc, step.get("hover").getAsInt()); return true; }
        if (step.has("tooltip")) { seen(step, "tooltip of " + step.get("tooltip").getAsString(), tooltip(mc, step.get("tooltip").getAsString())); return true; }
        if (step.has("me")) { seen(step, "the player, as this game has them", me(mc)); return true; }
        if (step.has("advancements")) { advancements(mc, step); return true; }
        if (step.has("jeiSearch")) {
            if (jei()) JeiProbe.search(step.get("jeiSearch").getAsString());
            return true;
        }
        if (step.has("jei")) {
            if (jei()) jeiDump(step);
            return true;
        }
        fail("step " + index + " has nothing this version understands: " + step);
        return true;
    }

    /**
     * "trip": "start" with "name" begins watching a trip through a portal (TripWatch); "trip": "stop" ends it, writes
     * divine_testkit/trip-NAME.json (every tick) and reports it. With "expect": {"swirlMax": ">=0.99", "arrived": "minecraft:the_nether"
     * (or "nowhere"), "longestServerTickMs": "<200", ...}: a number with an optional comparison, or a text to equal.
     */
    private static boolean trip(JsonObject step) {
        if (step.get("trip").getAsString().equals("start")) {
            tripName = step.has("name") ? step.get("name").getAsString() : "trip";
            TripWatch.start(tripName);
            return true;
        }
        TripWatch.Result r = TripWatch.stop();
        if (r == null) { fail("no trip was being watched"); return true; }
        REPORT.add(r.line());
        try { Files.writeString(dir.resolve("trip-" + tripName.replaceAll("[^A-Za-z0-9_.-]", "_") + ".json"), GSON.toJson(r.record()), StandardCharsets.UTF_8); }
        catch (Exception ex) { fail("could not write the trip " + tripName + ": " + ex); }
        if (!step.has("expect")) return true;
        for (Map.Entry<String, JsonElement> e : step.getAsJsonObject("expect").entrySet()) {
            String wanted = e.getValue().getAsString();
            if (!r.numbers().has(e.getKey())) { fail("trip \"" + tripName + "\" has no \"" + e.getKey() + "\""); continue; }
            var got = r.numbers().getAsJsonPrimitive(e.getKey());
            boolean ok = got.isNumber() ? holds(got.getAsDouble(), wanted) : got.getAsString().equals(wanted);
            if (!ok) fail("trip \"" + tripName + "\": " + e.getKey() + " is " + got.getAsString() + ", expected " + wanted);
        }
        return true;
    }

    /** "walk": "forward", "back", "left", "right", "jump" or "sneak" for "ticks": the key held down, as a player's finger would. */
    private static boolean walk(Minecraft mc, JsonObject step) {
        int ticks = step.has("ticks") ? step.get("ticks").getAsInt() : 10;
        boolean down = stepTicks <= ticks;
        for (String way : step.get("walk").getAsString().split("\\+")) {
            net.minecraft.client.KeyMapping key = switch (way.trim()) {
                case "back" -> mc.options.keyDown;
                case "left" -> mc.options.keyLeft;
                case "right" -> mc.options.keyRight;
                case "jump" -> mc.options.keyJump;
                case "sneak" -> mc.options.keyShift;
                default -> mc.options.keyUp;
            };
            key.setDown(down);
        }
        return !down;
    }

    /**
     * "use": [x, y, z] with "face": the player right-clicks that face of that block with what it holds, through the
     * client's own click (so both sides' click events run, as for a person). The block must be within reach.
     */
    private static void useOnBlock(Minecraft mc, JsonObject step) {
        JsonArray at = step.getAsJsonArray("use");
        net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(at.get(0).getAsInt(), at.get(1).getAsInt(), at.get(2).getAsInt());
        net.minecraft.core.Direction face = net.minecraft.core.Direction.byName(step.has("face") ? step.get("face").getAsString() : "up");
        if (mc.player == null || mc.gameMode == null || face == null) { fail("nobody to click, or no such face: " + step); return; }
        var spot = net.minecraft.world.phys.Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        var answer = mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(spot, face, pos, false));
        REPORT.add("clicked " + pos.toShortString() + " (" + face + ") with " + mc.player.getMainHandItem() + ": " + answer);
    }

    /** The mean colour of what the screen shows now, the interface included: for a colour laid over everything (a portal's swirl at its strongest). */
    private static String meanColour(Minecraft mc) {
        try (com.mojang.blaze3d.platform.NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            long r = 0, g = 0, b = 0, count = 0;
            for (int y = 0; y < image.getHeight(); y += 4) for (int x = 0; x < image.getWidth(); x += 4) {
                int abgr = image.getPixelRGBA(x, y);
                r += abgr & 0xFF; g += (abgr >> 8) & 0xFF; b += (abgr >> 16) & 0xFF;
                count++;
            }
            return count == 0 ? "empty" : String.format(java.util.Locale.ROOT, "mean colour red %d, green %d, blue %d", r / count, g / count, b / count);
        }
    }

    private static boolean jei() {
        if (ModList.get().isLoaded("jei") && JeiProbe.ready()) return true;
        fail("step " + index + " needs JEI, which isn't running");
        return false;
    }

    /** Reports what was seen; with "expect" (a text, or a list of texts), each must be in it, one after the other; with "expectAll", in any order. */
    private static void seen(JsonObject step, String what, String text) {
        REPORT.add(what + ": " + text);
        if (step.has("expectAll")) for (JsonElement e : step.getAsJsonArray("expectAll")) if (!text.contains(e.getAsString())) fail(what + ": \"" + e.getAsString() + "\" expected, got: " + text);
        if (!step.has("expect")) return;
        int from = 0;
        for (JsonElement e : step.get("expect").isJsonArray() ? step.getAsJsonArray("expect") : List.of(step.get("expect"))) {
            int at = text.indexOf(e.getAsString(), from);
            if (at < 0) { fail(what + ": \"" + e.getAsString() + "\" expected" + (from == 0 ? "" : " after what came before") + ", got: " + text); return; }
            from = at + e.getAsString().length();
        }
    }

    /**
     * An item's tooltip, line by line, as this game would draw it (with F3+H's extra lines: its uses), then what it gives as
     * this game answers it: a mod that draws the numbers as pictures (Quark) takes their lines out and asks for these.
     */
    private static String tooltip(Minecraft mc, String id) {
        net.minecraft.world.item.Item item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(net.minecraft.resources.ResourceLocation.tryParse(id));
        net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(item);
        if (stack.isDamageableItem()) stack.setDamageValue(1); // the game says how many uses are left only of a used one
        List<String> lines = new ArrayList<>();
        for (Component c : stack.getTooltipLines(mc.player, net.minecraft.world.item.TooltipFlag.Default.ADVANCED)) if (!c.getString().isBlank()) lines.add(c.getString().trim());
        List<String> gives = new ArrayList<>();
        for (var slot : net.minecraft.world.entity.EquipmentSlot.values()) stack.getAttributeModifiers(slot).entries().forEach(e -> {
            var m = e.getValue();
            boolean own = mc.player != null && slot == net.minecraft.world.entity.EquipmentSlot.MAINHAND && m.getOperation() == net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION
                    && (e.getKey() == net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE || e.getKey() == net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED);
            gives.add(net.minecraftforge.registries.ForgeRegistries.ATTRIBUTES.getKey(e.getKey()).getPath().replace("generic.", "") + " "
                    + net.minecraft.world.item.ItemStack.ATTRIBUTE_MODIFIER_FORMAT.format(m.getAmount() + (own ? mc.player.getAttributeBaseValue(e.getKey()) : 0)));
        });
        return String.join(" | ", lines) + " || it gives: " + (gives.isEmpty() ? "nothing" : String.join(", ", gives));
    }

    /** The mouse put over
 a slot of the open screen, for this game only: the PC's own pointer stays where it is. The next frames draw what a person would see there. */
    private static void hover(Minecraft mc, int slot) {
        if (!(mc.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen) || slot < 0 || slot >= screen.getMenu().slots.size()) { fail("no screen open with a slot " + slot); return; }
        net.minecraft.world.inventory.Slot s = screen.getMenu().slots.get(slot);
        var window = mc.getWindow();
        double x = (screen.getGuiLeft() + s.x + 8.0) * window.getScreenWidth() / window.getGuiScaledWidth(), y = (screen.getGuiTop() + s.y + 8.0) * window.getScreenHeight() / window.getGuiScaledHeight();
        net.minecraftforge.fml.util.ObfuscationReflectionHelper.setPrivateValue(net.minecraft.client.MouseHandler.class, mc.mouseHandler, x, "f_91507_"); // xpos
        net.minecraftforge.fml.util.ObfuscationReflectionHelper.setPrivateValue(net.minecraft.client.MouseHandler.class, mc.mouseHandler, y, "f_91508_"); // ypos
        REPORT.add("the mouse over slot " + slot + ": " + s.getItem());
    }

    /** Whether this game lets its player use an item again, and how much of the wait is left (the grey over it). */
    private static String ready(Minecraft mc, String id) {
        net.minecraft.world.item.Item item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(net.minecraft.resources.ResourceLocation.tryParse(id));
        if (mc.player == null) return "nobody";
        return mc.player.getCooldowns().isOnCooldown(item) ? String.format(java.util.Locale.ROOT, "not yet, %.0f%% of the wait left", 100 * mc.player.getCooldowns().getCooldownPercent(item, 0)) : "yes";
    }

    /** What this game knows of its own player: what the hearts and the armour bar are drawn from (what they hit for it isn't told). */
    private static String me(Minecraft mc) {
        if (mc.player == null) return "nobody";
        return String.format(java.util.Locale.ROOT, "health %.1f of %.1f, armour %d, attack speed %.2f, speed %.4f", mc.player.getHealth(), mc.player.getMaxHealth(), mc.player.getArmorValue(),
                mc.player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED),
                mc.player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED));
    }

    /** Runs a server command at the player's place with full rights and waits for its answer. */
    private static boolean command(Minecraft mc, JsonObject step) {
        String cmd = step.get("command").getAsString();
        if (pending == null && ModList.get().isLoaded("jei")) startsBefore = JeiProbe.starts();
        if (pending == null) {
            MinecraftServer server = mc.getSingleplayerServer();
            if (server == null || mc.player == null) { fail("no world for the command: " + cmd); return true; }
            java.util.UUID id = mc.player.getUUID();
            CompletableFuture<List<String>> f = new CompletableFuture<>();
            pending = f;
            server.execute(() -> {
                List<String> out = new ArrayList<>();
                try {
                    ServerPlayer player = server.getPlayerList().getPlayer(id);
                    CommandSource sink = new CommandSource() {
                        @Override public void sendSystemMessage(Component c) { out.add(c.getString()); }
                        @Override public boolean acceptsSuccess() { return true; }
                        @Override public boolean acceptsFailure() { return true; }
                        @Override public boolean shouldInformAdmins() { return false; }
                    };
                    CommandSourceStack source = (player != null ? player.createCommandSourceStack() : server.createCommandSourceStack()).withSource(sink).withPermission(4);
                    server.getCommands().performPrefixedCommand(source, cmd);
                } catch (RuntimeException ex) {
                    out.add("ERROR: " + ex);
                }
                f.complete(out);
            });
            return false;
        }
        if (!pending.isDone()) {
            if (stepTicks > 20 * 60) { fail("no answer in a minute to: " + cmd); return true; }
            return false;
        }
        List<String> out = pending.join();
        REPORT.add("> " + cmd);
        for (String line : out) REPORT.add("  " + line);
        String all = String.join("\n", out);
        if (step.has("expect") && !all.contains(step.get("expect").getAsString())) fail("\"" + cmd + "\" should have answered with \"" + step.get("expect").getAsString() + "\"; it said: " + all);
        if (step.has("expectNot") && all.contains(step.get("expectNot").getAsString())) fail("\"" + cmd + "\" should not have answered with \"" + step.get("expectNot").getAsString() + "\"; it said: " + all);
        return true;
    }

    /** "advancements": NAME with an optional "expect": what the player's game shows of them (AdvancementEyes). */
    private static void advancements(Minecraft mc, JsonObject step) {
        String name = step.get("advancements").getAsString();
        if (mc.getConnection() == null || mc.getSingleplayerServer() == null) { fail("no world to look at the advancements of"); return; }
        JsonObject look = AdvancementEyes.look(mc);
        divine.tools.testkit.AdvancementLook.write(name, look);
        REPORT.add("advancements \"" + name + "\": " + divine.tools.testkit.AdvancementLook.line(look));
        if (!step.has("expect")) return;
        List<String> wrong = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : step.getAsJsonObject("expect").entrySet()) divine.tools.testkit.AdvancementLook.check(look, e.getKey(), e.getValue().getAsString().replaceFirst("^=", ""), wrong);
        for (String w : wrong) fail("advancements \"" + name + "\": " + w);
    }

    private static void jeiDump(JsonObject step) {
        String name = step.get("jei").getAsString().replaceAll("[^A-Za-z0-9_.-]", "_");
        long t0 = System.nanoTime();
        JsonObject dump = JeiProbe.dump();
        dump.addProperty("starts", JeiProbe.starts());
        try { Files.writeString(dir.resolve("jei-" + name + ".json"), GSON.toJson(dump), StandardCharsets.UTF_8); }
        catch (Exception ex) { fail("could not write the JEI dump " + name + ": " + ex); }
        JsonObject entries = dump.getAsJsonObject("entries");
        StringBuilder mods = new StringBuilder();
        if (entries != null) for (Map.Entry<String, JsonElement> e : entries.entrySet()) if (!e.getKey().equals("minecraft")) mods.append(' ').append(e.getKey()).append('=').append(e.getValue().getAsInt());
        REPORT.add("JEI \"" + name + "\": " + num(dump, "entriesTotal") + " entries (other than minecraft:" + mods + "), " + num(dump, "pagesShown") + " pages shown (" + num(dump, "pagesBlank") + " with a hole), JEI started "
                + JeiProbe.starts() + " time(s); looked at in " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        if (!step.has("expect")) return;
        for (Map.Entry<String, JsonElement> e : step.getAsJsonObject("expect").entrySet()) {
            double actual = value(dump, e.getKey());
            if (!holds(actual, e.getValue().getAsString())) fail("JEI \"" + name + "\": " + e.getKey() + " is " + (long) actual + ", expected " + e.getValue().getAsString());
        }
    }

    private static String num(JsonObject o, String key) { return o.has(key) ? o.get(key).getAsString() : "?"; }

    /** "entries.MOD", "pages.CATEGORY", "pages.CATEGORY.MOD", "hidden.CATEGORY", "starts"; a missing one is 0. */
    private static double value(JsonObject dump, String key) {
        if (key.equals("starts")) return dump.get("starts").getAsDouble();
        if (key.equals("blank")) return dump.has("pagesBlank") ? dump.get("pagesBlank").getAsDouble() : 0;
        if (key.startsWith("entries.")) {
            JsonObject e = dump.getAsJsonObject("entries");
            String mod = key.substring("entries.".length());
            return e != null && e.has(mod) ? e.get(mod).getAsDouble() : 0;
        }
        boolean hidden = key.startsWith("hidden."), blank = key.startsWith("blank.");
        String rest = key.substring(key.indexOf('.') + 1);
        JsonObject pages = dump.getAsJsonObject("pages");
        if (pages == null) return 0;
        // a category id has a colon and may have dots; a mod after it is what follows the last dot of an id that isn't a category
        if (pages.has(rest)) return pages.getAsJsonObject(rest).get(hidden ? "hidden" : blank ? "blank" : "shown").getAsDouble();
        int dot = rest.lastIndexOf('.');
        if (dot > 0 && pages.has(rest.substring(0, dot))) {
            JsonObject mods = pages.getAsJsonObject(rest.substring(0, dot)).getAsJsonObject("mods");
            String mod = rest.substring(dot + 1);
            return mods != null && mods.has(mod) ? mods.get(mod).getAsDouble() : 0;
        }
        return 0;
    }

    private static boolean holds(double actual, String expected) {
        String e = expected.trim();
        if (e.startsWith("<=")) return actual <= Double.parseDouble(e.substring(2).trim());
        if (e.startsWith(">=")) return actual >= Double.parseDouble(e.substring(2).trim());
        if (e.startsWith("<")) return actual < Double.parseDouble(e.substring(1).trim());
        if (e.startsWith(">")) return actual > Double.parseDouble(e.substring(1).trim());
        if (e.startsWith("=")) e = e.substring(1).trim();
        return actual == Double.parseDouble(e);
    }

    private static void fail(String what) {
        FAILURES.add(what);
        DivineTestkit.LOG.error("divine_testkit: FAILED: {}", what);
    }

    /** Writes the result and closes the game. */
    private static void finish(String status) {
        phase = Phase.DONE;
        for (Frames.Span span : Frames.spans()) REPORT.add(span.line());
        JsonObject out = new JsonObject();
        out.addProperty("ok", FAILURES.isEmpty() && status.equals("finished"));
        out.addProperty("status", status);
        out.addProperty("ticks", ticks);
        JsonArray report = new JsonArray(), failures = new JsonArray(), shots = new JsonArray();
        REPORT.forEach(report::add);
        FAILURES.forEach(failures::add);
        SCREENSHOTS.forEach(shots::add);
        out.add("report", report);
        out.add("failures", failures);
        out.add("screenshots", shots);
        try {
            Files.createDirectories(dir);
            Files.writeString(dir.resolve("result.json"), GSON.toJson(out), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            DivineTestkit.LOG.error("divine_testkit: could not write the result", ex);
        }
        DivineTestkit.LOG.info("divine_testkit: the scripted run is over ({}); closing the game", status);
        Minecraft.getInstance().stop();
    }
}
