package divine.tools.testkit;

import divine.tools.DivineTools;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.PackType;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

/**
 * Who asks the server to read its data packs again during play (a datapack reload, as /reload does). A reload while
 * a player is in the world reloads every recipe, tag and loot table and makes the recipe viewer rebuild itself, which
 * costs seconds; when one happens, this logs the chain of calls that asked for it, so the mod behind it can be named
 * (its classes are the first frames outside the game and Forge). The server lists its data packs again at the start
 * of every reload, which is where this listens: a pack source that offers no pack. A world starting, before any
 * player is in it, isn't reported. Dev-only, like the rest of divine_tools.
 */
@Mod.EventBusSubscriber(modid = DivineTools.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ReloadWatch {
    private ReloadWatch() { }

    @SubscribeEvent
    public static void onPackFinders(AddPackFindersEvent e) {
        if (e.getPackType() == PackType.SERVER_DATA) e.addRepositorySource(add -> report());
    }

    private static void report() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || server.getPlayerCount() == 0) return; // a world starting up: not a reload during play
        StringBuilder chain = new StringBuilder();
        int shown = 0;
        for (StackTraceElement f : new Throwable().getStackTrace()) {
            String c = f.getClassName();
            if (c.startsWith("divine.tools.") || c.startsWith("java.") || c.startsWith("jdk.") || c.startsWith("sun.")) continue;
            chain.append("\n    at ").append(f);
            if (++shown >= 60) break;
        }
        DivineTestkit.LOG.info("divine_testkit: the server reads its data packs again during play ({} player(s) in the world, thread {}); asked by:{}",
                server.getPlayerCount(), Thread.currentThread().getName(), chain);
    }
}
