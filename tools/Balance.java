// Balance.java - offline balance analysis of a dump by the probe of divine_tools (tools\balance.ps1 runs it).
//
// Usage:  java tools/Balance.java report <rawDir> <outDir> [--stages <stages.yaml>]
//
// Reads the probe's JSON (meta, items, entities, loot_sim, loot_tables, recipes, kills) and writes:
//   README.md        what was measured, how, and the run's facts (mods, client-only jars, errors)
//   mobs.csv         every living entity: health, armor, melee damage, speed, xp, loot table
//   bosses.md        boss table (boss tag or boss bar) with their top drops, and every other creature with 30+ health
//   weapons.csv      every melee weapon: player damage per hit, attack speed, DPS, durability, tier
//   armor.csv        every armor piece: armor, toughness, knockback resistance, durability
//   gear.md          best weapon and armor set per mod, vanilla reference tiers
//   boss-loot.md     what each boss drops (simulated loot table + real kill test) and what that crafts into
//   curve.md         (with --stages) per stage: available gear vs the stage's bosses, hits to kill / hits to
//                    die, walls, spikes and dips across stages
// Combat model (Minecraft 1.20.1): player base attack 1 + weapon modifiers; armor and toughness reduce damage
// with CombatRules.getDamageAfterAbsorb; mob melee = attack_damage attribute + held weapon; difficulty scales
// mob damage to players (easy: min(d/2+1, d), normal: d, hard: 1.5d). Not modelled: special attacks,
// projectiles, damage caps, immunity phases, set bonuses, enchantment effects beyond sharpness/protection.

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import java.util.stream.*;

public class Balance {

    // ================================================================== model
    static final class Mob {
        String id, name, ns, category, lootTable, mobType, cls, error, skipped, bossBarName, mainhand;
        boolean living, bossTag, bossBar, spawned, datapack;
        double hp, armor, tough, attack = Double.NaN, weaponBonus, speed, kb, follow, xp;
        Map<String, Double> defaults = new TreeMap<>(), values = new TreeMap<>();
        // arena trial (measured hits on a target dummy; NaN = not measured / never hit)
        int hits = -1; double hitMedian = Double.NaN, hitMax = Double.NaN, hitDps = Double.NaN, firstHitSec = Double.NaN, minionMax = Double.NaN;
        String hitTypes = "", summoned = "", minions = "";
        boolean boss() { return bossTag || bossBar || datapack; }
        double melee() { return Double.isNaN(attack) ? Double.NaN : attack + weaponBonus; }
        boolean measured() { return hits > 0 && !Double.isNaN(hitMedian) && hitMax >= 1; }
        /**
         * The hit used for "hits to die": the measured typical (median) hit when the arena saw real hits, else the
         * melee stat. A median under 1 is mostly status-effect or pull ticks, so then the bigger of the two counts.
         */
        double typicalHit() {
            if (!measured()) return melee();
            if (hitMedian >= 1) return hitMedian;
            double mel = melee();
            return Double.isNaN(mel) ? hitMax : Math.max(mel, hitMedian);
        }
        double bigHit() { return measured() ? Math.max(hitMax, typicalHit()) : melee(); }
        String label() { return (name != null ? name : id); }
    }

    static final class Gear {
        String id, name, ns, cls, rarity, slot, material, tierName;
        Set<String> kinds = new TreeSet<>();
        int durability, enchant, tierLevel = -1;
        double dmg = 1, speed = 4, dps, armor, tough, kb;
        boolean melee, armorPiece;
        Map<String, String> other = new TreeMap<>(); // non-combat modifiers, for notes
        String label() { return name != null ? name : id; }
    }

    static final class Rec {
        String id, type, result; int count;
        List<Set<String>> inputs = new ArrayList<>(); List<Integer> counts = new ArrayList<>();
    }

    static final class Drop { double chance, avg; int max; int killCount; boolean code; }

    static Map<String, Object> meta = new LinkedHashMap<>(), summary = new LinkedHashMap<>(), run = new LinkedHashMap<>();
    static final Map<String, Mob> mobs = new TreeMap<>();
    static final Map<String, Gear> gear = new TreeMap<>();
    static final Map<String, String> itemNames = new HashMap<>();
    static final Set<String> allItems = new TreeSet<>();
    static final List<Rec> recipes = new ArrayList<>();
    static final Map<String, List<Rec>> producers = new HashMap<>(), consumers = new HashMap<>();
    static final Map<String, Map<String, Drop>> drops = new TreeMap<>();      // entity -> item -> drop
    static final Map<String, Map<String, Object>> killRecs = new TreeMap<>();
    static final Map<String, Set<String>> tableItems = new TreeMap<>();      // loot table -> items
    static final Map<String, String> modNames = new HashMap<>();
    static final Map<String, Set<String>> mobSources = new HashMap<>();      // item -> non-boss mobs that drop it
    static final Map<String, Set<String>> bossSources = new HashMap<>();     // item -> bosses that drop it
    static final Map<String, Set<String>> chestSources = new HashMap<>();    // item -> chest/gameplay tables
    static final Map<String, Set<String>> mobDims = new HashMap<>();         // mob -> dimensions it spawns in naturally

    /** What a stage keeps out of reach: items (and anything crafted from them), mobs (their drops), loot tables. */
    record Locks(Predicate<String> item, Predicate<String> mob, Predicate<String> table) { }
    static final Locks NO_LOCKS = new Locks(x -> false, x -> false, x -> false);

    static final String ATK = "minecraft:generic.attack_damage", SPD = "minecraft:generic.attack_speed", ARM = "minecraft:generic.armor",
            TGH = "minecraft:generic.armor_toughness", KBR = "minecraft:generic.knockback_resistance", HP = "minecraft:generic.max_health",
            MOV = "minecraft:generic.movement_speed", FOL = "minecraft:generic.follow_range";

    public static void main(String[] args) throws Exception {
        if (args.length < 3 || !args[0].equals("report")) { System.err.println("usage: java Balance.java report <rawDir> <outDir> [--stages <file>]"); System.exit(2); }
        Path raw = Paths.get(args[1]), out = Paths.get(args[2]);
        String stages = null;
        for (int i = 3; i < args.length - 1; i++) if (args[i].equals("--stages")) stages = args[i + 1];
        Files.createDirectories(out);
        load(raw);
        writeStats(out);
        writeLoot(out);
        String curveSummary = stages != null ? writeCurve(out, Paths.get(stages)) : null;
        writeProgressionItems(out); // after the curve: stage-file bosses count as bosses there
        writeReadme(out, curveSummary);
        System.out.println("reports written to " + out);
    }

    // ================================================================== loading
    @SuppressWarnings("unchecked")
    static <T> T read(Path raw, String file, T def) throws IOException {
        Path p = raw.resolve(file);
        if (!Files.exists(p)) { System.out.println("missing " + file + " (skipped)"); return def; }
        return (T) Json.parse(Files.readString(p, StandardCharsets.UTF_8));
    }

    static String s(Object o) { return o == null ? null : String.valueOf(o); }
    static double d(Object o) { return o instanceof Number ? ((Number) o).doubleValue() : Double.NaN; }
    static double d(Object o, double def) { double v = d(o); return Double.isNaN(v) ? def : v; }
    static boolean b(Object o) { return Boolean.TRUE.equals(o); }
    @SuppressWarnings("unchecked") static Map<String, Object> m(Object o) { return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<>(); }
    @SuppressWarnings("unchecked") static List<Object> l(Object o) { return o instanceof List ? (List<Object>) o : new ArrayList<>(); }
    static String ns(String id) { int c = id.indexOf(':'); return c < 0 ? "minecraft" : id.substring(0, c); }

