package divine.tools.probe;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;

import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bosses that are not entity types of their own: datapacks (Ultris, for one) summon vanilla mobs with custom
 * health, gear and loot from .mcfunction files. Every loaded function is scanned for {@code summon} commands
 * that look like a boss (max health at or above the threshold, plus a "boss" tag or a custom name); the kill
 * test then runs each command in its arena slot and treats the result like any other boss.
 */
final class DatapackBosses {
    private DatapackBosses() { }

    record Boss(String id, String type, String name, double maxHealth, String command, String function, String source) { }

    private static final Pattern SUMMON = Pattern.compile("summon\\s+([a-z0-9_.\\-]+:)?([a-z0-9_.\\-/]+)\\s+(\\S+)\\s+(\\S+)\\s+(\\S+)(?:\\s+(\\{.*))?$");
    private static final Pattern MAX_HEALTH = Pattern.compile("\\{[^{}]*?max_health[^{}]*?}");
    private static final Pattern BASE = Pattern.compile("Base\\s*:\\s*([0-9.]+)");
    private static final Pattern CUSTOM_NAME = Pattern.compile("CustomName\\s*:\\s*'([^']*)'|CustomName\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");
    private static final Pattern TEXT = Pattern.compile("\"(?:text|translate)\"\\s*:\\s*\"([^\"]+)\"|^\\s*\\\\?\"([^\"\\\\]+)\\\\?\"\\s*$");
    private static final Pattern TAGS = Pattern.compile("Tags\\s*:\\s*\\[([^\\]]*)]");
    private static final Pattern ABSORPTION = Pattern.compile("AbsorptionAmount\\s*:\\s*([0-9.]+)");
    static final double DECOY_ABSORPTION = 2000; // Ultris's clones carry 10,000+ absorption: decoys, not bosses

    @SuppressWarnings("unchecked")
    private static double defaultHealth(String type) {
        try {
            net.minecraft.world.entity.EntityType<?> t = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation(type));
            if (t == null || !net.minecraft.world.entity.ai.attributes.DefaultAttributes.hasSupplier(t)) return 0;
            return net.minecraft.world.entity.ai.attributes.DefaultAttributes.getSupplier((net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.LivingEntity>) t)
                    .getBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
        } catch (Throwable th) { return 0; }
    }

    static List<Boss> scan(MinecraftServer server, double minHealth, JsonArray out) {
        List<Boss> found = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Map<ResourceLocation, Resource> fns = server.getResourceManager().listResources("functions", p -> p.getPath().endsWith(".mcfunction"));
        List<ResourceLocation> keys = new ArrayList<>(fns.keySet());
        keys.sort(null);
        for (ResourceLocation key : keys) {
            String fn = key.getNamespace() + ":" + key.getPath().substring("functions/".length(), key.getPath().length() - ".mcfunction".length());
            Resource res = fns.get(key);
            try (BufferedReader r = res.openAsReader()) {
                String line;
                while ((line = r.readLine()) != null) {
                    int at = line.lastIndexOf("summon ");
                    if (at < 0 || line.trim().startsWith("#")) continue;
                    Matcher m = SUMMON.matcher(line.substring(at).trim());
                    if (!m.find()) continue;
                    String type = (m.group(1) == null ? "minecraft:" : m.group(1)) + m.group(2);
                    String nbt = m.group(6) == null ? "" : m.group(6);
                    double hp = -1;
                    Matcher mh = MAX_HEALTH.matcher(nbt);
                    if (mh.find()) { Matcher mb = BASE.matcher(mh.group()); if (mb.find()) hp = Double.parseDouble(mb.group(1)); }
                    if (hp < 0) hp = defaultHealth(type); // no max_health override: the mob type's own health
                    Matcher ma = ABSORPTION.matcher(nbt);
                    double absorption = ma.find() ? Double.parseDouble(ma.group(1)) : 0;
                    if (absorption > DECOY_ABSORPTION) continue; // invulnerable clones and illusions, not fights
                    hp += absorption; // e.g. Ultris's Giant: 300 absorption
                    String name = customName(nbt);
                    Matcher mt = TAGS.matcher(nbt);
                    String tags = mt.find() ? mt.group(1) : "";
                    boolean bossy = tags.toLowerCase(Locale.ROOT).contains("boss") || name != null;
                    if (hp < minHealth || !bossy) continue;
                    String dedupe = type + "|" + (name != null ? name : tags);
                    if (!seen.add(dedupe)) continue;
                    String id = "datapack:" + fn;
                    Boss b = new Boss(id, type, name != null ? name : fn.substring(fn.lastIndexOf('/') + 1), hp,
                            "summon " + type + " ~ ~ ~ " + nbt, fn, res.sourcePackId());
                    found.add(b);
                    JsonObject o = new JsonObject();
                    o.addProperty("id", b.id()); o.addProperty("type", b.type()); o.addProperty("name", b.name());
                    o.addProperty("maxHealth", b.maxHealth()); o.addProperty("function", b.function()); o.addProperty("source", b.source());
                    o.addProperty("command", b.command().length() > 2000 ? b.command().substring(0, 2000) + "..." : b.command());
                    out.add(o);
                }
            } catch (Throwable t) {
                DivineProbe.LOG.debug("divine_probe: could not read function {}: {}", key, t.toString());
            }
        }
        return found;
    }

    static String customName(String nbt) {
        Matcher m = CUSTOM_NAME.matcher(nbt);
        if (!m.find()) return null;
        String raw = m.group(1) != null ? m.group(1) : m.group(2).replace("\\\"", "\"");
        Matcher t = TEXT.matcher(raw);
        if (t.find()) return t.group(1) != null ? t.group(1) : t.group(2);
        return raw.replaceAll("[{}\"\\\\]", "").trim();
    }
}
