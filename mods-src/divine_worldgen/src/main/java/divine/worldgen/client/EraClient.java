package divine.worldgen.client;

import divine.worldgen.DivineWorldgen;
import divine.worldgen.EraNetwork;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.CustomizeGuiOverlayEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The F3 line (client only): "Divine era: first era (before any unlock)", "Divine era: after nether", ... (D-024).
 * Loaded only on a client (the subscriber is marked for it, C-01). Client thread.
 */
@Mod.EventBusSubscriber(modid = DivineWorldgen.MOD_ID, value = Dist.CLIENT)
public final class EraClient {
    private EraClient() { }

    @SubscribeEvent
    public static void onDebugText(CustomizeGuiOverlayEvent.DebugText e) {
        String text = EraNetwork.clientText();
        // Forge fires this even while F3 is closed (and then draws whatever was added)
        if (text != null && Minecraft.getInstance().options.renderDebug) e.getLeft().add("Divine era: " + text);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        EraNetwork.forgetClient();
    }
}
