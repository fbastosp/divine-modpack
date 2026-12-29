package divine.worldgen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import divine.worldgen.mixin.LevelSpawnersAccessor;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.VillageSiege;
import net.minecraft.world.entity.npc.CatSpawner;
import net.minecraft.world.entity.npc.WanderingTraderSpawner;
import net.minecraft.world.level.CustomSpawner;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.PatrolSpawner;
import net.minecraft.world.level.levelgen.PhantomSpawner;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraftforge.event.level.SleepFinishedTimeEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.function.Function;

/**
 * What an overworld copy has in common with the overworld beyond its land (D-094): what the game's own code gives the
 * overworld alone, by its name. Each is a setting of the copy ("as_overworld" in its entry), on unless it says false:
 * a copy is a whole overworld until its design takes something out.
 * <ul>
 * <li><b>Mobs that come by themselves</b> (phantoms, patrols, village cats, zombie sieges, the wandering trader): the
 * game hands the overworld one spawner of each and every other dimension none. A copy gets its own, the game's very
 * classes, in the level's own list, so they run at the same point of its tick, under the same game rules, and whoever
 * looks for them (another mod, a later mend of one of them) finds them where the overworld's are.</li>
 * <li><b>Sleep:</b> every dimension shows the overworld's clock and weather, but only the overworld can set them, so a
 * night slept through in a copy went on. Its end is passed on to the overworld.</li>
 * <li><b>Nether portals:</b> whether one can be lit (BaseFireBlockMixin). Where it leads is the game's: from the Nether
 * always back to the overworld (the owner's choice, D-094).</li>
 * </ul>
 * Only copies: every other dimension stays as the game has it. The settings are read with the rules and change with a
 * reload; what a tick runs is settled then, so a tick asks nothing. Server thread; {@link #has} from any thread.
 */
public final class AsOverworld {
    /** What can be switched, by its name in the settings; `spawner`: how the game's own is made, for those that are one, in the overworld's order. */
    public enum Part {
        SLEEP("sleep", null),
        PHANTOMS("phantoms", level -> new PhantomSpawner()),
        PATROLS("patrols", level -> new PatrolSpawner()),
        CATS("cats", level -> new CatSpawner()),
        SIEGES("sieges", level -> new VillageSiege()),
        WANDERING_TRADER("wandering_trader", level -> new WanderingTraderSpawner(TraderClock.of(level))),
        NETHER_PORTALS("nether_portals", null);

        final String key;
        private final Function<ServerLevel, CustomSpawner> spawner;

        Part(String key, Function<ServerLevel, CustomSpawner> spawner) { this.key = key; this.spawner = spawner; }
    }

    static final String KEY = "as_overworld";
    static final Set<Part> ALL = Collections.unmodifiableSet(EnumSet.allOf(Part.class));

    /** each copy's parts that are on, as last read; a finished map, swapped whole (C-04) */
    private static volatile Map<ResourceKey<Level>, Set<Part>> on = Map.of();

    /**
     * The spawners given to each loaded copy, made when first wanted and kept while its level is loaded: one switched off
     * and on again goes on from where it was. Forgotten with the level (C-08).
     */
    private static final Map<ServerLevel, Map<Part, CustomSpawner>> GIVEN = new HashMap<>();

    private AsOverworld() { }

    /** A copy's "as_overworld" entry: every part is on unless the entry says false. What can't be read is said and left on. Pure. */
    static Set<Part> parse(String id, JsonObject copy) {
        if (!copy.has(KEY)) return ALL;
        if (!copy.get(KEY).isJsonObject()) {
            DivineWorldgen.LOG.error("divine_worldgen: copy '{}': \"{}\" must be a list of names with true or false, like {\"phantoms\": false}; everything stays on", id, KEY);
            return ALL;
        }
        EnumSet<Part> out = EnumSet.allOf(Part.class);
        for (Map.Entry<String, JsonElement> e : copy.getAsJsonObject(KEY).entrySet()) {
            Part part = Arrays.stream(Part.values()).filter(p -> p.key.equals(e.getKey())).findFirst().orElse(null);
            JsonElement v = e.getValue();
            if (part == null) DivineWorldgen.LOG.error("divine_worldgen: copy '{}': \"{}\" has no \"{}\"; it knows {}", id, KEY, e.getKey(), names(ALL));
            else if (!v.isJsonPrimitive() || !v.getAsJsonPrimitive().isBoolean()) DivineWorldgen.LOG.error("divine_worldgen: copy '{}': \"{}\" is true or false, not {}; it stays on", id, part.key, v);
            else if (!v.getAsBoolean()) out.remove(part);
        }
        return Collections.unmodifiableSet(out);
    }

