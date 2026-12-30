package divine.scaling;

import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * What an item's stats become with a number of the design (D-039, D-108), in the numbers people see. A diamond sword holds
 * "+6 damage" and "-2.4 attack speed" and its tooltip says 7 and 1.6, what the player has without it counted in: one and a
 * half times its damage is 10.5 in the tooltip, and a faster sword is faster. Pure logic.
 */
final class ItemNumbers {
    private ItemNumbers() { }

    /**
     * An item's modifiers of one stat, changed. {@code main}: the id of the one the tooltip shows together with
     * {@code base}, what the player has without the item. "Times" goes on each; "plus" once, on the main one or else on the
     * first that adds. An item without the stat stays without it here (Items gives it one of its own).
     */
    static List<AttributeModifier> changed(List<AttributeModifier> given, Change number, double base, UUID main) {
        List<AttributeModifier> out = new ArrayList<>(given.size());
        AttributeModifier plusOn = number.adds() ? firstToAdd(given, main) : null;
        for (AttributeModifier m : given) {
            double a = m.getAmount();
            if (m == plusOn) a += number.amount();
            else if (!number.adds()) a = m.getId().equals(main) && m.getOperation() == AttributeModifier.Operation.ADDITION ? number.of(base + a) - base : number.of(a);
            out.add(a == m.getAmount() ? m : new AttributeModifier(m.getId(), m.getName(), a, m.getOperation()));
        }
        return out;
    }

    /** The modifier a "plus" goes on: the main one, else the first that adds; null when none does. */
    static AttributeModifier firstToAdd(List<AttributeModifier> given, UUID main) {
        AttributeModifier first = null;
        for (AttributeModifier m : given) {
            if (m.getOperation() != AttributeModifier.Operation.ADDITION) continue;
            if (m.getId().equals(main)) return m;
            if (first == null) first = m;
        }
        return first;
    }

    /** How many uses an item has: at least one; an item that doesn't wear out (0) still doesn't. */
    static int durability(int given, Change number) {
        return given <= 0 ? given : (int) Math.max(1, Math.min(Integer.MAX_VALUE, Math.round(number.of(given))));
    }
}
