package divine.worldgen;

import com.google.gson.JsonParser;
import divine.worldgen.AsOverworld.Part;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** A copy's "as_overworld" settings, and its trader's clock kept over a restart, as pure logic (D-054, D-094). */
class AsOverworldTest {
    private static Set<Part> read(String copy) { return AsOverworld.parse("plain", JsonParser.parseString(copy).getAsJsonObject()); }

    private static Set<Part> allBut(Part... off) {
        EnumSet<Part> out = EnumSet.allOf(Part.class);
        for (Part p : off) out.remove(p);
        return out;
    }

    @Test void aCopyThatSaysNothingHasItAll() {
        assertEquals(allBut(), read("{\"id\": \"plain\"}"));
        assertEquals(allBut(), read("{\"as_overworld\": {}}"));
        assertEquals(allBut(), read("{\"as_overworld\": {\"phantoms\": true}}"));
    }

    @Test void eachPartIsSwitchedOffByItsName() {
        for (Part p : Part.values()) assertEquals(allBut(p), read("{\"as_overworld\": {\"" + p.key + "\": false}}"), p.key);
        assertEquals(allBut(Part.PHANTOMS, Part.WANDERING_TRADER), read("{\"as_overworld\": {\"phantoms\": false, \"wandering_trader\": false, \"cats\": true}}"));
    }

    @Test void whatCantBeReadChangesNothingElse() {
        assertEquals(allBut(Part.SLEEP), read("{\"as_overworld\": {\"phantom\": false, \"sleep\": false}}")); // no such name
        assertEquals(allBut(Part.SLEEP), read("{\"as_overworld\": {\"cats\": \"no\", \"sieges\": 0, \"sleep\": false}}"));
        assertEquals(allBut(), read("{\"as_overworld\": false}"));
    }

    @Test void theTradersClockIsKept() {
        CompoundTag saved = new CompoundTag();
        saved.putInt("delay", 3600);
        saved.putInt("chance", 50);
        assertEquals(saved, TraderClock.load(saved).save(new CompoundTag()));
    }
}
