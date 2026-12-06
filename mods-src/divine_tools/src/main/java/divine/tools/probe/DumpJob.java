package divine.tools.probe;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootDataManager;
import net.minecraft.world.level.storage.loot.LootDataType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraftforge.common.Tags;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.forgespi.language.IModInfo;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.versions.forge.ForgeVersion;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/**
 * The dump, as a state machine on the server thread: a bounded slice of work per tick, so the server stays
 * responsive. Progress goes to status.json before every risky step; if a mod crashes the server, the
 * orchestrator reads which entity it was, adds it to the skip list and restarts, and finished phases are kept.
 */
final class DumpJob {
    enum Phase { META, ITEMS, ENTITIES, LOOT_TABLES, RECIPES, KILLS, DONE }

    private static final UUID PROBE_UUID = UUID.fromString("0d1f1e57-d1e5-4b0b-9e00-d1e5d1e5d1e5");

    private final MinecraftServer server;
    private final ServerLevel level;
    private final Path dir;
    private final Options opt;
    private final Gson gson = new GsonBuilder().disableHtmlEscaping().serializeSpecialFloatingPointValues().create();
    private final long start = System.nanoTime();
    private long phaseStart = System.nanoTime();
    private final JsonObject timings = new JsonObject();
    private final JsonArray errors = new JsonArray();
    private Lang lang;
    private FakePlayer player;
    private BlockPos center;
    private Phase phase = Phase.META;
    private String current = "";
    private int index, total;
    private String failure;

    // ENTITIES phase
    private List<EntityType<?>> types;
    private final JsonArray entityOut = new JsonArray();
    private final JsonArray lootSimOut = new JsonArray();
    private final Map<String, JsonObject> live = new HashMap<>();
    private final List<Entity> extraJoins = new ArrayList<>();
    private boolean captureJoins;
    // KILLS phase
    private KillTest kills;
    private int killsWritten;

    DumpJob(MinecraftServer server) {
        this.server = server;
        this.level = server.overworld();
        this.dir = FMLPaths.GAMEDIR.get().resolve("divine_probe");
        try { Files.createDirectories(dir); } catch (IOException ignored) { }
        this.opt = Options.load(dir.resolve("options.properties"));
        try { Files.deleteIfExists(dir.resolve("status.json")); } catch (IOException ignored) { }
        writeStatus();
    }

    Path outDir() { return dir; }
    boolean finished() { return phase == Phase.DONE; }
    String statusLine() { return "divine_probe: " + phase + " " + index + "/" + total + " " + current + (failure != null ? " FAILED: " + failure : ""); }

    static MobSpawnType spawnType(Options opt) {
        try { return MobSpawnType.valueOf(opt.spawnType.toUpperCase(Locale.ROOT)); } catch (Exception e) { return MobSpawnType.COMMAND; }
    }

    // ------------------------------------------------------------------ driver
    void tick() {
        long deadline = System.nanoTime() + opt.budgetMs * 1_000_000L;
        try {
            while (phase != Phase.DONE && System.nanoTime() < deadline) {
                switch (phase) {
                    case META -> meta();
                    case ITEMS -> items();
                    case ENTITIES -> entityStep();
                    case LOOT_TABLES -> lootTables();
                    case RECIPES -> recipes();
                    case KILLS -> { killsTick(); writeStatus(); return; } // the kill test needs real ticks
                    default -> { }
                }
            }
        } catch (Throwable t) {
            failure = phase + " failed: " + t;
            DivineProbe.LOG.error("divine_probe: {}", failure, t);
            phase = Phase.DONE;
            finish();
        }
        writeStatus();
    }

    private void advance(Phase next) {
        timings.addProperty(phase.name(), (System.nanoTime() - phaseStart) / 1e9);
        phaseStart = System.nanoTime();
        DivineProbe.LOG.info("divine_probe: {} done, next {}", phase, next);
        phase = next;
        index = 0;
        total = 0;
        current = "";
        writeStatus();
    }

    private boolean have(String file) { return opt.resume && Files.isRegularFile(dir.resolve(file)); }

