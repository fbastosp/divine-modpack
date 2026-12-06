package divine.core;

import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.trading.MerchantOffers;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Villagers nobody has traded with pick their trades again after a stage opens (D-037, the owner's choice of
 * 2026-12-06). Step 4 keeps locked trades out of what a villager picks from (Trades); a villager that picked while a
 * stage was closed would otherwise never offer what that stage opens. So:
 * <ul>
 * <li>When a villager picks trades (the game's own updateTrades: its first offers, or a new level), it remembers the
 * stages open then, saved with it.</li>
 * <li>When a player is about to open its trading screen, a villager nobody has traded with (no trading experience,
 * novice: the same villagers vanilla lets lose their job when their job block goes, which is how players re-roll a
 * librarian) whose trades were picked under other stages drops them, and the game picks again, from the lists of now,
 * as it does for a new villager. A villager someone has traded with keeps its trades, as in vanilla.</li>
 * </ul>
 * Decided at the moment its offers are about to be seen, so villagers in unloaded chunks follow too, with no sweep of
 * the world: a lookup per right-click on a villager, and nothing at all while no stage changes.
 */
public final class Villagers {
    private Villagers() { }

    /** Implemented on every villager and trader (mixin): its offers, or null before it has picked any. */
    public interface Offers {
        MerchantOffers divine$offers();

        void divine$setOffers(MerchantOffers offers);
    }

    /** Where a villager keeps the stages that were open when it picked its trades. */
    static final String PICKED_UNDER = "divine_core:trades_picked_under";
    private static final AtomicInteger REPICKED = new AtomicInteger();

    /** A villager has just picked trades: it remembers the stages open now. */
    public static void picked(Villager villager) {
        if (villager.level().isClientSide) return;
        villager.getPersistentData().putString(PICKED_UNDER, Content.openSignature());
    }

    /** A player is about to open this villager's trading screen. */
    static void beforeTrading(Villager villager) {
        if (villager.level().isClientSide || !Content.hasRules()) return;
        // someone has traded with it, or is trading with it now: its trades are its own (vanilla's rule)
        if (villager.getVillagerXp() > 0 || villager.getVillagerData().getLevel() > 1 || villager.isTrading()) return;
        VillagerProfession profession = villager.getVillagerData().getProfession();
        if (profession == VillagerProfession.NONE || profession == VillagerProfession.NITWIT) return;
        Offers holder = (Offers) villager;
        if (holder.divine$offers() == null) return; // it hasn't picked yet: it will, from the lists of now
        // no record (a villager from before this rule existed) counts as picked with no stage open
        if (Content.openSignature().equals(villager.getPersistentData().getString(PICKED_UNDER))) return;
        holder.divine$setOffers(null); // the game picks again the moment it next asks for them, right after this
        REPICKED.incrementAndGet();
    }

    /** For /divine trades. */
    static String summary() {
        return REPICKED.get() + " villager(s) nobody had traded with picked again since the server started (D-037)";
    }
}
