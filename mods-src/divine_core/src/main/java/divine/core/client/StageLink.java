package divine.core.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

/** Client side: whether the server this client is connected to has divine_core (it then says how the viewer is kept up to date). */
public final class StageLink {
    /** set by the core's network setup: asks its channel about a connection */
    public static java.util.function.Predicate<net.minecraft.network.Connection> present = c -> false;

    private StageLink() { }

    static boolean serverHasCore() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && present.test(connection.getConnection());
    }
}
