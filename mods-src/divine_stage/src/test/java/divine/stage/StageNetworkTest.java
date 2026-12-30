package divine.stage;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** What players' games are told with the stages: it arrives whole, also a long design's, and never without an end (C-15). */
class StageNetworkTest {
    private static byte[] of(int bytes) {
        byte[] data = new byte[bytes];
        new Random(7).nextBytes(data);
        return data;
    }

    private static StageNetwork.StagesMessage there(Map<String, byte[]> parts) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        new StageNetwork.StagesMessage(Set.of("one"), List.<String[]>of(new String[] { "one", "minecraft:stone" }), parts).encode(buf);
        return StageNetwork.StagesMessage.decode(buf);
    }

    /** Thousands of items named one by one are more than a hundred thousand bytes: with less let through, nobody could join. */
    @Test
    void aLongPartArrivesWhole() {
        byte[] data = of(200_000);
        StageNetwork.StagesMessage m = there(Map.of("divine_scaling", data));
        assertArrayEquals(data, m.parts().get("divine_scaling"));
        assertEquals(Set.of("one"), m.open());
        assertEquals("minecraft:stone", m.rules().get(0)[1]);
    }

    @Test
    void aPartWithoutEndIsRefused() { assertThrows(RuntimeException.class, () -> there(Map.of("divine_scaling", of(2_000_000)))); }
}