    static void load(Path raw) throws IOException {
        meta = read(raw, "meta.json", new LinkedHashMap<>());
        summary = read(raw, "summary.json", new LinkedHashMap<>());
        run = read(raw, "run.json", new LinkedHashMap<>());
        for (Object o : l(meta.get("mods"))) { Map<String, Object> mm = m(o); modNames.put(s(mm.get("id")), s(mm.get("name"))); }

        for (Object o : l(read(raw, "items.json", new ArrayList<>()))) {
            Map<String, Object> it = m(o);
            String id = s(it.get("id"));
            allItems.add(id);
            if (it.get("name") != null) itemNames.put(id, s(it.get("name")));
            Gear g = new Gear();
            g.id = id; g.name = s(it.get("name")); g.ns = ns(id); g.cls = s(it.get("class")); g.rarity = s(it.get("rarity"));
            for (Object k : l(it.get("kinds"))) g.kinds.add(s(k));
            g.durability = (int) d(it.get("durability"), 0); g.enchant = (int) d(it.get("enchantability"), 0);
            Map<String, Object> tier = m(it.get("tier"));
            if (!tier.isEmpty()) { g.tierName = s(tier.get("name")); g.tierLevel = (int) d(tier.get("level"), -1); }
            Map<String, Object> mods = m(it.get("modifiers"));
            double[] atk = mod(l(mods.get("mainhand")), ATK), spd = mod(l(mods.get("mainhand")), SPD);
            if (atk[0] > 0 || atk[1] != 0 || atk[2] != 1) {
                g.dmg = (1 + atk[0]) * (1 + atk[1]) * atk[2];
                g.speed = (4 + spd[0]) * (1 + spd[1]) * spd[2];
                g.melee = atk[0] > 0;
                g.dps = g.dmg * hitRate(g.speed);
            }
            Map<String, Object> armor = m(it.get("armor"));
            String slot = armor.isEmpty() ? null : s(armor.get("slot"));
            if (slot == null) for (String sl : new String[]{"head", "chest", "legs", "feet"}) if (mod(l(mods.get(sl)), ARM)[0] > 0) { slot = sl; break; }
            if (slot != null) {
                g.slot = slot;
                g.armor = mod(l(mods.get(slot)), ARM)[0];
                g.tough = mod(l(mods.get(slot)), TGH)[0];
                g.kb = mod(l(mods.get(slot)), KBR)[0];
                g.material = armor.isEmpty() ? null : s(armor.get("material"));
                g.armorPiece = g.armor > 0 || g.tough > 0;
            }
            for (Map.Entry<String, Object> e : mods.entrySet()) for (Object mo : l(e.getValue())) {
                Map<String, Object> mm = m(mo);
                String attr = s(mm.get("attr"));
                if (attr.equals(ATK) || attr.equals(SPD) || attr.equals(ARM) || attr.equals(TGH) || attr.equals(KBR)) continue;
                g.other.put(e.getKey() + " " + attr.replace("minecraft:generic.", ""), fmt(d(mm.get("amount"))) + ("addition".equals(mm.get("op")) ? "" : " (" + mm.get("op") + ")"));
            }
            if (g.melee || g.armorPiece || g.kinds.contains("bow") || g.kinds.contains("crossbow") || g.kinds.contains("ranged")) gear.put(id, g);
        }

        for (Object o : l(read(raw, "entities.json", new ArrayList<>()))) {
            Map<String, Object> e = m(o);
            Mob mb = new Mob();
            mb.id = s(e.get("id")); mb.name = s(e.get("name")); mb.ns = ns(mb.id); mb.category = s(e.get("category"));
            mb.living = b(e.get("living")); mb.bossTag = b(e.get("bossTag")); mb.skipped = s(e.get("skipped")); mb.error = s(e.get("error"));
            for (Map.Entry<String, Object> a : m(e.get("defaults")).entrySet()) mb.defaults.put(a.getKey(), d(a.getValue()));
            mb.lootTable = s(e.get("defaultLootTable"));
            Map<String, Object> sp = m(e.get("spawned"));
            if (b(sp.get("ok"))) {
                mb.spawned = true;
                // absorption counts as health the player has to chew through
                mb.cls = s(sp.get("class")); mb.hp = d(sp.get("maxHealth"), 0) + d(sp.get("absorption"), 0); mb.mobType = s(sp.get("mobType"));
                mb.bossBar = b(sp.get("bossBar")); mb.bossBarName = s(sp.get("bossBarName")); mb.xp = d(sp.get("xpReward"), 0);
                if (sp.get("lootTable") != null) mb.lootTable = s(sp.get("lootTable"));
                for (Map.Entry<String, Object> a : m(sp.get("attributes")).entrySet()) mb.values.put(a.getKey(), d(m(a.getValue()).get("value")));
                mb.mainhand = s(m(sp.get("equipment")).get("mainhand"));
            } else if (!sp.isEmpty()) {
                mb.error = s(sp.get("error"));
                mb.values.putAll(mb.defaults);
                mb.hp = d(mb.defaults.get(HP), 0);
            } else {
                mb.values.putAll(mb.defaults);
                mb.hp = d(mb.defaults.get(HP), 0);
            }
            mb.armor = d(mb.values.get(ARM), 0); mb.tough = d(mb.values.get(TGH), 0); mb.kb = d(mb.values.get(KBR), 0);
            mb.speed = d(mb.values.get(MOV), 0); mb.follow = d(mb.values.get(FOL), 0);
            if (mb.values.containsKey(ATK)) mb.attack = mb.values.get(ATK);
            mobs.put(mb.id, mb);
        }
        // held weapons add their damage to the mob's melee (read before the first tick, so not in the attribute yet)
        for (Mob mb : mobs.values()) if (mb.mainhand != null && gear.containsKey(mb.mainhand)) mb.weaponBonus = gear.get(mb.mainhand).dmg - 1;

        for (Object o : l(read(raw, "recipes.json", new ArrayList<>()))) {
            Map<String, Object> r = m(o);
            Rec rc = new Rec();
            rc.id = s(r.get("id")); rc.type = s(r.get("type")); rc.result = s(r.get("result")); rc.count = (int) d(r.get("count"), 1);
            for (Object in : l(r.get("inputs"))) {
                Set<String> alts = new LinkedHashSet<>();
                for (Object x : l(m(in).get("items"))) alts.add(s(x));
                if (!alts.isEmpty()) { rc.inputs.add(alts); rc.counts.add((int) d(m(in).get("count"), 1)); }
            }
            if (rc.result == null) continue;
            recipes.add(rc);
            producers.computeIfAbsent(rc.result, k -> new ArrayList<>()).add(rc);
            Set<String> used = new HashSet<>();
            for (Set<String> alts : rc.inputs) used.addAll(alts);
            for (String u : used) consumers.computeIfAbsent(u, k -> new ArrayList<>()).add(rc);
        }

        for (Object o : l(read(raw, "loot_tables.json", new ArrayList<>()))) {
            Map<String, Object> t = m(o);
            Set<String> its = new TreeSet<>();
            for (Object x : l(t.get("items"))) its.add(s(x));
            for (Object x : l(t.get("tagItems"))) its.add(s(x));
            tableItems.put(s(t.get("id")), its);
        }
        for (Object o : l(read(raw, "loot_sim.json", new ArrayList<>()))) {
            Map<String, Object> ls = m(o);
            Map<String, Drop> dm = drops.computeIfAbsent(s(ls.get("id")), k -> new TreeMap<>());
            for (Map.Entry<String, Object> e : m(ls.get("drops")).entrySet()) {
                Drop dr = dm.computeIfAbsent(e.getKey(), k -> new Drop());
                dr.chance = d(m(e.getValue()).get("chance"), 0); dr.avg = d(m(e.getValue()).get("avg"), 0); dr.max = (int) d(m(e.getValue()).get("max"), 0);
            }
        }
        for (Object o : l(read(raw, "kills.json", new ArrayList<>()))) {
            Map<String, Object> k = m(o);
            String id = s(k.get("id"));
            Map<String, Object> dp = m(k.get("datapack"));
            if (!dp.isEmpty() && d(m(k.get("stats")).get("absorption"), 0) > 2000) { decoys.add(id); continue; } // invulnerable clones, not fights
            killRecs.put(id, k);
            if (!dp.isEmpty() && !mobs.containsKey(id)) {
                // a datapack boss (a vanilla mob summoned with boss stats): its record comes from the summoned instance
                Mob mb = new Mob();
                mb.id = id; mb.name = s(dp.get("name")); mb.datapack = true; mb.living = true; mb.category = "datapack";
                String fn = s(dp.get("function"));
                mb.ns = "datapack:" + (fn == null ? "?" : ns(fn));
                Map<String, Object> st = m(k.get("stats"));
                mb.spawned = !st.isEmpty();
                mb.hp = d(st.get("maxHealth"), d(k.get("maxHealth"), 0)) + d(st.get("absorption"), 0);
                mb.mobType = s(st.get("mobType")); mb.cls = s(st.get("class")) + " (" + s(dp.get("type")) + ")";
                mb.lootTable = s(st.get("lootTable"));
                for (Map.Entry<String, Object> a : m(st.get("attributes")).entrySet()) mb.values.put(a.getKey(), d(m(a.getValue()).get("value")));
                mb.mainhand = s(m(st.get("equipment")).get("mainhand"));
                mb.armor = d(st.get("armor"), d(mb.values.get(ARM), 0)); mb.tough = d(mb.values.get(TGH), 0); mb.kb = d(mb.values.get(KBR), 0);
                mb.speed = d(mb.values.get(MOV), 0); mb.follow = d(mb.values.get(FOL), 0);
                if (mb.values.containsKey(ATK)) mb.attack = mb.values.get(ATK);
                if (mb.mainhand != null && gear.containsKey(mb.mainhand)) mb.weaponBonus = gear.get(mb.mainhand).dmg - 1;
                mobs.put(id, mb);
            }
            Map<String, Object> arena = m(k.get("arena"));
            Mob am = mobs.get(id);
            if (am != null && !arena.isEmpty()) {
                am.hits = (int) d(arena.get("hits"), 0);
                am.hitMedian = d(arena.get("median")); am.hitMax = d(arena.get("max")); am.hitDps = d(arena.get("dps")); am.firstHitSec = d(arena.get("firstHitSec"));
                am.hitTypes = m(arena.get("types")).entrySet().stream().map(e -> e.getKey() + " " + fmt(d(m(e.getValue()).get("hits"))) + "x max " + fmt(d(m(e.getValue()).get("max")))).collect(Collectors.joining(", "));
                am.summoned = m(arena.get("summoned")).entrySet().stream().map(e -> e.getKey() + " x" + fmt(d(e.getValue()))).collect(Collectors.joining(", "));
                Map<String, Object> others = m(arena.get("otherAttackers"));
                am.minions = others.entrySet().stream().map(e -> e.getKey() + " " + fmt(d(m(e.getValue()).get("hits"))) + "x max " + fmt(d(m(e.getValue()).get("max")))).collect(Collectors.joining(", "));
                am.minionMax = others.values().stream().mapToDouble(v -> d(m(v).get("max"), 0)).max().orElse(Double.NaN);
            }
            Map<String, Drop> dm = drops.computeIfAbsent(id, x -> new TreeMap<>());
            Map<String, Object> seen = new LinkedHashMap<>(m(k.get("drops")));
            for (Map.Entry<String, Object> e : m(k.get("laterItems")).entrySet()) seen.merge(e.getKey(), e.getValue(), (a, bb) -> d(a) + d(bb));
            for (Object c : l(k.get("containers"))) for (Map.Entry<String, Object> e : m(m(c).get("items")).entrySet()) seen.merge(e.getKey(), e.getValue(), (a, bb) -> d(a) + d(bb));
            for (Map.Entry<String, Object> e : seen.entrySet()) {
                Drop dr = dm.get(e.getKey());
                if (dr == null) { dr = new Drop(); dr.code = true; dm.put(e.getKey(), dr); }
                dr.killCount += (int) d(e.getValue(), 0);
            }
        }
        Map<String, Object> sp = m(read(raw, "spawns.json", new LinkedHashMap<>()).get("mobs"));
        for (Map.Entry<String, Object> e : sp.entrySet()) {
            Set<String> ds = new TreeSet<>();
            for (Object x : l(m(e.getValue()).get("dimensions"))) ds.add(s(x));
            mobDims.put(e.getKey(), ds);
        }
        rebuildSources();
    }

    /**
     * Where each item comes from: chest and gameplay loot tables, ordinary mob drops, boss drops, and boss reward
     * tables. A loot table named after a boss (a path segment equal to the boss's id, like Blue Skies'
     * loot_bags/arachnarch/rare) is that boss's reward, not free loot. Call again when the boss set changes.
     */
    static void rebuildSources() {
        bossSources.clear();
        mobSources.clear();
        chestSources.clear();
        rewardTables.clear();
        Map<String, List<Mob>> bossesByNs = new HashMap<>();
        for (Mob mb : mobs.values()) if (mb.living && isBossFor(mb) && !mb.datapack) bossesByNs.computeIfAbsent(mb.ns, k -> new ArrayList<>()).add(mb);
        for (Map.Entry<String, Set<String>> t : tableItems.entrySet()) {
            String tid = t.getKey();
            if (tid.contains(":entities/") || tid.contains(":blocks/")) continue; // mob drops come from the drop data below
            String path = tid.substring(tid.indexOf(':') + 1);
            Mob owner = null;
            for (Mob mb : bossesByNs.getOrDefault(ns(tid), List.of())) {
                String bp = mb.id.substring(mb.id.indexOf(':') + 1);
                if (bp.length() < 4) continue;
                for (String seg : path.split("/")) if (seg.equals(bp) || seg.startsWith(bp + "_")) { owner = mb; break; }
                if (owner != null) break;
            }
            if (owner != null) {
                rewardTables.computeIfAbsent(owner.id, k -> new TreeSet<>()).add(tid);
                for (String it : t.getValue()) bossSources.computeIfAbsent(it, k -> new TreeSet<>()).add(owner.id);
                continue;
            }
            if (bossReward(tid)) continue; // a reward chest of some boss: not free loot either
            for (String it : t.getValue()) chestSources.computeIfAbsent(it, k -> new TreeSet<>()).add(tid);
        }
        for (Map.Entry<String, Map<String, Drop>> e : drops.entrySet()) {
            Mob mb = mobs.get(e.getKey());
            boolean boss = mb != null && isBossFor(mb);
            for (Map.Entry<String, Drop> dr : e.getValue().entrySet()) {
                if (dr.getValue().chance <= 0 && dr.getValue().killCount <= 0) continue;
                (boss ? bossSources : mobSources).computeIfAbsent(dr.getKey(), k -> new TreeSet<>()).add(e.getKey());
            }
        }
    }

    /** Boss-reward chests: loot that only opens after a boss fight, so it doesn't count as a free source. */
    static boolean bossReward(String table) {
        String t = table.toLowerCase(Locale.ROOT);
        return t.contains("boss") || t.contains("reward") || t.contains("trophy") || t.contains("loot_bag");
    }

