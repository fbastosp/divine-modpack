package divine.unlocks;

import divine.stage.Content;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.item.crafting.SmithingTrimRecipe;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Recipes that don't exist yet (step 3). The server's recipe list holds only the recipes whose stage is open, so no
 * crafting table, furnace or machine can make the others, and clients never receive them: recipe viewers and the
 * recipe book show nothing of them. When stages change the list is rebuilt once from the full set and sent to
 * every client the way a datapack reload sends it. Nothing is checked while crafting.
 * <p>
 * A recipe is absent when its own id belongs to a closed stage (a locked mod's recipes), when what it makes does,
 * or when one of its ingredients can only be things that don't exist yet (it would show them).
 */
public final class Recipes {
    /** each recipe list the game built, with everything the datapacks defined: a reload makes a new one */
    private static final Map<RecipeManager, List<Recipe<?>>> FULL = new WeakHashMap<>();
    private static volatile int all, absent;
    private static volatile long lastNanos;

    private Recipes() { }

    /** Rebuilds the server's recipe list for the stages open now. `tellClients`: also send it to the players online. */
    static synchronized void apply(MinecraftServer server, boolean tellClients) {
        long t0 = System.nanoTime();
        RecipeManager manager = server.getRecipeManager();
        List<Recipe<?>> full = FULL.get(manager);
        if (full == null) { // first time for this list: it is still everything the datapacks defined
            full = List.copyOf(manager.getRecipes());
            FULL.put(manager, full);
        }
        int before = manager.getRecipes().size();
        List<Recipe<?>> present = full;
        if (!Content.rules().isEmpty()) {
            present = new ArrayList<>(full.size());
            RegistryAccess registries = server.registryAccess();
            for (Recipe<?> r : full) if (!absent(r, registries)) present.add(r);
        }
        all = full.size();
        absent = full.size() - present.size();
        long t1 = System.nanoTime();
        if (present.size() != before || absent > 0) manager.replaceRecipes(present);
        lastNanos = System.nanoTime() - t0;
        long replaceMs = (System.nanoTime() - t1) / 1_000_000;
        if (present.size() != before) {
            DivineUnlocks.LOG.info("divine_unlocks: recipes: {} of {} exist now ({} don't yet), rebuilt in {} ms ({} ms of it the game putting the list in place)", present.size(), all, absent, lastNanos / 1_000_000, replaceMs);
            // quiet-viewer mode sends nothing here: each client brings its own list up to date from the full one it holds
            if (tellClients && !UnlocksConfig.quietViewer() && !server.getPlayerList().getPlayers().isEmpty()) tellClients(server);
        }
    }

    /**
     * The recipes that don't exist now, in the game's own recipe format, cut into pieces small enough to send
     * (quiet-viewer mode). They go to the client's viewer only, never into the client's recipe list.
     */
    static synchronized List<byte[]> absentPieces(MinecraftServer server) {
        RecipeManager manager = server.getRecipeManager();
        List<Recipe<?>> full = FULL.get(manager);
        List<byte[]> pieces = new ArrayList<>();
        if (full == null) return pieces;
        java.util.Set<net.minecraft.resources.ResourceLocation> present = new java.util.HashSet<>();
        for (Recipe<?> r : manager.getRecipes()) present.add(r.getId());
        net.minecraft.network.FriendlyByteBuf buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        List<byte[]> one = new ArrayList<>();
        int count = 0, size = 0;
        for (Recipe<?> r : full) {
            if (present.contains(r.getId())) continue;
            buf.clear();
            try { net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket.toNetwork(buf, r); }
            catch (RuntimeException ex) { DivineUnlocks.LOG.warn("divine_unlocks: recipe {} could not be written for the viewer", r.getId(), ex); continue; }
            byte[] bytes = new byte[buf.readableBytes()];
            buf.readBytes(bytes);
            if (size + bytes.length > 600_000 && count > 0) { pieces.add(join(one, count)); one.clear(); count = 0; size = 0; }
            one.add(bytes);
            count++;
            size += bytes.length;
        }
        if (count > 0) pieces.add(join(one, count));
        buf.release();
        return pieces;
    }

    /** A piece: how many recipes, then each one. */
    private static byte[] join(List<byte[]> recipes, int count) {
        net.minecraft.network.FriendlyByteBuf out = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        out.writeVarInt(count);
        for (byte[] r : recipes) out.writeBytes(r);
        byte[] bytes = new byte[out.readableBytes()];
        out.readBytes(bytes);
        out.release();
        return bytes;
    }

    /**
     * Sends every player what a datapack reload sends about recipes: the tags, the recipe list, their recipe book,
     * and other mods' own data. Not the game's own "reload everything for the players" call: that one also re-reads
     * each player's advancements from disk, and what a player earned since the last save was lost (found with the
     * test player, 2026-12-04: an advancement earned twice).
     */
    private static void tellClients(MinecraftServer server) {
        net.minecraft.server.players.PlayerList players = server.getPlayerList();
        players.broadcastAll(new net.minecraft.network.protocol.game.ClientboundUpdateTagsPacket(
                net.minecraft.tags.TagNetworkSerialization.serializeTagsToNetwork(server.registries())));
        net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket recipes =
                new net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket(server.getRecipeManager().getRecipes());
        for (net.minecraft.server.level.ServerPlayer p : players.getPlayers()) {
            p.connection.send(recipes);
            p.getRecipeBook().sendInitialRecipeBook(p);
        }
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new net.minecraftforge.event.OnDatapackSyncEvent(players, null));
    }

    /**
     * What a recipe waits for, worked out once: `all` are stages that must all be open (its id's, what its id is
     * named after, what it makes); each of `slots` is an ingredient, as the stages each of its options waits for,
     * and needs one option whose stages are all open. An ingredient with an option that waits for nothing isn't kept.
     */
    private record Need(String[] all, String[][][] slots) { }

    private static final Need NOTHING = new Need(new String[0], new String[0][][]);
    /** by recipe object (identity), forgotten with it; emptied when the rules or the tags change */
    private static volatile java.util.concurrent.ConcurrentMap<Recipe<?>, Need> needs = new com.google.common.collect.MapMaker().weakKeys().makeMap();
    private static volatile int needsEpoch = -1;

    /**
     * Whether a recipe doesn't exist yet. Which stages it waits for is worked out the first time it is seen after
     * the rules or the tags load (some tens of microseconds: its ingredients are laid out); from then on, and each
     * time a stage opens, it is a comparison of a few names. With 12,345 recipes that was a quarter of a second at
     * every stage opening, on the server and again on each player's computer.
     */
    /**
     * Whether a recipe doesn't exist yet: its own id belongs to a closed stage, what it makes does, or one of its
     * ingredients can only be things that don't exist yet. The server's list is built with this; a recipe viewer
     * uses it for recipe-shaped pages it makes itself (tipped arrows for every potion).
     */
    public static boolean lockedRecipe(Recipe<?> recipe, RegistryAccess registries) {
        return Content.hasRules() && absent(recipe, registries);
    }

    static boolean absent(Recipe<?> recipe, RegistryAccess registries) {
        if (!Content.hasRules()) return false;
        int epoch = Content.epoch();
        if (needsEpoch != epoch) synchronized (Recipes.class) {
            if (needsEpoch != epoch) { needs = new com.google.common.collect.MapMaker().weakKeys().makeMap(); needsEpoch = epoch; }
        }
        java.util.concurrent.ConcurrentMap<Recipe<?>, Need> map = needs;
        Need need = map.get(recipe);
        if (need == null) { need = need(recipe, registries); map.put(recipe, need); }
        for (String stage : need.all()) if (!Content.isOpen(stage)) return true;
        slots:
        for (String[][] slot : need.slots()) {
            options:
            for (String[] option : slot) {
                for (String stage : option) if (!Content.isOpen(stage)) continue options;
                continue slots; // this option exists
            }
            return true; // every option waits for a closed stage
        }
        return false;
    }

    private static Need need(Recipe<?> recipe, RegistryAccess registries) {
        java.util.Set<String> all = new java.util.TreeSet<>();
        Content.stageOf(recipe.getId(), all);      // by its id,
        Content.stagesNamed(recipe.getId(), all);  // or by what its id is named after
        List<String[][]> slots = new ArrayList<>();
        try {
            Content.stagesOf(recipe.getResultItem(registries), all);
            for (Ingredient in : ingredients(recipe)) {
                if (in == null || in.isEmpty()) continue;
                ItemStack[] options = in.getItems();
                if (options.length == 0) continue;
                java.util.Set<List<String>> waits = new java.util.LinkedHashSet<>();
                boolean free = false;
                for (ItemStack option : options) {
                    java.util.Set<String> of = new java.util.TreeSet<>();
                    Content.stagesOf(option, of);
                    if (of.isEmpty()) { free = true; break; }
                    waits.add(List.copyOf(of));
                }
                if (free) continue;
                String[][] slot = new String[waits.size()][];
                int i = 0;
                for (List<String> option : waits) slot[i++] = option.toArray(new String[0]);
                slots.add(slot);
            }
        } catch (RuntimeException ex) {
            // a mod's recipe that can't say what it makes or needs here: judged by its id alone
        }
        if (all.isEmpty() && slots.isEmpty()) return NOTHING;
        return new Need(all.toArray(new String[0]), slots.toArray(new String[0][][]));
    }

    /** What a recipe needs. Smithing recipes don't say through the usual question, so their three slots are read directly. */
    private static List<Ingredient> ingredients(Recipe<?> recipe) {
        List<Ingredient> out = new ArrayList<>(recipe.getIngredients());
        try {
            if (recipe instanceof SmithingTransformRecipe r)
                for (String field : new String[] { "f_265949_", "f_265888_", "f_265907_" }) // template, base, addition
                    out.add(ObfuscationReflectionHelper.getPrivateValue(SmithingTransformRecipe.class, r, field));
            else if (recipe instanceof SmithingTrimRecipe r)
                for (String field : new String[] { "f_265958_", "f_266040_", "f_266053_" })
                    out.add(ObfuscationReflectionHelper.getPrivateValue(SmithingTrimRecipe.class, r, field));
        } catch (RuntimeException ex) {
            if (!smithingWarned) { smithingWarned = true; DivineUnlocks.LOG.warn("divine_unlocks: could not read a smithing recipe's slots; smithing recipes are judged by what they make only", ex); }
        }
        return out;
    }

    private static boolean smithingWarned;

    /**
     * Vanilla puts a recipe in a player's recipe book when they first hold one of its ingredients, once. If the
     * recipe didn't exist yet at that moment, nothing was added and vanilla never tries again. So when recipes come
     * into existence (and when a player joins), each player gets the recipes of the advancements they have already
     * earned, if those recipes exist now and aren't in their book. The game shows its usual "new recipes" notice.
     */
    static void restoreBooks(MinecraftServer server) {
        for (net.minecraft.server.level.ServerPlayer p : server.getPlayerList().getPlayers()) restoreBook(p);
    }

    static void restoreBook(net.minecraft.server.level.ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null || Content.rules().isEmpty()) return;
        try {
            RecipeManager manager = server.getRecipeManager();
            List<net.minecraft.resources.ResourceLocation> missing = new ArrayList<>();
            for (net.minecraft.advancements.Advancement adv : server.getAdvancements().getAllAdvancements()) {
                net.minecraft.resources.ResourceLocation[] recipes = adv.getRewards().getRecipes();
                if (recipes.length == 0 || !player.getAdvancements().getOrStartProgress(adv).isDone()) continue;
                for (net.minecraft.resources.ResourceLocation id : recipes)
                    if (!player.getRecipeBook().contains(id) && manager.byKey(id).isPresent()) missing.add(id);
            }
            if (!missing.isEmpty()) player.awardRecipesByKey(missing.toArray(new net.minecraft.resources.ResourceLocation[0]));
        } catch (RuntimeException ex) {
            DivineUnlocks.LOG.error("divine_unlocks: could not bring {}'s recipe book up to date", player.getGameProfile().getName(), ex);
        }
    }

    /** Whether the server's list has this recipe now, and whether the datapacks defined it at all. */
    static String status(MinecraftServer server, net.minecraft.resources.ResourceLocation id) {
        RecipeManager manager = server.getRecipeManager();
        if (manager.byKey(id).isPresent()) return "exists";
        Collection<Recipe<?>> full = FULL.get(manager);
        if (full != null) for (Recipe<?> r : full) if (r.getId().equals(id)) return "doesn't exist yet";
        return "no such recipe";
    }

    static String summary() {
        return (all - absent) + " of " + all + " recipes exist now, " + absent + " don't yet; last rebuilt in " + lastNanos / 1_000_000 + " ms";
    }
}
