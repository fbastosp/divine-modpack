package divine.unlocks;

import divine.stage.Content;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Villagers whose trades no player has seen pick them again after a stage opens (D-038, the owner's choice of
 * 2026-12-06; it replaces D-037). Step 4 keeps locked trades out of what a villager picks from (Trades), but a
 * villager picks its trades within minutes of getting its job even if nobody looks at it: the game asks for its offers
 * whenever it saves the villager (every autosave, or when its chunk unloads) and when the villager restocks at its job
 * block. A villager that got its job before a stage opened would then never offer what the stage opens. So:
 * <ul>
 * <li>When a villager picks trades (the game's own updateTrades: its first offers, or a new level), it remembers the
 * stages open then, saved with it.</li>
 * <li>When a player opens its trading screen, it remembers that its trades have been seen (for the job it has: a
 * villager that takes another job picks new trades, which nobody has seen).</li>
 * <li>When a player is about to open the trading screen of a villager whose trades no player has seen, picked while
 * other stages were open, it drops them and the game picks again from the lists of now, as for a new villager: the
 * player sees only the new pick. A villager whose trades a player has seen keeps them, traded with or not, so no
 * player ever sees a villager's trades change.</li>
 * </ul>
 * Decided at that moment, so villagers in unloaded chunks follow too, with no sweep of the world: a lookup per
 * right-click on a villager, and nothing at all while no stage changes.
 */
public final class Villagers {
    private Villagers() { }

    /** Implemented on every villager and trader (mixin): its offers, or null before it has picked any. */
    public interface Offers {
        MerchantOffers divine$offers();

        void divine$setOffers(MerchantOffers offers);
    }

    /** Where a villager keeps the stages that were open when it picked its trades. */
    static final String PICKED_UNDER = "divine_unlocks:trades_picked_under";
    /** Where a villager keeps the job whose trades a player has seen (its trading screen opened). */
    static final String SEEN = "divine_unlocks:trades_seen";
    private static final AtomicInteger REPICKED = new AtomicInteger();

    /** A villager has just picked trades: it remembers the stages open now. */
    public static void picked(Villager villager) {
        if (villager.level().isClientSide) return;
        villager.getPersistentData().putString(PICKED_UNDER, Content.openSignature());
    }

    /** A merchant starts trading with someone (or stops: null): a villager's trading screen opens, its trades are seen. */
    public static void tradingWith(AbstractVillager merchant, Player player) {
        if (player == null || merchant.level().isClientSide || !(merchant instanceof Villager villager)) return;
        villager.getPersistentData().putString(SEEN, job(villager));
    }

    private static String job(Villager villager) {
        return String.valueOf(ForgeRegistries.VILLAGER_PROFESSIONS.getKey(villager.getVillagerData().getProfession()));
    }

    /** A player is about to open this villager's trading screen (Forge asks before the villager answers the click). */
    static void beforeTrading(Villager villager) {
        if (villager.level().isClientSide || !Content.hasRules() || villager.isTrading()) return;
        VillagerProfession profession = villager.getVillagerData().getProfession();
        if (profession == VillagerProfession.NONE || profession == VillagerProfession.NITWIT) return;
        // a player has seen these trades: they stay, traded with or not
        if (job(villager).equals(villager.getPersistentData().getString(SEEN))) return;
        // traded with some other way than its screen: its trades are its own (vanilla's rule)
        if (villager.getVillagerXp() > 0 || villager.getVillagerData().getLevel() > 1) return;
        Offers holder = (Offers) villager;
        if (holder.divine$offers() == null) return; // it hasn't picked yet: it will, from the lists of now
        // no record (a villager from before this rule existed) counts as picked with no stage open
        if (Content.openSignature().equals(villager.getPersistentData().getString(PICKED_UNDER))) return;
        holder.divine$setOffers(null); // the game picks again the moment it next asks for them, right after this
        REPICKED.incrementAndGet();
    }

    /** For /divine trades. */
    static String summary() {
        return REPICKED.get() + " villager(s) whose trades no player had seen picked again since the server started (D-038)";
    }
}
