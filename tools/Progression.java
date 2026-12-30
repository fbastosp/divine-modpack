// The generator for the progression design (D-014, D-015): turns the design file into what the game reads.
//
// Usage:  java tools/Progression.java <design.yaml> <outDir>
//   writes <outDir>/config/divine_stage.json    the stages, what opens them and what belongs to each, read by divine_stage (D-040)
//          <outDir>/config/divine_unlocks.json  how loot changes as stages open, read by divine_unlocks (D-043)
//          <outDir>/config/divine_worldgen.json how spawns, structures and features change as stages open, read by divine_worldgen (step 6)
//          <outDir>/config/divine_scaling.json  how strong mobs are, from the start and as stages open, read by divine_scaling (step 5)
//          <outDir>/map.md                      a picture of the stages (Mermaid), never edited by hand
// Exit code 1 and nothing written when the design has an error. Run it through tools\progression.ps1.
//
// The design file (a subset of YAML, the same reader as tools/Balance.java):
//   stages:                      # or  acts: [ { id, name, stages: [...] } ]
//     - id: after_guardian       # lower-case letters, digits, underscores
//       name: "After the Guardian"            # optional, for the map
//       requires: [another_stage]             # optional: stages that must be open first
//       unlock: { kill: undergarden:forgotten_guardian }
//       on_unlock: ["say hello"]              # optional: commands run once when it opens
//       opens: [alexsmobs, "iceandfire:dragon*", "#forge:ingots/silver", minecraft:elytra]
//                                             # what doesn't exist until this stage: whole mods, ids, patterns, #tags
//   always: [alexsmobs:banana]                # at the top of the file: never locked, whatever its mod's stage
// The most specific rule wins: an id, then a pattern, then a tag, then the whole mod. What no rule names is always there.
// What can open a stage (any player doing it opens it for the whole world):
//   kill: <mob or #tag>   enter_dimension: <dimension>   enter_biome: <biome>   enter_structure: <structure>
//   obtain: <item or #tag>   advancement: <an existing advancement>
//   criteria: { <name>: { trigger: ..., conditions: ... } }     # any vanilla advancement criterion, as is
//   any: [ {..}, {..} ]   one of them is enough        all: [ {..}, {..} ]   every one is needed
// Several triggers written side by side in "unlock" mean any of them. A stage without "unlock" opens by command only.
//
// Loot by stage (D-043): under a stage, how loot tables change once it is open (divine_unlocks):
//       loot:
//         minecraft:chests/simple_dungeon:
//           add: [ { item: minecraft:diamond, weight: 10, count: [1, 3] } ]   # into the first pool ("pool: 2" for another)
//           add_pool: { rolls: 1, entries: [ { item: minecraft:emerald, count: 2 } ] }   # a pool of its own: extra loot
//           remove: [minecraft:saddle, "#minecraft:music_discs"]   # every entry giving these, added ones too
//           weight: { minecraft:golden_apple: 2, minecraft:name_tag: 0 }   # factors: 2 = twice as often, 0 = never
//         minecraft:chests/village/village_weaponsmith:
//           replace: minecraft:chests/end_city_treasure   # rolls that table instead
// weight in an entry: how often it is picked against the pool's others (1 if left out); count: a number or [min, max].
// A factor is against the pack's own weight, never an earlier stage's. Stages override each other (D-044): where open
// stages say something about the same entry or table, the stage opened last wins. Ids are checked here for their shape
// only; the game says what it can't find.
//
// Rates by stage (D-043, step 6): how world generation changes, at the top of the file (from the world's start) or
// under a stage (from that stage on), read by divine_worldgen:
//   spawns:      { minecraft:zombie: 2, alexsmobs: 0.5 }   # a mob's weight in the spawn lists, against the others there; 0 = never
//   structures:  { minecraft:village_desert: 0.5 }          # the share of its spots a structure takes (at most 1: the pack's own)
//   features:    { "minecraft:ore_diamond*": 0.5 }         # how many times a feature is placed (ores, plants, buildings placed as features)
// The key is a mod, an id, a pattern with * or a #tag (a structure also by its set's id; a feature by its placed or
// configured id, or a kind of a mod's own generator by its name, as "chaospersists:generator/crops": D-049). The value is a factor (2, or x2), or { factor: 2, biomes: [...], dimensions: [...] } to limit it
// (structures take dimensions only), or a list of those. A factor is always against the game's own value (2 = twice
// what the pack has), never against an earlier stage's. Stages override each other (D-044): a thing gets the factor of
// the last section that names it, the start first and then the open stages in the order they opened (the stage opened
// last wins); within a section the rule naming a thing most precisely applies. Two stages that can open in either order
// and set the same thing are noted.
//
// How strong mobs are (D-043, D-108, step 5), at the top of the file (from the world's start) or under a stage (mobs that
// spawn from that stage on; one keeps what it spawned with), read by divine_scaling:
//   mobs:
//     minecraft:zombie: { health: 1.5, armor: +4 }     # one and a half times what the mod gives; four more
//     cataclysm: { health: 0.8, dimensions: [minecraft:the_nether] }   # a whole mod, there only; or a list of such lines
// The key is a mod, an id, a pattern with * or a #tag. The things: damage (of all it does: hits, projectiles, spells,
// breath, explosions), health, armor, toughness, speed, knockback_resistance, sight (how far it notices), or any stat by its id. A number is times (1.5, or x1.5) or added (+4, -4), always against
// what the mod gives, never an earlier stage's. Each number stands on its own: for each thing, the last section that says it
// for the mob wins (D-044), and within a section the line naming the mob most precisely among those that say it.
// Items' own stats (D-039, D-108), at the top of the file only: an item is the same from the first day to the last:
//   items:
//     minecraft:diamond_sword: { damage: 1.5, durability: 2 }   # one and a half times the damage its tooltip shows
// The key as for mobs. The things: damage (a weapon's own hit), attack_speed, armor, toughness, knockback_resistance,
// durability (how many uses), or any stat an item gives, by its id. The numbers as for mobs; no dimensions.
// The player's own power (D-039), at the top or under a stage; it follows the stages as they open, for every player alike:
//   player: { health: +4, damage: 1.1 }    # two more hearts; all they deal a tenth harder
// The things: health, damage (of all they deal), armor, toughness, speed, attack_speed, knockback_resistance, or any stat
// by its id. The numbers and which one wins, as for mobs.
//   world_age: 0.5        # how old vanilla takes the world to be, for its mobs' gear, zombie leaders, phantoms (D-109):
//                         # 0 as in a new world, 1 as in the oldest; at the top or under a stage; as vanilla where none is in force
//
// The reach of searches (D-083): how far the finders look (maps, /locate by a player, dolphins, Explorer's Compass and
// Nature's Compass), at the top of the file only, read by divine_worldgen:
//   reach:
//     structures: { minecraft:mansion: unlimited, "#minecraft:village": 20000 }   # blocks, or unlimited
//     biomes:     { minecraft:mushroom_fields: unlimited }
//     stop_after: 600        # seconds: a search whose reach is set gives up after this long ("not found"); 600 when left out
// The key is a mod, an id, a pattern with * or a #tag; the most precise rule wins. What isn't named keeps each finder's
// own limit (a map: 100 rings of the structure's grid; a compass: its own radius). Only searches off the server thread
// follow it; structures searched together (a map's tag, a compass's group) share the farthest reach among them.
//
// Biome values (D-058, D-061 to D-063): how common biomes are and how large the patches, at the top of the file only
// (read when a world is made, kept by that world; refused under a stage), read by divine_worldgen. Parked (D-066): off
// unless the design says "biome_values: on"; off, nothing of them runs and every biome map is as the pack makes it.
// A name is a biome id, a pattern ("terralith:cave/*"), a #tag, or a whole mod ("biomeswevegone"):
//   biome_values: on                             # the switch (off when absent)
//   biomes:
//     minecraft:overworld:                       # a dimension; an overworld copy is divine_worldgen:ID
//       never: [minecraft:dark_forest]           # no land at all: its entries go to the most alike biomes
//       times: { terralith:lavender_valley: 2, biomeswevegone: 1.5 }   # a factor on what the pack gives: 2 twice as much, 0.5 half
//       land:  { foolish:aspen_forest: 0.5 }     # a share of the ground in percent, for one biome (also one with no land today)
//       only:  [biomeswevegone, "#minecraft:is_jungle"]   # keep these and vanilla's oceans, rivers and shores; every other biome's land goes to the most alike kept one
//       heirs: { minecraft:dark_forest: minecraft:forest }  # taste: where a biome's land goes, or who gives land to it first
//       patch_size: 2                            # every kind of patch twice as wide; or { regions: 2, slices: 1, cells: 2, climate: 2 }
// A biome not named keeps what the pack gives; a biome a mod laid over the list keeps, by default, what it has today.
// Shares' words (mods, biome, share_cell) are refused: shares are deleted (D-062).
//
// Pure ASCII on purpose: Java 17 reads single-file sources as Windows-1252.

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class Progression {
    static final List<String> errors = new ArrayList<>(), warnings = new ArrayList<>(), always = new ArrayList<>();

    static final class Stage {
        String id, name, act;
        List<String> requires = new ArrayList<>(), commands = new ArrayList<>(), advancements = new ArrayList<>(), labels = new ArrayList<>(), opens = new ArrayList<>();
        Map<String, Object> criteria = new LinkedHashMap<>();
        List<List<String>> requirements = new ArrayList<>();
        /** loot by stage: table -> its changes, as divine_unlocks reads them */
        Map<String, Object> loot = new LinkedHashMap<>();
        /** rates by stage: spawns, structures, features -> rules, as divine_worldgen reads them */
        Map<String, Object> rates = new LinkedHashMap<>();
        /** how strong mobs are from this stage on: lines, as divine_scaling reads them */
        List<Object> mobs = new ArrayList<>();
        /** how old vanilla takes the world to be from this stage on (null: not said) */
        Double worldAge;
        /** the player's own power from this stage on: thing to number */
        Map<String, Object> player = new LinkedHashMap<>();
    }

    /** rates from the world's start: the top of the design file */
    static Map<String, Object> startRates = new LinkedHashMap<>();
    /** a test design's "test" section: not part of the pack's design; passed on to the test tools as test.json */
    static Object testSection;

    static final String ID = "[a-z0-9_.-]+:[a-z0-9_./-]+";

    public static void main(String[] args) throws Exception {
        if (args.length < 2) { System.err.println("usage: java tools/Progression.java <design.yaml> <outDir>"); System.exit(2); }
        Path design = Paths.get(args[0]), out = Paths.get(args[1]);
        String text = Files.readString(design, StandardCharsets.UTF_8);
        if (!text.isEmpty() && text.charAt(0) == 0xFEFF) text = text.substring(1); // a byte-order mark some editors add
        Object root = Yaml.parse(text);
        List<Stage> stages = new ArrayList<>();
        Map<String, String> actNames = new LinkedHashMap<>();
        if (root instanceof Map<?, ?> m) {
            if (m.get("acts") instanceof List<?> acts) for (Object a : acts) {
                if (!(a instanceof Map<?, ?> am)) { errors.add("an act must be a mapping with id and stages"); continue; }
                String act = str(am.get("id"));
                if (act == null) { errors.add("an act without an id"); continue; }
                actNames.put(act, am.get("name") == null ? act : str(am.get("name")));
                readStages(am.get("stages"), act, stages);
            }
            if (m.get("stages") != null) readStages(m.get("stages"), null, stages);
            always.addAll(strings(m.get("always"), "always"));
            startRates = readRates(m, "(start)");
            startMobs = readMobs(m.get("mobs"), "(start)");
            items = readLines(m.get("items"), "items", ITEM_THINGS, false, true);
            startWorldAge = readAge(m.get("world_age"), "(start)");
            startPlayer = readPlayer(m.get("player"), "(start)", true);
            reach = readReach(m.get("reach"));
            biomes = readBiomes(m.get("biomes"));
            biomeValues = biomeValuesSwitch(m.get("biome_values"));
            if (!biomes.isEmpty() && !biomeValues) warnings.add("the design has \"biomes:\" but biome_values isn't on: those values aren't used (D-066)");
            testSection = m.get("test");
        }
        if (stages.isEmpty()) errors.add("the design has no stages (expected \"stages:\" or \"acts:\")");

        Map<String, Stage> byId = new LinkedHashMap<>();
        for (Stage s : stages) if (byId.put(s.id, s) != null) errors.add("stage listed twice: " + s.id);
        for (Stage s : stages) for (String need : s.requires) {
            if (!byId.containsKey(need)) errors.add(s.id + " requires a stage that doesn't exist: " + need);
            if (need.equals(s.id)) errors.add(s.id + " requires itself");
        }
        for (Stage s : stages) if (loops(s, byId, new LinkedHashSet<>())) { errors.add("the stages require each other in a circle, through " + s.id); break; }
        // what belongs to each stage: a mod, an id, a pattern with *, or a #tag. The same rule can't sit in two places
        Map<String, String> owner = new LinkedHashMap<>();
        for (String a : always) {
            if (!rule(a)) errors.add("always: not a mod, an id, a pattern or a #tag: " + a);
            else if (owner.put(a, "always") != null) errors.add("\"" + a + "\" is listed twice under always");
        }
        for (Stage s : stages) for (String o : s.opens) {
            if (!rule(o)) { errors.add(s.id + ".opens: not a mod, an id, a pattern or a #tag: " + o); continue; }
            String other = owner.put(o, s.id);
            if (other != null) errors.add("\"" + o + "\" is opened by both " + other + " and " + s.id);
        }
        for (Stage s : stages) if (s.criteria.isEmpty() && s.advancements.isEmpty()) warnings.add(s.id + " has no \"unlock\": only a command opens it");
        structureCeiling(stages);
        if (errors.isEmpty()) eitherOrder(stages);

        for (String w : warnings) System.out.println("note: " + w);
        if (!errors.isEmpty()) {
            for (String e : errors) System.err.println("error: " + e);
            System.err.println(errors.size() + " error(s) in " + design + "; nothing written");
            System.exit(1);
        }

        List<Object> list = new ArrayList<>();
        for (Stage s : stages) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("id", s.id);
            if (!s.requires.isEmpty()) o.put("requires", s.requires);
            if (!s.criteria.isEmpty()) {
                Map<String, Object> unlock = new LinkedHashMap<>();
                unlock.put("criteria", s.criteria);
                unlock.put("requirements", s.requirements);
                o.put("unlock", unlock);
            }
            if (!s.advancements.isEmpty()) o.put("advancements", s.advancements);
            if (!s.commands.isEmpty()) o.put("commands", s.commands);
            if (!s.opens.isEmpty()) o.put("content", s.opens);
            list.add(o);
        }
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("_generated", "by tools/Progression.java from " + design.getFileName() + "; do not edit");
        if (!always.isEmpty()) config.put("always", always);
        config.put("stages", list);
        Path file = out.resolve("config").resolve("divine_stage.json");
        Files.createDirectories(file.getParent());
        StringBuilder sb = new StringBuilder();
        json(config, sb, 0);
        Files.writeString(file, sb.append('\n').toString(), StandardCharsets.UTF_8);

        // divine_unlocks: loot by stage. A setting the design doesn't write keeps the mod's default
        Map<String, Object> lootByStage = new LinkedHashMap<>();
        int lootRules = 0;
        for (Stage s : stages) if (!s.loot.isEmpty()) { lootByStage.put(s.id, s.loot); lootRules += s.loot.size(); }
        Map<String, Object> unlocks = new LinkedHashMap<>();
        unlocks.put("_generated", "by tools/Progression.java from " + design.getFileName() + "; do not edit");
        unlocks.put("_about", List.of(
                "divine_unlocks: what a player can make, find, trade and look up follows the stages (docs/systems/unlocks.md).",
                "loot_by_stage: how loot tables change as each stage opens, from the design file's loot sections (docs/progression/README.md).",
                "A setting not written here keeps its default (quiet_viewer: true). Reload in game: /divine reload"));
        unlocks.put("loot_by_stage", lootByStage);
        Path unlocksFile = out.resolve("config").resolve("divine_unlocks.json");
        StringBuilder ub = new StringBuilder();
        json(unlocks, ub, 0);
        Files.writeString(unlocksFile, ub.append('\n').toString(), StandardCharsets.UTF_8);

        // divine_worldgen: rates by stage (step 6). Settings the design doesn't write yet (dimensions, copies) keep the mod's defaults
        Map<String, Object> byStage = new LinkedHashMap<>();
        int rateRules = rateRuleCount(startRates);
        for (Stage s : stages) if (!s.rates.isEmpty()) { byStage.put(s.id, s.rates); rateRules += rateRuleCount(s.rates); }
        Map<String, Object> rates = new LinkedHashMap<>();
        rates.put("from_start", startRates);
        rates.put("by_stage", byStage);
        Map<String, Object> worldgen = new LinkedHashMap<>();
        worldgen.put("_generated", "by tools/Progression.java from " + design.getFileName() + "; do not edit");
        worldgen.put("_about", List.of(
                "divine_worldgen: what generates and spawns follows the stages (docs/systems/worldgen.md).",
                "rates: how often mobs are picked from the spawn lists, the share of their spots structures take, how many times features are placed,",
                "  from the world's start and from each stage on, from the design file (docs/progression/README.md).",
                "Settings not written here keep their defaults (no dimension filters, no overworld copies). Reload in game: /divine reload"));
        worldgen.put("rates", rates);
        // the reach of searches (D-083): left out when the design sets none (every finder then keeps its own limits)
        if (!reach.isEmpty()) worldgen.put("reach", reach);
        // biome values (D-058, D-061 to D-063): read when a world is made and kept by that world; left out when the design has
        // none; used only with the switch on (D-066)
        if (biomeValues) worldgen.put("biome_values", "on");
        if (!biomes.isEmpty()) worldgen.put("biomes", biomes);
        Path worldgenFile = out.resolve("config").resolve("divine_worldgen.json");
        StringBuilder wb = new StringBuilder();
        json(worldgen, wb, 0);
        Files.writeString(worldgenFile, wb.append('\n').toString(), StandardCharsets.UTF_8);

        // divine_scaling: how strong mobs are (step 5)
        Map<String, Object> mobsByStage = new LinkedHashMap<>();
        int mobLines = startMobs.size();
        for (Stage s : stages) if (!s.mobs.isEmpty()) { mobsByStage.put(s.id, s.mobs); mobLines += s.mobs.size(); }
        Map<String, Object> mobs = new LinkedHashMap<>();
        mobs.put("from_start", startMobs);
        mobs.put("by_stage", mobsByStage);
        Map<String, Object> scaling = new LinkedHashMap<>();
        scaling.put("_generated", "by tools/Progression.java from " + design.getFileName() + "; do not edit");
        scaling.put("_about", List.of(
                "divine_scaling: how strong mobs are follows the stages; how strong items are never changes (docs/systems/scaling.md).",
                "mobs: what each number of the design does to a mob that spawns, from the world's start and from each stage on (docs/progression/README.md).",
                "  times: against what the mod gives; add: on top of it.",
                "world_age: how old vanilla takes the world to be for its mobs' gear, 0 (new) to 1 (the oldest); as vanilla where it says none (D-109).",
                "player: every player's own power, following the stages as they open (D-039).",
                "items: what each number does to an item's own stats, as its tooltip shows them, the whole game long (D-039).",
                "Reload in game: /divine reload"));
        scaling.put("mobs", mobs);
        Map<String, Object> ages = new LinkedHashMap<>();
        if (startWorldAge != null) ages.put("from_start", startWorldAge);
        Map<String, Object> agesByStage = new LinkedHashMap<>();
        for (Stage s : stages) if (s.worldAge != null) agesByStage.put(s.id, s.worldAge);
        if (!agesByStage.isEmpty()) ages.put("by_stage", agesByStage);
        if (!ages.isEmpty()) scaling.put("world_age", ages); // left out when the design says none: vanilla's own
        if (!items.isEmpty()) scaling.put("items", items);
        Map<String, Object> player = new LinkedHashMap<>(), playerByStage = new LinkedHashMap<>();
        if (!startPlayer.isEmpty()) player.put("from_start", startPlayer);
        for (Stage s : stages) if (!s.player.isEmpty()) playerByStage.put(s.id, s.player);
        if (!playerByStage.isEmpty()) player.put("by_stage", playerByStage);
        if (!player.isEmpty()) scaling.put("player", player);
        Path scalingFile = out.resolve("config").resolve("divine_scaling.json");
        StringBuilder cb = new StringBuilder();
        json(scaling, cb, 0);
        Files.writeString(scalingFile, cb.append('\n').toString(), StandardCharsets.UTF_8);

        if (testSection != null) {
            // a test design's own section, read by the test tools only (tools\rates-test.ps1)
            StringBuilder tb = new StringBuilder();
            json(testSection, tb, 0);
            Files.writeString(out.resolve("test.json"), tb.append('\n').toString(), StandardCharsets.UTF_8);
        }

        Files.writeString(out.resolve("map.md"), map(stages, actNames, design.getFileName().toString()) + ratesTable(stages) + mobsTable(stages) + reachTable() + biomesTable(), StandardCharsets.UTF_8);
        long triggers = stages.stream().filter(s -> !s.criteria.isEmpty() || !s.advancements.isEmpty()).count();
        System.out.println(stages.size() + " stage(s), " + triggers + " with a trigger, " + lootRules + " loot rule(s), " + rateRules + " rate rule(s), " + mobLines + " line(s) on mobs, " + items.size() + " on items -> "
                + file + ", " + unlocksFile + ", " + worldgenFile + ", " + scalingFile + " and " + out.resolve("map.md"));
    }

    // ------------------------------------------------------------------ loot by stage (D-043)
    static final Set<String> LOOT_KEYS = Set.of("add", "add_pool", "remove", "weight", "replace");

    /** A stage's "loot": table -> what changes once the stage is open, checked and written the way divine_unlocks reads it. */
    static void readLoot(Stage s, Object o) {
        if (o == null) return;
        if (!(o instanceof Map<?, ?> tables)) { errors.add(s.id + ".loot must map loot tables to their changes, like  minecraft:chests/simple_dungeon: { remove: [minecraft:saddle] }"); return; }
        for (Map.Entry<?, ?> t : tables.entrySet()) {
            String table = String.valueOf(t.getKey());
            String where = s.id + ".loot." + table;
            if (!table.matches(ID)) { errors.add(s.id + ".loot: not a loot table id: " + table); continue; }
            if (!(t.getValue() instanceof Map<?, ?> r)) { errors.add(where + " must be a mapping of add, add_pool, remove, weight, replace"); continue; }
            for (Object k : r.keySet()) if (!LOOT_KEYS.contains(String.valueOf(k))) errors.add(where + ": \"" + k + "\" is not one of add, add_pool, remove, weight, replace");
            Map<String, Object> out = new LinkedHashMap<>();
            if (r.get("add") != null) {
                List<Object> add = entries(r.get("add"), where + ".add", true);
                if (!add.isEmpty()) out.put("add", add);
            }
            if (r.get("add_pool") != null) {
                if (!(r.get("add_pool") instanceof Map<?, ?> p)) errors.add(where + ".add_pool must be a mapping like { rolls: 1, entries: [ { item: minecraft:emerald } ] }");
                else {
                    for (Object k : p.keySet()) if (!Set.of("rolls", "entries").contains(String.valueOf(k))) errors.add(where + ".add_pool: \"" + k + "\" is not one of rolls, entries");
                    Integer rolls = p.get("rolls") == null ? Integer.valueOf(1) : whole(p.get("rolls"), where + ".add_pool.rolls", 1);
                    List<Object> entries = entries(p.get("entries"), where + ".add_pool.entries", false);
                    if (entries.isEmpty()) errors.add(where + ".add_pool has no entries");
                    Map<String, Object> pool = new LinkedHashMap<>();
                    if (rolls != null) pool.put("rolls", rolls);
                    pool.put("entries", entries);
                    out.put("add_pool", pool);
                }
            }
            if (r.get("remove") != null) {
                List<String> remove = new ArrayList<>();
                for (String x : strings(r.get("remove"), where + ".remove")) if (itemOrTag(x, where + ".remove")) remove.add(x);
                if (!remove.isEmpty()) out.put("remove", remove);
            }
            if (r.get("weight") != null) {
                if (!(r.get("weight") instanceof Map<?, ?> w)) errors.add(where + ".weight must map items or #tags to a factor, like { minecraft:golden_apple: 2 }");
                else {
                    Map<String, Object> weight = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> e : w.entrySet()) {
                        String k = String.valueOf(e.getKey());
                        if (!itemOrTag(k, where + ".weight")) continue;
                        if (!(e.getValue() instanceof Double f) || f < 0) { errors.add(where + ".weight." + k + ": a factor is a number, 0 or more (2 = twice as often, 0 = never), got: " + e.getValue()); continue; }
                        weight.put(k, f);
                    }
                    if (!weight.isEmpty()) out.put("weight", weight);
                }
            }
            if (r.get("replace") != null) {
                String with = str(r.get("replace"));
                if (with == null || !with.matches(ID)) errors.add(where + ".replace: not a loot table id: " + r.get("replace"));
                else if (with.equals(table)) errors.add(where + ".replace: a table can't roll itself instead");
                else {
                    if (!kind(table).equals(kind(with))) warnings.add(where + ".replace: " + with + " is another kind of table (" + kind(with) + ", not " + kind(table)
                            + "): it is rolled with what the game gives the original (a chest's place, a mob's killer...), so some of its entries may never come out");
                    out.put("replace", with);
                }
            }
            if (out.isEmpty()) warnings.add(where + " changes nothing");
            else if (s.loot.put(table, out) != null) errors.add(where + " is written twice in the stage");
        }
    }

    /** chests, entities, gameplay, blocks...: the first part of a table's path */
    static String kind(String table) {
        String p = table.substring(table.indexOf(':') + 1);
        int i = p.indexOf('/');
        return i < 0 ? p : p.substring(0, i);
    }

    static boolean itemOrTag(String x, String where) {
        if (x != null && x.matches("#?" + ID)) return true;
        errors.add(where + ": not an item id or a #tag: " + x);
        return false;
    }

    static Integer whole(Object o, String where, int min) {
        if (o instanceof Double d && d == Math.rint(d) && d >= min) return d.intValue();
        errors.add(where + ": a whole number, " + min + " or more, was expected, got: " + o);
        return null;
    }

    /** Entries a stage adds: { item, weight (1 when left out), count (1, a number or [min, max]), pool (1; not in add_pool) }. */
    static List<Object> entries(Object o, String where, boolean pools) {
        List<Object> out = new ArrayList<>();
        if (!(o instanceof List<?> l)) { errors.add(where + " must be a list of entries, like [ { item: minecraft:diamond, weight: 5, count: [1, 3] } ]"); return out; }
        Set<String> keys = pools ? Set.of("item", "weight", "count", "pool") : Set.of("item", "weight", "count");
        for (Object e : l) {
            if (!(e instanceof Map<?, ?> m)) { errors.add(where + ": an entry is a mapping like { item: minecraft:diamond, weight: 5 }"); continue; }
            for (Object k : m.keySet()) if (!keys.contains(String.valueOf(k))) errors.add(where + ": \"" + k + "\" is not one of item, weight, count" + (pools ? ", pool" : ""));
            String item = str(m.get("item"));
            if (item == null || !item.matches(ID)) { errors.add(where + ": an entry needs an item id, got: " + m.get("item")); continue; }
            String at = where + " (" + item + ")";
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("item", item);
            if (m.get("weight") != null) { Integer w = whole(m.get("weight"), at + ".weight", 1); if (w != null) x.put("weight", w); }
            Object c = m.get("count");
            if (c instanceof List<?> cl) {
                if (cl.size() != 2) errors.add(at + ".count: one number or [min, max]");
                else {
                    Integer lo = whole(cl.get(0), at + ".count", 1), hi = whole(cl.get(1), at + ".count", 1);
                    if (lo != null && hi != null) {
                        if (hi < lo) errors.add(at + ".count: [min, max] with min no more than max");
                        else x.put("count", List.of(lo, hi));
                    }
                }
            } else if (c != null) { Integer n = whole(c, at + ".count", 1); if (n != null) x.put("count", n); }
            if (pools && m.get("pool") != null) { Integer p = whole(m.get("pool"), at + ".pool", 1); if (p != null) x.put("pool", p); }
            out.add(x);
        }
        return out;
    }

    // ------------------------------------------------------------------ biome values (D-058, D-061 to D-063)
    /** dimension -> { never, times, land, only, heirs, patch_size, measure }, as divine_worldgen reads it */
    static Map<String, Object> biomes = new LinkedHashMap<>();
    /** biome_values: on (D-066: biome values are parked, off unless the design turns them on) */
    static boolean biomeValues;

    static boolean biomeValuesSwitch(Object o) {
        if (o == null) return false;
        String s = String.valueOf(o).trim().toLowerCase(java.util.Locale.ROOT);
        if (s.equals("on") || s.equals("true")) return true;
        if (!s.equals("off") && !s.equals("false")) errors.add("biome_values must be on or off, not \"" + o + "\"");
        return false;
    }
    /** the kinds of patch a size can be given for by itself: a library's cells, and the climate zones of a map laid out by climate */
    static final Set<String> PATCH_KINDS = Set.of("regions", "slices", "cells", "climate");
    static final Set<String> BIOME_WORDS = Set.of("never", "times", "land", "only", "heirs", "patch_size", "measure");

    /**
     * The "biomes" part, at the top of the file only: per dimension, the biomes with no land (never), factors on what the
     * pack gives (times), shares of the ground in percent (land), the only biomes kept (only), heirs, and how large the
     * patches are (patch_size: one number, or one per kind). {@code measure} is a test's knob (how the list measure spreads
     * its places). Contradictions are refused: a biome named never and given land, shares of the ground over 100%.
     */
    static Map<String, Object> readBiomes(Object o) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (o == null) return out;
        if (!(o instanceof Map<?, ?> dims)) { errors.add("biomes must map dimensions to their values, like  minecraft:overworld: { never: [minecraft:dark_forest] }"); return out; }
        for (Map.Entry<?, ?> d : dims.entrySet()) {
            String dim = str(d.getKey()), at = "biomes." + dim;
            if (dim == null || !dim.matches(ID)) { errors.add("biomes: not a dimension (like minecraft:overworld, or divine_worldgen:COPY for a copy): " + d.getKey()); continue; }
            if (!(d.getValue() instanceof Map<?, ?> v)) { errors.add(at + " must hold never, times, land, only, heirs or patch_size"); continue; }
            Map<String, Object> one = new LinkedHashMap<>();
            for (Object k : v.keySet()) {
                String w = String.valueOf(k);
                if (Set.of("mods", "biome", "share_cell").contains(w)) errors.add(at + "." + w + ": a word of biome shares, which are deleted (D-062); write never (no land), times (a factor on what the pack gives: 2 twice as much, 0.5 half) or land (a share of the ground in percent, for one biome)");
                else if (!BIOME_WORDS.contains(w)) errors.add(at + ": \"" + k + "\" isn't one of never, times, land, only, heirs, patch_size");
            }
            Object p = v.get("patch_size");
            if (p instanceof Map<?, ?> kinds) {
                Map<String, Object> sizes = new LinkedHashMap<>();
                for (Map.Entry<?, ?> k : kinds.entrySet()) {
                    if (!PATCH_KINDS.contains(String.valueOf(k.getKey()))) { errors.add(at + ".patch_size: \"" + k.getKey() + "\" isn't one of " + new java.util.TreeSet<>(PATCH_KINDS)); continue; }
                    Double f = patch(k.getValue(), at + ".patch_size." + k.getKey(), String.valueOf(k.getKey()));
                    if (f != null) sizes.put(String.valueOf(k.getKey()), f);
                }
                if (!sizes.isEmpty()) one.put("patch_size", sizes);
            } else if (p != null) {
                Double f = patch(p, at + ".patch_size", null);
                if (f != null) one.put("patch_size", f);
            }
            List<String> never = new ArrayList<>();
            if (v.get("never") != null) {
                never = strings(v.get("never"), at + ".never");
                for (String n : never) if (!rule(n)) errors.add(at + ".never: not a biome, a pattern, a #tag or a mod: " + n);
                if (never.isEmpty()) errors.add(at + ".never is empty (leave it out)");
                else one.put("never", never);
            }
            Map<String, Object> times = new LinkedHashMap<>();
            if (v.get("times") instanceof Map<?, ?> tm) for (Map.Entry<?, ?> e : tm.entrySet()) {
                String n = str(e.getKey());
                if (!rule(n)) { errors.add(at + ".times: not a biome, a pattern, a #tag or a mod: " + e.getKey()); continue; }
                Double f = factor(e.getValue(), at + ".times." + n);
                if (f == null) continue;
                if (f == 0) { errors.add(at + ".times." + n + ": 0 takes a biome out; write it under never"); continue; }
                if (f == 1) warnings.add(at + ".times." + n + ": 1 changes nothing");
                times.put(n, f);
            } else if (v.get("times") != null) errors.add(at + ".times must map biomes to a factor, like  terralith:lavender_valley: 2");
            if (!times.isEmpty()) one.put("times", times);
            Map<String, Object> land = new LinkedHashMap<>();
            double total = 0;
            if (v.get("land") instanceof Map<?, ?> lm) for (Map.Entry<?, ?> e : lm.entrySet()) {
                String n = str(e.getKey());
                if (n == null || !n.matches(ID) || n.contains("*")) { errors.add(at + ".land: a share of the ground names one biome by its id (like foolish:aspen_forest): " + e.getKey()); continue; }
                if (!(e.getValue() instanceof Double p0) || !(p0 > 0) || p0 > 100) { errors.add(at + ".land." + n + ": a share of the ground in percent, above 0 and at most 100 (0.5 = half of one percent), got: " + e.getValue()); continue; }
                land.put(n, p0);
                total += p0;
            } else if (v.get("land") != null) errors.add(at + ".land must map biomes to a share of the ground in percent, like  foolish:aspen_forest: 0.5");
            if (total > 100) errors.add(at + ".land: the shares of the ground come to " + trimNumber(total) + "%, more than all of it");
            if (!land.isEmpty()) one.put("land", land);
            if (v.get("only") != null) {
                List<String> only = strings(v.get("only"), at + ".only");
                for (String o1 : only) if (!rule(o1)) errors.add(at + ".only: not a mod, a biome, a pattern or a #tag: " + o1);
                if (only.isEmpty()) errors.add(at + ".only is empty (leave it out to keep every biome)");
                else one.put("only", only);
            }
            Map<String, Object> heirs = new LinkedHashMap<>();
            if (v.get("heirs") instanceof Map<?, ?> hm) for (Map.Entry<?, ?> e : hm.entrySet()) {
                String a = str(e.getKey()), b = str(e.getValue());
                if (a == null || b == null || !a.matches(ID) || !b.matches(ID) || a.contains("*") || b.contains("*")) { errors.add(at + ".heirs: a biome to a biome, by their ids (like minecraft:dark_forest: minecraft:forest): " + e.getKey() + ": " + e.getValue()); continue; }
                if (never.contains(b)) errors.add(at + ".heirs." + a + ": its heir " + b + " is named never");
                heirs.put(a, b);
            } else if (v.get("heirs") != null) errors.add(at + ".heirs must map a biome to its heir, like  minecraft:dark_forest: minecraft:forest");
            if (!heirs.isEmpty()) one.put("heirs", heirs);
            for (String n : never) {
                if (land.containsKey(n)) errors.add(at + ": " + n + " is named never and given land");
                if (times.containsKey(n)) errors.add(at + ": " + n + " is named never and given a factor");
            }
            for (String n : land.keySet()) if (times.containsKey(n)) errors.add(at + ": " + n + " is given both a factor and a share of the ground");
            if (v.get("measure") instanceof Map<?, ?> mm) {
                Map<String, Object> m = new LinkedHashMap<>();
                for (Map.Entry<?, ?> e : mm.entrySet()) if (Set.of("step", "half").contains(String.valueOf(e.getKey())) && e.getValue() instanceof Double x && x > 0) m.put(String.valueOf(e.getKey()), x.intValue());
                    else errors.add(at + ".measure: step and half, in blocks (a test's knob), got: " + e.getKey() + ": " + e.getValue());
                if (!m.isEmpty()) one.put("measure", m);
            } else if (v.get("measure") != null) errors.add(at + ".measure: { step: 96, half: 24000 } (a test's knob)");
            if (!one.isEmpty()) out.put(dim, one);
        }
        return out;
    }

    /** A patch size: a number above 0 (2 = twice as wide). Libraries take sizes in doublings only: what another number comes to is noted. */
    static Double patch(Object v, String where, String kind) {
        Double f = factor(v, where);
        if (f == null) return null;
        if (f <= 0) { errors.add(where + ": a patch size is above 0 (1 = as the pack has it, 2 = twice as wide)"); return null; }
        long steps = Math.round(Math.log(f) / Math.log(2));
        double reached = Math.pow(2, steps);
        if (Math.abs(reached - f) > 1e-9 && !"climate".equals(kind) && !"cells".equals(kind))
            warnings.add(where + ": " + trimNumber(f) + " comes to " + trimNumber(reached) + " for regions and slices (their libraries take sizes in doublings only)");
        return f;
    }

    static String trimNumber(double f) { return f == Math.rint(f) ? String.valueOf((long) f) : String.valueOf(f); }

    /** The biome values in a table for map.md. */
    static String biomesTable() {
        if (biomes.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\n## Biome values (fixed when a world is made, D-058)\n\n"
                + (biomeValues ? "" : "**Off** (`biome_values` isn't `on`, D-066): these values aren't used; every biome map is as the pack makes it.\n\n")
                + "The dimension's lists are edited when a world is made (D-061 to D-063): whole entries handed from one biome to another, by each biome's own climate, its kind and its place in the lists. "
                + "\"Never\": no land; \"times\": a factor on what the pack gives; \"land\": a share of the ground; \"only\": keep these and vanilla's coasts. A biome not named keeps what the pack gives; a biome a mod laid over the list keeps what it has today. "
                + "What each number gives in a world is measured when that world is made (`/divineworldgen biomes plan`). A world keeps the values it was made with.\n\n| Dimension | Never | Times | Land (% of the ground) | Only | Heirs | Patch size |\n|---|---|---|---|---|---|---|\n");
        for (Map.Entry<String, Object> d : biomes.entrySet()) {
            Map<?, ?> v = (Map<?, ?>) d.getValue();
            sb.append("| `").append(d.getKey()).append("` | ").append(v.get("never") == null ? "" : String.join(", ", strings(v.get("never"), "never")))
                    .append(" | ").append(v.get("times") == null ? "" : cell(v.get("times"))).append(" | ").append(v.get("land") == null ? "" : cell(v.get("land")))
                    .append(" | ").append(v.get("only") == null ? "" : String.join(", ", strings(v.get("only"), "only")))
                    .append(" | ").append(v.get("heirs") == null ? "" : v.get("heirs").toString()).append(" | ").append(v.get("patch_size") == null ? "as the pack has it" : cell(v.get("patch_size"))).append(" |\n");
        }
        return sb.toString();
    }

    static String cell(Object o) {
        if (!(o instanceof Map<?, ?> m)) return "x" + trimNumber(((Number) o).doubleValue());
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<?, ?> e : m.entrySet()) sb.append(sb.length() == 0 ? "" : ", ").append(e.getKey()).append(" x").append(trimNumber(((Number) e.getValue()).doubleValue()));
        return sb.toString();
    }

    // ------------------------------------------------------------------ rates by stage (D-043, step 6)
    static final List<String> RATE_KINDS = List.of("spawns", "structures", "features");

    /** A section's rates (the top of the file, or a stage): spawns, structures, features -> rules, as divine_worldgen reads them. */
    /** the reach of searches (D-083): the top of the design file, as divine_worldgen reads it */
    static Map<String, Object> reach = new LinkedHashMap<>();

    /** reach: { structures: { name: blocks | unlimited }, biomes: { ... }, stop_after: seconds } */
    static Map<String, Object> readReach(Object o) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (o == null) return out;
        if (!(o instanceof Map<?, ?> m)) { errors.add("reach must hold structures and biomes, like  structures: { minecraft:mansion: unlimited }"); return out; }
        for (Object k : m.keySet()) if (!Set.of("structures", "biomes", "stop_after").contains(String.valueOf(k))) errors.add("reach: \"" + k + "\" is not one of structures, biomes, stop_after");
        for (String kind : List.of("structures", "biomes")) {
            Object rules = m.get(kind);
            if (rules == null) continue;
            if (!(rules instanceof Map<?, ?> rm)) { errors.add("reach." + kind + " must map names to a distance in blocks, or unlimited"); continue; }
            List<Object> list = new ArrayList<>();
            for (Map.Entry<?, ?> e : rm.entrySet()) {
                String target = String.valueOf(e.getKey()), at = "reach." + kind + "." + target;
                if (!rule(target)) { errors.add(at + ": not a mod, an id, a pattern or a #tag"); continue; }
                Object v = e.getValue();
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("match", target);
                if (v instanceof String s && s.equalsIgnoreCase("unlimited")) r.put("blocks", -1.0); // as divine_worldgen reads "no limit"
                else if (v instanceof Double d && d >= 1 && d <= 30_000_000 && d == Math.rint(d)) r.put("blocks", d);
                else { errors.add(at + ": a reach is a distance in blocks (a whole number, 1 or more) or unlimited, got: " + v); continue; }
                list.add(r);
            }
            if (!list.isEmpty()) out.put(kind, list);
        }
        Object stop = m.get("stop_after");
        if (stop != null) {
            if (stop instanceof Double d && d >= 1 && d == Math.rint(d)) out.put("stop_after_seconds", d);
            else errors.add("reach.stop_after: seconds, a whole number of 1 or more, got: " + stop);
        }
        if (out.containsKey("stop_after_seconds") && !out.containsKey("structures") && !out.containsKey("biomes")) warnings.add("reach.stop_after is set but no reach is: nothing uses it");
        return out;
    }

    /** For the map: the reach of searches, as set. */
    static String reachTable() {
        if (reach.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\n## The reach of searches (D-083)\n\n"
                + "How far the finders look for these (maps, /locate by a player, dolphins, Explorer's Compass, Nature's Compass), when they search off the server thread; "
                + "what isn't named keeps each finder's own limit. A search whose reach is set gives up after "
                + (reach.get("stop_after_seconds") instanceof Double d ? String.valueOf(d.longValue()) : "600") + " s, as \"not found\".\n\n| Kind | Name | Reach |\n|---|---|---|\n");
        for (String kind : List.of("structures", "biomes")) {
            if (!(reach.get(kind) instanceof List<?> rules)) continue;
            for (Object r : rules) {
                Map<?, ?> rule = (Map<?, ?>) r;
                double blocks = (Double) rule.get("blocks");
                sb.append("| ").append(kind.equals("structures") ? "structure" : "biome").append(" | `").append(rule.get("match")).append("` | ")
                        .append(blocks < 0 ? "no limit" : String.valueOf((long) blocks) + " blocks").append(" |\n");
            }
        }
        return sb.toString();
    }

    static Map<String, Object> readRates(Map<?, ?> m, String where) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String kind : RATE_KINDS) {
            Object o = m.get(kind);
            if (o == null) continue;
            List<Object> rules = rateRules(o, where + "." + kind, kind);
            if (!rules.isEmpty()) out.put(kind, rules);
        }
        return out;
    }

    static List<Object> rateRules(Object o, String where, String kind) {
        List<Object> out = new ArrayList<>();
        if (!(o instanceof Map<?, ?> rules)) {
            errors.add(where + " must map " + (kind.equals("spawns") ? "mobs" : kind) + " to a factor, like  " + (kind.equals("spawns") ? "minecraft:zombie" : kind.equals("structures") ? "minecraft:village_desert" : "\"minecraft:ore_diamond*\"") + ": 0.5");
            return out;
        }
        for (Map.Entry<?, ?> e : rules.entrySet()) {
            String target = String.valueOf(e.getKey());
            String at = where + "." + target;
            if (!rule(target)) { errors.add(at + ": not a mod, an id, a pattern or a #tag"); continue; }
            List<Object> values = new ArrayList<>();
            if (e.getValue() instanceof List<?> l) values.addAll(l); else values.add(e.getValue());
            if (values.isEmpty()) errors.add(at + ": no factor");
            for (Object v : values) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("match", target);
                Object factor = v;
                if (v instanceof Map<?, ?> vm) {
                    for (Object k : vm.keySet()) if (!Set.of("factor", "biomes", "dimensions").contains(String.valueOf(k))) errors.add(at + ": \"" + k + "\" is not one of factor, biomes, dimensions");
                    factor = vm.get("factor");
                    if (vm.get("biomes") != null) {
                        if (kind.equals("structures")) errors.add(at + ": structures take no biomes (a structure's spots don't follow biomes); limit it by dimensions");
                        else {
                            List<String> bs = strings(vm.get("biomes"), at + ".biomes");
                            for (String b : bs) if (!rule(b)) errors.add(at + ".biomes: not a biome, a mod, a pattern or a #tag: " + b);
                            if (bs.isEmpty()) errors.add(at + ".biomes is empty");
                            r.put("biomes", bs);
                        }
                    }
                    if (vm.get("dimensions") != null) {
                        List<String> ds = strings(vm.get("dimensions"), at + ".dimensions");
                        for (String d : ds) if (d == null || !d.matches(ID)) errors.add(at + ".dimensions: not a dimension id: " + d);
                        if (ds.isEmpty()) errors.add(at + ".dimensions is empty");
                        r.put("dimensions", ds);
                    }
                }
                Double f = factor(factor, at);
                if (f == null) continue;
                r.put("factor", f);
                out.add(r);
            }
        }
        return out;
    }

    /** 2, 0.5, 0, or "x2" as in the design's sketches */
    static Double factor(Object v, String where) {
        if (v instanceof Double d && d >= 0) return d;
        if (v instanceof String s && s.matches("x\\d+(\\.\\d+)?")) return Double.parseDouble(s.substring(1));
        errors.add(where + ": a factor is a number, 0 or more (2 = twice, 0.5 = half, 0 = none), got: " + v);
        return null;
    }

    // ------------------------------------------------------------------ how strong mobs are (D-043, D-108, step 5)
    /** The design's words for what every creature has; any other stat by its id. The same words as divine_scaling's (Strengths.WORDS). */
    static final List<String> MOB_THINGS = List.of("damage", "health", "armor", "toughness", "speed", "knockback_resistance", "sight", "effects", "healing", "explosion");
    /** The same for items: damage is a weapon's own hit here, a stat of the game; what else it does is its power (Strengths.ITEMS). */
    static final List<String> ITEM_THINGS = List.of("damage", "attack_speed", "armor", "toughness", "knockback_resistance", "durability", "power", "cooldown", "effects", "healing");
    /** lines on mobs from the world's start: the top of the design file */
    static List<Object> startMobs = new ArrayList<>();
    /** lines on items: the top of the design file only (D-039) */
    static List<Object> items = new ArrayList<>();

    /** A "mobs" part: a name to its numbers, or to a list of them (one line for some dimensions, another for the rest). */
    static List<Object> readMobs(Object o, String where) { return readLines(o, where + ".mobs", MOB_THINGS, true, where.equals("(start)")); }

    /**
     * Lines on mobs or on items, as divine_scaling reads them. {@code things}: the words for what a number can be on.
     * {@code places}: whether a line can be for some dimensions only. {@code first}: nothing comes before (a 1 changes nothing).
     */
    static List<Object> readLines(Object o, String where, List<String> things, boolean places, boolean first) {
        List<Object> out = new ArrayList<>();
        if (o == null) return out;
        String like = places ? "like  minecraft:zombie: { health: 1.5, armor: +4 }" : "like  minecraft:diamond_sword: { damage: 1.5, durability: 2 }";
        if (!(o instanceof Map<?, ?> lines)) { errors.add(where + " must map " + (places ? "mobs" : "items") + " to their numbers, " + like); return out; }
        for (Map.Entry<?, ?> e : lines.entrySet()) {
            String target = String.valueOf(e.getKey()), at = where + "." + target;
            if (!rule(target)) { errors.add(at + ": not a mod, an id, a pattern or a #tag"); continue; }
            List<Object> values = new ArrayList<>();
            if (e.getValue() instanceof List<?> l) values.addAll(l); else values.add(e.getValue());
            if (values.isEmpty()) errors.add(at + ": no numbers");
            for (Object v : values) {
                if (!(v instanceof Map<?, ?> m)) { errors.add(at + ": a number for each thing was expected, " + like + ", got: " + v); continue; }
                Map<String, Object> line = new LinkedHashMap<>(), gives = new LinkedHashMap<>();
                line.put("match", target);
                boolean said = false;
                for (Map.Entry<?, ?> g : m.entrySet()) {
                    String thing = String.valueOf(g.getKey());
                    if (thing.equals("dimensions") && !places) { errors.add(at + ": an item is the same in every dimension"); continue; }
                    if (thing.equals("dimensions")) {
                        List<String> ds = strings(g.getValue(), at + ".dimensions");
                        for (String d : ds) if (d == null || !d.matches(ID)) errors.add(at + ".dimensions: not a dimension id: " + d);
                        if (ds.isEmpty()) errors.add(at + ".dimensions is empty");
                        line.put("dimensions", ds);
                        continue;
                    }
                    said = true;
                    if (places && thing.equals("minecraft:generic.attack_damage")) { errors.add(at + ": a mob's damage is more than its damage stat (most of what bosses do doesn't follow it): write damage"); continue; }
                    if (!things.contains(thing) && !thing.matches(ID)) { errors.add(at + ": \"" + thing + "\" is not one of " + String.join(", ", things) + (places ? ", dimensions" : "") + ", or a stat's id"); continue; }
                    Map<String, Object> n = number(g.getValue(), at + "." + thing);
                    if (n == null) continue;
                    if (thing.equals("health") && Double.valueOf(0).equals(n.get("times"))) { errors.add(at + ".health: a mob with no health can't live; to keep one out, use spawns"); continue; }
                    if (thing.equals("attack_speed") && Double.valueOf(0).equals(n.get("times"))) { errors.add(at + ".attack_speed: a weapon at 0 would never be ready again"); continue; }
                    if (first && Double.valueOf(1).equals(n.get("times"))) warnings.add(at + "." + thing + ": 1 changes nothing");
                    gives.put(thing, n);
                }
                if (!said) errors.add(at + ": no numbers, " + like);
                if (gives.isEmpty()) continue;
                line.put("gives", gives);
                out.add(line);
            }
        }
        return out;
    }

    /** The same for the player (Strengths.PLAYER). */
    static final List<String> PLAYER_THINGS = List.of("health", "damage", "armor", "toughness", "speed", "attack_speed", "knockback_resistance");
    /** the player's own power from the world's start: the top of the design file */
    static Map<String, Object> startPlayer = new LinkedHashMap<>();

    /** A "player" part: { thing: number }, for every player alike. */
    static Map<String, Object> readPlayer(Object o, String where, boolean first) {
        Map<String, Object> out = new LinkedHashMap<>();
        String at = where + ".player";
        if (o == null) return out;
        if (!(o instanceof Map<?, ?> m) || m.isEmpty()) { errors.add(at + " must map things to numbers, like { health: +4, damage: 1.1 }"); return out; }
        for (Map.Entry<?, ?> e : m.entrySet()) {
            String thing = String.valueOf(e.getKey());
            if (thing.equals("minecraft:generic.attack_damage")) { errors.add(at + ": what a player deals is more than this stat: write damage"); continue; }
            if (!PLAYER_THINGS.contains(thing) && !thing.matches(ID)) { errors.add(at + ": \"" + thing + "\" is not one of " + String.join(", ", PLAYER_THINGS) + ", or a stat's id"); continue; }
            Map<String, Object> n = number(e.getValue(), at + "." + thing);
            if (n == null) continue;
            if ((thing.equals("health") || thing.equals("attack_speed")) && Double.valueOf(0).equals(n.get("times"))) { errors.add(at + "." + thing + ": nobody plays with none"); continue; }
            if (first && Double.valueOf(1).equals(n.get("times"))) warnings.add(at + "." + thing + ": 1 changes nothing");
            out.put(thing, n);
        }
        return out;
    }

    /** how old vanilla takes the world to be from the world's start (D-109; null: not said) */
    static Double startWorldAge;

    static Double readAge(Object v, String where) {
        if (v == null || v instanceof Double d && d >= 0 && d <= 1) return (Double) v;
        errors.add(where + ".world_age: a number from 0 (as in a new world) to 1 (as in the oldest) was expected, got: " + v);
        return null;
    }

    /** 1.5, or x1.5: times what the mod gives. +4, or -4 (a factor is never below 0): added to it. As divine_scaling reads it. */
    static Map<String, Object> number(Object v, String where) {
        if (v instanceof Double d) return map(d < 0 ? "add" : "times", d);
        if (v instanceof String s && s.matches("x\\d+(\\.\\d+)?")) return map("times", Double.parseDouble(s.substring(1)));
        if (v instanceof String s && s.matches("[+-]\\d+(\\.\\d+)?")) return map("add", Double.parseDouble(s));
        errors.add(where + ": a number was expected (1.5: one and a half times what the mod gives; +4: four more), got: " + v);
        return null;
    }

    /** For people: x1.5, +4, -4. */
    static String say(Object number) {
        Map<?, ?> n = (Map<?, ?>) number;
        return n.get("times") != null ? "x" + trimNumber((Double) n.get("times")) : ((Double) n.get("add") < 0 ? "" : "+") + trimNumber((Double) n.get("add"));
    }

    /**
     * For the map: what a mob that spawns gets once a stage and everything it requires are open, by the name each line is
     * written with. A mob named by its id: what the game gives it, wider lines included; a #tag's members aren't known here.
     */
    @SuppressWarnings("unchecked")
    static String mobsTable(List<Stage> stages) {
        String onItems = itemsTable();
        boolean ages = startWorldAge != null || stages.stream().anyMatch(s -> s.worldAge != null);
        boolean players = !startPlayer.isEmpty() || stages.stream().anyMatch(s -> !s.player.isEmpty());
        if (!ages && !players && startMobs.isEmpty() && stages.stream().allMatch(s -> s.mobs.isEmpty())) return onItems;
        Map<String, Stage> byId = new LinkedHashMap<>();
        for (Stage s : stages) byId.put(s.id, s);
        StringBuilder sb = new StringBuilder("\n## How strong mobs are once each stage is open\n\nMobs that spawn from then on; one keeps what it spawned with. With everything the stage requires open before it, and nothing else. Every number is against what the mod gives (x1.5: one and a half times; +4: four more), and stands on its own: for each thing, the stage opened last that says it wins (D-044, D-108), and within a stage the line naming the mob most precisely. A mob named by its id: what the game gives it, wider lines included. A #tag's members aren't known here. World age: how old vanilla takes the world to be for its mobs' gear (0 new, 1 the oldest, D-109). The player: what every player has while the stage is the last to open.\n\n| stage | world age | the player | mobs |\n|---|---|---|---|\n");
        List<String> rows = new ArrayList<>();
        rows.add("(start)");
        for (Stage s : stages) rows.add(s.id);
        for (String row : rows) {
            List<List<Object>> sections = new ArrayList<>();
            sections.add(startMobs);
            Double age = startWorldAge;
            Map<String, Object> player = new java.util.TreeMap<>(startPlayer);
            if (!row.equals("(start)")) for (String id : openingOrder(byId.get(row), byId, stages)) {
                sections.add(byId.get(id).mobs);
                if (byId.get(id).worldAge != null) age = byId.get(id).worldAge;
                player.putAll(byId.get(id).player);
            }
            Map<String, Map<String, Object>> cells = new LinkedHashMap<>();
            for (List<Object> section : sections)
                for (Object o : section) {
                    Map<String, Object> line = (Map<String, Object>) o;
                    String match = String.valueOf(line.get("match")), key = "`" + match + "`" + (line.get("dimensions") == null ? "" : " in " + line.get("dimensions"));
                    if (match.contains(":") && !match.contains("*") && !match.startsWith("#")) cells.put(key, givenTo(match, line.get("dimensions"), sections));
                    else cells.computeIfAbsent(key, k -> new LinkedHashMap<>()).putAll((Map<String, Object>) line.get("gives"));
                }
            List<String> out = new ArrayList<>();
            cells.forEach((k, gives) -> {
                List<String> l = new ArrayList<>();
                gives.forEach((thing, n) -> l.add(thing + " " + say(n)));
                out.add(k + ": " + String.join(", ", l));
            });
            sb.append("| ").append(row).append(" | ").append(age == null ? "as vanilla" : trimNumber(age)).append(" | ").append(player.isEmpty() ? "-" : player.entrySet().stream().map(e -> e.getKey() + " " + say(e.getValue())).collect(java.util.stream.Collectors.joining(", "))).append(" | ").append(out.isEmpty() ? "-" : String.join("; ", out)).append(" |\n");
        }
        return sb.append(onItems).toString();
    }

    /** For the map: items' own stats, as the design writes them. */
    @SuppressWarnings("unchecked")
    static String itemsTable() {
        if (items.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\n## Items' own stats\n\nThe same from the first day to the last (D-039). Against what the mod gives, as the tooltip shows it (x1.5: one and a half times; +4: four more). An item several lines name takes, for each thing, the most precise one's.\n\n| item | what changes |\n|---|---|\n");
        for (Object o : items) {
            Map<String, Object> line = (Map<String, Object>) o;
            List<String> l = new ArrayList<>();
            ((Map<String, Object>) line.get("gives")).forEach((thing, n) -> l.add(thing + " " + say(n)));
            sb.append("| `").append(line.get("match")).append("` | ").append(String.join(", ", l)).append(" |\n");
        }
        return sb.toString();
    }

    /** What the lines give one mob named by its id, in these dimensions (null: anywhere): thing by thing, as divine_scaling does it. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> givenTo(String id, Object dims, List<List<Object>> sections) {
        Map<String, Object> out = new java.util.TreeMap<>();
        for (List<Object> section : sections) {
            Map<String, int[]> best = new LinkedHashMap<>();
            int order = 0;
            for (Object o : section) {
                order++;
                Map<String, Object> line = (Map<String, Object>) o;
                if (line.get("dimensions") != null && !line.get("dimensions").equals(dims)) continue;
                String m = String.valueOf(line.get("match"));
                if (line.get("dimensions") == null && isCatchAll(m) && dims instanceof List<?> dl && !dl.stream().allMatch(d -> catchAllReaches(String.valueOf(d)))) continue;
                int rank = m.startsWith("#") ? 0 : isCatchAll(m) ? 1 : m.contains("*") ? (id.matches(glob(m)) ? 4 : 0) : m.contains(":") ? (m.equals(id) ? 5 : 0) : (id.startsWith(m + ":") ? 2 : 0);
                if (rank == 0) continue;
                int[] mine = { rank, line.get("dimensions") == null ? 0 : 1, order };
                for (Map.Entry<String, Object> g : ((Map<String, Object>) line.get("gives")).entrySet()) {
                    int[] b = best.get(g.getKey());
                    if (b != null && java.util.Arrays.compare(mine, b) < 0) continue;
                    best.put(g.getKey(), mine);
                    out.put(g.getKey(), g.getValue());
                }
            }
        }
        return out;
    }

    /**
     * A structure is never more common than the pack places it: the game keeps its share at 1 at most. Warn where a
     * structure rule asks for more.
     */
    @SuppressWarnings("unchecked")
    static void structureCeiling(List<Stage> stages) {
        Map<String, Map<String, Object>> sections = new LinkedHashMap<>();
        sections.put("(start)", startRates);
        for (Stage s : stages) sections.put(s.id, s.rates);
        sections.forEach((where, sec) -> {
            if (!(sec.get("structures") instanceof List<?> l)) return;
            for (Object o : l) {
                Map<String, Object> r = (Map<String, Object>) o;
                double f = (Double) r.get("factor");
                if (f > 1 + 1e-9) warnings.add(where + ".structures." + r.get("match") + (r.get("dimensions") == null ? "" : " in " + r.get("dimensions"))
                        + ": " + f + " is more than the pack places it; a structure takes at most all of its spots (1), so it stays at 1");
            }
        });
    }

    /**
     * Stages override each other: of two open stages that set the same thing, the one opened last wins (D-044). Two
     * stages that can open in either order (neither requires the other) and set the same thing are noted: which one
     * wins would depend on what players do first. Things are compared as written: a mod and its ids, a pattern and the
     * ids it matches, the same id or #tag (a tag's members aren't known here); biomes and dimensions must meet too.
     */
    @SuppressWarnings("unchecked")
    static void eitherOrder(List<Stage> stages) {
        Map<String, Stage> byId = new LinkedHashMap<>();
        for (Stage s : stages) byId.put(s.id, s);
        Map<String, Set<String>> required = new LinkedHashMap<>();
        for (Stage s : stages) { Set<String> r = new LinkedHashSet<>(); collectRequired(s, byId, r); r.remove(s.id); required.put(s.id, r); }
        for (int i = 0; i < stages.size(); i++)
            for (int j = i + 1; j < stages.size(); j++) {
                Stage x = stages.get(i), y = stages.get(j);
                if (required.get(x.id).contains(y.id) || required.get(y.id).contains(x.id)) continue;
                String pair = x.id + " and " + y.id + " can open in either order and both ";
                for (String kind : RATE_KINDS) {
                    if (!(x.rates.get(kind) instanceof List<?> lx) || !(y.rates.get(kind) instanceof List<?> ly)) continue;
                    Set<String> said = new LinkedHashSet<>();
                    for (Object ox : lx)
                        for (Object oy : ly) {
                            Map<String, Object> rx = (Map<String, Object>) ox, ry = (Map<String, Object>) oy;
                            String a = String.valueOf(rx.get("match")), b = String.valueOf(ry.get("match"));
                            if (!sameThings(a, b) || !limitsMeet(rx.get("biomes"), ry.get("biomes")) || !limitsMeet(rx.get("dimensions"), ry.get("dimensions"))) continue;
                            said.add(a.equals(b) ? a : a + " / " + b);
                        }
                    for (String what : said) warnings.add(pair + "set " + kind + " " + what + ": the one opened last wins");
                }
                Set<String> strong = new LinkedHashSet<>();
                for (Object ox : x.mobs)
                    for (Object oy : y.mobs) {
                        Map<String, Object> lx = (Map<String, Object>) ox, ly = (Map<String, Object>) oy;
                        String a = String.valueOf(lx.get("match")), b = String.valueOf(ly.get("match"));
                        if (!sameThings(a, b) || !limitsMeet(lx.get("dimensions"), ly.get("dimensions"))) continue;
                        for (String thing : ((Map<String, Object>) lx.get("gives")).keySet())
                            if (((Map<String, Object>) ly.get("gives")).containsKey(thing)) strong.add("the " + thing + " of " + (a.equals(b) ? a : a + " / " + b));
                    }
                for (String what : strong) warnings.add(pair + "set " + what + ": the one opened last wins");
                for (String thing : x.player.keySet()) if (y.player.containsKey(thing)) warnings.add(pair + "set the player's " + thing + ": the one opened last wins");
                if (x.worldAge != null && y.worldAge != null) warnings.add(pair + "set world_age: the one opened last wins");
                for (Map.Entry<String, Object> t : x.loot.entrySet()) {
                    if (!(y.loot.get(t.getKey()) instanceof Map<?, ?> ty)) continue;
                    Map<String, Object> tx = (Map<String, Object>) t.getValue();
                    if (tx.get("replace") != null && ty.get("replace") != null) warnings.add(pair + "replace " + t.getKey() + ": the one opened last wins");
                    Set<String> cx = lootItems(tx), cy = lootItems((Map<String, Object>) ty), both = new java.util.TreeSet<>(cx);
                    both.retainAll(cy);
                    for (String item : both) warnings.add(pair + "change " + item + " in " + t.getKey() + ": the one opened last wins");
                }
            }
    }

    /** What a stage's loot rule for one table says something about: the items and #tags it removes, reweights or adds. */
    @SuppressWarnings("unchecked")
    static Set<String> lootItems(Map<String, Object> rule) {
        Set<String> out = new LinkedHashSet<>();
        if (rule.get("remove") instanceof List<?> l) for (Object o : l) out.add(String.valueOf(o));
        if (rule.get("weight") instanceof Map<?, ?> w) for (Object k : w.keySet()) out.add(String.valueOf(k));
        if (rule.get("add") instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> e) out.add(String.valueOf(e.get("item")));
        return out;
    }

    /** Whether two keys, as written, can name the same thing (a #tag only itself: its members aren't known here). */
    static boolean sameThings(String a, String b) {
        if (a.equals(b)) return true;
        if (a.startsWith("#") || b.startsWith("#")) return false;
        boolean modA = !a.contains(":"), modB = !b.contains(":");
        if (modA || modB) return !(modA && modB) && (modA ? b.startsWith(a + ":") : a.startsWith(b + ":"));
        boolean patA = a.contains("*"), patB = b.contains("*");
        if (patA && !patB) return b.matches(glob(a));
        if (patB && !patA) return a.matches(glob(b));
        if (patA) { String pa = a.substring(0, a.indexOf('*')), pb = b.substring(0, b.indexOf('*')); return pa.startsWith(pb) || pb.startsWith(pa); }
        return false;
    }

    static String glob(String pattern) { return java.util.regex.Pattern.quote(pattern).replace("*", "\\E.*\\Q"); }

    /** Whether two biome or dimension limits can meet (null: anywhere; a #tag may hold anything). */
    @SuppressWarnings("unchecked")
    static boolean limitsMeet(Object x, Object y) {
        if (x == null || y == null) return true;
        for (Object a : (List<Object>) x)
            for (Object b : (List<Object>) y) {
                String s = String.valueOf(a), t = String.valueOf(b);
                if (s.startsWith("#") || t.startsWith("#") || sameThings(s, t)) return true;
            }
        return false;
    }

    /**
     * The order a stage and everything it requires open in: each after the stages it requires, and between stages
     * neither requires, the design's order (the stage itself last). For the map.
     */
    static List<String> openingOrder(Stage s, Map<String, Stage> byId, List<Stage> stages) {
        Set<String> need = new LinkedHashSet<>();
        collectRequired(s, byId, need);
        List<String> out = new ArrayList<>();
        while (out.size() < need.size()) {
            boolean placed = false;
            for (Stage t : stages) {
                if (!need.contains(t.id) || out.contains(t.id)) continue;
                boolean ready = true;
                for (String r : t.requires) if (need.contains(r) && !out.contains(r)) { ready = false; break; }
                if (ready) { out.add(t.id); placed = true; break; }
            }
            if (!placed) break; // stages requiring each other in a circle: reported as an error
        }
        return out;
    }

    /**
     * For the map: the value each rate has once a stage and everything it requires are open, opened in order (each
     * after what it requires; between stages neither requires, the design's order), by the key each rule is written
     * with. Stages override each other (D-044): a key gets the factor of the last section that writes it; a thing named
     * by its id what the game gives it, the last section naming it in any way (docs/progression/README.md).
     */
    @SuppressWarnings("unchecked")
    static String ratesTable(List<Stage> stages) {
        Map<String, Stage> byId = new LinkedHashMap<>();
        for (Stage s : stages) byId.put(s.id, s);
        boolean any = rateRuleCount(startRates) > 0 || stages.stream().anyMatch(s -> !s.rates.isEmpty());
        if (!any) return "";
        StringBuilder sb = new StringBuilder("\n## Rates once each stage is open\n\nWith everything it requires open before it (between stages neither requires, in the design's order), and nothing else. Stages override each other: the stage opened last wins (D-044). A factor is against the game's own value. A thing named by its id: what the game gives it (the last section naming it in any way, its mod's or a pattern's rule included; within a section the most precise rule: an id, a pattern, a #tag, a whole mod, then `*:*`, which names everything and reaches only the three vanilla dimensions and the overworld copies unless it names dimensions, D-079). Other keys: the factor of the last section that writes them. A #tag's members aren't known here; a thing a stage keeps out (`opens`) stays out whatever its factor.\n\n| stage | spawns | structures | features |\n|---|---|---|---|\n");
        List<String> rows = new ArrayList<>();
        rows.add("(start)");
        for (Stage s : stages) rows.add(s.id);
        for (String row : rows) {
            List<String> opened = row.equals("(start)") ? List.of() : openingOrder(byId.get(row), byId, stages);
            sb.append("| ").append(row);
            for (String kind : RATE_KINDS) {
                Map<String, Double> product = new LinkedHashMap<>();
                List<Map<String, Object>> sections = new ArrayList<>();
                sections.add(startRates);
                for (String id : opened) sections.add(byId.get(id).rates);
                for (Map<String, Object> sec : sections)
                    if (sec.get(kind) instanceof List<?> l)
                        for (Object o : l) {
                            Map<String, Object> r = (Map<String, Object>) o;
                            String match = String.valueOf(r.get("match"));
                            boolean plain = r.get("biomes") == null && r.get("dimensions") == null;
                            String key = match + (r.get("biomes") == null ? "" : " in " + r.get("biomes")) + (r.get("dimensions") == null
                                    ? (isCatchAll(match) ? " in the vanilla dimensions and the copies" : "") : " in " + r.get("dimensions"));
                            // a thing named by its id gets what the game gives it: each section's most precise rule
                            // that names it (its mod's, a pattern's), not only the rules written with its id
                            if (match.contains(":") && !match.contains("*") && !match.startsWith("#")) product.put(key, effectiveFor(match, kind, sections, r.get("biomes"), r.get("dimensions")));
                            else product.put(key, (Double) r.get("factor")); // a later section's overrides
                        }
                List<String> cells = new ArrayList<>();
                product.forEach((k, f) -> cells.add("`" + k + "` x" + (f == Math.rint(f) ? String.valueOf(f.longValue()) : String.valueOf(Math.round(f * 1000) / 1000.0))
                        + (kind.equals("structures") && f > 1 ? " (stays 1)" : "")));
                sb.append(" | ").append(cells.isEmpty() ? "-" : String.join(", ", cells));
            }
            sb.append(" |\n");
        }
        return sb.toString();
    }

    /**
     * The factor the game gives one id where these biomes and dimensions hold (null: anywhere): that of the last section
     * naming it (stages override each other, D-044), and in that section the most precise rule naming it among those
     * limited the same way or not at all. #tags can't be known here.
     */
    @SuppressWarnings("unchecked")
    static double effectiveFor(String id, String kind, List<Map<String, Object>> sections, Object biomes, Object dims) {
        double f = 1;
        for (Map<String, Object> sec : sections) {
            if (!(sec.get(kind) instanceof List<?> l)) continue;
            Double best = null;
            int bestRank = 0, bestPlace = -1, order = 0, bestOrder = -1;
            for (Object o : l) {
                order++;
                Map<String, Object> r = (Map<String, Object>) o;
                if (r.get("biomes") != null && !r.get("biomes").equals(biomes)) continue;
                if (r.get("dimensions") != null && !r.get("dimensions").equals(dims)) continue;
                String m = String.valueOf(r.get("match"));
                // the catch-all naming no dimensions doesn't reach other mods' dimensions (D-079)
                if (r.get("dimensions") == null && isCatchAll(m) && dims instanceof List<?> dl && !dl.stream().allMatch(d -> catchAllReaches(String.valueOf(d)))) continue;
                // as the mod ranks them: an id, a pattern, (a #tag: not known here), a whole mod, the catch-all (D-079)
                int rank = m.startsWith("#") ? 0 : isCatchAll(m) ? 1 : m.contains("*") ? (id.matches(java.util.regex.Pattern.quote(m).replace("*", "\\E.*\\Q")) ? 4 : 0)
                        : m.contains(":") ? (m.equals(id) ? 5 : 0) : (id.startsWith(m + ":") ? 2 : 0);
                if (rank == 0) continue;
                int place = (r.get("biomes") == null ? 0 : 2) + (r.get("dimensions") == null ? 0 : 1);
                if (rank > bestRank || (rank == bestRank && (place > bestPlace || (place == bestPlace && order > bestOrder)))) {
                    best = (Double) r.get("factor"); bestRank = rank; bestPlace = place; bestOrder = order;
                }
            }
            if (best != null) f = best; // a later section overrides an earlier one
        }
        return f;
    }

    /** "*:*" (or "*", "**:*"): names every id of its kind, ranked below every other rule (D-079). */
    static boolean isCatchAll(String match) { return match.trim().matches("\\*+(:\\*+)?"); }

    /** Where the catch-all naming no dimensions reaches: the three vanilla dimensions and the overworld copies (D-079). */
    static boolean catchAllReaches(String dim) {
        return dim.equals("minecraft:overworld") || dim.equals("minecraft:the_nether") || dim.equals("minecraft:the_end") || dim.startsWith("divine_worldgen:");
    }

    static void collectRequired(Stage s, Map<String, Stage> byId, Set<String> out) {
        if (s == null || !out.add(s.id)) return;
        for (String need : s.requires) collectRequired(byId.get(need), byId, out);
    }

    static int rateRuleCount(Map<String, Object> sec) {
        int n = 0;
        for (Object v : sec.values()) if (v instanceof List<?> l) n += l.size();
        return n;
    }

    // ------------------------------------------------------------------ reading the design
    static void readStages(Object o, String act, List<Stage> out) {
        if (!(o instanceof List<?> list)) { errors.add("\"stages\" must be a list" + (act == null ? "" : " (act " + act + ")")); return; }
        for (Object e : list) {
            if (!(e instanceof Map<?, ?> m)) { errors.add("a stage must be a mapping with an id"); continue; }
            Stage s = new Stage();
            s.id = str(m.get("id"));
            s.act = act;
            if (s.id == null || !s.id.matches("[a-z0-9_]{1,64}")) { errors.add("not a stage id (lower-case letters, digits, underscores): " + m.get("id")); continue; }
            s.name = m.get("name") == null ? s.id : str(m.get("name"));
            s.requires.addAll(strings(m.get("requires"), s.id + ".requires"));
            s.commands.addAll(strings(m.get("on_unlock"), s.id + ".on_unlock"));
            s.opens.addAll(strings(m.get("opens"), s.id + ".opens"));
            if (m.get("items") != null) errors.add(s.id + ": \"items\" can't sit under a stage: an item's stats never change during the game (D-039); write it at the top of the file, and let the stage bring a stronger item");
            if (m.get("biomes") != null) errors.add(s.id + ": \"biomes\" can't sit under a stage: how common biomes are is fixed when a world is made (D-058); write it at the top of the file");
            for (Object k : m.keySet()) if (!Set.of("id", "name", "requires", "unlock", "on_unlock", "opens", "loot", "spawns", "structures", "features", "mobs", "items", "player", "world_age", "biomes").contains(String.valueOf(k)))
                warnings.add(s.id + ": \"" + k + "\" is not read yet by this version of the generator");
            readLoot(s, m.get("loot"));
            s.rates = readRates(m, s.id);
            s.mobs = readMobs(m.get("mobs"), s.id);
            s.worldAge = readAge(m.get("world_age"), s.id);
            s.player = readPlayer(m.get("player"), s.id, false);
            Object unlock = m.get("unlock");
            if (unlock != null) {
                if (!(unlock instanceof Map<?, ?> u)) errors.add(s.id + ".unlock must be a mapping, like { kill: minecraft:zombie }");
                else readUnlock(s, u);
            }
            out.add(s);
        }
    }

    static void readUnlock(Stage s, Map<?, ?> u) {
        List<String> any = new ArrayList<>();
        for (Map.Entry<?, ?> e : u.entrySet()) {
            String key = String.valueOf(e.getKey());
            if (key.equals("any") || key.equals("all")) {
                if (!(e.getValue() instanceof List<?> parts)) { errors.add(s.id + ".unlock." + key + " must be a list of triggers"); continue; }
                for (Object part : parts) {
                    if (!(part instanceof Map<?, ?> pm)) { errors.add(s.id + ".unlock." + key + ": each entry must be a trigger, like { kill: minecraft:zombie }"); continue; }
                    for (Map.Entry<?, ?> t : pm.entrySet()) {
                        List<String> names = trigger(s, String.valueOf(t.getKey()), t.getValue(), key.equals("all"));
                        if (key.equals("all")) for (String n : names) s.requirements.add(List.of(n));
                        else any.addAll(names);
                    }
                }
            } else any.addAll(trigger(s, key, e.getValue(), false));
        }
        if (!any.isEmpty()) s.requirements.add(any);
    }

    /** Adds one trigger to the stage. Returns the criterion names it made (none for "advancement"). */
    static List<String> trigger(Stage s, String kind, Object value, boolean inAll) {
        List<String> names = new ArrayList<>();
        if (kind.equals("criteria")) {
            if (!(value instanceof Map<?, ?> raw)) { errors.add(s.id + ": \"criteria\" must map a name to a vanilla criterion"); return names; }
            for (Map.Entry<?, ?> e : raw.entrySet()) {
                String name = unique(s, String.valueOf(e.getKey()));
                s.criteria.put(name, e.getValue());
                s.labels.add(String.valueOf(e.getKey()));
                names.add(name);
            }
            return names;
        }
        String v = str(value);
        if (v == null || !v.matches("#?[a-z0-9_.-]+:[a-z0-9_./-]+")) { errors.add(s.id + ": \"" + kind + "\" needs an id like minecraft:zombie, got: " + value); return names; }
        boolean tag = v.startsWith("#");
        Map<String, Object> conditions = new LinkedHashMap<>();
        String trigger;
        switch (kind) {
            case "kill" -> {
                trigger = "minecraft:player_killed_entity";
                conditions.put("entity", List.of(entityCheck(map("type", v))));
            }
            case "enter_dimension" -> {
                if (tag) { errors.add(s.id + ": enter_dimension takes one dimension, not a tag"); return names; }
                trigger = "minecraft:changed_dimension";
                conditions.put("to", v);
            }
            case "enter_biome", "enter_structure" -> {
                if (tag) { errors.add(s.id + ": " + kind + " takes one id, not a tag"); return names; }
                trigger = "minecraft:location";
                conditions.put("player", List.of(entityCheck(map("location", map(kind.equals("enter_biome") ? "biome" : "structure", v)))));
            }
            case "obtain" -> {
                trigger = "minecraft:inventory_changed";
                conditions.put("items", List.of(tag ? map("tag", v.substring(1)) : map("items", List.of(v))));
            }
            case "advancement" -> {
                if (tag) { errors.add(s.id + ": advancement takes one id, not a tag"); return names; }
                if (inAll) { errors.add(s.id + ": \"advancement\" can't be part of \"all\" yet; use it alone or under \"any\""); return names; }
                s.advancements.add(v);
                s.labels.add("advancement " + v);
                return names;
            }
            default -> { errors.add(s.id + ": unknown trigger \"" + kind + "\" (kill, enter_dimension, enter_biome, enter_structure, obtain, advancement, criteria, any, all)"); return names; }
        }
        Map<String, Object> criterion = new LinkedHashMap<>();
        criterion.put("trigger", trigger);
        criterion.put("conditions", conditions);
        String name = unique(s, kind + "_" + v.replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", ""));
        s.criteria.put(name, criterion);
        s.labels.add(kind.replace('_', ' ') + " " + v);
        names.add(name);
        return names;
    }

    static Map<String, Object> entityCheck(Map<String, Object> predicate) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("condition", "minecraft:entity_properties");
        c.put("entity", "this");
        c.put("predicate", predicate);
        return c;
    }

    static Map<String, Object> map(String k, Object v) { Map<String, Object> m = new LinkedHashMap<>(); m.put(k, v); return m; }

    static String unique(Stage s, String name) {
        String n = name; int i = 2;
        while (s.criteria.containsKey(n)) n = name + "_" + i++;
        return n;
    }

    /** "alexsmobs", "alexsmobs:banana", "iceandfire:dragon*", "#forge:ingots/silver" */
    static boolean rule(String s) {
        return s != null && (s.matches("[a-z0-9_.-]+") || s.matches("#[a-z0-9_.-]+:[a-z0-9_./-]+") || s.matches("[a-z0-9_.*-]+:[a-z0-9_./*-]+"));
    }

    static boolean loops(Stage s, Map<String, Stage> byId, Set<String> path) {
        if (!path.add(s.id)) return true;
        for (String need : s.requires) { Stage n = byId.get(need); if (n != null && n != s && loops(n, byId, path)) return true; }
        path.remove(s.id);
        return false;
    }

    static String str(Object o) {
        if (o == null) return null;
        if (o instanceof Double d && d == Math.rint(d)) return String.valueOf(d.longValue());
        return String.valueOf(o);
    }

    static List<String> strings(Object o, String where) {
        List<String> out = new ArrayList<>();
        if (o == null) return out;
        if (o instanceof List<?> l) { for (Object e : l) out.add(str(e)); return out; }
        if (o instanceof Map<?, ?>) { errors.add(where + " must be a value or a list"); return out; }
        out.add(str(o));
        return out;
    }

    // ------------------------------------------------------------------ writing
    static void json(Object o, StringBuilder sb, int depth) {
        String pad = "  ".repeat(depth), in = "  ".repeat(depth + 1);
        if (o instanceof Map<?, ?> m) {
            if (m.isEmpty()) { sb.append("{}"); return; }
            sb.append("{\n");
            int i = 0;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                sb.append(in).append(quote(String.valueOf(e.getKey()))).append(": ");
                json(e.getValue(), sb, depth + 1);
                sb.append(++i < m.size() ? ",\n" : "\n");
            }
            sb.append(pad).append('}');
        } else if (o instanceof List<?> l) {
            boolean simple = l.stream().allMatch(e -> !(e instanceof Map) && !(e instanceof List));
            if (l.isEmpty()) { sb.append("[]"); return; }
            if (simple) {
                sb.append('[');
                for (int i = 0; i < l.size(); i++) { if (i > 0) sb.append(", "); json(l.get(i), sb, depth + 1); }
                sb.append(']');
                return;
            }
            sb.append("[\n");
            for (int i = 0; i < l.size(); i++) {
                sb.append(in);
                json(l.get(i), sb, depth + 1);
                sb.append(i + 1 < l.size() ? ",\n" : "\n");
            }
            sb.append(pad).append(']');
        } else if (o instanceof Double d) sb.append(d == Math.rint(d) ? String.valueOf(d.longValue()) : String.valueOf(d));
        else if (o instanceof Number || o instanceof Boolean) sb.append(o);
        else if (o == null) sb.append("null");
        else sb.append(quote(String.valueOf(o)));
    }

    static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c == '\n') sb.append("\\n");
            else if (c < 0x20 || c > 0x7e) sb.append(String.format("\\u%04x", (int) c));
            else sb.append(c);
        }
        return sb.append('"').toString();
    }

    static String map(List<Stage> stages, Map<String, String> actNames, String source) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Progression map\n\nGenerated from `").append(source).append("` by `tools\\progression.ps1`. Do not edit: change the design file.\n\n");
        sb.append("An arrow means \"must be open first\". Under each stage: what opens it.\n\n```mermaid\nflowchart TD\n");
        String act = "\u0000";
        boolean open = false;
        for (Stage s : stages) {
            String a = s.act == null ? "" : s.act;
            if (!a.equals(act)) {
                if (open) sb.append("  end\n");
                open = !a.isEmpty();
                if (open) sb.append("  subgraph ").append(a).append("[\"").append(label(actNames.getOrDefault(a, a))).append("\"]\n");
                act = a;
            }
            String how = s.labels.isEmpty() ? "by command only" : String.join(s.requirements.size() > 1 ? " and " : " or ", s.labels);
            sb.append(open ? "    " : "  ").append(s.id).append("[\"").append(label(s.name)).append("<br/><i>").append(label(how)).append("</i>\"]\n");
        }
        if (open) sb.append("  end\n");
        for (Stage s : stages) for (String need : s.requires) sb.append("  ").append(need).append(" --> ").append(s.id).append('\n');
        return sb.append("```\n").toString();
    }

    static String label(String s) { return s.replace("\"", "'").replace("#", "&#35;"); }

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
