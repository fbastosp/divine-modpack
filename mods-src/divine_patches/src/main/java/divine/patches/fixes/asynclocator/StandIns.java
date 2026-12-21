package divine.patches.fixes.asynclocator;

import divine.patches.DivinePatches;
import divine.patches.fixes.asynclocator.mixin.MerchantMenuAccessor;
import divine.patches.fixes.minecraft.MapPictures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import javax.annotation.Nullable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Async Locator's stand-in maps never stay stuck (asynclocator_stand_ins; docs/systems/patches.md). Async Locator 1.3.0
 * answers a map at once with a stand-in (a filled map called "Working...", marked asynclocator.locating, that no slot
 * lets a player take), runs the search on its own thread, and when the search ends makes that very item object the real
 * map. Anything that separates the object from its search leaves the stand-in stuck for good: the server stopping mid
 * search (the stand-in is saved as it is; tested 2026-12-20), a hopper or a broken chest moving it (the item is copied:
 * its issue #8), /loot (copied: #10), the chest's chunk unloaded and loaded again, a villager unloaded mid search, a
 * chest minecart (no block entity where the answer is written back), or a search that throws (the error is lost).
 * <p>
 * Here the stand-in carries its search: when Async Locator makes one (its hooks, mixin/), the search's place, structure
 * tag, reach, zoom, mark and the name a loot table gives it are written into Async Locator's own mark, which Async
 * Locator removes with the rest when it fills the map. When the game meets a stand-in whose search isn't running (a
 * player opens a container or a trade holding one, or carries one), the search runs again through Async Locator's own
 * search (on its thread), and the answer fills that very item; an item copied while its search ran gets the answer the
 * original got (SearchBook). "Nothing found" gives what the game gives without Async Locator: the loot's empty map, or
 * no trade. Stand-ins made before this fix existed carry no search and are left as they are.
 * Threads: the server thread (Async Locator's hooks run there; its answers come back there; the events).
 */
public final class StandIns {
    /** Async Locator's mark on a stand-in; its value (a byte in Async Locator) becomes the search's record. */
    static final String MARK = "asynclocator.locating";

    private static final String ID = "divine_search", DIMENSION = "dimension", STRUCTURES = "structures", X = "x", Y = "y", Z = "z",
            RADIUS = "radius", SKIP_KNOWN = "skip_known", ZOOM = "zoom", DECORATION = "decoration", NAME = "name", TRADE = "trade";
    /** The game's own reach and zoom for a cartographer's map (VillagerTrades.TreasureMapForEmeralds), which Async Locator keeps. */
    private static final int TRADE_RADIUS = 100;
    private static final byte TRADE_ZOOM = 2;

    private static final SearchBook<BlockPos> BOOK = new SearchBook<>(512);
    private static volatile boolean loggedStamp, loggedUnstamped, loggedAgain, loggedCopy;
    private static volatile Method locate, thenOnServerThread;
    private static volatile boolean unreachable;
    /** Set while a hand-over held back for its map's picture runs (pictureFirst). The server thread. */
    private static boolean handingOver;
    /** Async Locator's hand-over methods found so far, by their class (two at most). */
    private static final java.util.Map<String, Method> HAND_OVERS = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile boolean handOverUnreachable;

    private StandIns() { }

    /** A stand-in's search, as written into its mark. */
    record Search(String id, ResourceKey<Level> dimension, TagKey<Structure> structures, BlockPos from, int radius, boolean skipKnown,
                  byte zoom, MapDecoration.Type decoration, @Nullable String name, boolean trade) { }

    /** Where a stand-in was met: what "nothing found" puts in its place, and what the place is told when it changes. */
    interface Place {
        void filled(ItemStack standIn);

        void nothingFound(ItemStack standIn);
    }

    public static boolean on() {
        return DivinePatches.on(AsyncLocatorFixes.STAND_INS);
    }

    /** A filled map with Async Locator's mark: a stand-in still waiting for its search. */
    public static boolean isStandIn(ItemStack stack) {
        return stack.is(Items.FILLED_MAP) && stack.hasTag() && stack.getTag().contains(MARK);
    }

    // ------------------------------------------------------------------ made and answered by Async Locator

    /** Async Locator made a chest map's stand-in and started its search (ExplorationMapFunctionLogic.updateMapAsync). */
    public static void madeForChest(@Nullable ItemStack standIn, ServerLevel level, BlockPos from, int zoom, int radius, boolean skipKnown,
                                    MapDecoration.Type decoration, TagKey<Structure> structures) {
        if (standIn == null || !on() || !isStandIn(standIn)) return;
        stamp(standIn, new Search(UUID.randomUUID().toString(), level.dimension(), structures, from, radius, skipKnown, (byte) zoom, decoration, null, false));
    }

    /** Async Locator made a cartographer's trade with a stand-in and started its search (MerchantLogic.updateMapAsync, the tag kind). */
    public static void madeForTrade(@Nullable MerchantOffer offer, Entity trader, String displayName, MapDecoration.Type decoration, TagKey<Structure> structures) {
        if (offer == null || !on() || !isStandIn(offer.getResult())) return;
        String name = Component.Serializer.toJson(Component.translatable(displayName));
        stamp(offer.getResult(), new Search(UUID.randomUUID().toString(), trader.level().dimension(), structures, trader.blockPosition(),
                TRADE_RADIUS, true, TRADE_ZOOM, decoration, name, true));
    }

    /**
     * Async Locator's own search for a stand-in ended (its handleLocationFound): the answer is kept for copies. Whether
     * Async Locator may now give it: not off the server thread. Async Locator hands the answer to the server thread, but a
     * stopping server runs what it is handed at once, on the thread that hands it (MinecraftServer.scheduleExecutables):
     * the map would be made, and its chest changed, on Async Locator's thread while the server thread saves that chunk
     * (seen 2026-12-21 with the fixes off: the chest's map saved half made, a map number but still a stand-in). Then the
     * answer is left: the stand-in is saved as it is, whole, and searched again when met after the restart. Nor is it
     * written in the book: it may come after the server stopped, when the book was emptied (C-08).
     */
    public static boolean answered(ItemStack standIn, @Nullable BlockPos found, MinecraftServer server) {
        if (!server.isSameThread() && on()) {
            DivinePatches.LOG.info("divine_patches: an answer of Async Locator's came back while the server stops; its map is left as it is, searched again after the restart (asynclocator_stand_ins)");
            return false;
        }
        Search s = read(standIn);
        if (s != null) BOOK.finish(s.id(), found);
        return true;
    }

    /**
     * Async Locator is about to hand a found map over (the stand-in becomes the map): true when the hand-over is held
     * back until the map's picture is worked out, off the server thread (minecraft_map_picture_off_thread, MapPictures),
     * and run then; the caller ends this call. So the map still arrives finished, as the game's own does, and the
     * picture's seconds are spent off the server thread while the stand-in still says "Working...". False: hand over
     * now (the picture is there, or pictures aren't worked out off the server thread). The server thread.
     *
     * @param handOverClass     Async Locator's class whose handleLocationFound is being called
     * @param handOverArguments that call's own arguments, to make it again once the picture is there
     */
    public static boolean pictureFirst(ServerLevel level, @Nullable BlockPos found, int zoom, String handOverClass, Object... handOverArguments) {
        if (handingOver || found == null || MapPictures.ready(level, found.getX(), found.getZ(), zoom)) return false;
        Method handOver = handOver(handOverClass, handOverArguments.length);
        if (handOver == null) return false; // can't be called again later: handed over now, its picture a moment after
        MapPictures.prepare(level, found.getX(), found.getZ(), zoom, () -> {
            handingOver = true; // the hand-over comes through here again: this time it goes ahead, picture or not
            try {
                handOver.invoke(null, handOverArguments);
            } catch (InvocationTargetException failed) {
                DivinePatches.LOG.error("divine_patches: Async Locator's hand-over of a found map failed once its picture was there (asynclocator_stand_ins)", failed.getCause());
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failed) {
                DivinePatches.LOG.error("divine_patches: Async Locator's hand-over of a found map could not be called again; its stand-in is searched again when next met (asynclocator_stand_ins)", failed);
            } finally {
                handingOver = false;
            }
        });
        return true;
    }

    /**
     * Async Locator's own method that hands a found map over (handleLocationFound of the class named, 1.3.0), to call it
     * again later; null when it can't be reached (said once): the hand-over then isn't held back (C-28).
     */
    @Nullable
    private static Method handOver(String className, int parameters) {
        Method known = HAND_OVERS.get(className);
        if (known != null) return known;
        if (handOverUnreachable) return null;
        try {
            for (Method m : Class.forName(className).getMethods()) {
                if (m.getName().equals("handleLocationFound") && m.getParameterCount() == parameters && java.lang.reflect.Modifier.isStatic(m.getModifiers())) {
                    HAND_OVERS.put(className, m);
                    return m;
                }
            }
            throw new NoSuchMethodException(className + ".handleLocationFound with " + parameters + " parameters");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            handOverUnreachable = true;
            DivinePatches.LOG.warn("divine_patches: Async Locator's hand-over of a found map can't be reached (written for Async Locator 1.3.0); its maps are handed over at once, their picture a moment after (asynclocator_stand_ins)", ex);
            return null;
        }
    }

    /** A loot table names a stand-in (set_name after exploration_map): the name goes into its search, for a search made again. */
    public static void named(ItemStack standIn, Component name) {
        if (!on()) return;
        Tag mark = standIn.getTag() == null ? null : standIn.getTag().get(MARK);
        if (mark instanceof CompoundTag record && record.contains(ID)) record.putString(NAME, Component.Serializer.toJson(name));
    }

    /** A search on Async Locator's thread failed: said, with its error; it then answers "nothing found", as the game does when a search finds nothing. */
    public static void searchFailed(Object structures, BlockPos from, Throwable error) {
        DivinePatches.LOG.error("divine_patches: Async Locator's search for {} around {} {} {} failed; it answers \"nothing found\" (asynclocator_stand_ins)",
                structures, from.getX(), from.getY(), from.getZ(), error);
    }

    /** A search on Async Locator's thread stopped with the server: its stand-in stays as it is and is searched again after the restart. */
    public static void searchStopped(Object structures) {
        DivinePatches.LOG.info("divine_patches: Async Locator's search for {} stopped with the server; its map is searched again when next met (asynclocator_stand_ins)", structures);
    }

    // ------------------------------------------------------------------ met in the game

    /** A player opened a menu: the stand-ins in its slots (the container's and the player's own), and in a trader's offers. */
    public static void metMenu(ServerPlayer player, AbstractContainerMenu menu) {
        if (!on() || !player.server.isRunning()) return;
        if (menu instanceof MerchantMenu trading) {
            Merchant trader = ((MerchantMenuAccessor) trading).divine$trader();
            for (MerchantOffer offer : List.copyOf(trader.getOffers())) {
                if (isStandIn(offer.getResult())) meet(player.server, offer.getResult(), new TradePlace(trader, offer));
            }
        }
        for (Slot slot : menu.slots) {
            if (slot instanceof MerchantResultSlot) continue; // a copy of the chosen offer's item, met through the offer above
            ItemStack stack = slot.getItem();
            if (isStandIn(stack)) meet(player.server, stack, new SlotPlace(slot));
        }
    }

    /** What a player carries (every second): a stand-in picked up from the ground, or handed over by /loot. */
    public static void metInventory(ServerPlayer player) {
        if (!on() || !player.server.isRunning()) return;
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (isStandIn(stack)) meet(player.server, stack, new InventoryPlace(inventory, i));
        }
    }

    /** The server stopped: nothing of its searches is kept (C-08). */
    public static void forget() {
        BOOK.forget();
    }

    /** A stand-in met: its answer if its search has one, nothing while its search runs, otherwise its search again. */
    private static void meet(MinecraftServer server, ItemStack standIn, Place place) {
        Search s = read(standIn);
        if (s == null) {
            if (!loggedUnstamped) {
                loggedUnstamped = true;
                DivinePatches.LOG.info("divine_patches: a stand-in map made before its search was recorded (Async Locator's \"Working...\" map) is left as it is (asynclocator_stand_ins)");
            }
            return;
        }
        switch (BOOK.state(s.id())) {
            case ANSWERED -> {
                if (!loggedCopy) {
                    loggedCopy = true;
                    DivinePatches.LOG.info("divine_patches: a stand-in map copied while it searched (a hopper, a broken chest, /loot) gets the answer its search gave (asynclocator_stand_ins)");
                }
                apply(server, standIn, s, BOOK.answer(s.id()), place);
            }
            case RUNNING -> { }
            case UNKNOWN -> {
                if (!BOOK.begin(s.id())) return;
                if (!loggedAgain) {
                    loggedAgain = true;
                    DivinePatches.LOG.info("divine_patches: a stand-in map met with no search running (made before a restart, or moved while it searched) is searched again (asynclocator_stand_ins)");
                }
                search(server, s, found -> {
                    BOOK.finish(s.id(), found);
                    apply(server, standIn, s, found, place);
                });
            }
        }
    }

    /** The answer given to the stand-in: the map it was waiting for, made into that very item; or what the game gives when nothing is found. */
    private static void apply(MinecraftServer server, ItemStack standIn, Search s, @Nullable BlockPos found, Place place) {
        if (standIn.isEmpty() || !isStandIn(standIn)) return; // moved away (a copy is met on its own) or filled already
        ServerLevel level = server.getLevel(s.dimension());
        if (found == null || level == null) {
            place.nothingFound(standIn);
            return;
        }
        // the map's picture first (worked out off the server thread, MapPictures; at once when pictures aren't): the map arrives finished
        MapPictures.prepare(level, found.getX(), found.getZ(), s.zoom(), () -> {
            if (standIn.isEmpty() || !isStandIn(standIn)) return; // moved away or filled while its picture was worked out
            // as the game makes the map (ExplorationMapFunction, VillagerTrades.TreasureMapForEmeralds), then that map's data put into the stand-in
            ItemStack made = MapItem.create(level, found.getX(), found.getZ(), s.zoom(), true, true);
            MapItem.renderBiomePreviewMap(level, made);
            MapItemSavedData.addTargetDecoration(made, found, "+", s.decoration());
            if (s.name() != null) {
                Component name = Component.Serializer.fromJson(s.name());
                if (name != null) made.setHoverName(name);
            }
            standIn.setTag(made.getTag()); // Async Locator's mark and the search go with the old data
            place.filled(standIn);
        });
    }

    /** The search again, on Async Locator's thread; if Async Locator can't be reached, the game's own search on this thread (C-28). */
    private static void search(MinecraftServer server, Search s, Consumer<BlockPos> then) {
        ServerLevel level = server.getLevel(s.dimension());
        if (level == null) {
            then.accept(null);
            return;
        }
        if (startAsync(level, s, then)) return;
        then.accept(level.findNearestMapStructure(s.structures(), s.from(), s.radius(), s.skipKnown()));
    }

    /** Async Locator's search (AsyncLocator.locate(...).thenOnServerThread(then), 1.3.0), through reflection; false if it can't be reached. */
    private static boolean startAsync(ServerLevel level, Search s, Consumer<BlockPos> then) {
        if (unreachable) return false;
        try {
            if (locate == null) {
                Method m = Class.forName("brightspark.asynclocator.AsyncLocator").getMethod("locate", ServerLevel.class, TagKey.class, BlockPos.class, int.class, boolean.class);
                thenOnServerThread = m.getReturnType().getMethod("thenOnServerThread", Consumer.class);
                locate = m;
            }
            Object task = locate.invoke(null, level, s.structures(), s.from(), s.radius(), s.skipKnown());
            thenOnServerThread.invoke(task, then);
            return true;
        } catch (InvocationTargetException ex) {
            DivinePatches.LOG.warn("divine_patches: Async Locator refused a search for {}; it runs on the server thread, as the game's own (asynclocator_stand_ins)",
                    s.structures().location(), ex.getCause());
            return false;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            unreachable = true;
            DivinePatches.LOG.warn("divine_patches: Async Locator's search can't be reached (written for Async Locator 1.3.0); stand-ins met are searched on the server thread, as the game searches (asynclocator_stand_ins)", ex);
            return false;
        }
    }

    // ------------------------------------------------------------------ the record in the mark

    private static void stamp(ItemStack standIn, Search s) {
        CompoundTag record = new CompoundTag();
        record.putString(ID, s.id());
        record.putString(DIMENSION, s.dimension().location().toString());
        record.putString(STRUCTURES, s.structures().location().toString());
        record.putInt(X, s.from().getX());
        record.putInt(Y, s.from().getY());
        record.putInt(Z, s.from().getZ());
        record.putInt(RADIUS, s.radius());
        record.putBoolean(SKIP_KNOWN, s.skipKnown());
        record.putByte(ZOOM, s.zoom());
        record.putString(DECORATION, s.decoration().name());
        if (s.name() != null) record.putString(NAME, s.name());
        record.putBoolean(TRADE, s.trade());
        standIn.getOrCreateTag().put(MARK, record);
        BOOK.started(s.id());
        if (!loggedStamp) {
            loggedStamp = true;
            DivinePatches.LOG.info("divine_patches: Async Locator's stand-in maps carry their search, so one left waiting is searched again (asynclocator_stand_ins)");
        }
    }

    /** The search written in a stand-in's mark; null when it carries none (made before this fix) or can't be read. */
    @Nullable
    static Search read(ItemStack standIn) {
        Tag mark = standIn.getTag() == null ? null : standIn.getTag().get(MARK);
        if (!(mark instanceof CompoundTag r) || !r.contains(ID)) return null;
        ResourceLocation dim = ResourceLocation.tryParse(r.getString(DIMENSION)), tag = ResourceLocation.tryParse(r.getString(STRUCTURES));
        if (dim == null || tag == null) return null;
        MapDecoration.Type decoration;
        try {
            decoration = MapDecoration.Type.valueOf(r.getString(DECORATION));
        } catch (IllegalArgumentException ex) {
            decoration = MapDecoration.Type.RED_X; // a mark this game doesn't know: the treasure map's own
        }
        return new Search(r.getString(ID), ResourceKey.create(Registries.DIMENSION, dim), TagKey.create(Registries.STRUCTURE, tag),
                new BlockPos(r.getInt(X), r.getInt(Y), r.getInt(Z)), r.getInt(RADIUS), r.getBoolean(SKIP_KNOWN), r.getByte(ZOOM), decoration,
                r.contains(NAME) ? r.getString(NAME) : null, r.getBoolean(TRADE));
    }

    // ------------------------------------------------------------------ places

    /** A slot of an open menu (a chest, a barrel, a hopper, a minecart, the player's own inventory). */
    private record SlotPlace(Slot slot) implements Place {
        @Override
        public void filled(ItemStack standIn) {
            if (slot.getItem() == standIn) slot.setChanged(); // saved with its container
        }

        @Override
        public void nothingFound(ItemStack standIn) {
            if (slot.getItem() == standIn) slot.set(new ItemStack(Items.MAP)); // the loot's own empty map, as the game gives it
        }
    }

    /** A slot of a player's inventory. */
    private record InventoryPlace(Inventory inventory, int index) implements Place {
        @Override
        public void filled(ItemStack standIn) { }

        @Override
        public void nothingFound(ItemStack standIn) {
            if (inventory.getItem(index) == standIn) inventory.setItem(index, new ItemStack(Items.MAP));
        }
    }

    /** A trader's offer: "nothing found" takes the offer away (the game makes none then); a player trading is sent the offers again. */
    private record TradePlace(Merchant trader, MerchantOffer offer) implements Place {
        @Override
        public void filled(ItemStack standIn) {
            resend();
        }

        @Override
        public void nothingFound(ItemStack standIn) {
            trader.getOffers().remove(offer);
            resend();
        }

        private void resend() {
            if (trader instanceof AbstractVillager v && v.getTradingPlayer() instanceof ServerPlayer p && p.containerMenu instanceof MerchantMenu) {
                p.sendMerchantOffers(p.containerMenu.containerId, v.getOffers(), v instanceof Villager villager ? villager.getVillagerData().getLevel() : 1,
                        v.getVillagerXp(), v.showProgressBar(), v.canRestock());
            }
        }
    }
}
