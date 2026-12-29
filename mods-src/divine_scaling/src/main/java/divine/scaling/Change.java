package divine.scaling;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import java.util.UUID;

/**
 * One number of the design (D-108): how many times what the mod gives (1.5: one and a half times), or how much is added
 * to it (+4). The generator writes it as {"times": 1.5} or {"add": 4}. docs/systems/scaling.md, section 2.
 */
public record Change(boolean adds, double amount) {
    /**
     * The mark every modifier of ours carries, on whatever stat: a stat never holds two of ours, and what a creature is
     * worth without us can always be told. Saved in worlds: never change it.
     */
    public static final UUID MARK = UUID.fromString("5ca1ab1e-d1e5-4b0b-9e00-5ca1ab1e0001");
    /** the name the game saves with it */
    public static final String NAME = "divine_scaling";

    /** As the generator writes it. Anything else is refused with the reason (IllegalArgumentException). */
    static Change read(JsonElement e) {
        JsonObject o = e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
        boolean add = o.has("add");
        if (o.has("times") == add) throw new IllegalArgumentException("expected {\"times\": 1.5} or {\"add\": 4}, got " + e);
        double amount;
        try { amount = o.get(add ? "add" : "times").getAsDouble(); }
        catch (RuntimeException ex) { throw new IllegalArgumentException("not a number: " + e, ex); }
        if (!Double.isFinite(amount)) throw new IllegalArgumentException("not a number: " + e);
        if (!add && amount < 0) throw new IllegalArgumentException("a factor is 0 or more, got " + amount);
        return new Change(add, amount);
    }

    /** As a creature carries it in its saved data: the same words as the settings'. */
    CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putDouble(adds ? "add" : "times", amount);
        return t;
    }

    /** What save() wrote, or null for anything else. */
    static Change load(CompoundTag t) {
        if (t.contains("times", Tag.TAG_ANY_NUMERIC)) return new Change(false, t.getDouble("times"));
        return t.contains("add", Tag.TAG_ANY_NUMERIC) ? new Change(true, t.getDouble("add")) : null;
    }

    /** What a value becomes. */
    public double of(double value) { return adds ? value + amount : value * amount; }

    /** Whether it leaves everything as the mod made it (a later stage's "1" puts a number back). */
    boolean nothing() { return amount == (adds ? 0 : 1); }

    /**
     * The same, as the game applies it to a stat. "Times" is the game's last step (MULTIPLY_TOTAL): it multiplies
     * whatever the stat comes to, also when the creature's own mod changes it later.
     */
    AttributeModifier modifier() {
        return adds ? new AttributeModifier(MARK, NAME, amount, AttributeModifier.Operation.ADDITION)
                : new AttributeModifier(MARK, NAME, amount - 1, AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    /** For people: "x1.5", "+4", "-2". */
    @Override
    public String toString() { return (adds ? amount < 0 ? "" : "+" : "x") + plain(amount); }

    /** A number without a needless ".0", and with at most three decimals. */
    static String plain(double v) {
        double r = Math.round(v * 1000) / 1000.0;
        return r == Math.rint(r) ? String.valueOf((long) r) : String.valueOf(r);
    }
}