    /** The settings, with the rules (at the server's start and at a reload): the copies loaded now follow at once. A line for the log. */
    static String load(List<Copies.Copy> copies) {
        Map<ResourceKey<Level>, Set<Part>> read = new HashMap<>();
        StringJoiner without = new StringJoiner("; ");
        for (Copies.Copy c : copies) {
            read.put(c.key(), c.asOverworld());
            EnumSet<Part> off = EnumSet.allOf(Part.class);
            off.removeAll(c.asOverworld());
            if (!off.isEmpty()) without.add(c.id() + " without " + names(off));
        }
        on = Map.copyOf(read);
        GIVEN.keySet().forEach(AsOverworld::give);
        return copies.isEmpty() ? "no copies" : "copies as the overworld" + (without.length() == 0 ? "" : ": " + without);
    }

    /** Whether this dimension is a copy with this part on. False for the overworld itself and every other dimension. Any thread. */
    public static boolean has(ResourceKey<Level> dim, Part part) {
        Set<Part> parts = on.get(dim);
        return parts != null && parts.contains(part);
    }

    /** A copy's level is loaded: it gets its spawners, before its first tick. */
    static void attach(ServerLevel level) {
        if (!Copies.isCopy(level.dimension())) return;
        GIVEN.put(level, new EnumMap<>(Part.class));
        give(level);
    }

    static void detach(ServerLevel level) { GIVEN.remove(level); }

    /** The level's list as it was without ours, and ours after it. */
    private static void give(ServerLevel level) {
        Map<Part, CustomSpawner> mine = GIVEN.get(level);
        LevelSpawnersAccessor list = (LevelSpawnersAccessor) level;
        List<CustomSpawner> now = new ArrayList<>(list.divine$customSpawners());
        now.removeAll(mine.values());
        for (Part p : Part.values())
            if (p.spawner != null && has(level.dimension(), p)) now.add(mine.computeIfAbsent(p, x -> x.spawner.apply(level)));
        list.divine$setCustomSpawners(List.copyOf(now));
    }

    /**
     * Everyone in a dimension has slept, and the game is about to set its clock: in a copy that does nothing, so the
     * overworld's is set here, to the time every other listener settled on (last in line), and its rain ends as the
     * game's own does. Who has to sleep is the game's rule too: the players of that dimension. Server thread.
     */
    static void slept(SleepFinishedTimeEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !has(level.dimension(), Part.SLEEP)) return;
        MinecraftServer server = level.getServer();
        server.overworld().setDayTime(e.getNewTime());
        if (!level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE) || !level.isRaining()) return;
        ServerLevelData weather = server.getWorldData().overworldData();
        weather.setRainTime(0);
        weather.setRaining(false);
        weather.setThunderTime(0);
        weather.setThundering(false);
    }

    private static String names(Set<Part> parts) {
        StringJoiner out = new StringJoiner(", ");
        parts.forEach(p -> out.add(p.key));
        return out.toString();
    }

    /** For the command: what each copy has on, what runs in it, and when its trader is next due. */
    static String describe(MinecraftServer server) {
        StringJoiner out = new StringJoiner("; ");
        for (ServerLevel level : server.getAllLevels()) {
            Set<Part> parts = on.get(level.dimension());
            if (parts == null) continue;
            StringJoiner running = new StringJoiner(", ");
            ((LevelSpawnersAccessor) level).divine$customSpawners().forEach(s -> running.add(s.getClass().getSimpleName()));
            out.add(level.dimension().location() + ": " + (parts.isEmpty() ? "nothing of the overworld's" : names(parts)) + "; its spawners: "
                    + (running.length() == 0 ? "none" : running) + (parts.contains(Part.WANDERING_TRADER) ? "; " + TraderClock.describe(level) : ""));
        }
        return out.length() == 0 ? "no copies in this world" : out.toString();
    }
}
