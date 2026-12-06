package divine.tools.testkit;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootDataType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParam;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSet;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What a player can get, measured (step 4 of the stages, in divine_unlocks: loot, trades and enchantments by absence). The test player
 * rolls loot tables the way the game does, kills mobs through the game's own death path, raises villagers through
 * every level, meets wandering traders and other merchants through the real trading screen, and asks the enchanting
 * table's choice. Each command writes what came out, counted, to divine_testkit/LABEL-KIND.json, so the same test in
 * two worlds (with the rules, and without the locked mods installed) can be compared by tools\Absence.java.
 * <p>
 * "Locked" is asked of divine_stage when it is installed (its Content class), at the moment the thing came out; with no
 * divine_stage, nothing counts as locked.
 */
public final class Absence {
    private static final Gson GSON = new GsonBuilder().create();

    private Absence() { }

    // ------------------------------------------------------------------ asking divine_stage, softly

    private static Method lockedStack, lockedId;
    private static boolean looked;

    private static void look() {
        if (looked) return;
        looked = true;
        try {
            Class<?> content = Class.forName("divine.stage.Content");
            lockedStack = content.getMethod("locked", ItemStack.class);
            lockedId = content.getMethod("locked", ResourceLocation.class);
        } catch (ReflectiveOperationException | LinkageError ex) {
            DivineTestkit.LOG.info("divine_testkit: no divine_stage here; nothing counts as locked");
        }
    }

    static boolean locked(ItemStack stack) {
        look();
        try { return lockedStack != null && (boolean) lockedStack.invoke(null, stack); }
        catch (ReflectiveOperationException ex) { return false; }
    }

    static boolean locked(ResourceLocation id) {
        look();
        try { return lockedId != null && id != null && (boolean) lockedId.invoke(null, id); }
        catch (ReflectiveOperationException ex) { return false; }
    }

    // ------------------------------------------------------------------ counting

    /** What came out of one source (a table, a mob, a profession's level...): how often, how much, what. */
    static final class Tally {
        int rolls;          // rolls, kills, villagers...
        long stacks;        // stacks (or offers) over all rolls
        long squares;       // sum over rolls of (stacks in that roll)^2, for the spread
        final Map<String, int[]> items = new TreeMap<>();  // key -> {stacks, rolls containing it}
        final Map<String, Integer> locked = new TreeMap<>();
        String note;
        long nanos;         // time spent producing it (loot rolls)

        /** One roll's result. */
        void add(List<ItemStack> out) { add(out, out.size()); }

        /** One merchant's (or one level's) offers: the offers are the unit counted, their stacks are what is listed. */
        void addOffers(List<MerchantOffer> offers) { add(stacksOf(offers), offers.size()); }

        void add(List<ItemStack> out, int units) {
            rolls++;
            stacks += units;
            squares += (long) units * units;
            Set<String> seen = new HashSet<>();
            for (ItemStack s : out) {
                if (s.isEmpty()) continue;
                for (String key : keys(s)) {
                    int[] c = items.computeIfAbsent(key, k -> new int[2]);
                    c[0]++;
                    if (seen.add(key)) c[1]++;
                }
                if (locked(s)) locked.merge(describe(s), 1, Integer::sum);
            }
        }

        JsonObject json() {
            JsonObject o = new JsonObject();
            o.addProperty("rolls", rolls);
            o.addProperty("stacks", stacks);
            o.addProperty("squares", squares);
            JsonObject it = new JsonObject();
            for (Map.Entry<String, int[]> e : items.entrySet()) {
                com.google.gson.JsonArray a = new com.google.gson.JsonArray();
                a.add(e.getValue()[0]);
                a.add(e.getValue()[1]);
                it.add(e.getKey(), a);
            }
            o.add("items", it);
            JsonObject lk = new JsonObject();
            for (Map.Entry<String, Integer> e : locked.entrySet()) lk.addProperty(e.getKey(), e.getValue());
            o.add("locked", lk);
            if (note != null) o.addProperty("note", note);
            if (nanos > 0) { o.addProperty("ms", nanos / 1_000_000); o.addProperty("us", nanos / 1_000); }
            return o;
        }
    }

