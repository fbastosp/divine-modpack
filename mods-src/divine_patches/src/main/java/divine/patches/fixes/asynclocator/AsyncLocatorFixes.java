package divine.patches.fixes.asynclocator;

import divine.patches.DivinePatches;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLConstructModEvent;

/**
 * Async Locator's fixes (docs/systems/patches.md, docs/mods/async-locator.md): everything divine_patches knows about
 * Async Locator is in this folder. Its hooks are in mixin/ (config divine/patches/fixes/asynclocator/mixins.json): the
 * ones into Async Locator's own code do nothing when it isn't installed (@Pseudo); the one into the game's loot code
 * does nothing then either (present()). Its settings, which need no code (no map trade for what can't be found, as in
 * vanilla; eyes of ender searched as the game does), are the pack's (docs/modlist.md). Checked against Async Locator
 * 1.3.0 (1.20-1.3.0, Forge).
 */
@Mod.EventBusSubscriber(modid = DivinePatches.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AsyncLocatorFixes {
    /** Async Locator's loot hook drops the name a loot table gives any item that isn't its stand-in map (its issue #12). */
    public static final String LOOT_NAMES = "asynclocator_loot_names";
    /** Async Locator's stand-in maps stay "Working..." for good when separated from their search (StandIns). */
    public static final String STAND_INS = "asynclocator_stand_ins";

    private static volatile boolean loggedName;

    private AsyncLocatorFixes() { }

    /** Whether Async Locator is installed. */
    public static boolean present() {
        return Present.YES;
    }

    @SubscribeEvent
    public static void declare(FMLConstructModEvent e) {
        DivinePatches.add(LOOT_NAMES, "Async Locator 1.3.0 (its issue #12): the loot function set_name names only its own stand-in maps, so every "
                + "loot table that names an item, from any mod or datapack, hands it out unnamed. The name is now put on every item but the stand-in "
                + "(Async Locator names that one when its search ends).");
        DivinePatches.add(STAND_INS, "Async Locator 1.3.0: a map it answers at once with a 'Working...' stand-in stays a stand-in for good when the "
                + "item is separated from its search (the server stopped mid search, a hopper or a broken chest moved it, /loot, a villager unloaded); "
                + "it can't be taken and nothing fills it. A stand-in now carries its search, and one met with no search running (a container or a "
                + "trade opened, or carried by a player) is searched again and filled; a search that fails is logged and answers 'nothing found'.");
        if (present()) MinecraftForge.EVENT_BUS.register(Events.class); // only with Async Locator installed (C-27)
    }

    /**
     * A loot table's set_name: Async Locator's hook took the call; whatever it left unnamed is named here, and a stand-in's
     * name goes into its search. The server thread (loot is rolled there).
     */
    public static void named(ItemStack stack, Component name) {
        if (!present() || name == null || stack.isEmpty()) return;
        if (StandIns.isStandIn(stack)) {
            StandIns.named(stack, name);
            return;
        }
        if (!DivinePatches.on(LOOT_NAMES)) return;
        if (stack.hasCustomHoverName() && name.equals(stack.getHoverName())) return; // named already (Async Locator's chest maps switched off)
        stack.setHoverName(name);
        if (!loggedName) {
            loggedName = true;
            DivinePatches.LOG.info("divine_patches: a loot table's name put back on an item Async Locator left unnamed (asynclocator_loot_names)");
        }
    }

    /** The game's events, listened to only when Async Locator is installed. The server thread. */
    public static final class Events {
        private Events() { }

        /** A player opens a container, a trade or their own inventory: the stand-ins there are met. */
        @SubscribeEvent
        public static void opened(PlayerContainerEvent.Open e) {
            if (e.getEntity() instanceof ServerPlayer player) StandIns.metMenu(player, e.getContainer());
        }

        /** Every second, what each player carries. */
        @SubscribeEvent
        public static void tick(TickEvent.PlayerTickEvent e) {
            if (e.phase == TickEvent.Phase.END && e.player instanceof ServerPlayer player && player.tickCount % 20 == 0) StandIns.metInventory(player);
        }

        @SubscribeEvent
        public static void stopped(ServerStoppedEvent e) {
            StandIns.forget();
        }
    }

    /** Whether Async Locator is installed, asked once (the mod list is fixed once the game loads). */
    private static final class Present {
        static final boolean YES = ModList.get().isLoaded("asynclocator");
    }
}
