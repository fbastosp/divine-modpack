package divine.core;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The invisible safety nets of step 4 (D-033: refusals only as nets). Some mods add things from their own code after
 * the game's choice, where there is no set to take them from: a loot modifier of an open mod, drops added when a mob
 * dies, equipment given when a mob spawns, offers a merchant mod adds itself. There, a locked thing is removed
 * before anyone sees it, nothing is shown, and every catch is recorded (/divine nets) so the source can be looked at.
 * Each net is a lookup per thing, and steps aside when nothing is locked.
 */
public final class Nets {
    private Nets() { }

    private static final Map<String, Integer> CAUGHT = new ConcurrentHashMap<>();

    private static void caught(String where, ItemStack stack) {
        String key = where + ": " + describe(stack);
        if (CAUGHT.merge(key, 1, Integer::sum) == 1)
            DivineCore.LOG.info("divine_core: nets: caught {} (added in code after the game's choice; /divine nets lists every catch)", key);
    }

    private static String describe(ItemStack s) {
        String id = String.valueOf(ForgeRegistries.ITEMS.getKey(s.getItem()));
        return s.hasTag() && !Content.locked(s.getItem()) ? id + " carrying " + carried(s) : id;
    }

    /** What a stack's data names that doesn't exist yet (the enchantment of a book, a potion). */
    private static String carried(ItemStack s) {
        List<String> ids = new ArrayList<>();
        collect(s.getTag(), 0, ids);
        return ids.isEmpty() ? "data" : String.join(",", ids);
    }

    private static void collect(net.minecraft.nbt.Tag tag, int depth, List<String> out) {
        if (tag == null || depth > 8 || out.size() > 4) return;
        if (tag instanceof net.minecraft.nbt.StringTag st) {
            ResourceLocation id = st.getAsString().indexOf(':') > 0 ? ResourceLocation.tryParse(st.getAsString()) : null;
            if (id != null && Content.locked(id)) out.add(id.toString());
        } else if (tag instanceof net.minecraft.nbt.CompoundTag c) for (String k : c.getAllKeys()) collect(c.get(k), depth + 1, out);
        else if (tag instanceof net.minecraft.nbt.ListTag l) for (net.minecraft.nbt.Tag t : l) collect(t, depth + 1, out);
    }

    /** What a loot roll produced, after the loot modifiers ran. */
    public static ObjectArrayList<ItemStack> afterRoll(ResourceLocation table, ObjectArrayList<ItemStack> items) {
        if (items == null || items.isEmpty() || !Content.anyLocked()) return items;
        for (int i = items.size() - 1; i >= 0; i--) {
            ItemStack s = items.get(i);
            if (Content.locked(s)) { items.remove(i); caught("loot " + table, s); }
        }
        return items;
    }

    /** A mob's drops, just before they land. */
    static void drops(net.minecraft.world.entity.LivingEntity entity, Collection<ItemEntity> drops) {
        if (drops.isEmpty() || !Content.anyLocked()) return;
        drops.removeIf(e -> {
            if (!Content.locked(e.getItem())) return false;
            caught("drops of " + EntityType.getKey(entity.getType()), e.getItem());
            return true;
        });
    }

    /** What a mob wears and holds when it comes into the world: a locked item is taken off (the owner's answer 3). */
    static void equipment(Mob mob) {
        if (!Content.anyLocked()) return;
        // a mob that doesn't exist yet itself is divine_worldgen's to refuse (it is, right after this): nothing to record
        if (Content.locked(EntityType.getKey(mob.getType()))) return;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack s = mob.getItemBySlot(slot);
            if (!s.isEmpty() && Content.locked(s)) {
                caught("equipment of " + EntityType.getKey(mob.getType()), s);
                mob.setItemSlot(slot, ItemStack.EMPTY);
            }
        }
    }

    /** A merchant's offers, as they are about to be sent to a player who opened its trading screen. */
    public static void offers(MerchantOffers offers) {
        if (offers == null || offers.isEmpty() || !Content.anyLocked()) return;
        offers.removeIf(o -> {
            ItemStack bad = Content.locked(o.getResult()) ? o.getResult() : Content.locked(o.getBaseCostA()) ? o.getBaseCostA() : Content.locked(o.getCostB()) ? o.getCostB() : null;
            if (bad == null) return false;
            caught("trade", bad);
            return true;
        });
    }

    static String summary() {
        if (CAUGHT.isEmpty()) return "nothing caught";
        Map<String, Integer> sorted = new TreeMap<>(CAUGHT);
        int total = sorted.values().stream().mapToInt(Integer::intValue).sum();
        StringBuilder b = new StringBuilder(total + " catch(es), " + sorted.size() + " kind(s)");
        for (Map.Entry<String, Integer> e : sorted.entrySet()) b.append(" | ").append(e.getKey()).append(" x").append(e.getValue());
        return b.toString();
    }

    static void reset() { CAUGHT.clear(); }
}
