package divine.unlocks;

import divine.stage.StageNetwork;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * What players' games are told for the recipe viewer (client/ViewerRecipes). It rides on divine_stage's message (a
 * StageNetwork.Part), so on the client it follows the stages and rules in the same moment: whether the viewer is kept
 * up to date quietly, and how many pieces of "recipes that don't exist yet" follow. Those pieces come on this mod's
 * own channel right after, for the viewer alone. The channel is optional on both sides (a side without the mod still
 * connects); two sides that both have it must have the same version of it.
 */
final class UnlocksNetwork {
    /**
     * The format of what this mod sends: the pieces on this channel, and its part of divine_stage's message. Raised in
     * the same change as any change to either (C-14). 1: quiet viewer yes or no and the number of pieces; the pieces.
     */
    private static final String VERSION = "1";
    private static SimpleChannel channel;
    /** the pieces worked out for the player the stage message is going to, until they are sent after it */
    private static ServerPlayer piecesFor;
    private static List<byte[]> pieces = List.of();

    private UnlocksNetwork() { }

    /** One piece of the recipes that don't exist yet, in the game's own recipe format. */
    record RecipePiece(int index, int total, byte[] data) {
        void encode(FriendlyByteBuf buf) { buf.writeVarInt(index); buf.writeVarInt(total); buf.writeByteArray(data); }

        static RecipePiece decode(FriendlyByteBuf buf) { return new RecipePiece(buf.readVarInt(), buf.readVarInt(), buf.readByteArray(2_000_000)); }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> divine.unlocks.client.ViewerRecipes.onPiece(index, total, data)));
            ctx.get().setPacketHandled(true);
        }
    }

    static void register() {
        channel = NetworkRegistry.newSimpleChannel(new ResourceLocation(DivineUnlocks.MOD_ID, "main"), () -> VERSION,
                // the same version, or the mod missing on the other side; a build with another format is refused (C-14)
                NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));
        channel.registerMessage(0, RecipePiece.class, RecipePiece::encode, RecipePiece::decode, RecipePiece::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        StageNetwork.addPart(DivineUnlocks.MOD_ID, new StageNetwork.Part() {
            @Override
            public byte[] write(ServerPlayer player, boolean full) {
                boolean quiet = UnlocksConfig.quietViewer();
                pieces = quiet && full && channel.isRemotePresent(player.connection.connection) ? Recipes.absentPieces(player.server) : List.of();
                piecesFor = player;
                FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
                buf.writeBoolean(quiet);
                buf.writeVarInt(pieces.size());
                byte[] out = new byte[buf.readableBytes()];
                buf.readBytes(out);
                return out;
            }

            @Override
            public void sent(ServerPlayer player, boolean full) {
                List<byte[]> send = piecesFor == player ? pieces : List.<byte[]>of();
                piecesFor = null;
                pieces = List.of();
                for (int i = 0; i < send.size(); i++) {
                    RecipePiece piece = new RecipePiece(i, send.size(), send.get(i));
                    channel.send(PacketDistributor.PLAYER.with(() -> player), piece);
                }
            }

            @Override
            public void read(byte[] data, boolean ownServer) {
                boolean quiet = false;
                int count = 0;
                if (data != null) {
                    FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
                    quiet = buf.readBoolean();
                    count = buf.readVarInt();
                }
                boolean q = quiet;
                int n = count;
                // The potion recipes of a client on a server elsewhere. In single player the game's lists are the built-in
                // server's own, which has already rebuilt them: the client leaves them alone (C-02, the audit's U-2).
                if (!ownServer) Brewing.apply();
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> divine.unlocks.client.ViewerRecipes.onStages(q, n));
                ClientHooks.changed();
            }
        });
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> divine.unlocks.client.ViewerRecipes::init);
    }
}