    static final Map<String, Set<String>> rewardTables = new TreeMap<>(); // boss -> loot tables named after it

    static final Set<String> extraBosses = new HashSet<>(); // stage-file bosses count as bosses even without a bar
    static final Set<String> everObtainable = new HashSet<>();
    static final Set<String> decoys = new TreeSet<>(); // datapack "bosses" with huge absorption: invulnerable clones
    static boolean isBossFor(Mob mb) { return mb.boss() || extraBosses.contains(mb.id); }

    /** [sum of additions, sum of multiply_base, product of (1 + multiply_total)] for one attribute. */
    static double[] mod(List<Object> list, String attr) {
        double add = 0, mb = 0, mt = 1;
        for (Object o : list) {
            Map<String, Object> mm = m(o);
            if (!attr.equals(mm.get("attr"))) continue;
            double a = d(mm.get("amount"), 0);
            String op = s(mm.get("op"));
            if ("multiply_base".equals(op)) mb += a; else if ("multiply_total".equals(op)) mt *= 1 + a; else add += a;
        }
        return new double[]{add, mb, mt};
    }

    // ================================================================== combat model
    /** Full-strength hits per second that count: a mob is immune for 10 ticks after each hit, so the rate caps at 2. */
    static double hitRate(double attackSpeed) { return Math.min(2.0, Math.max(0.1, attackSpeed)); }

    static double afterArmor(double dmg, double armor, double tough) {
        double f = 2.0 + tough / 4.0;
        double eff = Math.min(20.0, Math.max(armor * 0.2, armor - dmg / f));
        return dmg * (1.0 - eff / 25.0);
    }

    static double difficultyScale(double dmg, String difficulty) {
        switch (difficulty) {
            case "peaceful": return 0;
            case "easy": return Math.min(dmg / 2 + 1, dmg);
            case "hard": return dmg * 1.5;
            default: return dmg;
        }
    }

    static final class Loadout {
        String name; Gear weapon; List<Gear> armor = new ArrayList<>();
        double sharpness, protectionEpf, health = 20; String note = "";
        double weaponDmg() { return (weapon == null ? 1 : weapon.dmg) + (sharpness > 0 ? 0.5 * sharpness + 0.5 : 0); }
        double weaponSpeed() { return weapon == null ? 4 : weapon.speed; }
        double armorTotal() { return armor.stream().mapToDouble(g -> g.armor).sum(); }
        double toughTotal() { return armor.stream().mapToDouble(g -> g.tough).sum(); }
        String describe() {
            String w = weapon == null ? "fists" : weapon.label() + " (" + fmt(weaponDmg()) + " dmg, " + fmt(weaponSpeed()) + "/s)";
            String a = armor.isEmpty() ? "no armor" : armor.stream().map(Gear::label).collect(Collectors.joining(", ")) + " (" + fmt(armorTotal()) + " armor, " + fmt(toughTotal()) + " toughness)";
            return w + "; " + a + (protectionEpf > 0 ? "; protection " + fmt(protectionEpf) + " EPF" : "") + (note.isEmpty() ? "" : "; " + note);
        }
    }

    static final class Fight {
        Mob boss; Loadout lo; double perHit, htk, ttk, taken, htd, ratio, bigTaken, bigHtd; boolean dmgKnown;
        Fight(Mob boss, Loadout lo, String difficulty) {
            this.boss = boss; this.lo = lo;
            perHit = afterArmor(lo.weaponDmg(), boss.armor, boss.tough);
            htk = Math.ceil(Math.max(1, boss.hp) / Math.max(0.01, perHit));
            ttk = htk / hitRate(lo.weaponSpeed());
            double typical = boss.typicalHit();
            dmgKnown = !Double.isNaN(typical) && typical > 0;
            if (dmgKnown) {
                taken = taken(typical, difficulty);
                htd = Math.ceil(lo.health / Math.max(0.01, taken));
                ratio = htk / htd;
                bigTaken = taken(boss.bigHit(), difficulty);
                bigHtd = Math.ceil(lo.health / Math.max(0.01, bigTaken));
            } else { htd = Double.NaN; ratio = Double.NaN; bigHtd = Double.NaN; }
        }
        double taken(double raw, String difficulty) {
            double hit = afterArmor(difficultyScale(raw, difficulty), lo.armorTotal(), lo.toughTotal());
            return hit * (1 - Math.min(20, lo.protectionEpf) / 25.0);
        }
        String cell() { return (int) htk + " / " + (dmgKnown ? String.valueOf((int) htd) : "?"); }
    }

    // ================================================================== stats reports
    static void writeStats(Path out) throws IOException {
        StringBuilder csv = new StringBuilder("id,name,mod,category,boss,max_health,armor,toughness,melee_damage,attack_attribute,held_weapon,measured_hit_typical,measured_hit_max,measured_dps,measured_hit_types,move_speed,knockback_resistance,follow_range,xp,mob_type,loot_table,changed_on_spawn,error\n");
        for (Mob mb : mobs.values()) {
            if (!mb.living) continue;
            List<String> changed = new ArrayList<>();
            for (Map.Entry<String, Double> e : mb.values.entrySet()) {
                Double def = mb.defaults.get(e.getKey());
                if (def != null && Math.abs(def - e.getValue()) > 1e-6) changed.add(e.getKey().replace("minecraft:generic.", "") + " " + fmt(def) + "->" + fmt(e.getValue()));
            }
            csv.append(csvRow(mb.id, mb.name, modName(mb.ns), mb.category, mb.bossTag ? "tag" + (mb.bossBar ? "+bar" : "") : (mb.bossBar ? "bar" : ""),
                    fmt(mb.hp), fmt(mb.armor), fmt(mb.tough), fmt(mb.melee()), fmt(mb.attack), mb.mainhand,
                    mb.measured() ? fmt(mb.hitMedian) : (mb.hits == 0 ? "no hits" : ""), mb.measured() ? fmt(mb.hitMax) : "", mb.measured() ? fmt(mb.hitDps) : "", mb.hitTypes,
                    fmt(mb.speed), fmt(mb.kb), fmt(mb.follow), fmt(mb.xp),
                    mb.mobType, mb.lootTable, String.join("; ", changed), mb.error != null ? mb.error : mb.skipped));
        }
        write(out.resolve("mobs.csv"), csv);

        // gear with no recipe chain, mob drop or loot table anywhere is creative-only or debug: kept in the CSVs, marked, left out of rankings
        Set<String> ever = obtainable(new HashSet<>(mobs.keySet()), NO_LOCKS);
        everObtainable.addAll(ever);
        StringBuilder w = new StringBuilder("id,name,mod,kinds,damage,attack_speed,dps,durability,tier,tier_level,enchantability,rarity,source,other_modifiers\n");
        gear.values().stream().filter(g -> g.melee).sorted(Comparator.comparingDouble((Gear g) -> -g.dps))
                .forEach(g -> w.append(csvRow(g.id, g.name, modName(g.ns), String.join(" ", g.kinds), fmt(g.dmg), fmt(g.speed), fmt(g.dps), String.valueOf(g.durability),
                        g.tierName, g.tierLevel < 0 ? "" : String.valueOf(g.tierLevel), String.valueOf(g.enchant), g.rarity, ever.contains(g.id) ? source(g.id, ever) : "none known (creative/debug?)", otherMods(g))));
        write(out.resolve("weapons.csv"), w);

        StringBuilder a = new StringBuilder("id,name,mod,slot,armor,toughness,knockback_resistance,durability,material,enchantability,source,other_modifiers\n");
        gear.values().stream().filter(g -> g.armorPiece).sorted(Comparator.comparing((Gear g) -> g.ns).thenComparing(g -> slotOrder(g.slot)).thenComparing(g -> -g.armor))
                .forEach(g -> a.append(csvRow(g.id, g.name, modName(g.ns), g.slot, fmt(g.armor), fmt(g.tough), fmt(g.kb), String.valueOf(g.durability), g.material, String.valueOf(g.enchant),
                        ever.contains(g.id) ? source(g.id, ever) : "none known (creative/debug?)", otherMods(g))));
        write(out.resolve("armor.csv"), a);

        // ---- bosses.md
        StringBuilder md = new StringBuilder("# Bosses\n\n");
        List<Mob> bosses = mobs.values().stream().filter(x -> x.living && x.boss()).sorted(Comparator.comparing((Mob x) -> modName(x.ns)).thenComparing(x -> -x.hp)).collect(Collectors.toList());
        md.append("Entities with a boss bar or in the `forge:bosses` tag: **").append(bosses.size()).append("**. Values are as spawned (after `finalizeSpawn`, with the instance's configs).\n");
        md.append("Melee = `attack_damage` attribute + held weapon. Measured = the arena trial: ").append(fmt(d(meta.get("arenaTicks"), 0) / 20))
                .append(" s against a still target dummy, every hit the boss landed (projectiles, spells and explosions included), typical (median) / biggest. ")
                .append("All before difficulty and the player's armor. `?` = no melee stat; `no hits` = it never hit the dummy (needs a player, an arena or a trigger).\n\n");
        md.append("| Boss | Mod | HP | Armor | Tough. | Melee | Measured hit | Hit types | Top drops (chance per kill) |\n|---|---|---:|---:|---:|---:|---:|---|---|\n");
        for (Mob x : bosses) md.append("| ").append(x.label()).append(" `").append(x.id).append("` | ").append(modName(x.ns)).append(" | ").append(fmt(x.hp)).append(" | ").append(fmt(x.armor))
                .append(" | ").append(fmt(x.tough)).append(" | ").append(Double.isNaN(x.melee()) ? "?" : fmt(x.melee())).append(" | ")
                .append(x.measured() ? fmt(x.hitMedian) + " / " + fmt(x.hitMax) : x.hits == 0 ? "no hits" : "-").append(" | ").append(x.hitTypes.isEmpty() ? "" : x.hitTypes)
                .append(x.summoned.isEmpty() ? "" : "; summons " + x.summoned).append(" | ").append(topDrops(x.id, 4)).append(" |\n");
        // a boss bar isn't what makes an encounter: of 83 creatures other packs' quests send players after, 17 strong ones had
        // neither a bar nor 100 health (dragons, elder guardian), and all 17 have 30 or more (measured 2026-12-24, D-090)
        List<Mob> elites = mobs.values().stream().filter(x -> x.living && !x.boss() && x.hp >= 30).sorted(Comparator.comparingDouble((Mob x) -> -x.hp)).collect(Collectors.toList());
        if (!elites.isEmpty()) {
            md.append("\n## Strong creatures without a boss bar (30+ HP)\nSome of these are bosses in all but name. **Never** in the wild is the best sign of one: it is summoned, guards a place or comes with an event (so do some harmless ones: read its code). ")
              .append("A creature that grows (a dragon) is measured at the size it spawns with.\n\n| Mob | Mod | HP | Armor | Melee | XP | In the wild | Top drops |\n|---|---|---:|---:|---:|---:|---|---|\n");
            for (Mob x : elites) md.append("| ").append(x.label()).append(" `").append(x.id).append("` | ").append(modName(x.ns)).append(" | ").append(fmt(x.hp)).append(" | ").append(fmt(x.armor)).append(" | ").append(Double.isNaN(x.melee()) ? "?" : fmt(x.melee()))
                    .append(" | ").append(fmt(x.xp)).append(" | ").append(mobDims.isEmpty() ? "?" : !mobDims.containsKey(x.id) ? "**never**" : mobDims.get(x.id).stream().limit(3).map(q -> q.replace("minecraft:", "")).collect(Collectors.joining(", ")) + (mobDims.get(x.id).size() > 3 ? ", ..." : ""))
                    .append(" | ").append(topDrops(x.id, 3)).append(" |\n");
        }
        write(out.resolve("bosses.md"), md);

        // ---- gear.md
        StringBuilder gm = new StringBuilder("# Gear\n\n");
        gm.append("Player damage per hit includes the base 1 (a diamond sword shows 7). DPS = damage x full-charge hits per second, capped at 2 (a mob is immune for half a second after each hit, so faster weapons gain nothing). Armor and toughness are per piece and per set.\n\n");
        gm.append("## Vanilla reference\n| Tier | Sword dmg | DPS | Set armor | Set toughness |\n|---|---:|---:|---:|---:|\n");
        for (String t : new String[]{"wooden", "stone", "golden", "iron", "diamond", "netherite"}) {
            Gear sw = gear.get("minecraft:" + t + "_sword");
            String setName = t.equals("wooden") ? "leather" : t.equals("stone") ? "chainmail" : t.equals("golden") ? "golden" : t;
            double[] set = setTotals("minecraft:" + setName);
            gm.append("| ").append(t).append(" / ").append(setName).append(" | ").append(sw == null ? "-" : fmt(sw.dmg)).append(" | ").append(sw == null ? "-" : fmt(sw.dps))
                    .append(" | ").append(fmt(set[0])).append(" | ").append(fmt(set[1])).append(" |\n");
        }
        gm.append("\nRankings below only count gear with a known source (a recipe chain, mob drop or loot table); creative-only and debug items are left out (they stay in the CSVs, marked).\n");
        gm.append("\n## Best per mod\n| Mod | Best weapon (dmg, DPS) | Best armor set (armor / toughness) |\n|---|---|---|\n");
        Map<String, List<Gear>> byMod = gear.values().stream().filter(g -> ever.contains(g.id)).collect(Collectors.groupingBy(g -> g.ns, TreeMap::new, Collectors.toList()));
        for (Map.Entry<String, List<Gear>> e : byMod.entrySet()) {
            Optional<Gear> bw = e.getValue().stream().filter(g -> g.melee).max(Comparator.comparingDouble(g -> g.dps));
            String bset = bestSetOf(e.getValue());
            if (bw.isEmpty() && bset.equals("-")) continue;
            gm.append("| ").append(modName(e.getKey())).append(" | ").append(bw.map(g -> g.label() + " (" + fmt(g.dmg) + ", " + fmt(g.dps) + ")").orElse("-")).append(" | ").append(bset).append(" |\n");
        }
        gm.append("\n## Top 30 melee weapons by DPS\n| Weapon | Mod | Damage | Speed | DPS | Durability |\n|---|---|---:|---:|---:|---:|\n");
        gear.values().stream().filter(g -> g.melee && ever.contains(g.id)).sorted(Comparator.comparingDouble((Gear g) -> -g.dps)).limit(30)
                .forEach(g -> gm.append("| ").append(g.label()).append(" `").append(g.id).append("` | ").append(modName(g.ns)).append(" | ").append(fmt(g.dmg)).append(" | ").append(fmt(g.speed)).append(" | ").append(fmt(g.dps)).append(" | ").append(g.durability).append(" |\n"));
        write(out.resolve("gear.md"), gm);
    }