    // ------------------------------------------------------------------ META
    private void meta() {
        lang = new Lang();
        GameRules rules = level.getGameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        player = FakePlayerFactory.get(level, new GameProfile(PROBE_UUID, "[DivineProbe]"));
        BlockPos sp = level.getSharedSpawnPos();
        center = new BlockPos(sp.getX(), Math.min(level.getMaxBuildHeight() - 40, 220), sp.getZ());

        JsonObject m = new JsonObject();
        m.addProperty("probe", "1.0.0");
        m.addProperty("minecraft", SharedConstants.getCurrentVersion().getName());
        m.addProperty("forge", ForgeVersion.getVersion());
        m.addProperty("difficulty", level.getDifficulty().getKey());
        m.addProperty("spawnType", spawnType(opt).name());
        m.addProperty("lootRolls", opt.lootRolls);
        m.addProperty("bossLootRolls", opt.bossLootRolls);
        m.addProperty("killMinHealth", opt.killMinHealth);
        m.addProperty("killWindowTicks", opt.killWindowTicks);
        m.addProperty("arenaTicks", opt.arenaTicks);
        m.add("skip", Stats.arr(opt.skip));
        m.addProperty("time", Instant.now().toString());
        m.addProperty("langFiles", lang.files);
        JsonArray mods = new JsonArray();
        for (IModInfo mi : ModList.get().getMods()) {
            JsonObject x = new JsonObject();
            x.addProperty("id", mi.getModId());
            x.addProperty("name", mi.getDisplayName());
            x.addProperty("version", mi.getVersion().toString());
            try { x.addProperty("file", mi.getOwningFile().getFile().getFileName()); } catch (Throwable ignored) { }
            mods.add(x);
        }
        m.add("mods", mods);
        JsonArray dims = new JsonArray();
        for (ResourceKey<Level> k : server.levelKeys()) dims.add(k.location().toString());
        m.add("dimensions", dims);
        write("meta.json", m);
        try { write("spawns.json", Spawns.dump(server)); } catch (Throwable t) { error("spawns", "biomes", t); }
        advance(Phase.ITEMS);
    }

    // ------------------------------------------------------------------ ITEMS
    private void items() {
        if (have("items.json")) { advance(Phase.ENTITIES); return; }
        JsonArray arr = new JsonArray();
        for (Item item : ForgeRegistries.ITEMS) {
            current = Stats.id(item);
            try { arr.add(Stats.item(item, lang)); } catch (Throwable t) { error("item", current, t); }
        }
        write("items.json", arr);
        advance(Phase.ENTITIES);
    }

    // ------------------------------------------------------------------ ENTITIES (+ loot simulation)
    private void entityStep() {
        if (types == null) {
            if (have("entities.json") && have("loot_sim.json")) { loadLive(); advance(Phase.LOOT_TABLES); return; }
            types = new ArrayList<>(ForgeRegistries.ENTITY_TYPES.getValues());
            types.sort(Comparator.comparing(Stats::id));
            index = 0;
        }
        total = types.size();
        if (index >= types.size()) {
            write("entities.json", entityOut);
            write("loot_sim.json", lootSimOut);
            advance(Phase.LOOT_TABLES);
            return;
        }
        EntityType<?> t = types.get(index++);
        String id = Stats.id(t);
        current = id;
        writeStatus(); // before the risky part: a crash now names this entity
        JsonObject rec;
        try { rec = Stats.entityBase(t, lang); } catch (Throwable th) { rec = new JsonObject(); rec.addProperty("id", id); rec.addProperty("error", th.toString()); }
        boolean living = rec.has("living") && rec.get("living").getAsBoolean();
        if (opt.skip.contains(id)) rec.addProperty("skipped", "in the skip list (crashed the server on an earlier run)");
        else if (living && !"minecraft:player".equals(id)) rec.add("spawned", spawnAndRead(t, id));
        entityOut.add(rec);
    }

