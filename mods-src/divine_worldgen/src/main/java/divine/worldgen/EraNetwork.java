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
 * Tells a player's client the era of the chunk they're in, when it changes, for the F3 line (EraClient). The channel
 * is optional on both sides: a client without the mod joins as usual, it just has no F3 line.
 */
public final class EraNetwork {
    private static final String VERSION = "1";
    private static SimpleChannel channel;
    private static final Map<UUID, Long> LAST_CHUNK = new ConcurrentHashMap<>();
    private static final Map<UUID, String> LAST_TEXT = new ConcurrentHashMap<>();

    /** Client side: the era of the chunk the player is in, as last told by the server (null = nothing yet). */
    static volatile String clientText;

    private EraNetwork() { }

    record EraMessage(String text) {
        void encode(FriendlyByteBuf buf) { buf.writeUtf(text); }

        static EraMessage decode(FriendlyByteBuf buf) { return new EraMessage(buf.readUtf()); }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> clientText = text);
            ctx.get().setPacketHandled(true);
        }
    }

    /** Whether the dimension the player is in leaves Tectonic out: the client draws rain or snow by it (TectonicCompat). */
    record ClimateMessage(boolean tectonicOff) {
        void encode(FriendlyByteBuf buf) { buf.writeBoolean(tectonicOff); }

        static ClimateMessage decode(FriendlyByteBuf buf) { return new ClimateMessage(buf.readBoolean()); }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> TectonicCompat.clientOff = tectonicOff);
            ctx.get().setPacketHandled(true);
        }
    }

    private static final Map<UUID, Boolean> LAST_CLIMATE = new ConcurrentHashMap<>();

    static void register() {
        channel = NetworkRegistry.newSimpleChannel(new ResourceLocation(DivineWorldgen.MOD_ID, "main"), () -> VERSION,
                NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));
        channel.registerMessage(0, EraMessage.class, EraMessage::encode, EraMessage::decode, EraMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        channel.registerMessage(1, ClimateMessage.class, ClimateMessage::encode, ClimateMessage::decode, ClimateMessage::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    /** Every server tick per player: cheap unless the player entered another chunk. */
    static void update(ServerPlayer p) {
        long where = p.chunkPosition().toLong() * 31 + p.level().dimension().location().hashCode();
        Long before = LAST_CHUNK.put(p.getUUID(), where);
        if (before != null && before == where) return;
        boolean off = TectonicCompat.leavesOut(p.level().dimension());
        Boolean told = LAST_CLIMATE.put(p.getUUID(), off);
        if ((told == null ? off : told != off) && channel != null && channel.isRemotePresent(p.connection.connection))
            channel.send(PacketDistributor.PLAYER.with(() -> p), new ClimateMessage(off));
        String text = Eras.describe(Eras.at(p.level().dimension(), p.chunkPosition()));
        if (text.equals(LAST_TEXT.get(p.getUUID()))) return;
        LAST_TEXT.put(p.getUUID(), text);
        if (channel != null && channel.isRemotePresent(p.connection.connection)) channel.send(PacketDistributor.PLAYER.with(() -> p), new EraMessage(text));
    }

    static void forget(UUID player) {
        LAST_CHUNK.remove(player);
        LAST_TEXT.remove(player);
        LAST_CLIMATE.remove(player);
    }
}
