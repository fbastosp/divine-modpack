package divine.stage;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * Tells clients which stages are open and what belongs to each stage: when a player joins, after a datapack reload,
 * and whenever either changes. The client needs it to keep what it lists (recipe viewers) in step with the world.
 * <p>
 * The mods that follow the stages (D-040) can add their own data to the same message (a Part): their client side
 * then follows in the same moment, in the order the parts were added, right after the stages and rules are in place.
 * divine_unlocks sends this way how the recipe viewer is kept up to date. The channel is optional on both sides: a
 * client without the mod joins as usual, and so does a client with it on a server without; two sides that both have
 * it must have the same version of it (C-14).
 * <p>
 * Threads: a message is built and sent on the server thread, decoded on the network thread and handled on the client
 * thread.
 */
public final class StageNetwork {
    /**
     * The format of what this channel carries; raised in the same change as any change to it (C-14).
     * 1: the open stages, the rules, the followers' parts by id.
     */
    private static final String VERSION = "1";
    private static SimpleChannel channel;
    /** the most bytes of one follower's part: the game lets a message of a million through (C-15) */
    private static final int MOST = 900_000;

    /** A follower's share of what players' games are told with the stages. */
    public interface Part {
        /**
         * Server: this follower's data for one player, or null for none. `full`: the game's own data (recipes, tags)
         * just went to this player too (joining, a datapack reload, /divine reload).
         */
        byte[] write(ServerPlayer player, boolean full);

        /** Server: the message just went to this player. The follower may send messages of its own after it. */
        default void sent(ServerPlayer player, boolean full) { }

        /**
         * Client: the stages and rules are in place. `data`: what the server's write gave, or null. `ownServer`: the
         * server is this very game's (single player, or the host of a game opened to others): everything the server
         * keeps in this program is up to date already, and the client side must write none of it (C-02). Client thread.
         */
        void read(byte[] data, boolean ownServer);
    }

    private record Registered(String id, Part part) { }

    private static final List<Registered> PARTS = new CopyOnWriteArrayList<>();

    private StageNetwork() { }

    /** Adds a follower's part, under an id of its own (its mod id). On both sides, while mods load. */
    public static void addPart(String id, Part part) { PARTS.add(new Registered(id, part)); }

    /** `rules`: pairs of stage ("" for "always available") and rule text, as in the config. `parts`: the followers' data, by id. */
    record StagesMessage(Set<String> open, List<String[]> rules, Map<String, byte[]> parts) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(open.size());
            for (String s : open) buf.writeUtf(s, 64);
            buf.writeVarInt(rules.size());
            for (String[] r : rules) { buf.writeUtf(r[0], 64); buf.writeUtf(r[1], 256); }
            buf.writeVarInt(parts.size());
            for (Map.Entry<String, byte[]> e : parts.entrySet()) { buf.writeUtf(e.getKey(), 64); buf.writeByteArray(e.getValue()); }
        }

        static StagesMessage decode(FriendlyByteBuf buf) {
            int n = Math.min(buf.readVarInt(), 4096);
            Set<String> open = new LinkedHashSet<>();
            for (int i = 0; i < n; i++) open.add(buf.readUtf(64));
            int m = Math.min(buf.readVarInt(), 65536);
            List<String[]> rules = new ArrayList<>();
            for (int i = 0; i < m; i++) rules.add(new String[] { buf.readUtf(64), buf.readUtf(256) });
            int p = Math.min(buf.readVarInt(), 64);
            Map<String, byte[]> parts = new LinkedHashMap<>();
            for (int i = 0; i < p; i++) parts.put(buf.readUtf(64), buf.readByteArray(MOST));
            return new StagesMessage(open, rules, parts);
        }

        /** Network thread; the work itself runs on the client thread. */
        void handle(Supplier<NetworkEvent.Context> ctx) {
            // Single player: this game's own server sent this through memory. Content is then one object for both sides
            // and the server has already set it; written again here, a stage that opened right after this message was
            // sent would count as closed until the next message is handled (C-02; the code audit's finding S-1).
            boolean ownServer = ctx.get().getNetworkManager().isMemoryConnection();
            ctx.get().enqueueWork(() -> {
                Stages.client = Set.copyOf(open);
                if (!ownServer) { // a server elsewhere: its rules and open stages become this game's
                    List<Content.Rule> parsed = new ArrayList<>();
                    for (String[] r : rules) parsed.add(Content.Rule.parse(r[0].isEmpty() ? null : r[0], r[1]));
                    Content.setRules(parsed);
                    Content.setOpen(open);
                }
                for (Registered r : PARTS) {
                    try { r.part().read(parts.get(r.id()), ownServer); }
                    catch (RuntimeException ex) { DivineStage.LOG.error("divine_stage: {} failed to follow the stages on this client", r.id(), ex); }
                }
            });
            ctx.get().setPacketHandled(true);
        }
    }

    static void register() {
        channel = NetworkRegistry.newSimpleChannel(new ResourceLocation(DivineStage.MOD_ID, "main"), () -> VERSION,
                // the same version, or the mod missing on the other side; a build with another format is refused (C-14)
                NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));
        channel.registerMessage(0, StagesMessage.class, StagesMessage::encode, StagesMessage::decode, StagesMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> divine.stage.client.StageLink.present = connection -> channel.isRemotePresent(connection));
    }

    /** `full`: the game's own data just went out too (joining, a datapack reload, /divine reload): the followers send all of theirs. */
    static void sendTo(ServerPlayer player, boolean full) {
        if (channel == null || !channel.isRemotePresent(player.connection.connection)) return;
        List<String[]> rules = new ArrayList<>();
        for (Content.Rule r : Content.rules()) rules.add(new String[] { r.stage() == null ? "" : r.stage(), r.text() });
        Map<String, byte[]> parts = new LinkedHashMap<>();
        for (Registered r : PARTS) {
            try {
                byte[] data = r.part().write(player, full);
                if (data == null) continue;
                if (data.length > MOST) DivineStage.LOG.error("divine_stage: {} has {} bytes to tell {}, more than the {} a message can take: left out, their game shows what it would without", r.id(), data.length, player.getGameProfile().getName(), MOST);
                else parts.put(r.id(), data);
            } catch (RuntimeException ex) { DivineStage.LOG.error("divine_stage: {} could not add its part for {}", r.id(), player.getGameProfile().getName(), ex); }
        }
        channel.send(PacketDistributor.PLAYER.with(() -> player), new StagesMessage(Stages.open(), rules, parts));
        for (Registered r : PARTS) {
            try { r.part().sent(player, full); }
            catch (RuntimeException ex) { DivineStage.LOG.error("divine_stage: {} failed after the stages went to {}", r.id(), player.getGameProfile().getName(), ex); }
        }
    }

    static void sendToAll(MinecraftServer server, boolean full) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) sendTo(p, full);
    }
}