    static int slotOrder(String s) { return s == null ? 9 : switch (s) { case "head" -> 0; case "chest" -> 1; case "legs" -> 2; case "feet" -> 3; default -> 4; }; }

    static String otherMods(Gear g) { return g.other.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining("; ")); }

    static double[] setTotals(String materialPrefix) {
        double armor = 0, tough = 0;
        for (String sl : new String[]{"helmet", "chestplate", "leggings", "boots"}) {
            Gear g = gear.get(materialPrefix + "_" + sl);
            if (g != null) { armor += g.armor; tough += g.tough; }
        }
        return new double[]{armor, tough};
    }

    static String bestSetOf(List<Gear> list) {
        Map<String, Map<String, Gear>> sets = new HashMap<>();
        for (Gear g : list) if (g.armorPiece && g.material != null && g.slot != null) {
            Map<String, Gear> sm = sets.computeIfAbsent(g.material, k -> new HashMap<>());
            Gear cur = sm.get(g.slot);
            if (cur == null || g.armor + g.tough > cur.armor + cur.tough) sm.put(g.slot, g);
        }
        String best = "-"; double bestScore = -1;
        for (Map.Entry<String, Map<String, Gear>> e : sets.entrySet()) {
            if (e.getValue().size() < 4) continue;
            double a = e.getValue().values().stream().mapToDouble(g -> g.armor).sum(), t = e.getValue().values().stream().mapToDouble(g -> g.tough).sum();
            if (a + t > bestScore) { bestScore = a + t; best = e.getKey() + " (" + fmt(a) + " / " + fmt(t) + ")"; }
        }
        return best;
    }

    static String topDrops(String entity, int n) {
        Map<String, Drop> dm = drops.get(entity);
        if (dm == null || dm.isEmpty()) return killRecs.containsKey(entity) ? "nothing" : "-";
        return dm.entrySet().stream().sorted(Comparator.comparingDouble((Map.Entry<String, Drop> e) -> -(e.getValue().chance > 0 ? e.getValue().chance : 0.5)))
                .limit(n).map(e -> itemLabel(e.getKey()) + " " + (e.getValue().chance > 0 ? pct(e.getValue().chance) : "kill")).collect(Collectors.joining(", "))
                + (dm.size() > n ? ", +" + (dm.size() - n) : "");
    }

    // ================================================================== loot and recipes
    static final Set<String> GEARISH = Set.of("sword", "axe", "pickaxe", "shovel", "hoe", "bow", "crossbow", "trident", "shield");

    static boolean progressionItem(String id) {
        String p = id.substring(id.indexOf(':') + 1);
        return p.contains("eye") || p.contains("key") || p.contains("compass") || p.contains("trophy") || p.contains("summon") || p.contains("altar") || p.contains("portal");
    }

    static String kind(String id) {
        Gear g = gear.get(id);
        if (g != null && g.melee) return "weapon";
        if (g != null && g.armorPiece) return "armor";
        if (g != null) return "ranged";
        if (progressionItem(id)) return "progression";
        return "";
    }

    static void writeLoot(Path out) throws IOException {
        StringBuilder md = new StringBuilder("# Boss loot and what it crafts into\n\n");
        md.append("Drops come from two measurements: **loot table** = the boss's loot table rolled ").append(meta.getOrDefault("bossLootRolls", "?"))
                .append(" times as a player kill without looting (chance = share of kills that drop it, avg = mean count per kill); **kill test** = one real kill by a fake player, ")
                .append("counting everything dropped in the next ").append(fmt(d(meta.get("killWindowTicks"), 400) / 20)).append(" s (code drops, death animations, chests placed on death).\n")
                .append("\"Crafts into\" follows the recipe graph from each drop: direct results, then one more step for weapons, armor and progression items (eyes, keys, summons).\n\n");
        List<Mob> list = mobs.values().stream().filter(x -> x.living && (x.boss() || extraBosses.contains(x.id))).sorted(Comparator.comparing((Mob x) -> modName(x.ns)).thenComparing(Mob::label)).collect(Collectors.toList());
        String lastMod = "";
        for (Mob x : list) {
            String mod = modName(x.ns);
            if (!mod.equals(lastMod)) { md.append("\n## ").append(mod).append("\n"); lastMod = mod; }
            md.append("\n### ").append(x.label()).append(" `").append(x.id).append("`\n");
            md.append(fmt(x.hp)).append(" HP");
            Map<String, Object> k = killRecs.get(x.id);
            if (k != null) {
                md.append(" \u00b7 kill test: ").append(b(k.get("killed")) ? "killed (" + k.get("method") + ")" : "not killed");
                if (!b(k.get("dropsEvent")) && b(k.get("killed"))) md.append(", no drop event (cancelled death or custom loot)");
                if (k.get("xpApprox") != null) md.append(", ~").append(fmt(d(k.get("xpApprox")))).append(" xp");
                Map<String, Object> sp = m(k.get("spawnedOnDeath"));
                if (!sp.isEmpty()) md.append(", spawned on death: ").append(sp.entrySet().stream().map(e -> mobLabel(e.getKey()) + " x" + fmt(d(e.getValue()))).collect(Collectors.joining(", ")));
                for (Object c : l(k.get("containers"))) md.append(", placed ").append(s(m(c).get("block"))).append(m(c).get("lootTable") != null ? " (loot table " + m(c).get("lootTable") + ")" : "");
                for (Object n : l(k.get("notes"))) md.append(" \u00b7 ").append(s(n));
                if (k.get("error") != null) md.append(" \u00b7 error: ").append(s(k.get("error")));
            }
            md.append("\n\n");
            for (String rt : rewardTables.getOrDefault(x.id, Set.of())) {
                Set<String> its = tableItems.getOrDefault(rt, Set.of());
                md.append("Reward table named after it: `").append(rt).append("`: ")
                        .append(its.stream().limit(12).map(Balance::itemLabel).collect(Collectors.joining(", "))).append(its.size() > 12 ? ", +" + (its.size() - 12) : "").append("\n\n");
            }
            Map<String, Drop> dm = drops.getOrDefault(x.id, Map.of());
            if (dm.isEmpty()) { md.append("_No drops measured._\n"); continue; }
            md.append("| Drop | Loot table | Kill test | Crafts into |\n|---|---|---:|---|\n");
            for (Map.Entry<String, Drop> e : dm.entrySet().stream().sorted(Comparator.comparingDouble((Map.Entry<String, Drop> en) -> -en.getValue().chance)).collect(Collectors.toList())) {
                Drop dr = e.getValue();
                String lt = dr.chance > 0 ? pct(dr.chance) + ", avg " + fmt(dr.avg) : (dr.code ? "not in table" : "-");
                md.append("| ").append(itemLabel(e.getKey())).append(kind(e.getKey()).isEmpty() ? "" : " _(" + kind(e.getKey()) + ")_").append(" | ").append(lt).append(" | ")
                        .append(dr.killCount > 0 ? String.valueOf(dr.killCount) : "-").append(" | ").append(craftsInto(e.getKey())).append(" |\n");
            }
        }
        write(out.resolve("boss-loot.md"), md);
    }

    /**
     * Progression items (eyes, keys, compasses, summons) and where they come from: their recipes, and for every
     * ingredient the bosses whose drops supply it (two crafting steps deep). This is what checks a design's
     * "boss X leads to item Y" arrows against the actual recipes.
     */
    static void writeProgressionItems(Path out) throws IOException {
        StringBuilder md = new StringBuilder("# Progression items and the bosses that feed them\n\n");
        md.append("Every item whose id names an eye, key, compass, trophy, summon, altar or portal, with how to get it. \"Needs drops from\" lists the bosses whose drops go into it, up to two crafting steps deep; ")
                .append("an ingredient that several bosses drop shows them as alternatives (`A / B`).\n");
        Map<String, List<String>> byMod = new TreeMap<>();
        for (String it : allItems) {
            if (!progressionItem(it) || gear.containsKey(it)) continue;
            String p = it.substring(it.indexOf(':') + 1);
            if (p.contains("spawn_egg") || p.contains("banner") || p.contains("pottery")) continue;
            byMod.computeIfAbsent(modName(ns(it)), k -> new ArrayList<>()).add(it);
        }
        for (Map.Entry<String, List<String>> e : byMod.entrySet()) {
            md.append("\n## ").append(e.getKey()).append("\n| Item | How to get it | Needs drops from |\n|---|---|---|\n");
            for (String it : e.getValue()) {
                List<String> how = new ArrayList<>();
                Set<String> needs = new LinkedHashSet<>();
                int n = 0;
                for (Rec r : producers.getOrDefault(it, List.of())) {
                    if (r.inputs.stream().anyMatch(a -> a.contains(it)) || n++ >= 2) continue;
                    List<String> in = new ArrayList<>();
                    for (int i = 0; i < r.inputs.size(); i++) {
                        Set<String> alts = r.inputs.get(i);
                        in.add((r.counts.get(i) > 1 ? r.counts.get(i) + "x " : "") + itemLabel(alts.iterator().next()) + (alts.size() > 1 ? " (or similar)" : ""));
                        needs.addAll(bossFeeds(alts, 2));
                    }
                    how.add(r.type.replace("minecraft:", "") + ": " + String.join(" + ", in));
                }
                Set<String> bs = bossSources.getOrDefault(it, Set.of());
                if (!bs.isEmpty()) how.add("dropped by " + bs.stream().map(Balance::mobLabel).collect(Collectors.joining(" / ")));
                Set<String> cs = chestSources.getOrDefault(it, Set.of());
                if (!cs.isEmpty()) how.add("loot: " + cs.stream().limit(3).collect(Collectors.joining(", ")) + (cs.size() > 3 ? " +" + (cs.size() - 3) : ""));
                Set<String> ms = mobSources.getOrDefault(it, Set.of());
                if (!ms.isEmpty()) how.add("mob drop: " + ms.stream().limit(3).map(Balance::mobLabel).collect(Collectors.joining(", ")));
                if (how.isEmpty()) how.add("_no recipe, drop or loot table found: added by code or a loot modifier, or creative-only_");
                md.append("| ").append(itemLabel(it)).append(" `").append(it).append("` | ").append(String.join("; ", how)).append(" | ").append(needs.isEmpty() ? "-" : String.join(", ", needs)).append(" |\n");
            }
        }
        write(out.resolve("progression-items.md"), md);
    }

    /** Bosses whose drops supply one ingredient slot (any alternative), looking through up to `depth` recipe steps. */
    static Set<String> bossFeeds(Set<String> alts, int depth) {
        Set<String> out = new LinkedHashSet<>();
        for (String a : alts) {
            Set<String> bs = bossSources.get(a);
            boolean bossOnly = !chestSources.containsKey(a) && !mobSources.containsKey(a); // e.g. ender pearls: endermen drop them too
            if (bs != null && !bs.isEmpty() && bossOnly) { out.add(bs.stream().map(Balance::mobLabel).collect(Collectors.joining(" / ")) + " (" + itemLabel(a) + ")"); continue; }
            if (depth > 1 && !chestSources.containsKey(a) && !mobSources.containsKey(a))
                for (Rec r : producers.getOrDefault(a, List.of())) {
                    if (r.inputs.stream().anyMatch(x -> x.contains(a))) continue;
                    for (Set<String> in : r.inputs) out.addAll(bossFeeds(in, depth - 1));
                }
            if (alts.size() > 8) break; // a tag-wide slot: don't chase every member
        }
        return out;
    }

    static String craftsInto(String item) {
        List<Rec> uses = consumers.getOrDefault(item, List.of());
        if (uses.isEmpty()) return "-";
        if (uses.size() > 40 || (ns(item).equals("minecraft") && uses.size() > 8)) return "common material (" + uses.size() + " recipes)";
        Map<String, String> results = new LinkedHashMap<>();
        for (Rec r : uses) {
            if (r.result.equals(item)) continue;
            String extra = otherInputs(r, item);
            results.putIfAbsent(r.result, itemLabel(r.result) + tagKind(r.result) + (extra.isEmpty() ? "" : " (+ " + extra + ")"));
        }
        List<String> parts = new ArrayList<>();
        int n = 0;
        for (Map.Entry<String, String> e : results.entrySet()) {
            if (n++ >= 8) { parts.add("+" + (results.size() - 8) + " more"); break; }
            String p = e.getValue();
            // one more step for intermediate materials, showing only gear and progression results
            if (kind(e.getKey()).isEmpty()) {
                Set<String> next = new LinkedHashSet<>();
                for (Rec r2 : consumers.getOrDefault(e.getKey(), List.of())) if (!kind(r2.result).isEmpty() && !r2.result.equals(item)) next.add(itemLabel(r2.result) + tagKind(r2.result));
                if (!next.isEmpty() && next.size() <= 6) p += " \u2192 " + String.join(", ", next);
                else if (next.size() > 6) p += " \u2192 " + next.size() + " gear/progression items";
            }
            parts.add(p);
        }
        return parts.isEmpty() ? "-" : String.join("; ", parts);
    }

    static String tagKind(String id) { String k = kind(id); return k.isEmpty() ? "" : " _(" + k + ")_"; }

    static String otherInputs(Rec r, String except) {
        List<String> o = new ArrayList<>();
        for (int i = 0; i < r.inputs.size(); i++) {
            Set<String> alts = r.inputs.get(i);
            if (alts.contains(except)) continue;
            String first = alts.iterator().next();
            o.add((r.counts.get(i) > 1 ? r.counts.get(i) + "x " : "") + itemLabel(first) + (alts.size() > 1 ? " or similar" : ""));
            if (o.size() >= 3) { o.add("..."); break; }
        }
        return String.join(", ", o);
    }

    // ================================================================== obtainability
    /**
     * Items a player can have, given the bosses already beaten and the items still locked (e.g. Nether
     * materials before the Nether opens). Materials with no recipe and no known source count as found in the
     * world; gear needs a real source (recipe, mob drop or chest), so creative-only items stay out.
     */
    static Set<String> obtainable(Set<String> defeated, Locks lk) {
        Predicate<String> locked = lk.item();
        Set<String> ok = new HashSet<>();
        for (String it : allItems) {
            if (locked.test(it)) continue;
            Set<String> cs = chestSources.getOrDefault(it, Set.of()), ms = mobSources.getOrDefault(it, Set.of()), bs = bossSources.getOrDefault(it, Set.of());
            boolean free = cs.stream().anyMatch(t -> !lk.table().test(t)) || ms.stream().anyMatch(mb -> !lk.mob().test(mb))
                    || bs.stream().anyMatch(b -> defeated.contains(b) && !lk.mob().test(b));
            boolean sourced = !cs.isEmpty() || !ms.isEmpty() || !bs.isEmpty();
            if (free || (!sourced && !producers.containsKey(it) && !gear.containsKey(it))) ok.add(it);
        }
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Rec r : recipes) {
                if (r.inputs.isEmpty() || ok.contains(r.result) || locked.test(r.result)) continue;
                boolean all = true;
                for (Set<String> alts : r.inputs) {
                    boolean any = false;
                    for (String a : alts) if (ok.contains(a)) { any = true; break; }
                    if (!any) { all = false; break; }
                }
                if (all) { ok.add(r.result); changed = true; }
            }
        }
        return ok;
    }

    /** How the player gets an item: the first recipe that works, a mob drop, a chest, or a boss. */
    static String source(String item, Set<String> ok) { return source(item, ok, NO_LOCKS); }

    static String source(String item, Set<String> ok, Locks lk) {
        for (Rec r : producers.getOrDefault(item, List.of())) {
            if (r.inputs.stream().anyMatch(alts -> alts.contains(item))) continue; // repairs and re-enchants of the item itself
            boolean all = !r.inputs.isEmpty();
            for (Set<String> alts : r.inputs) if (alts.stream().noneMatch(ok::contains)) { all = false; break; }
            if (all) {
                List<String> in = new ArrayList<>();
                for (int i = 0; i < r.inputs.size(); i++) {
                    String a = r.inputs.get(i).stream().filter(ok::contains).findFirst().orElse("?");
                    in.add((r.counts.get(i) > 1 ? r.counts.get(i) + "x " : "") + itemLabel(a));
                }
                return "crafted (" + r.type.replace("minecraft:", "") + ": " + String.join(" + ", in) + ")";
            }
        }
        List<String> bs = bossSources.getOrDefault(item, Set.of()).stream().filter(b -> !lk.mob().test(b)).collect(Collectors.toList());
        if (!bs.isEmpty()) return "dropped by " + bs.stream().map(Balance::mobLabel).collect(Collectors.joining(" / "));
        List<String> cs = chestSources.getOrDefault(item, Set.of()).stream().filter(t -> !lk.table().test(t)).collect(Collectors.toList());
        if (!cs.isEmpty()) return "loot: " + cs.stream().limit(2).collect(Collectors.joining(", ")) + (cs.size() > 2 ? " +" + (cs.size() - 2) : "");
        List<String> ms = mobSources.getOrDefault(item, Set.of()).stream().filter(mb -> !lk.mob().test(mb)).collect(Collectors.toList());
        if (!ms.isEmpty()) return "dropped by " + ms.stream().limit(3).map(Balance::mobLabel).collect(Collectors.joining(" / ")) + (ms.size() > 3 ? " +" + (ms.size() - 3) : "");
        return "found in the world";
    }

    // ================================================================== difficulty curve
    static final class Stage {
        String id, name, judge = "best";
        List<String> bosses = new ArrayList<>(), after = new ArrayList<>(), gearGlobs = new ArrayList<>(), exclude = new ArrayList<>(),
                locked = new ArrayList<>(), loadouts = new ArrayList<>(), lockedDims = new ArrayList<>(), lockedMobs = new ArrayList<>(), lockedLoot = new ArrayList<>();

        /** Mobs of a locked dimension (all their natural spawns are there) or matching locked_mobs; never a beaten boss. */
        Locks locks() {
            Predicate<String> mob = mb -> {
                if (defeatedBefore.contains(mb)) return false;
                if (matchesAny(mb, lockedMobs)) return true;
                Set<String> ds = mobDims.get(mb);
                return ds != null && !ds.isEmpty() && !lockedDims.isEmpty() && lockedDims.containsAll(ds);
            };
            return new Locks(it -> matchesAny(it, allLocked), mob, t -> matchesAny(t, lockedLoot));
        }
        Map<String, String> bossNotes = new LinkedHashMap<>();
        Map<String, Map<String, Object>> overrides = new LinkedHashMap<>();
        Set<String> defeatedBefore = new LinkedHashSet<>();
        List<String> allLocked = new ArrayList<>();
        Set<String> allGearSet = new LinkedHashSet<>();
    }

    static String writeCurve(Path out, Path stageFile) throws IOException {
        Map<String, Object> cfg = m(Yaml.parse(Files.readString(stageFile, StandardCharsets.UTF_8)));
        String difficulty = s(cfg.getOrDefault("difficulty", s(meta.getOrDefault("difficulty", "normal"))));
        Map<String, Object> th = m(cfg.get("thresholds"));
        double wallHtd = d(th.get("wall_hits_to_die"), 2), hardHtd = d(th.get("hard_hits_to_die"), 4);
        double wallHtk = d(th.get("wall_hits_to_kill"), 150), hardHtk = d(th.get("hard_hits_to_kill"), 80), easyHtk = d(th.get("easy_hits_to_kill"), 10);
        double spike = d(th.get("spike_ratio"), 2.0);
        double health = d(m(cfg.get("player")).get("health"), 20);

        // ---- stages
        List<Stage> stages = new ArrayList<>();
        Map<String, Stage> byId = new LinkedHashMap<>();
        for (Object o : l(cfg.get("stages"))) {
            Map<String, Object> sm = m(o);
            Stage st = new Stage();
            st.id = s(sm.get("id")); st.name = s(sm.getOrDefault("name", st.id)); st.judge = s(sm.getOrDefault("judge", "best"));
            for (Object x : l(sm.get("bosses"))) {
                if (x instanceof Map) {
                    Map<String, Object> bm = m(x);
                    st.bosses.add(s(bm.get("id")));
                    if (bm.get("note") != null) st.bossNotes.put(s(bm.get("id")), s(bm.get("note")));
                    if (bm.containsKey("hp") || bm.containsKey("hit") || bm.containsKey("armor") || bm.containsKey("name")) st.overrides.put(s(bm.get("id")), bm);
                }
                else st.bosses.add(s(x));
            }
            for (Object x : l(sm.get("after"))) st.after.add(s(x));
            for (Object x : l(sm.get("gear"))) st.gearGlobs.add(s(x));
            for (Object x : l(sm.get("exclude"))) st.exclude.add(s(x));
            for (Object x : l(sm.get("locked"))) st.locked.add(s(x));
            for (Object x : l(sm.get("locked_dimensions"))) st.lockedDims.add(s(x));
            for (Object x : l(sm.get("locked_mobs"))) st.lockedMobs.add(s(x));
            for (Object x : l(sm.get("locked_loot"))) st.lockedLoot.add(s(x));
            for (Object x : l(sm.getOrDefault("loadouts", List.of("best")))) st.loadouts.add(s(x));
            stages.add(st); byId.put(st.id, st);
            extraBosses.addAll(st.bosses);
        }
        // bosses named only in the stage file (no bar or tag) are bosses now: their drops stop being free
        rebuildSources();
        // inheritance: gear pools, locks and beaten bosses flow down the "after" chain
        for (Stage st : stages) {
            Deque<String> todo = new ArrayDeque<>(st.after);
            Set<String> seen = new HashSet<>();
            st.allGearSet.addAll(st.gearGlobs);
            while (!todo.isEmpty()) {
                String p = todo.pop();
                if (!seen.add(p)) continue;
                Stage ps = byId.get(p);
                if (ps == null) continue;
                st.defeatedBefore.addAll(ps.bosses);
                st.allGearSet.addAll(ps.gearGlobs);
                todo.addAll(ps.after);
            }
            st.allLocked.addAll(st.locked); // locks are not inherited: a later stage lists what is still locked
        }
        Map<String, Object> named = m(cfg.get("loadouts"));

        StringBuilder md = new StringBuilder("# Difficulty curve\n\n");
        md.append("Stage file: `").append(stageFile.getFileName()).append("` \u00b7 difficulty **").append(difficulty).append("** \u00b7 player health ").append(fmt(health)).append("\n\n");
        md.append("Each cell is **hits to kill / hits to die**: how many full-strength hits the player needs, and how many of the boss's melee hits the player survives. ");
        md.append("`?` = the boss has no melee stat (its damage comes from projectiles, spells or scripted attacks and isn't measured yet).\n\n");
        md.append(String.format("Flags: **WALL** = dies in %s hits or fewer, or needs more than %s hits; **HARD** = dies in %s or fewer, or needs more than %s; **EASY** = %s hits or fewer to kill while surviving 10+ hits. ",
                fmt(wallHtd), fmt(wallHtk), fmt(hardHtd), fmt(hardHtk), fmt(easyHtk)));
        md.append("The fight ratio is hits to kill \u00f7 hits to die: below 1 the player wins a straight trade; well above 1 the fight needs dodging, healing or better gear. ");
        md.append(String.format("A **SPIKE** is a stage whose median ratio is more than %sx the previous stage's; a **DIP** is the reverse (the player outgrows the content).%n%n", fmt(spike)));

        List<double[]> stageMedians = new ArrayList<>();
        StringBuilder summaryOut = new StringBuilder();
        for (Stage st : stages) {
            Locks lk = st.locks();
            Set<String> ok = obtainable(st.defeatedBefore, lk);
            Predicate<String> inPool = it -> ok.contains(it) && matchesAny(it, st.allGearSet) && !matchesAny(it, st.exclude);
            List<Mob> bosses = new ArrayList<>();
            List<String> missing = new ArrayList<>();
            for (String bid : st.bosses) {
                Mob mb = mobs.get(bid);
                if (mb == null || !mb.living) { missing.add(bid); continue; }
                Map<String, Object> ov = st.overrides.get(bid);
                bosses.add(ov == null ? mb : overridden(mb, ov));
            }
            double refHit = median(bosses.stream().map(Mob::typicalHit).filter(v -> !Double.isNaN(v) && v > 0).map(v -> difficultyScale(v, difficulty)).collect(Collectors.toList()), 8);
            double refArmor = median(bosses.stream().map(x -> x.armor).collect(Collectors.toList()), 0), refTough = median(bosses.stream().map(x -> x.tough).collect(Collectors.toList()), 0);

            List<Loadout> los = new ArrayList<>();
            for (String ln : st.loadouts) {
                Loadout lo = ln.equals("best") ? bestLoadout(inPool, refHit, refArmor, refTough) : namedLoadout(ln, m(named.get(ln)));
                if (lo == null) continue;
                lo.health = health;
                los.add(lo);
            }
            md.append("## ").append(st.name).append(" `").append(st.id).append("`\n\n");
            if (!st.defeatedBefore.isEmpty()) md.append("Bosses already beaten: ").append(st.defeatedBefore.size()).append(" (from ").append(String.join(", ", st.after)).append("). ");
            if (!st.lockedDims.isEmpty()) md.append("Locked dimensions (their mobs' drops are out of reach): `").append(String.join("`, `", st.lockedDims)).append("`. ");
            if (!st.allLocked.isEmpty()) md.append("Locked items: `").append(String.join("`, `", st.allLocked)).append("`. ");
            if (!st.lockedMobs.isEmpty()) md.append("Locked mobs: `").append(String.join("`, `", st.lockedMobs)).append("`. ");
            if (!st.lockedLoot.isEmpty()) md.append("Locked loot tables: `").append(String.join("`, `", st.lockedLoot)).append("`. ");
            md.append("Gear pool: `").append(String.join("`, `", st.allGearSet)).append("`").append(st.exclude.isEmpty() ? "" : " minus `" + String.join("`, `", st.exclude) + "`").append(".\n\n");
            md.append("**Loadouts**\n");
            for (Loadout lo : los) {
                md.append("- **").append(lo.name).append("**: ").append(lo.describe()).append("\n");
                if (lo.name.equals("best")) {
                    if (lo.weapon != null) md.append("  - weapon source: ").append(source(lo.weapon.id, ok, lk)).append("\n");
                    for (Gear g : lo.armor) md.append("  - ").append(g.label()).append(": ").append(source(g.id, ok, lk)).append("\n");
                }
            }
            md.append("\n| Boss | HP | Armor | Hit: typical / biggest | ");
            for (Loadout lo : los) md.append(lo.name).append(" | ");
            md.append("Verdict (").append(st.judge).append(") |\n|---|---:|---:|---:|");
            for (int i = 0; i < los.size(); i++) md.append("---:|");
            md.append("---|\n");
            Loadout judge = los.stream().filter(x -> x.name.equals(st.judge)).findFirst().orElse(los.isEmpty() ? null : los.get(los.size() - 1));
            // the curve compares stages on one basis, the best gear available at each; verdicts use the stage's judge
            Loadout basis = los.stream().filter(x -> x.name.equals("best")).findFirst().orElse(judge);
            List<Double> ratios = new ArrayList<>(), htks = new ArrayList<>(), htds = new ArrayList<>();
            int walls = 0, hards = 0, easies = 0, unknown = 0;
            List<String> wallNames = new ArrayList<>();
            List<Object[]> rows = new ArrayList<>();
            for (Mob bm : bosses) {
                List<Fight> fs = los.stream().map(lo -> new Fight(bm, lo, difficulty)).collect(Collectors.toList());
                Fight jf = judge == null ? null : new Fight(bm, judge, difficulty);
                String verdict = "";
                if (jf != null) {
                    boolean oneShot = jf.dmgKnown && jf.bigHtd <= 1;
                    boolean wall = (jf.dmgKnown && jf.htd <= wallHtd) || jf.htk > wallHtk || oneShot;
                    boolean hard = !wall && ((jf.dmgKnown && (jf.htd <= hardHtd || jf.bigHtd <= 2)) || jf.htk > hardHtk);
                    boolean easy = !wall && !hard && jf.htk <= easyHtk && (!jf.dmgKnown || jf.htd >= 10);
                    List<String> why = new ArrayList<>();
                    if (oneShot) why.add("biggest hit " + fmt(jf.bigTaken) + " one-shots");
                    else if (jf.dmgKnown && jf.bigHtd <= 2 && jf.htd > hardHtd) why.add("biggest hit " + fmt(jf.bigTaken) + " two-shots");
                    if (jf.dmgKnown && jf.htd <= hardHtd) why.add("dies in " + (int) jf.htd + " hits (" + fmt(jf.taken) + " per hit)");
                    if (jf.htk > hardHtk) why.add((int) jf.htk + " hits \u2248 " + fmt(jf.ttk) + " s of perfect swings");
                    if (bm.armor >= 15) why.add("armor " + fmt(bm.armor) + " halves weak weapons");
                    if (!bm.minions.isEmpty()) why.add("its minions also hit, up to " + fmt(bm.minionMax));
                    else if (!bm.summoned.isEmpty()) why.add("summons " + bm.summoned);
                    verdict = wall ? "**WALL**" : hard ? "HARD" : easy ? "EASY" : "ok";
                    if (!why.isEmpty()) verdict += ": " + String.join("; ", why);
                    if (!jf.dmgKnown) { verdict += (verdict.equals("ok") ? "" : "") + " (damage ?)"; unknown++; }
                    if (wall) { walls++; wallNames.add(bm.label()); } else if (hard) hards++; else if (easy) easies++;
                }
                if (basis != null) {
                    Fight bf = new Fight(bm, basis, difficulty);
                    htks.add(bf.htk);
                    if (bf.dmgKnown) { htds.add(bf.htd); ratios.add(bf.ratio); }
                }
                String note = st.bossNotes.getOrDefault(bm.id, "");
                rows.add(new Object[]{bm, fs, verdict, note, jf == null ? 0 : jf.ratio});
            }
            for (Object[] row : rows) {
                Mob bm = (Mob) row[0];
                @SuppressWarnings("unchecked") List<Fight> fs = (List<Fight>) row[1];
                String hit = Double.isNaN(bm.typicalHit()) || bm.typicalHit() <= 0 ? "?" : fmt(difficultyScale(bm.typicalHit(), difficulty)) + " / " + fmt(difficultyScale(bm.bigHit(), difficulty)) + (bm.measured() ? "" : " (melee stat)");
                md.append("| ").append(bm.label()).append(" `").append(bm.id).append("`").append(((String) row[3]).isEmpty() ? "" : " \u2014 " + row[3]).append(" | ").append(fmt(bm.hp)).append(" | ").append(fmt(bm.armor))
                        .append(" | ").append(hit).append(" | ");
                for (Fight f : fs) md.append(f.cell()).append(" | ");
                md.append(row[2]).append(" |\n");
            }
            if (!missing.isEmpty()) md.append("\nNot in this mod set: ").append(missing.stream().map(x -> "`" + x + "`").collect(Collectors.joining(", "))).append("\n");
            double mr = median(ratios, Double.NaN), mk = median(htks, Double.NaN), md2 = median(htds, Double.NaN);
            stageMedians.add(new double[]{mr, mk, md2});
            md.append(String.format("%nStage summary: %d bosses \u00b7 verdicts with **%s**: %d WALL, %d HARD, %d EASY, %d with unmeasured damage%s \u00b7 curve (with **%s**): median %s hits to kill, %s hits to die, ratio %s%n%n",
                    bosses.size(), judge == null ? "-" : judge.name, walls, hards, easies, unknown, wallNames.isEmpty() ? "" : " (walls: " + String.join(", ", wallNames) + ")",
                    basis == null ? "-" : basis.name, fmt(mk), fmt(md2), fmt(mr)));
            summaryOut.append(String.format("| %s | %d | %s | %s | %s | %d | %d | %d |%n", st.name, bosses.size(), fmt(mk), fmt(md2), fmt(mr), walls, hards, easies));
        }
        // ---- the curve across stages
        StringBuilder curve = new StringBuilder("## The curve\n\n| Stage | Bosses | Median hits to kill | Median hits to die | Median ratio | WALL | HARD | EASY |\n|---|---:|---:|---:|---:|---:|---:|---:|\n");
        curve.append(summaryOut);
        curve.append("\n");
        for (int i = 1; i < stages.size(); i++) {
            double a = stageMedians.get(i - 1)[0], bb = stageMedians.get(i)[0];
            if (Double.isNaN(a) || Double.isNaN(bb) || a <= 0) continue;
            double r = bb / a;
            if (r >= spike) curve.append("- **SPIKE** ").append(stages.get(i - 1).name).append(" \u2192 ").append(stages.get(i).name).append(": median ratio \u00d7").append(fmt(r)).append("\n");
            else if (r <= 1 / spike) curve.append("- **DIP** ").append(stages.get(i - 1).name).append(" \u2192 ").append(stages.get(i).name).append(": median ratio \u00d7").append(fmt(r)).append(" (the player outgrows the content)\n");
            else curve.append("- ").append(stages.get(i - 1).name).append(" \u2192 ").append(stages.get(i).name).append(": median ratio \u00d7").append(fmt(r)).append(" (smooth)\n");
        }
        String result = curve.toString();
        md.insert(md.indexOf("## "), result + "\n");
        write(out.resolve("curve.md"), md);
        return result;
    }

    /** A copy of a mob with the stage file's hand-set stats (hp, hit, armor) or display name; the label says so. */
    static Mob overridden(Mob src, Map<String, Object> ov) {
        Mob c = new Mob();
        c.id = src.id; c.ns = src.ns; c.category = src.category; c.living = true; c.bossTag = src.bossTag; c.bossBar = src.bossBar; c.datapack = src.datapack;
        c.hp = d(ov.get("hp"), src.hp); c.armor = d(ov.get("armor"), src.armor); c.tough = src.tough;
        c.attack = src.attack; c.weaponBonus = src.weaponBonus; c.mainhand = src.mainhand;
        c.hits = src.hits; c.hitMedian = src.hitMedian; c.hitMax = src.hitMax; c.hitDps = src.hitDps;
        c.hitTypes = src.hitTypes; c.summoned = src.summoned; c.minions = src.minions; c.minionMax = src.minionMax;
        if (ov.get("hit") != null) { c.hits = 1; c.hitMedian = d(ov.get("hit")); c.hitMax = d(ov.get("hit")); }
        List<String> what = new ArrayList<>();
        for (String k : new String[]{"hp", "hit", "armor"}) if (ov.get(k) != null) what.add(k + " " + fmt(d(ov.get(k))));
        String base = ov.get("name") != null ? s(ov.get("name")) : src.label();
        c.name = what.isEmpty() ? base : base + " [override: " + String.join(", ", what) + "]";
        return c;
    }

    static Loadout namedLoadout(String name, Map<String, Object> def) {
        if (def.isEmpty()) { System.out.println("unknown loadout " + name); return null; }
        Loadout lo = new Loadout();
        lo.name = name;
        String w = s(def.get("weapon"));
        if (w != null) { lo.weapon = gear.get(w); if (lo.weapon == null) lo.note = "weapon " + w + " not found"; }
        for (Object a : l(def.get("armor"))) { Gear g = gear.get(s(a)); if (g != null) lo.armor.add(g); else lo.note += (lo.note.isEmpty() ? "" : "; ") + s(a) + " not found"; }
        lo.sharpness = d(def.get("sharpness"), 0);
        lo.protectionEpf = d(def.get("protection"), 0);
        return lo;
    }

    /** Best weapon by DPS and the armor combination that takes the least damage from the stage's typical hit. */
    static Loadout bestLoadout(Predicate<String> inPool, double refHit, double refArmor, double refTough) {
        Loadout lo = new Loadout();
        lo.name = "best";
        // a real weapon: unbreakable (0) or at least 50 uses; novelty items like Twilight Forest's one-hit Glass Sword don't count.
        // "Best" = fewest hits to kill (damage per hit after the stage's typical boss armor), the same measure the
        // curve uses; DPS breaks ties.
        lo.weapon = gear.values().stream().filter(g -> g.melee && inPool.test(g.id) && g.dmg < 500 && (g.durability == 0 || g.durability >= 50))
                .max(Comparator.comparingDouble((Gear g) -> afterArmor(g.dmg, refArmor, refTough)).thenComparingDouble(g -> g.dmg * hitRate(g.speed))).orElse(null);
        Map<String, List<Gear>> bySlot = new HashMap<>();
        for (Gear g : gear.values()) if (g.armorPiece && g.slot != null && slotOrder(g.slot) < 4 && inPool.test(g.id)) bySlot.computeIfAbsent(g.slot, k -> new ArrayList<>()).add(g);
        Map<String, Gear> pick = new LinkedHashMap<>();
        for (String sl : new String[]{"head", "chest", "legs", "feet"}) {
            List<Gear> c = bySlot.getOrDefault(sl, List.of());
            c.stream().max(Comparator.comparingDouble((Gear g) -> g.armor).thenComparingDouble(g -> g.tough)).ifPresent(g -> pick.put(sl, g));
        }
        for (int pass = 0; pass < 2; pass++) {
            for (String sl : new String[]{"head", "chest", "legs", "feet"}) {
                Gear bestG = pick.get(sl); double bestTaken = Double.MAX_VALUE;
                for (Gear g : bySlot.getOrDefault(sl, List.of())) {
                    Map<String, Gear> trial = new HashMap<>(pick); trial.put(sl, g);
                    double a = trial.values().stream().mapToDouble(x -> x.armor).sum(), t = trial.values().stream().mapToDouble(x -> x.tough).sum();
                    double taken = afterArmor(refHit, a, t);
                    if (taken < bestTaken - 1e-9) { bestTaken = taken; bestG = g; }
                }
                if (bestG != null) pick.put(sl, bestG);
            }
        }
        lo.armor.addAll(pick.values());
        return lo;
    }

    static boolean matchesAny(String id, Collection<String> globs) {
        for (String g : globs) if (glob(id, g)) return true;
        return false;
    }

    static final Map<String, java.util.regex.Pattern> GLOBS = new HashMap<>();
    static boolean glob(String id, String g) {
        if (!g.contains("*")) return id.equals(g);
        return GLOBS.computeIfAbsent(g, x -> java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(x).replace("*", "\\E.*\\Q"))).matcher(id).matches();
    }

    static double median(List<Double> v, double def) {
        List<Double> s = v.stream().filter(x -> !Double.isNaN(x)).sorted().collect(Collectors.toList());
        if (s.isEmpty()) return def;
        int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2;
    }

    // ================================================================== README
    static void writeReadme(Path out, String curveSummary) throws IOException {
        StringBuilder md = new StringBuilder("# Balance data\n\n");
        md.append("Generated by `tools\\balance.ps1` (the probe of `mods-src/divine_tools` on the headless server, then `tools/Balance.java`). Regenerable; the raw dump stays in `.cache\\balance\\`.\n\n");
        md.append("| | |\n|---|---|\n");
        md.append("| Source | ").append(s(run.getOrDefault("source", "?"))).append(" |\n");
        md.append("| Dumped | ").append(s(run.getOrDefault("date", meta.getOrDefault("time", "?")))).append(" \u00b7 Minecraft ").append(s(meta.get("minecraft"))).append(", Forge ").append(s(meta.get("forge"))).append(" |\n");
        md.append("| Mods loaded on the server | ").append(l(meta.get("mods")).size()).append(" mod ids |\n");
        Map<String, Object> client = m(run.get("clientOnly"));
        md.append("| Client-only jars left out | ").append(client.size()).append(client.isEmpty() ? "" : ": " + String.join(", ", client.keySet())).append(" |\n");
        List<Object> fixes = l(run.get("bootFixes"));
        if (!fixes.isEmpty()) md.append("| Boot fixes | ").append(fixes.stream().map(Balance::s).collect(Collectors.joining("; "))).append(" |\n");
        List<Object> skipped = l(run.get("skippedEntities"));
        if (!skipped.isEmpty()) md.append("| Entities skipped (crashed or hung the server) | ").append(skipped.stream().map(Balance::s).collect(Collectors.joining("; "))).append(" |\n");
        if (!decoys.isEmpty()) md.append("| Datapack summons left out as decoys (2,000+ absorption) | ").append(String.join(", ", decoys)).append(" |\n");
        md.append("| Difficulty / spawn type | ").append(s(meta.get("difficulty"))).append(" / ").append(s(meta.get("spawnType"))).append(" |\n");
        long living = mobs.values().stream().filter(x -> x.living).count(), bosses = mobs.values().stream().filter(x -> x.living && x.boss()).count();
        md.append("| Entities | ").append(mobs.size()).append(" types, ").append(living).append(" living, ").append(bosses).append(" bosses (bar or tag), ").append(killRecs.size()).append(" kill-tested |\n");
        md.append("| Gear | ").append(gear.values().stream().filter(g -> g.melee).count()).append(" melee weapons, ").append(gear.values().stream().filter(g -> g.armorPiece).count()).append(" armor pieces, ")
                .append(gear.values().stream().filter(g -> !g.melee && !g.armorPiece).count()).append(" ranged |\n");
        md.append("| Recipes / loot tables | ").append(recipes.size()).append(" / ").append(tableItems.size()).append(" |\n");
        Map<String, Long> errs = l(summary.get("errors")).stream().map(Balance::m).collect(Collectors.groupingBy(e -> s(e.get("kind")), TreeMap::new, Collectors.counting()));
        md.append("| Probe errors | ").append(errs.isEmpty() ? "none" : errs.toString()).append(" (details in the raw `summary.json`) |\n");
        md.append("| Dump time | ").append(fmt(d(summary.get("totalSec"), 0))).append(" s |\n\n");
        md.append("## Files\n- `bosses.md`: every boss with its stats and top drops; then the strong creatures without a boss bar, and whether they are ever met in the wild\n- `boss-loot.md`: each boss's drops, and what those drops craft into\n");
        md.append("- `gear.md`: vanilla reference tiers, best weapon and armor set per mod, top weapons\n- `mobs.csv`, `weapons.csv`, `armor.csv`: the full tables (open in Excel or LibreOffice)\n");
        md.append("- `progression-items.md`: eyes, keys, compasses and summons: how to get each, and which bosses' drops feed it\n");
        if (curveSummary != null) md.append("- `curve.md`: the difficulty curve per stage (gear available vs the bosses there)\n\n").append(curveSummary);
        md.append("\n## How to read the numbers\n- Player damage per hit includes the base 1 (vanilla tooltips show the same). Attack speed is full-charge attacks per second.\n");
        md.append("- Mob stats are read from a spawned instance (after `finalizeSpawn` and joining the world), so config multipliers and spawn-time changes count. `changed_on_spawn` in `mobs.csv` shows what changed against the registry defaults.\n");
        md.append("- Mob melee damage = `attack_damage` + held weapon. Bosses whose attacks are projectiles, spells or scripted show `?`: their real damage isn't measured yet.\n");
        md.append("- Not modelled yet: damage caps, immunity phases, healing, special attacks, set bonuses, potions, enchantments other than sharpness and protection.\n");
        write(out.resolve("README.md"), md);
    }

    // ================================================================== helpers
    static String modName(String ns) {
        String n = modNames.get(ns);
        if (n != null) return n;
        return ns.startsWith("datapack:") ? "Datapack bosses (" + ns.substring(9) + ")" : ns;
    }
    static String itemLabel(String id) { String n = itemNames.get(id); return n != null ? n : id; }
    static String mobLabel(String id) { Mob mb = mobs.get(id); return mb != null ? mb.label() : id; }
    static String pct(double v) { return v >= 0.995 ? "100%" : v >= 0.1 ? Math.round(v * 100) + "%" : String.format(Locale.ROOT, "%.1f%%", v * 100); }
    static String fmt(double v) {
        if (Double.isNaN(v)) return "";
        if (Math.abs(v - Math.rint(v)) < 1e-6) return String.valueOf((long) Math.rint(v));
        return String.format(Locale.ROOT, Math.abs(v) >= 10 ? "%.1f" : "%.2f", v);
    }
    static String csvRow(String... cells) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            String c = cells[i] == null ? "" : cells[i];
            if (c.contains(",") || c.contains("\"") || c.contains("\n")) c = "\"" + c.replace("\"", "\"\"") + "\"";
            b.append(i == 0 ? "" : ",").append(c);
        }
        return b.append('\n').toString();
    }
    static void write(Path p, CharSequence s) throws IOException { Files.writeString(p, s, StandardCharsets.UTF_8); }

    // ================================================================== minimal JSON reader
    static final class Json {
        final String s; int i;
        Json(String s) { this.s = s; }
        static Object parse(String s) { if (s.startsWith("\ufeff")) s = s.substring(1); return new Json(s).val(); }
        void ws() { while (i < s.length() && " \n\r\t".indexOf(s.charAt(i)) >= 0) i++; }
        Object val() {
            ws();
            char c = s.charAt(i);
            if (c == '{') {
                i++; LinkedHashMap<String, Object> m = new LinkedHashMap<>(); ws();
                if (s.charAt(i) == '}') { i++; return m; }
                while (true) {
                    ws(); String k = str(); ws(); i++; m.put(k, val()); ws();
                    char e = s.charAt(i++);
                    if (e == '}') return m;
                }
            }
            if (c == '[') {
                i++; ArrayList<Object> a = new ArrayList<>(); ws();
                if (s.charAt(i) == ']') { i++; return a; }
                while (true) { a.add(val()); ws(); char e = s.charAt(i++); if (e == ']') return a; }
            }
            if (c == '"') return str();
            int st = i;
            while (i < s.length() && ",}] \n\r\t".indexOf(s.charAt(i)) < 0) i++;
            String t = s.substring(st, i);
            if (t.equals("true")) return Boolean.TRUE;
            if (t.equals("false")) return Boolean.FALSE;
            if (t.equals("null")) return null;
            if (t.equals("NaN")) return Double.NaN;
            if (t.equals("Infinity")) return Double.POSITIVE_INFINITY;
            if (t.equals("-Infinity")) return Double.NEGATIVE_INFINITY;
            try { return Double.parseDouble(t); } catch (Exception e) { return t; }
        }
        String str() {
            i++; StringBuilder b = new StringBuilder();
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n': b.append('\n'); break; case 't': b.append('\t'); break; case 'r': b.append('\r'); break;
                        case 'b': b.append('\b'); break; case 'f': b.append('\f'); break;
                        case 'u': b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; break;
                        default: b.append(e);
                    }
                } else b.append(c);
            }
        }
    }

    // ================================================================== minimal YAML reader (the subset our stage files use)
    // Block mappings and sequences by indentation, "- " items (also "- key: value" maps), flow lists [a, b] and
    // flow maps {a: b}, quoted or plain scalars, and # comments. No anchors, multi-line strings or tags.
    static final class Yaml {
        final List<String> lines = new ArrayList<>(); final List<Integer> ind = new ArrayList<>(); int p;

        static Object parse(String text) {
            Yaml y = new Yaml();
            String carry = null; int carryInd = 0;
            for (String raw : text.replace("\t", "  ").split("\r?\n")) {
                String t = stripComment(raw);
                if (t.trim().isEmpty()) continue;
                int n = 0; while (n < t.length() && t.charAt(n) == ' ') n++;
                String body = t.substring(n).replaceAll("\\s+$", "");
                // a flow list or map may span several lines: join until the brackets balance
                if (carry != null) { carry += " " + body.trim(); if (depth(carry) <= 0) { y.lines.add(carry); y.ind.add(carryInd); carry = null; } continue; }
                if (depth(body) > 0) { carry = body; carryInd = n; continue; }
                y.lines.add(body); y.ind.add(n);
            }
            if (carry != null) { y.lines.add(carry); y.ind.add(carryInd); }
            return y.lines.isEmpty() ? new LinkedHashMap<>() : y.block(y.ind.get(0));
        }

        static int depth(String s) {
            boolean sq = false, dq = false; int d = 0;
            for (char c : s.toCharArray()) {
                if (c == '\'' && !dq) sq = !sq; else if (c == '"' && !sq) dq = !dq;
                else if (!sq && !dq && (c == '[' || c == '{')) d++;
                else if (!sq && !dq && (c == ']' || c == '}')) d--;
            }
            return d;
        }

        static String stripComment(String s) {
            boolean sq = false, dq = false;
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '\'' && !dq) sq = !sq; else if (c == '"' && !sq) dq = !dq;
                else if (c == '#' && !sq && !dq && (i == 0 || s.charAt(i - 1) == ' ')) return s.substring(0, i);
            }
            return s;
        }

        Object block(int indent) {
            if (lines.get(p).startsWith("- ") || lines.get(p).equals("-")) return seq(indent);
            return map(indent);
        }

        List<Object> seq(int indent) {
            List<Object> out = new ArrayList<>();
            while (p < lines.size() && ind.get(p) == indent && (lines.get(p).startsWith("- ") || lines.get(p).equals("-"))) {
                String rest = lines.get(p).equals("-") ? "" : lines.get(p).substring(2).trim();
                int itemIndent = indent + 2;
                if (rest.isEmpty()) { p++; out.add(p < lines.size() && ind.get(p) > indent ? block(ind.get(p)) : null); continue; }
                if (isKeyLine(rest)) {
                    // "- key: value" starts a mapping whose other keys sit at the item indent
                    lines.set(p, rest); ind.set(p, itemIndent);
                    out.add(map(itemIndent));
                } else { p++; out.add(scalar(rest)); }
            }
            return out;
        }

        Map<String, Object> map(int indent) {
            Map<String, Object> out = new LinkedHashMap<>();
            while (p < lines.size() && ind.get(p) == indent && !lines.get(p).startsWith("- ")) {
                String line = lines.get(p);
                int c = keyColon(line);
                if (c < 0) { p++; continue; }
                String key = unquote(line.substring(0, c).trim());
                String rest = line.substring(c + 1).trim();
                p++;
                if (rest.isEmpty()) {
                    if (p < lines.size() && (ind.get(p) > indent || (ind.get(p) == indent && lines.get(p).startsWith("- ")))) out.put(key, block(ind.get(p)));
                    else out.put(key, null);
                } else out.put(key, scalar(rest));
            }
            return out;
        }

        static boolean isKeyLine(String s) { return keyColon(s) > 0 && !s.startsWith("[") && !s.startsWith("{") && !s.startsWith("\"") && !s.startsWith("'"); }

        static int keyColon(String s) {
            boolean sq = false, dq = false; int depth = 0;
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '\'' && !dq) sq = !sq; else if (c == '"' && !sq) dq = !dq;
                else if (!sq && !dq && (c == '[' || c == '{')) depth++;
                else if (!sq && !dq && (c == ']' || c == '}')) depth--;
                else if (c == ':' && !sq && !dq && depth == 0 && (i + 1 == s.length() || s.charAt(i + 1) == ' ')) return i;
            }
            return -1;
        }

        static Object scalar(String s) {
            s = s.trim();
            if (s.startsWith("[")) return flowList(s.substring(1, s.lastIndexOf(']')));
            if (s.startsWith("{")) return flowMap(s.substring(1, s.lastIndexOf('}')));
            if (s.startsWith("\"") || s.startsWith("'")) return unquote(s);
            if (s.equals("true")) return Boolean.TRUE;
            if (s.equals("false")) return Boolean.FALSE;
            if (s.equals("null") || s.equals("~")) return null;
            if (s.matches("-?\\d+(\\.\\d+)?")) return Double.parseDouble(s);
            return s;
        }

        static List<String> splitTop(String s) {
            List<String> parts = new ArrayList<>(); StringBuilder cur = new StringBuilder();
            boolean sq = false, dq = false; int depth = 0;
            for (char c : s.toCharArray()) {
                if (c == '\'' && !dq) sq = !sq; else if (c == '"' && !sq) dq = !dq;
                else if (!sq && !dq && (c == '[' || c == '{')) depth++;
                else if (!sq && !dq && (c == ']' || c == '}')) depth--;
                if (c == ',' && !sq && !dq && depth == 0) { parts.add(cur.toString()); cur.setLength(0); } else cur.append(c);
            }
            if (cur.toString().trim().length() > 0) parts.add(cur.toString());
            return parts;
        }

        static List<Object> flowList(String s) { List<Object> out = new ArrayList<>(); for (String part : splitTop(s)) if (!part.trim().isEmpty()) out.add(scalar(part)); return out; }

        static Map<String, Object> flowMap(String s) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (String part : splitTop(s)) {
                int c = keyColon(part.trim());
                if (c < 0) continue;
                String t = part.trim();
                out.put(unquote(t.substring(0, c).trim()), scalar(t.substring(c + 1)));
            }
            return out;
        }

        static String unquote(String s) {
            s = s.trim();
            if (s.length() >= 2 && ((s.startsWith("\"") && s.endsWith("\"")) || (s.startsWith("'") && s.endsWith("'")))) return s.substring(1, s.length() - 1);
            return s;
        }
    }
}
