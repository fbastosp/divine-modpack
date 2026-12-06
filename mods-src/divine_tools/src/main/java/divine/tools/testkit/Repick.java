package divine.tools.testkit;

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
import java.util.Map;
import java.util.TreeMap;

/**
 * The test of D-038 (divine_unlocks): villagers whose trades no player has seen pick them again after a stage opens, the
 * moment a player first opens their trading screen; a villager whose trades a player has seen keeps them, traded with
 * or not.
 * <ul>
 * <li>{@code make COUNT}: COUNT villagers of every profession that exists now, of five kinds, each picking its trades
 * now and then standing still beside the player: unseen (no player looks at it before the stage), firstlook (the
 * player looks at it for the first time in the check before the stage), looked (looked at right away), traded (the
 * experience of one trade, looked at) and apprentice (level 2, looked at). Each keeps its kind and its offers in its own
 * saved data, so a check also works after a restart (villagers loaded from disk).</li>
 * <li>{@code check before}: the player looks at every villager but the unseen ones (a right-click the real way, then
 * closing the screen) and compares its offers with what it had. With no stage change since they picked, none may pick
 * again.</li>
 * <li>{@code check after} (the stage opened since): the player looks at all of them. Every unseen one must pick again,
 * and no other: the firstlook ones were seen before the stage.</li>
 * </ul>
 * Professions whose trades up to level 2 make maps are left out (a map search per offer: minutes in a large pack).
 */
final class Repick {
    private Repick() { }

    static final String TAG = "divine_testkit_repick";
    private static final String KIND = "divine_testkit:kind", OFFERS = "divine_testkit:offers";
    private static final String[] KINDS = { "unseen", "firstlook", "looked", "traded", "apprentice" };
    private static Method updateTrades;

    static String make(ServerPlayer player, int count) {
        ServerLevel level = player.serverLevel();
        if (updateTrades == null) updateTrades = ObfuscationReflectionHelper.findMethod(Villager.class, "m_7604_");
        BlockPos base = player.blockPosition();
        int made = 0, professions = 0, slot = 0;
        List<String> left = new ArrayList<>();
        List<Villager> toLook = new ArrayList<>();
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
                    if (!level.addFreshEntity(v)) continue;
                    made++;
                    if (kind.equals("looked") || kind.equals("traded") || kind.equals("apprentice")) toLook.add(v);
                }
            }
        }
        for (Villager v : toLook) look(player, v); // their trades are seen now
        return "repick: made " + made + " villagers of " + professions + " professions (" + count + " of each kind: " + String.join(", ", KINDS) + "); left out (locked, or trades up to level 2 make maps): "
                + (left.isEmpty() ? "none" : String.join(" ", left));
    }

    static String check(ServerPlayer player, String phase) {
        boolean before = phase.equals("before");
        ServerLevel level = player.serverLevel();
        List<Villager> all = new ArrayList<>();
        for (Entity e : level.getAllEntities()) if (e instanceof Villager v && v.getTags().contains(TAG)) all.add(v);
        int[] seen = new int[KINDS.length], picked = new int[KINDS.length];
        int different = 0;
        Map<String, Integer> modThings = new TreeMap<>();
        for (Villager v : all) {
            int k = Arrays.asList(KINDS).indexOf(v.getPersistentData().getString(KIND));
            if (k < 0) continue;
            seen[k]++;
            if (before && k == 0) continue; // the unseen ones: no player looks at them before the stage
            MerchantOffers was = v.getOffers();
            look(player, v);
            MerchantOffers now = v.getOffers();
            if (now != was) {
                picked[k]++;
                if (k == 0) for (MerchantOffer o : now) for (ItemStack s : new ItemStack[] { o.getBaseCostA(), o.getCostB(), o.getResult() }) modIds(s, modThings);
            }
            String after = describe(now);
            if (k == 0 && !after.equals(v.getPersistentData().getString(OFFERS))) different++;
            v.getPersistentData().putString(OFFERS, after); // the next check compares with this
        }
        StringBuilder b = new StringBuilder("repick " + phase + ": " + all.size() + " villagers");
        for (int k = 0; k < KINDS.length; k++) b.append("; ").append(KINDS[k]).append(' ').append(seen[k]).append(" picked again ").append(picked[k]);
        b.append(before ? " (the unseen not looked at)" : "; unseen offers now different " + different);
        b.append("; things of mods in the unseen villagers' new offers: ").append(modThings.isEmpty() ? "none" : modThings.toString());
        return b.toString();
    }

    /** What a player does to see a villager's trades: a right-click the real way (Forge's event, then the villager's own answer), then closing the screen. */
    private static void look(ServerPlayer player, Villager v) {
        player.interactOn(v, InteractionHand.MAIN_HAND);
        player.closeContainer();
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
