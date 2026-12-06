package divine.testkit;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The test of D-037 (divine_core): villagers nobody has traded with pick their trades again after a stage opens, when
 * a player next opens their trading screen; villagers someone has traded with keep theirs.
 * <ul>
 * <li>{@code make COUNT}: COUNT villagers of every profession that exists now, of three kinds: untouched (novice, no
 * trading experience), traded (novice with the experience of one trade) and apprentice (level 2). Each picks its
 * trades now and then stands still beside the player, keeping its kind and its offers in its own saved data, so a
 * check works after a restart too (villagers loaded from disk).</li>
 * <li>{@code check}: the player opens each one's trading screen the real way (a right-click) and closes it; each
 * villager's offers are then compared with what it had: picked again (new offers) or kept.</li>
 * </ul>
 * Professions whose trades up to level 2 make maps are left out (a map search per offer: minutes in a large pack).
 */
final class Repick {
    private Repick() { }

    static final String TAG = "divine_testkit_repick";
    private static final String KIND = "divine_testkit:kind", OFFERS = "divine_testkit:offers";
    private static final String[] KINDS = { "untouched", "traded", "apprentice" };
    private static Method updateTrades;

    static String make(ServerPlayer player, int count) {
        ServerLevel level = player.serverLevel();
        if (updateTrades == null) updateTrades = ObfuscationReflectionHelper.findMethod(Villager.class, "m_7604_");
        BlockPos base = player.blockPosition();
        int made = 0, professions = 0, slot = 0;
        List<String> left = new ArrayList<>();
        for (VillagerProfession prof : ForgeRegistries.VILLAGER_PROFESSIONS) {
            if (prof == VillagerProfession.NONE || prof == VillagerProfession.NITWIT) continue;
            ResourceLocation id = ForgeRegistries.VILLAGER_PROFESSIONS.getKey(prof);
            if (Absence.locked(id) || makesMapsUpTo(prof, 2)) { left.add(String.valueOf(id)); continue; }
            professions++;
            for (String kind : KINDS) {
                for (int i = 0; i < count; i++) {
                    Villager v = EntityType.VILLAGER.create(level);
                    if (v == null) continue;
                    // a grid beside the player, held still in the air: none pushes, falls or suffocates another
                    v.moveTo(base.getX() + 3 + 1.5 * (slot % 20), base.getY() + 1, base.getZ() + 3 + 1.5 * (slot / 20), 0, 0);
                    slot++;
                    v.setNoAi(true);
                    v.setNoGravity(true);
                    v.setInvulnerable(true);
                    v.setSilent(true);
                    v.setPersistenceRequired();
                    v.addTag(TAG);
                    v.setVillagerData(v.getVillagerData().setProfession(prof).setLevel(1));
                    v.getOffers(); // its novice trades, picked now, from the lists of now
                    if (kind.equals("traded")) v.setVillagerXp(1);
                    if (kind.equals("apprentice")) {
                        v.setVillagerXp(10);
                        v.setVillagerData(v.getVillagerData().setLevel(2));
                        try { updateTrades.invoke(v); } catch (ReflectiveOperationException | RuntimeException ex) { continue; }
                    }
                    v.getPersistentData().putString(KIND, kind);
                    v.getPersistentData().putString(OFFERS, describe(v.getOffers()));
                    if (level.addFreshEntity(v)) made++;
                }
            }
        }
        return "repick: made " + made + " villagers of " + professions + " professions (" + count + " of each kind: untouched, traded, apprentice); left out (locked, or trades up to level 2 make maps): "
                + (left.isEmpty() ? "none" : String.join(" ", left));
    }

    static String check(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        List<Villager> all = new ArrayList<>();
        for (Entity e : level.getAllEntities()) if (e instanceof Villager v && v.getTags().contains(TAG)) all.add(v);
        int[] seen = new int[3], picked = new int[3], different = new int[3];
        Map<String, Integer> modThings = new TreeMap<>();
        for (Villager v : all) {
            int k = Arrays.asList(KINDS).indexOf(v.getPersistentData().getString(KIND));
            if (k < 0) continue;
            seen[k]++;
            MerchantOffers was = v.getOffers();
            player.interactOn(v, InteractionHand.MAIN_HAND); // the real right-click: Forge's event, then the villager's own answer
            player.closeContainer();
            MerchantOffers now = v.getOffers();
            if (now != was) {
                picked[k]++;
                if (k == 0) for (MerchantOffer o : now) for (ItemStack s : new ItemStack[] { o.getBaseCostA(), o.getCostB(), o.getResult() }) modIds(s, modThings);
            }
            String after = describe(now);
            if (!after.equals(v.getPersistentData().getString(OFFERS))) different[k]++;
            v.getPersistentData().putString(OFFERS, after); // the next check compares with this
        }
        return String.format(Locale.ROOT, "repick: %d villagers; untouched %d, picked again %d (offers now different %d); traded %d, picked again %d; apprentice %d, picked again %d; things of mods in the untouched villagers' new offers: %s",
                all.size(), seen[0], picked[0], different[0], seen[1], picked[1], seen[2], picked[2], modThings.isEmpty() ? "none" : modThings.toString());
    }

    private static boolean makesMapsUpTo(VillagerProfession prof, int maxLevel) {
        var lists = VillagerTrades.TRADES.get(prof);
        if (lists == null) return false;
        for (int lv = 1; lv <= maxLevel; lv++) {
            var arr = lists.get(lv);
            if (arr != null) for (var l : arr) if (l != null && Absence.makesMaps(l.getClass())) return true;
        }
        return false;
    }

    private static String describe(MerchantOffers offers) {
        StringBuilder b = new StringBuilder();
        for (MerchantOffer o : offers) b.append(stack(o.getBaseCostA())).append('+').append(stack(o.getCostB())).append('>').append(stack(o.getResult())).append(';');
        return b.toString();
    }

    private static String stack(ItemStack s) {
        if (s == null || s.isEmpty()) return "-";
        return ForgeRegistries.ITEMS.getKey(s.getItem()) + "x" + s.getCount() + (s.hasTag() ? String.valueOf(s.getTag()) : "");
    }

    /** Items, and ids a stack's data names (an enchantment on a book), that aren't Minecraft's. */
    private static void modIds(ItemStack s, Map<String, Integer> out) {
        if (s == null || s.isEmpty()) return;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(s.getItem());
        if (id != null && !"minecraft".equals(id.getNamespace())) out.merge(id.toString(), 1, Integer::sum);
        if (s.hasTag()) collect(s.getTag(), out, 0);
    }

    private static void collect(Tag t, Map<String, Integer> out, int depth) {
        if (t == null || depth > 6) return;
        if (t instanceof StringTag st) {
            String v = st.getAsString();
            ResourceLocation r = v.indexOf(':') > 0 && v.length() < 128 ? ResourceLocation.tryParse(v) : null;
            if (r != null && !"minecraft".equals(r.getNamespace())) out.merge(r.toString(), 1, Integer::sum);
        } else if (t instanceof CompoundTag c) {
            for (String key : c.getAllKeys()) collect(c.get(key), out, depth + 1);
        } else if (t instanceof ListTag l) {
            for (Tag e : l) collect(e, out, depth + 1);
        }
    }
}
