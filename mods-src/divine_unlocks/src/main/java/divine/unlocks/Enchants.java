package divine.unlocks;

import divine.stage.Content;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Enchantments that don't exist yet (step 4, D-036). The game picks an enchantment from the whole list of
 * enchantments installed in three places: the enchanting table's choice (also enchanted loot and villagers'
 * enchanted items, EnchantmentHelper.getAvailableEnchantmentResults), loot that gets one random enchantment
 * (EnchantRandomlyFunction) and the librarian's enchanted book (EnchantBookForEmeralds). At each, the mixins hand
 * the game the enchantments that exist instead of the whole list, so a locked one is never a candidate. The list is
 * worked out when the stages change; a pick costs nothing extra (and nothing at all when nothing is locked).
 * <p>
 * Threads: worked out on the server thread when the stages change; asked from any thread that enchants. Both lists
 * are replaced, never changed (C-04).
 */
public final class Enchants {
    private Enchants() { }

    /** the enchantments that exist, in the registry's order; null when every one does */
    private static volatile List<Enchantment> open;
    private static volatile Set<Enchantment> locked = Set.of();
    private static volatile boolean anyTradeable = true;

    /** Works out which enchantments exist now. */
    static synchronized void apply() {
        if (!Content.anyLocked()) { open = null; locked = Set.of(); anyTradeable = true; return; }
        List<Enchantment> o = new ArrayList<>();
        Set<Enchantment> l = Collections.newSetFromMap(new IdentityHashMap<>());
        boolean tradeable = false;
        for (Enchantment e : BuiltInRegistries.ENCHANTMENT) {
            if (Content.locked(BuiltInRegistries.ENCHANTMENT.getKey(e))) l.add(e);
            else { o.add(e); if (e.isTradeable()) tradeable = true; }
        }
        locked = l;
        open = l.isEmpty() ? null : List.copyOf(o);
        anyTradeable = tradeable;
        if (!l.isEmpty()) DivineUnlocks.LOG.info("divine_unlocks: enchantments: {} of {} exist now", o.size(), o.size() + l.size());
    }

    /**
     * What the enchanting table's choice goes through: what the game was about to go through, without the enchantments
     * that don't exist yet. Given back untouched when nothing is locked; otherwise one look-up per enchantment passed.
     * Any thread (the set is replaced, never changed).
     */
    public static <T> Iterator<T> open(Iterator<T> all) {
        Set<Enchantment> l = locked;
        return l.isEmpty() ? all : com.google.common.collect.Iterators.filter(all, e -> !l.contains(e));
    }

    /** The same for what a random enchantment (loot, the librarian's book) is picked from. */
    public static <T> Stream<T> open(Stream<T> all) {
        Set<Enchantment> l = locked;
        return l.isEmpty() ? all : all.filter(e -> !l.contains(e));
    }

    /** A loot function's own list of enchantments to pick from, without the locked ones. */
    public static List<Enchantment> list(List<Enchantment> explicit) {
        Set<Enchantment> l = locked;
        if (l.isEmpty() || explicit.isEmpty()) return explicit;
        boolean any = false;
        for (Enchantment e : explicit) if (l.contains(e)) { any = true; break; }
        if (!any) return explicit;
        List<Enchantment> out = new ArrayList<>(explicit.size());
        for (Enchantment e : explicit) if (!l.contains(e)) out.add(e);
        return out;
    }

    /** Whether a librarian has any enchantment left to sell (vanilla picks from a list it assumes isn't empty). */
    public static boolean anyTradeable() { return anyTradeable; }

    static String summary() {
        Set<Enchantment> l = locked;
        List<String> ids = new ArrayList<>();
        for (Enchantment e : l) ids.add(String.valueOf(BuiltInRegistries.ENCHANTMENT.getKey(e)));
        ids.sort(null);
        return l.isEmpty() ? "every enchantment exists" : l.size() + " enchantment(s) don't exist yet: " + String.join(", ", ids);
    }
}
