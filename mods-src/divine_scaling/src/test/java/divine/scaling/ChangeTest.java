package divine.scaling;

import com.google.gson.JsonParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** One number of the design (D-108): what it does to a value, what the game is given for it, and what is refused. */
class ChangeTest {
    private static Change read(String json) { return Change.read(JsonParser.parseString(json)); }

    @Test
    void aFactorMultipliesAndAPlusAdds() {
        assertEquals(30, read("{\"times\": 1.5}").of(20), 1e-9);
        assertEquals(24, read("{\"add\": 4}").of(20), 1e-9);
        assertEquals(16, read("{\"add\": -4}").of(20), 1e-9);
        assertEquals(0, read("{\"times\": 0}").of(20), 1e-9);
    }

    /** The game writes "one and a half times" as "half as much more", applied after everything else that changes the stat. */
    @Test
    void theGameIsGivenTheSameNumber() {
        AttributeModifier times = read("{\"times\": 1.5}").modifier();
        assertEquals(AttributeModifier.Operation.MULTIPLY_TOTAL, times.getOperation());
        assertEquals(0.5, times.getAmount(), 1e-9);
        AttributeModifier plus = read("{\"add\": 4}").modifier();
        assertEquals(AttributeModifier.Operation.ADDITION, plus.getOperation());
        assertEquals(4, plus.getAmount(), 1e-9);
        assertEquals(times.getId(), plus.getId(), "one mark for all of ours, so a stat never carries two");
    }

    /** What a creature carries in the world's files comes back the same (Deeds). */
    @Test
    void itIsSavedAsItIsWritten() {
        for (String json : new String[] {"{\"times\": 1.5}", "{\"add\": -4}", "{\"times\": 0}"}) assertEquals(read(json), Change.load(read(json).save()), json);
        assertNull(Change.load(new CompoundTag()), "nothing carried");
    }

    @Test
    void whatIsNeitherIsRefusedWithAReason() {
        for (String bad : new String[] {"1.5", "{}", "{\"times\": 2, \"add\": 4}", "{\"times\": -1}", "{\"times\": \"lots\"}", "null", "{\"time\": 2}"}) {
            IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> read(bad), bad);
            assertEquals(false, ex.getMessage() == null || ex.getMessage().isBlank(), bad);
        }
    }
}
