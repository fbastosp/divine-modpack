package divine.core;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Tells clients which stages are open: when a player joins and whenever the set changes. The client needs it only
 * to keep what it lists (recipe viewers) in step with the world. The channel is optional on both sides: a client
 * without the mod joins as usual.
 */
final class StageNetwork {
    private static final String VERSION = "1";
    private static SimpleChannel channel;

    private StageNetwork() { }

    record StagesMessage(Set<String> open) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(open.size());
            for (String s : open) buf.writeUtf(s, 64);
        }

        static StagesMessage decode(FriendlyByteBuf buf) {
            int n = Math.min(buf.readVarInt(), 4096);
            Set<String> out = new LinkedHashSet<>();
            for (int i = 0; i < n; i++) out.add(buf.readUtf(64));
            return new StagesMessage(out);
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> Stages.client = Set.copyOf(open));
            ctx.get().setPacketHandled(true);
        }
    }

    static void register() {
        channel = NetworkRegistry.newSimpleChannel(new ResourceLocation(DivineCore.MOD_ID, "main"), () -> VERSION,
                v -> true, v -> true); // either side may lack the mod
        channel.registerMessage(0, StagesMessage.class, StagesMessage::encode, StagesMessage::decode, StagesMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    static void sendTo(ServerPlayer player) {
        if (channel != null && channel.isRemotePresent(player.connection.connection))
            channel.send(PacketDistributor.PLAYER.with(() -> player), new StagesMessage(Stages.open()));
    }

    static void sendToAll(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) sendTo(p);
    }
}
