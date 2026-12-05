package divine.core;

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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Tells clients which stages are open and what belongs to each stage: when a player joins, after a datapack reload,
 * and whenever either changes. The client needs it to keep what it lists (recipe viewers) in step with the world.
 * In quiet-viewer mode the recipes that don't exist yet follow, in pieces, for the viewer alone
 * (client/ViewerRecipes). The channel is optional on both sides: a client without the mod joins as usual.
 */
final class StageNetwork {
    private static final String VERSION = "3";
    private static SimpleChannel channel;

    private StageNetwork() { }

    /** `rules`: pairs of stage ("" for "always available") and rule text, as in the config. `pieces`: how many RecipePieces follow (quiet mode). */
    record StagesMessage(Set<String> open, List<String[]> rules, boolean quiet, int pieces) {
        void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(open.size());
            for (String s : open) buf.writeUtf(s, 64);
            buf.writeVarInt(rules.size());
            for (String[] r : rules) { buf.writeUtf(r[0], 64); buf.writeUtf(r[1], 256); }
            buf.writeBoolean(quiet);
            buf.writeVarInt(pieces);
        }

        static StagesMessage decode(FriendlyByteBuf buf) {
            int n = Math.min(buf.readVarInt(), 4096);
            Set<String> open = new LinkedHashSet<>();
            for (int i = 0; i < n; i++) open.add(buf.readUtf(64));
            int m = Math.min(buf.readVarInt(), 65536);
            List<String[]> rules = new ArrayList<>();
            for (int i = 0; i < m; i++) rules.add(new String[] { buf.readUtf(64), buf.readUtf(256) });
            return new StagesMessage(open, rules, buf.readBoolean(), buf.readVarInt());
        }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> {
                Stages.client = Set.copyOf(open);
                List<Content.Rule> parsed = new ArrayList<>();
                for (String[] r : rules) parsed.add(Content.Rule.parse(r[0].isEmpty() ? null : r[0], r[1]));
                Content.setRules(parsed);
                Content.setOpen(open);
                Brewing.apply(); // this client's own copy of the potion recipes
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> divine.core.client.ViewerRecipes.onStages(quiet, pieces));
                ClientHooks.changed();
            });
            ctx.get().setPacketHandled(true);
        }
    }

    /** One piece of the recipes that don't exist yet, in the game's own recipe format. */
    record RecipePiece(int index, int total, byte[] data) {
        void encode(FriendlyByteBuf buf) { buf.writeVarInt(index); buf.writeVarInt(total); buf.writeByteArray(data); }

        static RecipePiece decode(FriendlyByteBuf buf) { return new RecipePiece(buf.readVarInt(), buf.readVarInt(), buf.readByteArray(2_000_000)); }

        void handle(Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> divine.core.client.ViewerRecipes.onPiece(index, total, data)));
            ctx.get().setPacketHandled(true);
        }
    }

    static void register() {
        channel = NetworkRegistry.newSimpleChannel(new ResourceLocation(DivineCore.MOD_ID, "main"), () -> VERSION,
                v -> true, v -> true); // either side may lack the mod
        channel.registerMessage(0, StagesMessage.class, StagesMessage::encode, StagesMessage::decode, StagesMessage::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        channel.registerMessage(1, RecipePiece.class, RecipePiece::encode, RecipePiece::decode, RecipePiece::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            divine.core.client.StageLink.present = connection -> channel.isRemotePresent(connection);
            divine.core.client.ViewerRecipes.init();
        });
    }

    /** `withRecipes`: also the recipes that don't exist yet (after the game's own recipe list went out: joining, a datapack reload). */
    static void sendTo(ServerPlayer player, boolean withRecipes) {
        if (channel == null || !channel.isRemotePresent(player.connection.connection)) return;
        List<String[]> rules = new ArrayList<>();
        for (Content.Rule r : Content.rules()) rules.add(new String[] { r.stage() == null ? "" : r.stage(), r.text() });
        boolean quiet = StageConfig.quietViewer();
        List<byte[]> pieces = quiet && withRecipes ? Recipes.absentPieces(player.server) : List.of();
        channel.send(PacketDistributor.PLAYER.with(() -> player), new StagesMessage(Stages.open(), rules, quiet, pieces.size()));
        for (int i = 0; i < pieces.size(); i++) channel.send(PacketDistributor.PLAYER.with(() -> player), new RecipePiece(i, pieces.size(), pieces.get(i)));
    }

    static void sendToAll(MinecraftServer server, boolean withRecipes) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) sendTo(p, withRecipes);
    }
}
