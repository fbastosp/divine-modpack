package divine.unlocks.client;

import divine.stage.Content;
import divine.unlocks.DivineUnlocks;
import io.netty.buffer.Unpooled;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.searchtree.SearchRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RecipesUpdatedEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The recipe viewer without a restart when a stage opens ("quiet viewer", option D of
 * docs/archive/core-recipe-viewer-options.md). Client side.
 * <p>
 * The game's recipe list on this client holds only the recipes that exist, so every mod that looks sees only those.
 * The recipes that don't exist yet arrive separately and are kept here, out of the game's list. Only while the recipe
 * viewer builds itself is everything put in place (the viewer's folder in compat/ calls the three methods below from
 * its start and stop), then taken out again; the viewer keeps the
 * locked things hidden (its plugin, in the same folder). When a stage opens, the game's list is brought up to date here and the
 * viewer shows what it was hiding: nothing is rebuilt.
 * <p>
 * The server's word and the game's own recipe list reach a client in no fixed order, so nothing here depends on it:
 * the viewer's start is held back until both are in. A server without this mod never holds anything back.
 */
public final class ViewerRecipes {
    /** since joining: has the server said how the viewer is kept up to date? */
    private static boolean known;
    private static boolean quiet;
    /** the recipes that don't exist yet, as last sent; null until they are all in */
    private static List<Recipe<?>> extras;
    /** pieces of them still on their way */
    private static byte[][] chunks;
    private static int chunksGot;
    /** every recipe (the game's list plus the extras), worked out when first needed */
    private static List<Recipe<?>> full;
    /** the game's own list while everything is in place for the viewer */
    private static List<Recipe<?>> swappedOut;
    /** the extras the viewer was last built with */
    private static List<Recipe<?>> builtWith;
    private static boolean viewerBuilt;
    private static Runnable deferredStart;
    private static int waited;
    private static boolean updating;
    private static boolean listening;
    /** what remains to do after a quiet update, one per tick */
    private static final List<Runnable> JOBS = new ArrayList<>();
    /** the stages that were open when the game's list was last brought up to date here */
    private static java.util.Set<String> lastOpen;

    private ViewerRecipes() { }

    /** Whether this client keeps its recipe viewer up to date without restarting it. */
    public static boolean quiet() { return known && quiet && extras != null; }