    /** The keys a stack is counted under: its item, and the enchantments and potion it carries. */
    static List<String> keys(ItemStack s) {
        List<String> out = new ArrayList<>(2);
        out.add(String.valueOf(ForgeRegistries.ITEMS.getKey(s.getItem())));
        try {
            for (Enchantment e : EnchantmentHelper.getEnchantments(s).keySet()) out.add("ench:" + ForgeRegistries.ENCHANTMENTS.getKey(e));
            Potion p = PotionUtils.getPotion(s);
            if (p != Potions.EMPTY) out.add("potion:" + ForgeRegistries.POTIONS.getKey(p));
        } catch (RuntimeException ignored) { }
        return out;
    }

    static String describe(ItemStack s) {
        List<String> k = keys(s);
        return k.size() == 1 ? k.get(0) : String.join(" ", k);
    }

    private static String write(MinecraftServer server, String label, String kind, Map<String, Tally> tallies, JsonObject extra) {
        JsonObject root = new JsonObject();
        root.addProperty("kind", kind);
        root.addProperty("label", label);
        if (extra != null) for (String k : extra.keySet()) root.add(k, extra.get(k));
        JsonObject all = new JsonObject();
        for (Map.Entry<String, Tally> e : tallies.entrySet()) all.add(e.getKey(), e.getValue().json());
        root.add("sources", all);
        Path file = FMLPaths.GAMEDIR.get().resolve("divine_testkit").resolve(label + "-" + kind + ".json");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            return "could not write " + file + ": " + ex.getMessage();
        }
        return file.getFileName().toString();
    }

    /**
     * What item tags hold now, for a test that checks a rule written with a #tag (loot by stage's remove and weight):
     * divine_testkit/LABEL-tags.json, { "tags": { "#minecraft:music_discs": [ item ids ] } }.
     */
    public static String tags(MinecraftServer server, String label, String spec) {
        JsonObject root = new JsonObject();
        root.addProperty("kind", "tags");
        root.addProperty("label", label);
        JsonObject all = new JsonObject();
        int n = 0;
        for (String p : spec.trim().split("\\s+")) {
            ResourceLocation id = ResourceLocation.tryParse(p.startsWith("#") ? p.substring(1) : p);
            if (id == null) continue;
            com.google.gson.JsonArray items = new com.google.gson.JsonArray();
            for (net.minecraft.core.Holder<net.minecraft.world.item.Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(
                    net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, id))) items.add(String.valueOf(BuiltInRegistries.ITEM.getKey(h.value())));
            all.add("#" + id, items);
            n++;
        }
        root.add("tags", all);
        Path file = FMLPaths.GAMEDIR.get().resolve("divine_testkit").resolve(label + "-tags.json");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            return "could not write " + file + ": " + ex.getMessage();
        }
        return "tags: " + n + " written to " + file.getFileName();
    }

    private static String summary(String what, Map<String, Tally> tallies, String file) {
        long rolls = 0, stacks = 0;
        Map<String, Integer> locked = new TreeMap<>();
        int sourcesWithLocked = 0;
        for (Tally t : tallies.values()) {
            rolls += t.rolls;
            stacks += t.stacks;
            if (!t.locked.isEmpty()) sourcesWithLocked++;
            t.locked.forEach((k, v) -> locked.merge(k, v, Integer::sum));
        }
        StringBuilder b = new StringBuilder();
        b.append(what).append(": ").append(tallies.size()).append(" sources, ").append(rolls).append(" rolls, ").append(stacks).append(" stacks; ");
        if (locked.isEmpty()) b.append("nothing locked");
        else {
            b.append("LOCKED: ").append(locked.values().stream().mapToInt(Integer::intValue).sum()).append(" in ").append(sourcesWithLocked).append(" sources, e.g. ");
            int n = 0;
            for (Map.Entry<String, Integer> e : locked.entrySet()) { if (n++ == 6) break; b.append(e.getKey()).append(" x").append(e.getValue()).append("; "); }
        }
        return b.append(" -> ").append(file).toString();
    }

    /**
     * What a `which` names: words separated by spaces, each "all", a namespace, an id prefix ("minecraft:chests/"), or
     * one full id (only itself: "minecraft:zombie" is not the zombie villager); "!id" leaves one out.
     */
    static final class Which {
        final List<String> any = new ArrayList<>();
        final java.util.Set<String> except = new java.util.HashSet<>();

        Which(String spec) {
            for (String p : spec.trim().split("\\s+")) {
                if (p.startsWith("!")) except.add(p.substring(1));
                else if (!p.isEmpty()) any.add(p);
            }
        }

        /** named by its full id (some things are only rolled or killed when named so) */
        boolean named(String id) { return any.contains(id); }

        boolean matches(String id, java.util.function.Predicate<String> exists) {
            if (except.contains(id)) return false;
            for (String w : any) {
                if (w.equals("all") || w.equals(id)) return true;
                if (!exists.test(w) && id.startsWith(w)) return true;
            }
            return false;
        }
    }

    // ------------------------------------------------------------------ loot tables

    /**
     * Rolls loot tables as the game does (LootTable.getRandomItems: the pools, Forge's loot modifiers and anything
     * other mods attach there). `which` (Which): "all" (every table except mobs', which `kills` covers), namespaces, id
     * prefixes ("minecraft:chests/") or table ids, separated by spaces. Tables of things that don't exist yet are left out.
     */
    public static String loot(ServerPlayer player, String which, int rolls, String label) {
        MinecraftServer server = player.getServer();
        ServerLevel level = player.serverLevel();
        Map<ResourceLocation, Block> blocks = new HashMap<>();
        for (Block b : BuiltInRegistries.BLOCK) blocks.putIfAbsent(b.getLootTable(), b);
        Map<String, Tally> out = new TreeMap<>();
        int skipped = 0, failed = 0;
        long t0 = System.nanoTime();
        List<ResourceLocation> ids = new ArrayList<>(server.getLootData().getKeys(LootDataType.TABLE));
        ids.sort(null);
        java.util.Set<String> tableIds = new java.util.HashSet<>();
        for (ResourceLocation id : ids) tableIds.add(id.toString());
        Which w = new Which(which);
        for (ResourceLocation id : ids) {
            String s = id.toString();
            if (!w.matches(s, tableIds::contains)) continue;
            LootTable table = server.getLootData().getLootTable(id);
            LootContextParamSet set = table.getParamSet();
            if (set == LootContextParamSets.ENTITY || id.getPath().startsWith("entities/")) { skipped++; continue; }
            if (locked(id)) { skipped++; continue; }
            Block block = blocks.get(id);
            if (set == LootContextParamSets.BLOCK && block == null) { skipped++; continue; }
            LootParams params;
            try { params = params(level, player, set, block); }
            catch (RuntimeException ex) { skipped++; continue; }
            int n = set == LootContextParamSets.BLOCK ? Math.max(1, rolls / 5) : rolls;
            Tally t = new Tally();
            try {
                for (int i = 0; i < n; i++) {
                    long r0 = System.nanoTime();
                    t.add(table.getRandomItems(params));
                    t.nanos += System.nanoTime() - r0;
                    // a table that makes a treasure map searches the world for a structure at every roll: a time budget per table
                    if (i >= 1 && t.nanos > 250_000_000L && i + 1 < n) { t.note = "slow: " + (t.nanos / 1_000_000 / (i + 1)) + " ms per roll (a map searching the world?), " + (i + 1) + " rolls only"; break; }
                }
            } catch (RuntimeException ex) {
                failed++;
                t.note = "failed: " + ex;
            }
            out.put(s, t);
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        JsonObject extra = new JsonObject();
        extra.addProperty("skipped", skipped);
        extra.addProperty("failed", failed);
        extra.addProperty("ms", ms);
        String file = write(server, label, "loot", out, extra);
        return summary("loot", out, file) + " (" + skipped + " skipped, " + failed + " failed, " + ms + " ms)";
    }

    /** The context a table of this kind is rolled with in the game, as far as a test can give it. */
    private static LootParams params(ServerLevel level, ServerPlayer player, LootContextParamSet set, Block block) {
        LootParams.Builder b = new LootParams.Builder(level);
        put(b, set, LootContextParams.ORIGIN, player.position());
        put(b, set, LootContextParams.THIS_ENTITY, player);
        if (set == LootContextParamSets.FISHING) put(b, set, LootContextParams.TOOL, new ItemStack(Items.FISHING_ROD));
        else if (set == LootContextParamSets.BLOCK) put(b, set, LootContextParams.TOOL, new ItemStack(Items.IRON_PICKAXE));
        else put(b, set, LootContextParams.TOOL, ItemStack.EMPTY);
        if (block != null) put(b, set, LootContextParams.BLOCK_STATE, block.defaultBlockState());
        put(b, set, LootContextParams.LAST_DAMAGE_PLAYER, player);
        put(b, set, LootContextParams.KILLER_ENTITY, player);
        put(b, set, LootContextParams.DAMAGE_SOURCE, level.damageSources().playerAttack(player));
        return b.create(set);
    }

    private static <T> void put(LootParams.Builder b, LootContextParamSet set, LootContextParam<T> param, T value) {
        if (set.getAllowed().contains(param)) b.withParameter(param, value);
    }

    /**
     * How long a roll takes, on average, over vanilla's chest-like tables (rolled `rounds` times each): the same set in
     * every world, for comparing a world with the rules against one without (mods add to these tables, and step 4
     * filters them).
     */
    public static String bench(ServerPlayer player, int rounds) {
        MinecraftServer server = player.getServer();
        ServerLevel level = player.serverLevel();
        List<LootTable> tables = new ArrayList<>();
        List<LootParams> params = new ArrayList<>();
        for (ResourceLocation id : server.getLootData().getKeys(LootDataType.TABLE)) {
            LootTable t = server.getLootData().getLootTable(id);
            LootContextParamSet set = t.getParamSet();
            if (set != LootContextParamSets.CHEST && set != LootContextParamSets.ARCHAEOLOGY && set != LootContextParamSets.FISHING && set != LootContextParamSets.GIFT
                    && set != LootContextParamSets.PIGLIN_BARTER) continue;
            // vanilla's own tables only: the same set in every world, with or without the rules and the mods
            if (!"minecraft".equals(id.getNamespace()) || locked(id)) continue;
            try { params.add(params(level, player, set, null)); tables.add(t); } catch (RuntimeException ignored) { }
        }
        // warm up; tables that make treasure maps (a world search per roll) are left out: they would be all that is measured
        int slow = 0;
        List<String> left = new ArrayList<>();
        for (int i = 0; i < tables.size(); i++) {
            for (int k = 0; k < 20; k++) {
                long r0 = System.nanoTime();
                List<ItemStack> got = tables.get(i).getRandomItems(params.get(i));
                boolean map = got.stream().anyMatch(s -> s.is(Items.FILLED_MAP));
                if (map || System.nanoTime() - r0 > 3_000_000L) { // a map (a world search per roll) or a slow roll
                    left.add(String.valueOf(tables.get(i).getLootTableId()));
                    tables.remove(i); params.remove(i); i--; slow++;
                    break;
                }
            }
        }
        left.sort(null);
        DivineTestkit.LOG.info("divine_testkit: bench leaves out {}", left);
        // each round timed on its own: the median round is what a roll costs, free of the odd garbage-collection pause
        long stacks = 0, t0 = System.nanoTime();
        long[] round = new long[Math.max(1, rounds)];
        for (int r = 0; r < rounds; r++) {
            long r0 = System.nanoTime();
            for (int i = 0; i < tables.size(); i++) stacks += tables.get(i).getRandomItems(params.get(i)).size();
            round[r] = System.nanoTime() - r0;
        }
        long ns = System.nanoTime() - t0;
        long n = (long) rounds * tables.size();
        long[] sorted = round.clone();
        java.util.Arrays.sort(sorted);
        double per = 1000.0 * Math.max(1, tables.size());
        return String.format(java.util.Locale.ROOT, "bench: %d tables x %d rounds = %d rolls, %.2f us per roll (median round %.2f, fastest %.2f), %d stacks (%d tables that make maps left out: %s)",
                tables.size(), rounds, n, ns / 1000.0 / Math.max(1, n), sorted[sorted.length / 2] / per, sorted[0] / per, stacks, slow, String.join(" ", left));
    }

    // ------------------------------------------------------------------ mob drops

    /**
     * Kills `count` of each mob through the game's own death path (TestPlayers.kill: a player's attack, the kill
     * credited, Forge's drop events) and counts what lands. `which` (Which): "all" (every living mob that exists now, but
     * the two bosses whose death changes the world: the dragon and the wither), namespaces, id prefixes or mob ids,
     * separated by spaces, and "!id" to leave one out (a stage's trigger, which must not fire before its time).
     */
    public static String kills(ServerPlayer player, String spec, int count, String label) {
        ServerLevel level = player.serverLevel();
        player.setInvulnerable(true);
        Which which = new Which(spec);
        java.util.function.Predicate<String> mob = s -> { ResourceLocation r = ResourceLocation.tryParse(s); return r != null && ForgeRegistries.ENTITY_TYPES.containsKey(r); };
        Map<String, Tally> out = new TreeMap<>();
        int skipped = 0;
        long t0 = System.nanoTime();
        List<EntityType<?>> types = new ArrayList<>();
        for (EntityType<?> type : ForgeRegistries.ENTITY_TYPES) {
            ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(type);
            String s = String.valueOf(id);
            if (!which.matches(s, mob)) continue;
            if (type == EntityType.PLAYER || type == EntityType.ENDER_DRAGON || type == EntityType.WITHER || type == EntityType.ARMOR_STAND) continue;
            if (type.getCategory() == MobCategory.MISC && !which.named(s)) continue;
            if (!which.named(s) && type.is(net.minecraftforge.common.Tags.EntityTypes.BOSSES)) continue; // a boss's death changes the world
            if (locked(id)) { skipped++; continue; }
            types.add(type);
        }
        types.sort(java.util.Comparator.comparing(t -> String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(t))));
        for (EntityType<?> type : types) {
            Tally t = new Tally();
            int moved = 0;
            double farthest = 0;
            try {
                for (int i = 0; i < count; i++) {
                    if (i == 0 && !which.named(String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(type)))) {
                        Entity probe = type.create(level); // a boss that isn't tagged as one: it can't change dimension
                        boolean boss = probe instanceof Mob m && !m.canChangeDimensions();
                        if (probe != null) probe.discard();
                        if (boss) { t.note = "left out: a boss"; break; }
                    }
                    String r = TestPlayers.kill(player, type, true);
                    if (r.contains("can't be made") || r.contains("not a living thing")) { t.note = r; break; }
                    if (r.contains("was not let into")) { t.note = r; break; }
                    net.minecraft.world.phys.Vec3 put = TestPlayers.lastPutAt, died = TestPlayers.lastDiedAt;
                    if (put != null && died != null && put.distanceTo(died) > 4) { moved++; farthest = Math.max(farthest, put.distanceTo(died)); }
                    t.add(gather(level, player, died));
                }
            } catch (RuntimeException ex) {
                t.note = "failed: " + ex;
            }
            if (moved > 0) DivineTestkit.LOG.info("divine_testkit: {} of {} {} moved itself more than 4 blocks before dying (farthest {} blocks); what it left was gathered where it died",
                    moved, t.rolls, ForgeRegistries.ENTITY_TYPES.getKey(type), Math.round(farthest));
            if (t.rolls > 0 || t.note != null) out.put(String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(type)), t);
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        JsonObject extra = new JsonObject();
        extra.addProperty("skipped", skipped);
        extra.addProperty("ms", ms);
        String file = write(player.getServer(), label, "kills", out, extra);
        return summary("kills", out, file) + " (" + skipped + " locked mob types skipped, " + ms + " ms)";
    }

    /**
     * What a kill left next to the player, and where the mob died if it had moved itself (`died`, or null): the items
     * are counted and removed, and so is anything else it left (orbs, split slimes).
     */
    private static List<ItemStack> gather(ServerLevel level, ServerPlayer player, net.minecraft.world.phys.Vec3 died) {
        List<ItemStack> got = new ArrayList<>();
        java.util.Set<Entity> seen = new java.util.HashSet<>();
        List<AABB> boxes = new ArrayList<>();
        boxes.add(new AABB(player.blockPosition()).inflate(6));
        if (died != null && !boxes.get(0).contains(died)) boxes.add(new AABB(net.minecraft.core.BlockPos.containing(died)).inflate(3));
        for (AABB box : boxes) {
            for (Entity e : level.getEntities((Entity) null, box, e -> !(e instanceof Player))) {
                if (!seen.add(e)) continue;
                if (e instanceof ItemEntity item) got.add(item.getItem().copy());
                e.discard();
            }
        }
        return got;
    }

    // ------------------------------------------------------------------ villagers and other merchants

    private static Method updateTrades;

    /**
     * Raises `count` villagers of every profession that exists now through levels 1 to 5, the way a villager levels
     * up (its data says the new level, then the game's own updateTrades picks from the profession's list), and counts
     * the offers each level adds. A level whose possible trades make maps is not reached, nor any above it: making a
     * map searches the world for a structure (one cartographer took over 15 minutes in a large pack, and a single
     * search can't be cut short). Those levels are listed as not raised; /divine trades checks their lists directly.
     * With `maps` (for a world where the search is quick, a small set of mods), every level is raised. Any profession
     * still gets a time budget: no new villager of it once 15 s are spent (120 s with `maps`).
     */
    public static String villagers(ServerPlayer player, int count, String label, boolean maps) {
        ServerLevel level = player.serverLevel();
        if (updateTrades == null) updateTrades = ObfuscationReflectionHelper.findMethod(Villager.class, "m_7604_");
        Map<String, Tally> out = new TreeMap<>();
        List<String> notRaised = new ArrayList<>();
        int skipped = 0;
        long t0 = System.nanoTime();
        for (VillagerProfession prof : ForgeRegistries.VILLAGER_PROFESSIONS) {
            ResourceLocation id = ForgeRegistries.VILLAGER_PROFESSIONS.getKey(prof);
            if (prof == VillagerProfession.NONE || prof == VillagerProfession.NITWIT) continue;
            if (locked(id)) { skipped++; continue; }
            int n = count;
            Tally[] byLevel = new Tally[6];
            for (int lv = 1; lv <= 5; lv++) byLevel[lv] = new Tally();
            int top = 5; // the highest level raised: below the first whose trades make maps
            var lists = net.minecraft.world.entity.npc.VillagerTrades.TRADES.get(prof);
            if (lists != null && !maps) {
                for (int lv = 1; lv <= 5 && top == 5; lv++) {
                    var arr = lists.get(lv);
                    if (arr == null) continue;
                    for (var l : arr) if (l != null && makesMaps(l.getClass())) { top = lv - 1; break; }
                }
            }
            for (int lv = top + 1; lv <= 5; lv++) byLevel[lv].note = "not raised: trades at level " + (top + 1) + " make maps (a world search per offer)";
            if (top < 5) notRaised.add(id + "@" + (top + 1) + "-5");
            long p0 = System.nanoTime();
            long budget = maps ? 120_000_000_000L : 15_000_000_000L;
            for (int i = 0; i < n && top >= 1; i++) {
                if (i > 0 && System.nanoTime() - p0 > budget) {
                    byLevel[1].note = "slow: " + i + " villagers in " + (System.nanoTime() - p0) / 1_000_000 + " ms, stopped there";
                    break;
                }
                Villager v = EntityType.VILLAGER.create(level);
                if (v == null) break;
                v.moveTo(player.getX(), player.getY(), player.getZ());
                v.getOffers(); // the game makes the offer list on first use, picking for the level it has then: done now, as a jobless villager (nothing)
                int before = 0;
                for (int lv = 1; lv <= top; lv++) {
                    v.setVillagerData(v.getVillagerData().setProfession(prof).setLevel(lv));
                    try { updateTrades.invoke(v); }
                    catch (ReflectiveOperationException | RuntimeException ex) { byLevel[lv].note = "failed: " + ex; break; }
                    MerchantOffers offers = v.getOffers();
                    byLevel[lv].addOffers(offers.subList(before, offers.size()));
                    before = offers.size();
                }
                v.discard();
            }
            for (int lv = 1; lv <= 5; lv++) out.put(id + "@" + lv, byLevel[lv]);
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        JsonObject extra = new JsonObject();
        extra.addProperty("skipped", skipped);
        extra.addProperty("ms", ms);
        extra.addProperty("notRaised", String.join(" ", notRaised));
        String file = write(player.getServer(), label, "villagers", out, extra);
        return summary("villagers", out, file) + " (" + skipped + " locked professions skipped; levels not raised, their trades make maps: "
                + (notRaised.isEmpty() ? "none" : String.join(" ", notRaised)) + "; " + ms + " ms)";
    }

    private static final Map<Class<?>, Boolean> MAKES_MAPS = new java.util.IdentityHashMap<>();

    /**
     * Whether a trade's code makes maps (it calls the game's structure search or makes a map item): read from its
     * class file; for a lambda, from the class that wrote it (as divine_unlocks' Trades does). Unreadable: no.
     */
    static boolean makesMaps(Class<?> c) {
        return MAKES_MAPS.computeIfAbsent(c, k -> {
            String name = k.getName();
            int lambda = name.indexOf("$$Lambda");
            if (lambda > 0) name = name.substring(0, lambda);
            ClassLoader loader = k.getClassLoader();
            if (loader == null) return false;
            try (java.io.InputStream in = loader.getResourceAsStream(name.replace('.', '/') + ".class")) {
                if (in == null) return false;
                String bytes = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.ISO_8859_1);
                return bytes.contains("m_215011_") || bytes.contains("m_223037_") || bytes.contains("m_42886_") || bytes.contains("findNearestMapStructure")
                        || bytes.contains("MapItemSavedData");
            } catch (Exception ex) {
                return false;
            }
        });
    }

    /**
     * Meets `count` merchants of a kind (the wandering trader, or any mob that trades: a mod's own merchants) through
     * the real trading screen: the merchant is put in the world and lives one tick (mods add offers then too), then
     * the test player opens its trading screen, which is where the game sends a player the offers. Counts the offers
     * before the screen ("set") and as the player was sent them ("seen").
     */
    public static String merchants(ServerPlayer player, EntityType<?> type, int count, String label) {
        ServerLevel level = player.serverLevel();
        Map<String, Tally> out = new TreeMap<>();
        String key = String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(type));
        Tally set = new Tally(), seen = new Tally();
        long t0 = System.nanoTime();
        for (int i = 0; i < count; i++) {
            Entity e = type.create(level);
            if (!(e instanceof Merchant m)) { set.note = key + " is not a merchant"; if (e != null) e.discard(); break; }
            e.moveTo(player.getX() + 1, player.getY(), player.getZ(), 0, 0);
            if (e instanceof Mob mob) mob.setNoAi(true);
            if (!level.addFreshEntity(e)) { set.note = key + " was not let into the world"; break; }
            try {
                e.tick();
                set.addOffers(new ArrayList<>(m.getOffers()));
                m.setTradingPlayer(player);
                m.openTradingScreen(player, e.getDisplayName(), e instanceof Villager vv ? vv.getVillagerData().getLevel() : 1);
                seen.addOffers(new ArrayList<>(m.getOffers()));
                player.closeContainer();
                m.setTradingPlayer(null);
            } catch (RuntimeException ex) {
                set.note = "failed: " + ex;
                e.discard();
                break;
            }
            e.discard();
        }
        out.put(key + "#set", set);
        out.put(key + "#seen", seen);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        JsonObject extra = new JsonObject();
        extra.addProperty("ms", ms);
        String file = write(player.getServer(), label, "merchants-" + key.replace(':', '_'), out, extra);
        return summary("merchants " + key, out, file) + " (" + ms + " ms)";
    }

    /** The stacks of a list of offers: what is asked (one or two) and what is given. */
    private static List<ItemStack> stacksOf(List<MerchantOffer> offers) {
        List<ItemStack> out = new ArrayList<>();
        for (MerchantOffer o : offers) {
            if (!o.getBaseCostA().isEmpty()) out.add(o.getBaseCostA());
            if (!o.getCostB().isEmpty()) out.add(o.getCostB());
            if (!o.getResult().isEmpty()) out.add(o.getResult());
        }
        return out;
    }

    // ------------------------------------------------------------------ enchanting

    /**
     * Asks the enchanting table's choice (EnchantmentHelper.selectEnchantment: what the table, enchanted loot and
     * villagers' enchanted items use) `count` times for every enchantable item that exists now, at levels 1 to 30,
     * with and without treasure enchantments.
     */
    public static String enchanting(ServerPlayer player, int count, String label) {
        RandomSource random = RandomSource.create(4242);
        Map<String, Tally> out = new TreeMap<>();
        long t0 = System.nanoTime();
        int[] levels = { 1, 5, 10, 15, 20, 25, 30 };
        for (net.minecraft.world.item.Item item : ForgeRegistries.ITEMS) {
            ItemStack probe = new ItemStack(item);
            if (!(item == Items.BOOK || probe.isEnchantable() && item.getEnchantmentValue() > 0)) continue;
            if (locked(probe)) continue;
            for (boolean treasure : new boolean[] { false, true }) {
                Tally t = new Tally();
                for (int lv : levels)
                    for (int i = 0; i < count; i++) {
                        List<EnchantmentInstance> got = EnchantmentHelper.selectEnchantment(random, new ItemStack(item), lv, treasure);
                        List<ItemStack> as = new ArrayList<>();
                        for (EnchantmentInstance e : got) {
                            ItemStack book = net.minecraft.world.item.EnchantedBookItem.createForEnchantment(e);
                            as.add(book);
                        }
                        t.add(as);
                    }
                out.put(ForgeRegistries.ITEMS.getKey(item) + (treasure ? "#treasure" : ""), t);
            }
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        JsonObject extra = new JsonObject();
        extra.addProperty("ms", ms);
        String file = write(player.getServer(), label, "enchanting", out, extra);
        return summary("enchanting", out, file) + " (" + ms + " ms)";
    }
}
