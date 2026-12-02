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

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Tells clients which stages are open and what belongs to each stage: when a player joins and whenever either
 * changes. The client needs it only to keep what it lists (recipe viewers) in step with the world. The channel is
 * optional on both sides: a client without the mod joins as usual.
 */
final class StageNetwork {
    private static final String VERSION = "2";
    private static SimpleChannel channel;

    private StageNetwork() { }

    /** `rules`: pairs of stage ("" for "always available") and rule text, as in the config. */
    record StagesMessage(Set<String> open, List<String[]> rules) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(open.size());
            for (String s : open) buf.writeUtf(s, 64);
            buf.writeVarInt(rules.size());
            for (String[] r : rules) { buf.writeUtf(r[0], 64); buf.writeUtf(r[1], 256); }
        }

        static StagesMessage decode(FriendlyByteBuf buf) {
            int n = Math.min(buf.readVarInt(), 4096);
            Set<String> open = new LinkedHashSet<>();
            for (int i = 0; i < n; i++) open.add(buf.readUtf(64));
            int m = Math.min(buf.readVarInt(), 65536);
            List<String[]> rules = new ArrayList<>();
            for (int i = 0; i < m; i++) rules.add(new String[] { buf.readUtf(64), buf.readUtf(256) });
            return new StagesMessage(open, rules);
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                Stages.client = Set.copyOf(open);
                List<Content.Rule> parsed = new ArrayList<>();
                for (String[] r : rules) parsed.add(Content.Rule.parse(r[0].isEmpty() ? null : r[0], r[1]));
                Content.setRules(parsed);
                Content.setOpen(open);
                Brewing.apply(); // this client's own copy of the potion recipes
                ClientHooks.changed();
            });
            ctx.get().setPacketHandled(true);
        }
    }

    static void register() {
        channel = NetworkRegistry.newSimpleChannel(new ResourceLocation(DivineCore.MOD_ID, "main"), () -> VERSION,
                v -> true, v -> true); // either side may lack the mod
        channel.registerMessage(0, StagesMessage.class, StagesMessage::encode, StagesMessage::decode, StagesMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    private static StagesMessage message() {
        List<String[]> rules = new ArrayList<>();
        for (Content.Rule r : Content.rules()) rules.add(new String[] { r.stage() == null ? "" : r.stage(), r.text() });
        return new StagesMessage(Stages.open(), rules);
    }

    static void sendTo(ServerPlayer player) {
        if (channel != null && channel.isRemotePresent(player.connection.connection))
            channel.send(PacketDistributor.PLAYER.with(() -> player), message());
    }

    static void sendToAll(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) sendTo(p);
    }
}
