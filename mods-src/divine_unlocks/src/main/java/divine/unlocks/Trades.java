package divine.unlocks;

import divine.stage.Content;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Trades that don't exist yet (step 4, D-036). For each profession and level the game keeps a list of possible trades
 * (VillagerTrades.TRADES; Forge builds it at every server start from vanilla's and what mods add through its event,
 * and some mods put theirs in directly), and at each level a villager picks two from it; the wandering trader has
 * two lists. Each possible trade is judged once, and each list is replaced by the trades that exist, so a villager
 * never picks a locked one; the full lists are kept aside and come back when the stages open.
 * <p>
 * A possible trade is a piece of code with no label. It is judged by reading what it holds (vanilla's kinds keep
 * their items in fields; mods' too, mostly: Holds), and only where that tells nothing by asking it for an offer, a
 * few times, with a stand-in villager. A trade whose code makes maps is never asked (making a map searches the
 * world for a structure); it is judged by the structures it holds. The librarian's enchanted book is not judged:
 * what it picks from is the list of enchantments, which is filtered where the pick is made (Enchants).
 * <p>
 * Villagers whose trades a player has seen keep them (the owner's answer, 2026-12-02); newly possible trades are
 * picked up when a villager next gains a level, and by new villagers, as in vanilla. Villagers whose trades no player
 * has seen pick again after a stage opens (D-038, Villagers). Merchants of mods that keep their own lists
 * (Goblin Traders, Ice and Fire's myrmex, Rediscovered's pigmen) aren't reached here: the net at the trading screen
 * covers them (Nets.offers).
 */
final class Trades {
    private Trades() { }

    private static MinecraftServer capturedFor;
    private static final Map<VillagerProfession, Int2ObjectMap<VillagerTrades.ItemListing[]>> FULL = new IdentityHashMap<>();
    private static VillagerTrades.ItemListing[] fullGeneric, fullRare;
    private static final Map<VillagerTrades.ItemListing, Holds.Need> NEEDS = new IdentityHashMap<>();
    private static int needsEpoch = -1;
    private static int byReading, byAsking, mapsNotAsked, unjudged, listings, out;
    private static final Map<String, Integer> outByOwner = new TreeMap<>();
    private static final List<String> unjudgedKinds = new ArrayList<>();
    private static long lastMs;
    private static String lastWhy = "never";

    /** Vanilla picks one rare trade for the wandering trader from a list it assumes isn't empty: an empty list holds this. */
    private static final VillagerTrades.ItemListing NOTHING = (trader, random) -> null;

    static synchronized void forget() { capturedFor = null; FULL.clear(); fullGeneric = fullRare = null; NEEDS.clear(); needsEpoch = -1; }

    /** Brings the possible trades in step with the stages open now. Server thread, after Forge has built the lists. */
    static synchronized void apply(MinecraftServer server, String why) {
        long t0 = System.nanoTime();
        askNanos = 0;
        try { applyLists(server); } finally { dropStandIns(); }
        lastMs = (System.nanoTime() - t0) / 1_000_000;
        lastWhy = why;
        DivineUnlocks.LOG.info("divine_unlocks: trades: {} of {} possible trades left out{}; judged by reading {}, by asking {}, maps not asked {}, not judged {}; {} ms, {} ms of it asking ({})",
                out, listings, outByOwner.isEmpty() ? "" : " " + outByOwner, byReading, byAsking, mapsNotAsked, unjudged, lastMs, askNanos / 1_000_000, why);
    }

    private static void applyLists(MinecraftServer server) {
        if (capturedFor != server) capture(server);
        if (needsEpoch != Content.epoch()) {
            NEEDS.clear(); needsEpoch = Content.epoch();
            byReading = byAsking = mapsNotAsked = unjudged = 0; unjudgedKinds.clear();
        }
        boolean rules = Content.hasRules();
        int all = 0, left = 0;
        outByOwner.clear();
        for (Map.Entry<VillagerProfession, Int2ObjectMap<VillagerTrades.ItemListing[]>> e : FULL.entrySet()) {
            Int2ObjectMap<VillagerTrades.ItemListing[]> live = VillagerTrades.TRADES.get(e.getKey());
            if (live == null) continue;
            for (Int2ObjectMap.Entry<VillagerTrades.ItemListing[]> lv : e.getValue().int2ObjectEntrySet()) {
                VillagerTrades.ItemListing[] full = lv.getValue();
                VillagerTrades.ItemListing[] now = rules ? filter(server, full, e.getKey(), lv.getIntKey()) : full;
                all += full.length;
                left += full.length - now.length;
                if (now.length != full.length) outByOwner.merge(String.valueOf(ForgeRegistries.VILLAGER_PROFESSIONS.getKey(e.getKey())), full.length - now.length, Integer::sum);
                if (live.get(lv.getIntKey()) != now) live.put(lv.getIntKey(), now);
            }
        }
        if (fullGeneric != null && fullRare != null) {
            VillagerTrades.ItemListing[] g = rules ? filter(server, fullGeneric, null, 1) : fullGeneric;
            VillagerTrades.ItemListing[] r = rules ? filter(server, fullRare, null, 2) : fullRare;
            all += fullGeneric.length + fullRare.length;
            int gone = fullGeneric.length - g.length + fullRare.length - r.length;
            left += gone;
            if (gone > 0) outByOwner.merge("wandering_trader", gone, Integer::sum);
            if (r.length == 0 && fullRare.length > 0) r = new VillagerTrades.ItemListing[] { NOTHING };
            VillagerTrades.WANDERING_TRADER_TRADES.put(1, g);
            VillagerTrades.WANDERING_TRADER_TRADES.put(2, r);
        }
        listings = all;
        out = left;
    }

    /** The lists as Forge left them at this server's start (the full ones, kept aside). */
    private static void capture(MinecraftServer server) {
        FULL.clear();
        for (Map.Entry<VillagerProfession, Int2ObjectMap<VillagerTrades.ItemListing[]>> e : VillagerTrades.TRADES.entrySet()) {
            Int2ObjectMap<VillagerTrades.ItemListing[]> copy = new Int2ObjectOpenHashMap<>();
            for (Int2ObjectMap.Entry<VillagerTrades.ItemListing[]> lv : e.getValue().int2ObjectEntrySet()) copy.put(lv.getIntKey(), lv.getValue());
            FULL.put(e.getKey(), copy);
        }
        fullGeneric = VillagerTrades.WANDERING_TRADER_TRADES.get(1);
        fullRare = VillagerTrades.WANDERING_TRADER_TRADES.get(2);
        capturedFor = server;
    }

    private static VillagerTrades.ItemListing[] filter(MinecraftServer server, VillagerTrades.ItemListing[] full, VillagerProfession prof, int level) {
        List<VillagerTrades.ItemListing> keep = null;
        for (int i = 0; i < full.length; i++) {
            boolean open = need(full[i], server, prof, level).open();
            if (!open && keep == null) { keep = new ArrayList<>(full.length); for (int j = 0; j < i; j++) keep.add(full[j]); }
            if (open && keep != null) keep.add(full[i]);
        }
        return keep == null ? full : keep.toArray(new VillagerTrades.ItemListing[0]);
    }

    // ------------------------------------------------------------------ judging a possible trade

    private static Holds.Need need(VillagerTrades.ItemListing listing, MinecraftServer server, VillagerProfession prof, int level) {
        Holds.Need known = NEEDS.get(listing);
        if (known != null) return known;
        Holds.Need need;
        String cls = listing.getClass().getName();
        if (cls.equals("net.minecraft.world.entity.npc.VillagerTrades$EnchantBookForEmeralds")) {
            need = Holds.Need.NOTHING; // it picks from every enchantment, and that pick is filtered where it is made
            byReading++;
        } else {
            // what it holds in its fields...
            Holds.Builder b = new Holds.Builder(server.registryAccess());
            Holds.search(listing, b, null, null);
            if (b.found > 0) byReading++;
            // vanilla's map trade asks for a compass, which its code makes (it can't be asked: making a map searches the world)
            if (cls.equals("net.minecraft.world.entity.npc.VillagerTrades$TreasureMapForEmeralds")) b.item(net.minecraft.world.item.Items.COMPASS);
            // ...and what it gives when asked: catches what its code makes besides what it holds
            if (makesMaps(listing.getClass())) { if (b.found == 0) mapsNotAsked++; }
            else {
                List<Set<String>> answers = ask(listing, server, prof, level);
                if (!answers.isEmpty()) { b.choice(answers); byAsking++; }
                else if (b.found == 0) unjudged(listing);
            }
            need = b.build();
        }
        NEEDS.put(listing, need);
        return need;
    }

    /**
     * Asks a trade for an offer a few times (different random seeds) with a stand-in villager of its profession and
     * level, not in the world. Returns what each answer waits for (the trade exists when one of its answers does).
     */
    /** Stand-ins for asking, made once per working-out and reused (a villager is a heavy object to make). */
    private static Villager standInVillager;
    private static Entity standInTrader;
    private static long askNanos;

    private static List<Set<String>> ask(VillagerTrades.ItemListing listing, MinecraftServer server, VillagerProfession prof, int level) {
        long a0 = System.nanoTime();
        ServerLevel world = server.overworld();
        try {
            Entity standIn;
            if (prof == null) {
                if (standInTrader == null) standInTrader = placed(EntityType.WANDERING_TRADER.create(world), world);
                standIn = standInTrader;
            } else {
                if (standInVillager == null) standInVillager = (Villager) placed(EntityType.VILLAGER.create(world), world);
                if (standInVillager != null) standInVillager.setVillagerData(standInVillager.getVillagerData().setProfession(prof).setLevel(Math.max(1, Math.min(5, level))));
                standIn = standInVillager;
            }
            List<Set<String>> answers = new ArrayList<>();
            if (standIn == null) return answers;
            for (int i = 0; i < 4; i++) {
                MerchantOffer o = listing.getOffer(standIn, RandomSource.create(7919L * i + 17));
                if (o == null) continue;
                Set<String> st = new TreeSet<>();
                Content.stagesOf(o.getBaseCostA(), st);
                Content.stagesOf(o.getCostB(), st);
                Content.stagesOf(o.getResult(), st);
                answers.add(st);
            }
            return answers;
        } catch (RuntimeException | LinkageError ex) {
            return new ArrayList<>();
        } finally {
            askNanos += System.nanoTime() - a0;
        }
    }

    private static Entity placed(Entity e, ServerLevel world) {
        if (e != null) e.moveTo(world.getSharedSpawnPos().getX(), world.getSharedSpawnPos().getY(), world.getSharedSpawnPos().getZ());
        return e;
    }

    /** The stand-ins are never in the world; dropped after each working-out. */
    private static void dropStandIns() {
        if (standInVillager != null) standInVillager.discard();
        if (standInTrader != null) standInTrader.discard();
        standInVillager = null;
        standInTrader = null;
    }

    private static void unjudged(VillagerTrades.ItemListing listing) {
        unjudged++;
        if (unjudgedKinds.size() < 20) unjudgedKinds.add(listing.getClass().getName());
    }

    private static final Map<Class<?>, Boolean> MAKES_MAPS = new IdentityHashMap<>();

    /**
     * Whether a trade's code makes maps (it calls the game's structure search or makes a map item): read from its
     * class file; for a lambda, from the class that wrote it. When the code can't be read, it counts as making maps.
     */
    private static boolean makesMaps(Class<?> c) {
        return MAKES_MAPS.computeIfAbsent(c, k -> {
            String name = k.getName();
            int lambda = name.indexOf("$$Lambda");
            if (lambda > 0) name = name.substring(0, lambda);
            ClassLoader loader = k.getClassLoader();
            if (loader == null) return true;
            try (InputStream in = loader.getResourceAsStream(name.replace('.', '/') + ".class")) {
                if (in == null) return true;
                String bytes = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
                return bytes.contains("m_215011_") || bytes.contains("m_223037_") || bytes.contains("m_42886_") || bytes.contains("findNearestMapStructure")
                        || bytes.contains("MapItemSavedData");
            } catch (Exception ex) {
                return true;
            }
        });
    }

    static synchronized String summary() {
        return out + " of " + listings + " possible trades left out now" + (outByOwner.isEmpty() ? "" : " " + outByOwner) + "; judged by reading " + byReading + ", by asking "
                + byAsking + ", maps not asked " + mapsNotAsked + ", not judged " + unjudged + (unjudgedKinds.isEmpty() ? "" : " " + unjudgedKinds)
                + "; last worked out in " + lastMs + " ms (" + lastWhy + ")";
    }

    /**
     * Every possible trade of one profession and level (or "wandering_trader", levels 1 and 2): its kind, what it
     * waits for, and whether it is in the list now. For /divine trades PROFESSION LEVEL.
     */
    static synchronized String detail(String profession, int level) {
        VillagerTrades.ItemListing[] full = null;
        if (profession.equals("wandering_trader") || profession.equals("minecraft:wandering_trader")) full = level == 1 ? fullGeneric : fullRare;
        else for (Map.Entry<VillagerProfession, Int2ObjectMap<VillagerTrades.ItemListing[]>> e : FULL.entrySet())
            if (String.valueOf(ForgeRegistries.VILLAGER_PROFESSIONS.getKey(e.getKey())).equals(profession) || String.valueOf(ForgeRegistries.VILLAGER_PROFESSIONS.getKey(e.getKey())).equals("minecraft:" + profession))
                full = e.getValue().get(level);
        if (full == null) return "no such profession or level (known after the world loads)";
        StringBuilder b = new StringBuilder(full.length + " possible trade(s):");
        for (VillagerTrades.ItemListing l : full) {
            Holds.Need n = NEEDS.get(l);
            String kind = l.getClass().getName();
            int dot = kind.lastIndexOf('.');
            b.append(" | ").append(dot >= 0 ? kind.substring(dot + 1) : kind)
                    .append(n == null ? " (not judged)" : n.isNothing() ? " (waits for nothing)" : " (waits for " + n.describe() + (n.open() ? ", open)" : ", OUT)"));
        }
        return b.toString();
    }
}
