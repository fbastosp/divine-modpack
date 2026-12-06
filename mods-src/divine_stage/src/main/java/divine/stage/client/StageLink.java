package divine.stage.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

/**
 * Client side: whether the server this client is connected to has divine_stage. It then tells the stages, and the
 * followers' data with them (divine_unlocks says how the recipe viewer is kept up to date).
 */
public final class StageLink {
    /** set by the stage network's setup: asks its channel about a connection */
    public static java.util.function.Predicate<net.minecraft.network.Connection> present = c -> false;

    private StageLink() { }

    public static boolean serverHasStages() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && present.test(connection.getConnection());
    }
}