    /** Called once on a client. */
    public static void init() {
        if (listening) return;
        listening = true;
        // a new connection: nothing is known yet
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn e) -> reset());
        MinecraftForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> reset());
        // the game's own recipe list arrived (joining, or a datapack reload on the server): "everything" has to be worked out again
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (RecipesUpdatedEvent e) -> { if (!updating) full = null; });
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> {
            if (e.phase != TickEvent.Phase.END) return;
            if (!JOBS.isEmpty()) { // one follow-up of a quiet update per tick
                try { JOBS.remove(0).run(); }
                catch (RuntimeException ex) { DivineUnlocks.LOG.error("divine_unlocks: a follow-up of the quiet recipe update failed", ex); }
            }
            if (deferredStart == null) return;
            if (++waited > 200) { // the server never said, or never finished: start the viewer as usual rather than leave the player without it
                DivineUnlocks.LOG.warn("divine_unlocks: the server didn't finish saying how to keep the recipe viewer up to date; starting it the usual way");
                known = true;
                quiet = false;
                chunks = null;
                runDeferred();
            }
        });
    }

    private static void reset() {
        known = false;
        quiet = false;
        extras = null;
        chunks = null;
        full = null;
        swappedOut = null;
        builtWith = null;
        viewerBuilt = false;
        deferredStart = null;
        waited = 0;
        lastOpen = null;
    }

    private static boolean ready() { return known && (!quiet || (extras != null && chunks == null)); }

    // ------------------------------------------------------------------ the viewer's start and stop (its folder's hook)

    /** The viewer wants to build itself. Returns false to hold it back (it is started again later through `start`). */
    public static boolean beforeViewerStart(Runnable start) {
        if (updating) return false; // our own quiet update: the viewer stays as it is
        if (!ready() && divine.stage.client.StageLink.serverHasStages()) {
            if (deferredStart == null) waited = 0;
            deferredStart = start;
            return false;
        }
        if (quiet()) {
            RecipeManager manager = manager();
            if (manager != null) {
                swappedOut = List.copyOf(manager.getRecipes());
                manager.replaceRecipes(full());
            }
            divine.unlocks.ClientHooks.viewerBuilding(true); // the other lists the viewer reads while it builds (potion recipes)
            builtWith = extras;
        }
        lastOpen = java.util.Set.copyOf(divine.stage.Stages.clientOpen());
        return true;
    }

    public static void afterViewerStart() {
        viewerBuilt = true;
        if (swappedOut == null) return;
        RecipeManager manager = manager();
        if (manager != null) manager.replaceRecipes(swappedOut);
        swappedOut = null;
        divine.unlocks.ClientHooks.viewerBuilding(false);
    }

    /** The viewer wants to shut down. Returns false during our own quiet update. */
    public static boolean beforeViewerStop() {
        if (updating) return false;
        viewerBuilt = false;
        return true;
    }

    // ------------------------------------------------------------------ what the server says

    /** The stages and rules arrived, with the mode and how many pieces of "recipes that don't exist yet" follow (0: none sent with this message). */
    public static void onStages(boolean quietMode, int pieces) {
        init();
        boolean first = !known;
        known = true;
        quiet = quietMode;
        if (!quietMode) { extras = null; chunks = null; full = null; runDeferred(); return; }
        if (pieces > 0) { // a new set of extras is on its way (joining, or a datapack reload on the server)
            chunks = new byte[pieces][];
            chunksGot = 0;
            return;
        }
        if (first && extras == null) { extras = List.of(); full = null; } // quiet mode with nothing locked
        if (ready()) {
            if (deferredStart != null) runDeferred();
            else if (viewerBuilt) update(); // a stage opened, or the rules changed: bring the game's list up to date, quietly
        }
    }

    /** One piece of the recipes that don't exist yet. */
    public static void onPiece(int index, int total, byte[] data) {
        if (chunks == null || chunks.length != total || index < 0 || index >= total || chunks[index] != null) return;
        chunks[index] = data;
        if (++chunksGot < total) return;
        List<Recipe<?>> got = new ArrayList<>();
        try {
            for (byte[] piece : chunks) {
                FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(piece));
                int n = buf.readVarInt();
                for (int i = 0; i < n; i++) got.add(ClientboundUpdateRecipesPacket.fromNetwork(buf));
            }
            extras = List.copyOf(got);
            full = null;
            DivineUnlocks.LOG.info("divine_unlocks: quiet viewer: {} recipes that don't exist yet are kept aside for the viewer", got.size());
        } catch (RuntimeException ex) {
            DivineUnlocks.LOG.error("divine_unlocks: could not read the recipes that don't exist yet; the viewer is kept up to date the usual way", ex);
            quiet = false;
            extras = null;
        }
        chunks = null;
        if (deferredStart != null) { runDeferred(); return; }
        // a datapack reload: the viewer was rebuilt before these arrived. The same set sent twice changes nothing
        if (viewerBuilt && quiet && !sameIds(builtWith, extras)) rebuildViewer();
        else if (viewerBuilt) builtWith = extras;
    }

    private static boolean sameIds(List<Recipe<?>> a, List<Recipe<?>> b) {
        if (a == b) return true;
        if (a == null || b == null || a.size() != b.size()) return false;
        java.util.Set<ResourceLocation> ids = new java.util.HashSet<>();
        for (Recipe<?> r : a) ids.add(r.getId());
        for (Recipe<?> r : b) if (!ids.contains(r.getId())) return false;
        return true;
    }

    private static void runDeferred() {
        Runnable start = deferredStart;
        deferredStart = null;
        if (start != null) start.run();
    }

    /** Every recipe the datapacks define: the game's list (what exists) and the extras (what doesn't yet), one of each id. */
    private static List<Recipe<?>> full() {
        if (full != null) return full;
        Map<ResourceLocation, Recipe<?>> all = new LinkedHashMap<>();
        for (Recipe<?> r : current()) all.put(r.getId(), r);
        if (extras != null) for (Recipe<?> r : extras) all.putIfAbsent(r.getId(), r);
        return full = List.copyOf(all.values());
    }

    // ------------------------------------------------------------------ a stage opened

    /** Rebuilds the game's recipe list from everything for what exists now, and tells everyone but the viewer. */
    private static void update() {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        if (connection == null || mc.level == null || mc.player == null) return;
        long t0 = System.nanoTime();
        List<Recipe<?>> everything = full();
        RecipeManager manager = connection.getRecipeManager();
        int before = manager.getRecipes().size();
        List<Recipe<?>> present;
        java.util.Set<String> open = java.util.Set.copyOf(divine.stage.Stages.clientOpen());
        if (lastOpen != null && open.containsAll(lastOpen)) {
            // stages only opened: what existed still does, so only the recipes that didn't exist are judged again
            java.util.Set<ResourceLocation> have = new java.util.HashSet<>();
            present = new ArrayList<>(manager.getRecipes());
            for (Recipe<?> r : present) have.add(r.getId());
            for (Recipe<?> r : everything) if (!have.contains(r.getId()) && !divine.unlocks.Recipes.lockedRecipe(r, mc.level.registryAccess())) present.add(r);
        } else {
            present = new ArrayList<>(everything.size());
            for (Recipe<?> r : everything) if (!divine.unlocks.Recipes.lockedRecipe(r, mc.level.registryAccess())) present.add(r);
        }
        lastOpen = open;
        if (present.size() == before) return;
        long t1 = System.nanoTime();
        manager.replaceRecipes(present);
        full = everything; // unchanged by this: the game's list grew, everything stayed the same
        long listMs = (System.nanoTime() - t0) / 1_000_000;
        DivineUnlocks.LOG.info("divine_unlocks: quiet viewer: the list step: {} ms choosing, {} ms the game putting the list in place", (t1 - t0) / 1_000_000, (System.nanoTime() - t1) / 1_000_000);
        // What else the game does when a recipe list arrives, one piece per tick so that no frame carries them all:
        // the recipe book's groups, its search, and the signals other mods wait for.
        int now = present.size();
        long[] ms = new long[3];
        JOBS.clear();
        JOBS.add(() -> {
            long t = System.nanoTime();
            Minecraft m = Minecraft.getInstance();
            if (m.player == null || m.level == null) return;
            ClientRecipeBook book = m.player.getRecipeBook();
            book.setupCollections(manager.getRecipes(), m.level.registryAccess());
            book.getCollections().forEach(c -> c.updateKnownRecipes(book));
            ms[0] = (System.nanoTime() - t) / 1_000_000;
        });
        JOBS.add(() -> {
            long t = System.nanoTime();
            Minecraft m = Minecraft.getInstance();
            if (m.player == null) return;
            m.populateSearchTree(SearchRegistry.RECIPE_COLLECTIONS, m.player.getRecipeBook().getCollections());
            ms[1] = (System.nanoTime() - t) / 1_000_000;
        });
        JOBS.add(() -> {
            long t = System.nanoTime();
            Minecraft m = Minecraft.getInstance();
            if (m.level == null) return;
            signal(m, manager, true);
            ms[2] = (System.nanoTime() - t) / 1_000_000;
            DivineUnlocks.LOG.info("divine_unlocks: quiet viewer: {} recipes exist now (was {}), without restarting the viewer; over four ticks: the list {} ms, the recipe book {} ms, its search {} ms, other mods' own refresh {} ms",
                    now, before, listMs, ms[0], ms[1], ms[2]);
        });
    }

    /** The viewer was built without the latest extras (they arrived after a datapack reload's rebuild): one more rebuild, the usual way. */
    private static void rebuildViewer() {
        Minecraft mc = Minecraft.getInstance();
        RecipeManager manager = manager();
        if (manager == null || mc.level == null) return;
        DivineUnlocks.LOG.info("divine_unlocks: quiet viewer: the recipes that don't exist yet changed after the viewer was built; rebuilding it once");
        signal(mc, manager, false);
    }

    /** The signals mods wait for when recipes change (a guide book refreshing its pages). `quietly`: the viewer ignores them. */
    private static void signal(Minecraft mc, RecipeManager manager, boolean quietly) {
        List<Recipe<?>> keep = full;
        updating = quietly;
        try {
            MinecraftForge.EVENT_BUS.post(new TagsUpdatedEvent(mc.level.registryAccess(), true, mc.isLocalServer()));
            MinecraftForge.EVENT_BUS.post(new RecipesUpdatedEvent(manager));
        } finally {
            updating = false;
        }
        if (quietly) full = keep;
    }

    private static List<Recipe<?>> current() {
        RecipeManager manager = manager();
        return manager == null ? List.of() : List.copyOf(manager.getRecipes());
    }

    private static RecipeManager manager() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection == null ? null : connection.getRecipeManager();
    }
}
