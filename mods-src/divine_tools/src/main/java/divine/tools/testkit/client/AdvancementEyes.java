package divine.tools.testkit.client;

import com.google.gson.JsonObject;
import divine.tools.testkit.AdvancementLook;
import divine.tools.testkit.DivineTestkit;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.advancements.AdvancementTab;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.multiplayer.ClientAdvancements;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.ToastAddEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A person's own game, for AdvancementLook: the advancements it holds (what the screen is drawn from, whichever mod draws
 * it), every pop-up as the game queues it, every chat line that announces an advancement. The client's thread.
 */
final class AdvancementEyes {
    private static final List<String> POPUPS = new ArrayList<>(), CHAT = new ArrayList<>();

    private AdvancementEyes() { }

    /** From the start of the scripted run: what comes while joining counts too. */
    static void start() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ToastAddEvent e) -> {
            if (e.getToast() instanceof AdvancementToast t && held(t, AdvancementToast.class, Advancement.class) instanceof Advancement a) POPUPS.add(a.getId().toString());
        });
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, (ClientChatReceivedEvent.System e) -> {
            MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
            String about = server == null ? null : AdvancementLook.chatLine(server, e.getMessage());
            if (about != null) CHAT.add(about);
        });
    }

    /** What the player's game shows now, and the pop-ups and chat lines since the last look. */
    static JsonObject look(Minecraft mc) {
        ClientAdvancements client = mc.getConnection().getAdvancements();
        @SuppressWarnings("unchecked") Map<Advancement, AdvancementProgress> progress = (Map<Advancement, AdvancementProgress>) held(client, ClientAdvancements.class, Map.class);
        JsonObject look = AdvancementLook.describe(mc.getSingleplayerServer(), List.copyOf(client.getAdvancements().getAllAdvancements()),
                a -> progress.get(a) != null && progress.get(a).isDone(), POPUPS, CHAT, openTab(mc.screen));
        POPUPS.clear();
        CHAT.clear();
        takenAnew(mc, client, progress, look);
        return look;
    }

    /**
     * What it costs the player's game to be told all of it again from nothing, as when a stage opens (divine_unlocks): the same
     * message taken by an empty copy of the game's own keeper, nine times; the middle one, in ms. No pop-up comes of it. And
     * how large that message is between two computers (in single player it isn't written out).
     */
    private static void takenAnew(Minecraft mc, ClientAdvancements client, Map<Advancement, AdvancementProgress> progress, JsonObject look) {
        Map<ResourceLocation, AdvancementProgress> done = new java.util.HashMap<>();
        progress.forEach((a, p) -> done.put(a.getId(), p));
        double[] ms = new double[9];
        for (int i = 0; i < ms.length; i++) {
            var all = new net.minecraft.network.protocol.game.ClientboundUpdateAdvancementsPacket(true, List.copyOf(client.getAdvancements().getAllAdvancements()), java.util.Set.of(), done);
            ClientAdvancements empty = new ClientAdvancements(mc, null); // its telemetry is only told of what is earned in play
            long t0 = System.nanoTime();
            empty.update(all);
            ms[i] = (System.nanoTime() - t0) / 1e6;
            if (i > 0) continue;
            var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            all.write(buf);
            look.addProperty("messageKB", buf.readableBytes() / 1024);
            buf.release();
        }
        java.util.Arrays.sort(ms);
        look.addProperty("takenAnewMs", Math.round(ms[ms.length / 2] * 100) / 100.0);
    }

    /** Opens the advancement screen, as its key does (a mod that has its own puts it in place), on a tab or on the first. */
    static void open(Minecraft mc, String tab) {
        ClientAdvancements client = mc.getConnection().getAdvancements();
        mc.setScreen(new AdvancementsScreen(client));
        if (tab == null) return;
        Advancement a = client.getAdvancements().get(new ResourceLocation(tab));
        if (a != null) client.setSelectedTab(a, true);
    }

    /** The first advancement of the tab the open screen shows; empty when no such screen is open or none is chosen. A mod's own screen is read by the shape of vanilla's. */
    private static String openTab(Screen screen) {
        if (screen == null) return "";
        for (Class<?> k = screen.getClass(); k != null && k != Object.class; k = k.getSuperclass())
            for (Field f : k.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || !f.getType().getSimpleName().endsWith("AdvancementTab") || !f.trySetAccessible()) continue;
                try {
                    Object tab = f.get(screen);
                    if (tab instanceof AdvancementTab t) return t.getAdvancement().getId().toString();
                    if (tab != null && tab.getClass().getMethod("getAdvancement").invoke(tab) instanceof Advancement a) return a.getId().toString();
                } catch (ReflectiveOperationException ex) {
                    DivineTestkit.LOG.warn("divine_testkit: could not read the open tab of {}", screen.getClass().getName(), ex);
                }
            }
        return "";
    }

    /** The one field of this type a vanilla object keeps (its name differs between the readable and the runtime game). */
    private static Object held(Object of, Class<?> in, Class<?> type) {
        for (Field f : in.getDeclaredFields())
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == type && f.trySetAccessible())
                try { return f.get(of); } catch (IllegalAccessException ex) { break; }
        throw new IllegalStateException("no " + type.getSimpleName() + " in " + in.getSimpleName());
    }
}