    private JsonObject spawnAndRead(EntityType<?> t, String id) {
        JsonObject s = new JsonObject();
        Entity e = null;
        extraJoins.clear();
        captureJoins = true;
        try {
            e = t.create(level);
            if (!(e instanceof LivingEntity le)) {
                s.addProperty("ok", false);
                s.addProperty("error", e == null ? "create() returned null" : "not a LivingEntity: " + e.getClass().getName());
                return s;
            }
            le.moveTo(center.getX() + 0.5, center.getY(), center.getZ() + 0.5, 0f, 0f);
            if (le instanceof Mob mob) {
                try { ForgeEventFactory.onFinalizeSpawn(mob, level, level.getCurrentDifficultyAt(center), spawnType(opt), null, null); }
                catch (Throwable th) { s.addProperty("finalizeSpawnError", th.toString()); }
            }
            boolean added;
            try { added = level.addFreshEntity(le); } catch (Throwable th) { added = false; s.addProperty("addError", th.toString()); }
            s.addProperty("addedToWorld", added);
            for (Map.Entry<String, JsonElement> en : Stats.entityLive(le).entrySet()) s.add(en.getKey(), en.getValue());
            s.addProperty("ok", true);
            live.put(id, s);
            try { lootSim(le, id, bossLike(t, s)); } catch (Throwable th) { error("loot_sim", id, th); }
        } catch (Throwable th) {
            s.addProperty("ok", false);
            s.addProperty("error", th.toString());
            error("entity", id, th);
        } finally {
            captureJoins = false;
            if (e != null) {
                try { for (Entity p : e.getIndirectPassengers()) p.discard(); e.discard(); } catch (Throwable ignored) { }
            }
            for (Entity x : extraJoins) { try { if (!x.isRemoved()) x.discard(); } catch (Throwable ignored) { } }
            extraJoins.clear();
        }
        return s;
    }

    private boolean bossLike(EntityType<?> t, JsonObject s) {
        boolean bar = s.has("bossBar") && s.get("bossBar").getAsBoolean();
        double hp = s.has("maxHealth") ? s.get("maxHealth").getAsDouble() : 0;
        return bar || t.is(Tags.EntityTypes.BOSSES) || hp >= opt.killMinHealth;
    }

    /** Drop rates from the mob's loot table, killed by a player with an empty hand (no looting). */
    private void lootSim(LivingEntity le, String id, boolean boss) {
        ResourceLocation tableId = le.getLootTable();
        if (tableId == null || tableId.equals(BuiltInLootTables.EMPTY)) return;
        LootTable table = server.getLootData().getLootTable(tableId);
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("table", tableId.toString());
        if (table == LootTable.EMPTY) { o.addProperty("missingTable", true); lootSimOut.add(o); return; }
        int rolls = boss ? opt.bossLootRolls : opt.lootRolls;
        DamageSource src = level.damageSources().playerAttack(player);
        LootParams params = new LootParams.Builder(level)
                .withParameter(LootContextParams.THIS_ENTITY, le)
                .withParameter(LootContextParams.ORIGIN, le.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, src)
                .withOptionalParameter(LootContextParams.KILLER_ENTITY, player)
                .withOptionalParameter(LootContextParams.DIRECT_KILLER_ENTITY, player)
                .withParameter(LootContextParams.LAST_DAMAGE_PLAYER, (Player) player)
                .withLuck(player.getLuck())
                .create(LootContextParamSets.ENTITY);
        Map<String, int[]> agg = new TreeMap<>(); // item -> [rolls with any, total count, max in one roll]
        for (int i = 0; i < rolls; i++) {
            Map<String, Integer> roll = new HashMap<>();
            for (ItemStack st : table.getRandomItems(params)) if (!st.isEmpty()) roll.merge(Stats.id(st.getItem()), st.getCount(), Integer::sum);
            for (Map.Entry<String, Integer> en : roll.entrySet()) {
                int[] a = agg.computeIfAbsent(en.getKey(), k -> new int[3]);
                a[0]++; a[1] += en.getValue(); a[2] = Math.max(a[2], en.getValue());
            }
        }
        o.addProperty("rolls", rolls);
        JsonObject drops = new JsonObject();
        for (Map.Entry<String, int[]> en : agg.entrySet()) {
            JsonObject d = new JsonObject();
            d.addProperty("chance", (double) en.getValue()[0] / rolls);
            d.addProperty("avg", (double) en.getValue()[1] / rolls);
            d.addProperty("max", en.getValue()[2]);
            drops.add(en.getKey(), d);
        }
        o.add("drops", drops);
        lootSimOut.add(o);
    }

    private void loadLive() {
        try (Reader r = Files.newBufferedReader(dir.resolve("entities.json"), StandardCharsets.UTF_8)) {
            for (JsonElement el : JsonParser.parseReader(r).getAsJsonArray()) {
                JsonObject o = el.getAsJsonObject();
                if (o.has("spawned") && o.get("spawned").isJsonObject()) live.put(o.get("id").getAsString(), o.getAsJsonObject("spawned"));
            }
        } catch (Throwable t) { error("resume", "entities.json", t); }
    }

