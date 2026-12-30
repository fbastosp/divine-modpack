package divine.scaling.client;

import divine.scaling.DivineScaling;
import divine.scaling.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A player's game and what a server elsewhere says of items: the #tags its lines name come after them, and when the game leaves it all stays there (C-08). Client only. */
@Mod.EventBusSubscriber(modid = DivineScaling.MOD_ID, value = Dist.CLIENT)
public final class ItemsClient {
    private ItemsClient() { }

    @SubscribeEvent
    public static void onTags(TagsUpdatedEvent e) { if (e.getUpdateCause() == TagsUpdatedEvent.UpdateCause.CLIENT_PACKET_RECEIVED) Items.tagsCame(); }

    @SubscribeEvent
    public static void onLeave(ClientPlayerNetworkEvent.LoggingOut e) { Items.leave(); }
}
