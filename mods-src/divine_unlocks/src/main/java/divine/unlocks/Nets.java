package divine.unlocks;

import divine.stage.Content;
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
 * dies (in its drop list, or put straight into the world by a mod's death handler), equipment given when a mob
 * spawns, offers a merchant mod adds itself, a brew that ends on a recipe put back or added after the lists were judged. There, a locked thing is removed before anyone sees it, nothing is
 * shown, and every catch is recorded (/divine nets) so the source can be looked at. Each net is a lookup per thing,
 * and steps aside when nothing is locked. A player's own items are never touched.
 * <p>
 * Threads: the server thread, and for a roll's result any thread that rolls loot: the nets only read Content, and the
 * record of catches is a map safe for several threads.
 */
public final class Nets {
    private Nets() { }

    private static final Map<String, Integer> CAUGHT = new ConcurrentHashMap<>();

    private static void caught(String where, ItemStack stack) {
        String key = where + ": " + describe(stack);
        if (CAUGHT.merge(key, 1, Integer::sum) == 1)
            DivineUnlocks.LOG.info("divine_unlocks: nets: caught {} (added in code after the game's choice; /divine nets lists every catch)", key);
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

    /** A mob's drops, just before they land. A player's are the player's own: never touched. */
    static void drops(net.minecraft.world.entity.LivingEntity entity, Collection<ItemEntity> drops) {
        if (drops.isEmpty() || entity instanceof net.minecraft.world.entity.player.Player || !Content.anyLocked()) return;
        drops.removeIf(e -> {
            if (!Content.locked(e.getItem())) return false;
            caught("drops of " + EntityType.getKey(entity.getType()), e.getItem());
            return true;
        });
    }

    /** The mob whose death is being handed out now (server thread), and the game time it began; null otherwise. */
    private static net.minecraft.world.entity.LivingEntity dying;
    private static long dyingAt;

    /** A mob (not a player) begins to die: what mods' code puts into the world meanwhile is its drops too. */
    static void deathStarts(net.minecraft.world.entity.LivingEntity entity) {
        dying = entity instanceof net.minecraft.world.entity.player.Player || !Content.anyLocked() ? null : entity;
        if (dying != null) dyingAt = entity.level().getGameTime();
    }

    static void deathEnds() { dying = null; }

    /**
     * An item coming into the world while a mob dies, put there by a mod's code itself rather than through the mob's
     * drops (Born in Chaos drops its Easter eggs this way): refused when it doesn't exist yet. Items someone threw are
     * left alone. True when the item must not come into the world.
     */
    static boolean deathItem(ItemEntity item) {
        net.minecraft.world.entity.LivingEntity d = dying;
        if (d == null || d.level() != item.level() || d.level().getGameTime() != dyingAt || item.getOwner() != null) return false;
        if (!Content.locked(item.getItem())) return false;
        caught("drops of " + EntityType.getKey(d.getType()) + ", put in the world in code", item.getItem());
        return true;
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

    /**
     * A brewing stand's brew, as its brewing time ends (Forge's event before the brew). The potion recipes that don't
     * exist yet are out of the game's lists, and a stand is kept from starting on one even when they aren't
     * (startable), so this net is the last line behind both. Two things can still put one in front of
     * a stand: in single player the recipe viewer has every recipe put in place while it builds itself (seconds, at
     * joining and after /reload), in the very lists the built-in server's stands read (D-055); and a mod can add a
     * brewing recipe in code after the lists were judged. A bottle that would come out as something that doesn't
     * exist yet is left as it is; the stand's other bottles are brewed here as the game would brew them, and the
     * ingredient is used up only if one was. True when the game's own brew must not run. Server thread; costs three
     * lookups when a brew ends, nothing while it brews.
     */
    static boolean brewing(net.minecraftforge.event.brewing.PotionBrewEvent.Pre e) {
        if (!Content.anyLocked() || e.getLength() < 4) return false;
        ItemStack ingredient = e.getItem(3);
        if (ingredient.isEmpty()) return false;
        boolean any = false;
        for (int i = 0; i < 3; i++) {
            ItemStack out = brewed(e.getItem(i), ingredient);
            if (!out.isEmpty() && Content.locked(out)) {
                any = true;
                caught("brewing", out);
            }
        }
        if (!any) return false;
        boolean used = false;
        for (int i = 0; i < 3; i++) {
            ItemStack out = brewed(e.getItem(i), ingredient);
            if (out.isEmpty() || Content.locked(out)) continue;
            e.setItem(i, out);
            used = true;
        }
        if (used) { // as the stand does: one of the ingredient is used up, and what it leaves behind takes its place when it was the last
            ItemStack rest = ingredient.copy();
            ItemStack left = rest.hasCraftingRemainingItem() ? rest.getCraftingRemainingItem() : ItemStack.EMPTY;
            rest.shrink(1);
            e.setItem(3, rest.isEmpty() ? left : rest);
        }
        return true;
    }

    /** ticks in which a stand that the game's lists would have let start was kept from it; server thread only */
    private static int keptFromStarting;

    /**
     * May a brewing stand that isn't brewing start, when the game's lists say it can (mixin
     * BrewingStandBlockEntityMixin, D-055)? Yes when one of its bottles would come out as something that exists; no
     * when every bottle that would change would come out as something that doesn't exist yet, as if those recipes
     * weren't there: the arrow doesn't start and no fuel is used. The same question the net at the end of a brew asks
     * (brewing), asked before the start. Server thread; with nothing locked it costs one check, otherwise up to three
     * lookups a tick, and only for a stand that is ready and not yet brewing.
     */
    public static boolean startable(java.util.List<ItemStack> items) {
        if (!Content.anyLocked() || items.size() < 4) return true;
        ItemStack ingredient = items.get(3);
        boolean lockedOne = false;
        for (int i = 0; i < 3; i++) {
            ItemStack out = brewed(items.get(i), ingredient);
            if (out.isEmpty()) continue;
            if (!Content.locked(out)) return true;
            lockedOne = true;
        }
        if (lockedOne) keptFromStarting++;
        return !lockedOne; // no bottle we can tell the result of: the game's own answer stands
    }

    static int keptFromStarting() { return keptFromStarting; }

    private static ItemStack brewed(ItemStack bottle, ItemStack ingredient) {
        return bottle.isEmpty() ? ItemStack.EMPTY : net.minecraftforge.common.brewing.BrewingRecipeRegistry.getOutput(bottle, ingredient);
    }

    static String summary() {
        if (CAUGHT.isEmpty()) return "nothing caught";
        Map<String, Integer> sorted = new TreeMap<>(CAUGHT);
        int total = sorted.values().stream().mapToInt(Integer::intValue).sum();
        StringBuilder b = new StringBuilder(total + " catch(es), " + sorted.size() + " kind(s)");
        for (Map.Entry<String, Integer> e : sorted.entrySet()) b.append(" | ").append(e.getKey()).append(" x").append(e.getValue());
        return b.toString();
    }

    static void reset() { CAUGHT.clear(); dying = null; }
}
