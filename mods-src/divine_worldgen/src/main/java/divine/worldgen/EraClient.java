package divine.worldgen;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.CustomizeGuiOverlayEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The F3 line (client only): "Divine era: first era (before any unlock)", "Divine era: after nether", ... */
@Mod.EventBusSubscriber(modid = DivineWorldgen.MOD_ID, value = Dist.CLIENT)
public final class EraClient {
    private EraClient() { }

    @SubscribeEvent
    public static void onDebugText(CustomizeGuiOverlayEvent.DebugText e) {
        String text = EraNetwork.clientText;
        if (text != null) e.getLeft().add("Divine era: " + text);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        EraNetwork.clientText = null;
        TectonicCompat.clientOff = false;
    }
}
