package divine.worldgen;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Tells a player's client the era of the chunk they're in, when it changes, for the F3 line (client/EraClient), and the mods the
 * dimension they're in leaves out, among those a folder watches (LeftOut). The channel is optional on both sides: a
 * client without the mod joins as usual, it just has no F3 line (and draws rain and snow as the mods themselves do).
 */
public final class EraNetwork {
    /**
     * The format of what this channel carries; raised in the same change as any change to it (C-14).
     * 2: the mods the player's dimension leaves out (LeftOut) in place of one mod's yes or no.
     * 3: the copies' portal settings, told at joining.
     */
    private static final String VERSION = "3";
    /** no list read from the network is longer than this (C-15) */
    private static final int MAX_LIST = 256;
    private static SimpleChannel channel;
    private static final Map<UUID, Long> LAST_CHUNK = new ConcurrentHashMap<>();
    private static final Map<UUID, String> LAST_TEXT = new ConcurrentHashMap<>();

    /** Client side: the era of the chunk the player is in, as last told by the server (null = nothing yet). */
    private static volatile String clientText;

    /** Client side: what the F3 line shows, or null. */
    public static String clientText() { return clientText; }

    /** Client side: the player left the world; what the server told is forgotten. */
    public static void forgetClient() {
        clientText = null;
        LeftOut.forgetClient();
    }

    private EraNetwork() { }

    record EraMessage(String text) {
        void encode(FriendlyByteBuf buf) { buf.writeUtf(text); }

        static EraMessage decode(FriendlyByteBuf buf) { return new EraMessage(buf.readUtf()); }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> clientText = text);
            ctx.get().setPacketHandled(true);
        }
    }

    /**
     * The mods the dimension the player is in leaves out, among those some folder watches (LeftOut): code drawing on the
     * client follows the same rules (rain or snow, for one).
     */
    record LeftOutMessage(java.util.List<String> mods) {
        void encode(FriendlyByteBuf buf) { buf.writeCollection(mods, FriendlyByteBuf::writeUtf); }

        static LeftOutMessage decode(FriendlyByteBuf buf) { return new LeftOutMessage(strings(buf)); }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> LeftOut.told(mods));
            ctx.get().setPacketHandled(true);
        }
    }

    /**
     * The server's portal settings, sent once when a player joins (Portals.settings): the client compares them with its
     * own and logs a difference (C-13).
     */
    record PortalsMessage(java.util.List<String> settings) {
        void encode(FriendlyByteBuf buf) { buf.writeCollection(settings, FriendlyByteBuf::writeUtf); }

        static PortalsMessage decode(FriendlyByteBuf buf) { return new PortalsMessage(strings(buf)); }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> Portals.told(settings));
            ctx.get().setPacketHandled(true);
        }
    }

    /** A list of short texts from the network, no longer than MAX_LIST. */
    private static java.util.List<String> strings(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), MAX_LIST);
        java.util.List<String> out = new java.util.ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(buf.readUtf(256));
        return out;
    }

    /** A player joined: what their game is told once. Server thread. */
    static void joined(ServerPlayer p) {
        if (channel != null && channel.isRemotePresent(p.connection.connection))
            channel.send(PacketDistributor.PLAYER.with(() -> p), new PortalsMessage(Portals.settings()));
    }

    private static final Map<UUID, java.util.List<String>> LAST_LEFT_OUT = new ConcurrentHashMap<>();

    static void register() {
        channel = NetworkRegistry.newSimpleChannel(new ResourceLocation(DivineWorldgen.MOD_ID, "main"), () -> VERSION,
                NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));
        channel.registerMessage(0, EraMessage.class, EraMessage::encode, EraMessage::decode, EraMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        channel.registerMessage(1, LeftOutMessage.class, LeftOutMessage::encode, LeftOutMessage::decode, LeftOutMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        channel.registerMessage(2, PortalsMessage.class, PortalsMessage::encode, PortalsMessage::decode, PortalsMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    /** Every server tick per player: cheap unless the player entered another chunk. */
    static void update(ServerPlayer p) {
        long where = p.chunkPosition().toLong() * 31 + p.level().dimension().location().hashCode();
        Long before = LAST_CHUNK.put(p.getUUID(), where);
        if (before != null && before == where) return;
        java.util.List<String> out = LeftOut.sorted(p.level().dimension());
        java.util.List<String> told = LAST_LEFT_OUT.put(p.getUUID(), out);
        if ((told == null ? !out.isEmpty() : !told.equals(out)) && channel != null && channel.isRemotePresent(p.connection.connection))
            channel.send(PacketDistributor.PLAYER.with(() -> p), new LeftOutMessage(out));
        String text = Eras.describe(Eras.at(p.level().dimension(), p.chunkPosition()));
        if (text.equals(LAST_TEXT.get(p.getUUID()))) return;
        LAST_TEXT.put(p.getUUID(), text);
        if (channel != null && channel.isRemotePresent(p.connection.connection)) channel.send(PacketDistributor.PLAYER.with(() -> p), new EraMessage(text));
    }

    static void forget(UUID player) {
        LAST_CHUNK.remove(player);
        LAST_TEXT.remove(player);
        LAST_LEFT_OUT.remove(player);
    }
}