    // ------------------------------------------------------------------ LOOT_TABLES
    private void lootTables() {
        if (have("loot_tables.json")) { advance(Phase.RECIPES); return; }
        LootDataManager ld = server.getLootData();
        Gson lootGson = LootDataType.TABLE.parser();
        List<ResourceLocation> keys = new ArrayList<>(ld.getKeys(LootDataType.TABLE));
        keys.sort(null);
        JsonArray arr = new JsonArray();
        for (ResourceLocation k : keys) {
            current = k.toString();
            JsonObject o = new JsonObject();
            o.addProperty("id", current);
            JsonElement json = null;
            try { json = lootGson.toJsonTree(ld.getLootTable(k)); }
            catch (Throwable th) {
                o.addProperty("serializeError", th.toString());
                json = rawLootJson(k); // fall back to the datapack file as written
                if (json != null) o.addProperty("source", "datapack file (serializer failed)");
            }
            if (json != null) {
                for (Map.Entry<String, JsonElement> en : Stats.lootRefs(json).entrySet()) o.add(en.getKey(), en.getValue());
                o.add("json", json);
            }
            arr.add(o);
        }
        write("loot_tables.json", arr);
        advance(Phase.RECIPES);
    }

    private JsonElement rawLootJson(ResourceLocation k) { return rawJson("loot_tables", k); }

    /** A datapack JSON file as written (loot tables, recipes), or null. */
    private JsonElement rawJson(String folder, ResourceLocation k) {
        try {
            Optional<Resource> res = server.getResourceManager().getResource(new ResourceLocation(k.getNamespace(), folder + "/" + k.getPath() + ".json"));
            if (res.isEmpty()) return null;
            try (Reader r = res.get().openAsReader()) { return JsonParser.parseReader(r); }
        } catch (Throwable t) { return null; }
    }

    // ------------------------------------------------------------------ RECIPES
    private void recipes() {
        if (have("recipes.json")) { advance(Phase.KILLS); return; }
        JsonArray arr = new JsonArray();
        for (Recipe<?> r : server.getRecipeManager().getRecipes()) {
            current = r.getId().toString();
            try {
                JsonObject rec = Stats.recipe(r, server.registryAccess());
                if (rec.getAsJsonArray("inputs").size() == 0) {
                    // the recipe class reports no ingredients: read them from the datapack file instead
                    JsonElement json = rawJson("recipes", r.getId());
                    if (json != null) {
                        JsonArray inputs = Stats.inputsFromJson(json);
                        if (inputs.size() > 0) { rec.add("inputs", inputs); rec.addProperty("inputsFrom", "datapack json"); }
                    }
                }
                arr.add(rec);
            } catch (Throwable th) { error("recipe", current, th); }
        }
        write("recipes.json", arr);
        advance(Phase.KILLS);
    }

