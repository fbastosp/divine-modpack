package divine.scaling;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The player's own power by stage (D-039): the same words and numbers as a mob's, for every player alike. Unlike a mob's it
 * follows the stages as they open: put on whoever is there when one does, and on whoever joins or comes back to life.
 * docs/systems/scaling.md, section 4.5.
 * <p>
 * The stats are the game's own modifiers, saved with the player: the game reads a player's health before anything of ours
 * runs, and would cut it to 20 if the extra hearts weren't there yet. What a player deals goes by the number in force as it
 * lands (Deeds). Server thread.
 */
final class Players {
    /** "" (the start) or a stage -> stat or deed -> its number */
    private static Map<String, Map<String, Change>> said = Map.of();
    private static volatile Map<String, Change> now = Map.of();

    private Players() { }

    // ------------------------------------------------------------------ the design
    /** Reads {"from_start": {thing: number}, "by_stage": {stage: {thing: number}}} (null: none). What can't be read is left out and said. */
    static Map<String, Map<String, Change>> read(JsonObject o, List<String> problems) {
        Map<String, Map<String, Change>> out = new LinkedHashMap<>();
        if (o == null) return out;
        if (o.has("from_start")) out.put("", things("from the start", o.get("from_start"), problems));
        if (o.has("by_stage") && o.get("by_stage").isJsonObject())
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("by_stage").entrySet()) out.put(e.getKey(), things(e.getKey(), e.getValue(), problems));
        return out;
    }

    private static Map<String, Change> things(String where, JsonElement gives, List<String> problems) {
        if (gives.isJsonObject()) return Strengths.gives(gives.getAsJsonObject(), Strengths.PLAYER, where, problems);
        problems.add(where + ": a number for each thing was expected, got " + gives);
        return Map.of();
    }

    /** What is in force: for each thing, the last that says it, the start first and then the open stages in the order they opened (D-044). */
    static Map<String, Change> inForce(Map<String, Map<String, Change>> said, List<String> openInOrder) {
        Map<String, Change> out = new TreeMap<>(said.getOrDefault("", Map.of()));
        for (String stage : openInOrder) out.putAll(said.getOrDefault(stage, Map.of()));
        out.values().removeIf(Change::nothing);
        return out;
    }

    static void settings(JsonObject o, List<String> problems) { said = Map.copyOf(read(o, problems)); }

    /** The stages or the settings changed: every player follows. */
    static void follow(MinecraftServer server, List<String> openInOrder) {
        now = Map.copyOf(inForce(said, openInOrder));
        if (server != null) for (ServerPlayer p : server.getPlayerList().getPlayers()) give(p);
    }

    /** The server stopped (C-08). */
    static void forget() { now = Map.of(); }

    /** The number in force for one kind of what players do, or null. */
    static Change deed(String deed) { return now.get(deed); }

    // ------------------------------------------------------------------ on a player
    /** Puts on a player what is in force now, and takes off what no longer is. */
    static void give(ServerPlayer p) {
        float health = p.getHealth(), before = p.getMaxHealth();
        Map<Attribute, Change> want = new HashMap<>();
        now.forEach((what, c) -> {
            Attribute stat = Strengths.DEEDS.contains(what) ? null : Mobs.statOf(what);
            if (stat != null) want.put(stat, c);
        });
        for (Attribute stat : ForgeRegistries.ATTRIBUTES) {
            if (!p.getAttributes().hasAttribute(stat)) continue;
            AttributeInstance on = p.getAttribute(stat);
            if (on == null) continue;
            AttributeModifier has = on.getModifier(Change.MARK), should = want.containsKey(stat) ? want.get(stat).modifier() : null;
            if (has != null && should != null && has.getAmount() == should.getAmount() && has.getOperation() == should.getOperation()) continue;
            if (has != null) on.removeModifier(has);
            if (should != null) on.addPermanentModifier(should);
        }
        float after = p.getMaxHealth();
        if (after != before && health > 0) p.setHealth(healthAfter(health, before, after));
    }

    /** Back to life, or back from the End: a new player to the game, with none of the old one's stats. */
    static void again(ServerPlayer p, ServerPlayer was, boolean died) {
        give(p);
        if (!died && was.getHealth() > p.getHealth()) p.setHealth(was.getHealth()); // the game had cut it to what fits without ours
    }

    /** More hearts come full to who is at full health, empty to who is hurt; fewer take only what no longer fits. */
    static float healthAfter(float health, float oldMax, float newMax) { return health >= oldMax ? newMax : Math.min(health, newMax); }

    static String summary() { return now.isEmpty() ? "the player as the game has them" : "the player: " + now; }
}