    // ------------------------------------------------------------------ KILLS
    private void killsTick() {
        if (kills == null) {
            if (!opt.kills || have("kills.json")) { advance(Phase.DONE); finish(); return; }
            List<KillTest.Candidate> q = new ArrayList<>();
            List<EntityType<?>> all = new ArrayList<>(ForgeRegistries.ENTITY_TYPES.getValues());
            all.sort(Comparator.comparing(Stats::id));
            for (EntityType<?> t : all) {
                String id = Stats.id(t);
                if (opt.skip.contains(id) || "minecraft:player".equals(id)) continue;
                JsonObject s = live.get(id);
                boolean ok = s != null && s.has("ok") && s.get("ok").getAsBoolean();
                if (opt.killExtra.contains(id) || (ok && bossLike(t, s))) q.add(new KillTest.Candidate(id, t, null));
            }
            // datapack bosses: vanilla mobs summoned with boss stats by .mcfunction files (e.g. Ultris)
            JsonArray dpOut = new JsonArray();
            int dp = 0;
            try {
                for (DatapackBosses.Boss b : DatapackBosses.scan(server, opt.killMinHealth, dpOut)) {
                    if (opt.skip.contains(b.id())) continue;
                    EntityType<?> t = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation(b.type()));
                    q.add(new KillTest.Candidate(b.id(), t, b));
                    dp++;
                }
            } catch (Throwable th) { error("datapack_scan", "functions", th); }
            write("datapack_bosses.json", dpOut);
            // resume after a crash or hang: bosses already trialled keep their records
            JsonArray earlier = new JsonArray();
            if (opt.resume && Files.isRegularFile(dir.resolve("kills.partial.json"))) {
                try (Reader r = Files.newBufferedReader(dir.resolve("kills.partial.json"), StandardCharsets.UTF_8)) { earlier = JsonParser.parseReader(r).getAsJsonArray(); }
                catch (Throwable t) { error("resume", "kills.partial.json", t); }
            }
            java.util.Set<String> doneIds = new java.util.HashSet<>();
            for (JsonElement el : earlier) doneIds.add(el.getAsJsonObject().get("id").getAsString());
            q.removeIf(c -> doneIds.contains(c.id()));
            kills = new KillTest(server, level, player, opt, q, center);
            earlier.forEach(kills.out::add);
            killsWritten = kills.out.size();
            DivineProbe.LOG.info("divine_probe: kill test of {} boss candidates ({} from datapack functions, {} already done)", q.size(), dp, doneIds.size());
        }
        total = kills.total();
        index = kills.done();
        current = kills.current;
        boolean finishedKills = kills.tick();
        if (kills.out.size() != killsWritten) { write("kills.partial.json", kills.out); killsWritten = kills.out.size(); }
        if (finishedKills) {
            write("kills.json", kills.out);
            advance(Phase.DONE);
            finish();
        }
    }

    void onDrops(LivingDropsEvent ev) {
        if (kills != null && phase == Phase.KILLS) kills.onDrops(ev.getEntity(), new ArrayList<>(ev.getDrops()));
    }

    void onHurt(LivingHurtEvent ev) {
        if (kills != null && phase == Phase.KILLS) kills.onHurt(ev.getEntity(), ev.getSource(), ev.getAmount());
    }

    void onJoin(EntityJoinLevelEvent ev) {
        Entity e = ev.getEntity();
        if (captureJoins && !(e instanceof Player)) extraJoins.add(e);
        if (kills != null && phase == Phase.KILLS) kills.onJoin(e);
    }

    // ------------------------------------------------------------------ output
    private void finish() {
        JsonObject s = new JsonObject();
        double total = (System.nanoTime() - start) / 1e9;
        if (opt.resume && Files.isRegularFile(dir.resolve("summary.json"))) {
            // a resumed dump: keep what the earlier sessions recorded
            try (Reader r = Files.newBufferedReader(dir.resolve("summary.json"), StandardCharsets.UTF_8)) {
                JsonObject old = JsonParser.parseReader(r).getAsJsonObject();
                JsonArray merged = old.has("errors") ? old.getAsJsonArray("errors") : new JsonArray();
                for (JsonElement e : errors) if (!merged.contains(e)) merged.add(e);
                errors.asList().clear();
                merged.forEach(errors::add);
                if (old.has("timingsSec")) for (Map.Entry<String, JsonElement> e : old.getAsJsonObject("timingsSec").entrySet()) if (!timings.has(e.getKey()) || timings.get(e.getKey()).getAsDouble() < 1) timings.add(e.getKey(), e.getValue());
                if (old.has("totalSec")) total += old.get("totalSec").getAsDouble();
            } catch (Throwable ignored) { }
        }
        s.add("timingsSec", timings);
        s.add("errors", errors);
        s.addProperty("totalSec", total);
        if (failure != null) s.addProperty("failure", failure);
        write("summary.json", s);
        DivineProbe.LOG.info("divine_probe: dump finished in {}s ({} errors) -> {}", (int) ((System.nanoTime() - start) / 1e9), errors.size(), dir);
    }

    private void error(String kind, String id, Throwable t) {
        JsonObject o = new JsonObject();
        o.addProperty("kind", kind);
        o.addProperty("id", id);
        o.addProperty("error", t.toString());
        errors.add(o);
    }

    private void writeStatus() {
        JsonObject s = new JsonObject();
        s.addProperty("phase", phase.name());
        s.addProperty("current", current);
        s.addProperty("index", index);
        s.addProperty("total", total);
        s.addProperty("done", phase == Phase.DONE);
        if (failure != null) s.addProperty("failure", failure);
        s.addProperty("elapsedSec", (int) ((System.nanoTime() - start) / 1e9));
        if (kills != null && phase == Phase.KILLS) s.add("batch", Stats.arr(kills.batchIds()));
        write("status.json", s);
    }

    private void write(String name, JsonElement el) {
        Path target = dir.resolve(name), tmp = dir.resolve(name + ".tmp");
        try {
            Files.writeString(tmp, gson.toJson(el), StandardCharsets.UTF_8);
            try { Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (IOException e) { Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING); }
        } catch (IOException e) {
            DivineProbe.LOG.warn("divine_probe: could not write {}: {}", target, e.toString());
        }
    }
}
