# The game's progression design

> **Status:** current · **Updated:** 2026-12-06
> **Scope:** the files that describe the pack's progression (which stage opens what, and how), and their format.
> **Read when:** designing or changing the progression, or writing a test design.
> **Decisions:** D-014 (the format), D-019 (the previous board is a starting point, not the plan), D-015 and D-040 (`divine_stage` reads it; values by stage go to the mod that applies them), D-041 (everything the owner tunes is written here).
> **Related:** how stages work in the game: `docs/systems/stage.md`; which of our mods owns what: `docs/systems/README.md`.

**The real progression is not designed yet.** It will be `progression.yaml` in this folder, drafted from the previous
board with the owner (see `docs/backlog.md`). Miro is retired (D-012): the design lives here, in git.

## Files
| File | What | State |
|---|---|---|
| `progression.yaml` | the pack's progression: the only place a rule is written | not written yet |
| `previous-board.md` | transcription of the owner's old Miro board (597 items), imported 2026-11-28 | input, not a decision (D-019) |
| `previous-board-stages.yaml` | the previous board as stages for the balance toolkit (`tools\balance.ps1 -Stages`), to measure its difficulty curve against the old instance's mods | input for `analysis/balance/` only |
| `test-design.yaml`, `test-design-map.md` | a small test design: Alex's Mobs behind a zombie kill, plus trigger examples; and its generated map | used by the tests |
| `test-design-everything.yaml` | a stress-test design: 65 content mods of the old instance behind one zombie kill | used by `tests/client/big-all*.json` |
| `test-design-loot.yaml` | loot by stage on vanilla's tables: every kind of change, and the ways they meet, over three stages | used by `tools\loot-test.ps1` |
| `test-design-loot-wrong.yaml` | the negative control: claims what `test-design-loot.yaml` never did; each claim must fail | `tools\loot-test.ps1 -CheckOnly` |
| `test-design-rates.yaml` | rates by stage (step 6): spawns, structures and features over three stages and from the start, every way they meet; vanilla's things plus a few of the old instance's mods | used by `tools\rates-test.ps1` |
| `test-design-chaos.yaml` | rates by stage on one mod: Chaos Persists' structures, mobs and features (its own generator's kinds included, D-049) at 0.01 from the start, one stage (`chaos_swarm`) making its mobs ten times as common as the mod has them | the owner's playtest (2026-12-08; the first version, 2026-12-07: structures at 0.1, mobs at 4) |
| `test-design-chaos-knobs.yaml` | Chaos Persists' own generator by its six kinds (D-049): every way a kind's rate can be written (the mod-wide rule, a share, none, twice, a dimension, biomes), two stages | used by `tools\rates-test.ps1 -ExtraMods <Chaos Persists> -Settle 30` |
| `test-design-chaos-knobs-wrong.yaml` | the negative control: claims what `test-design-chaos-knobs.yaml` never did; each claim must fail | `tools\rates-test.ps1 -CheckOnly` |
| `test-design-rates-wrong.yaml` | the negative control: claims what `test-design-rates.yaml` never did; each claim must fail | `tools\rates-test.ps1 -CheckOnly` |
| `test-design-biomes.yaml`, `test-design-biomes-b.yaml` | biome rates (D-058, D-059): two sets of values for the overworld (mods' shares, patch sizes); a world made with the first must keep its map when the pack holds the second | `toolsiome-test.ps1 -Design ... -DesignB ...` |
| `test-design-biomes-wrong.yaml` | the negative control: claims what `test-design-biomes.yaml` never did; each claim must fail | `toolsiome-test.ps1 -CheckOnly -Design ...` |
| `test-design-sides.yaml` | single player, the client and the built-in server kept apart (C-02): two stages in a chain (the second opens in the same call as the first) and one vanilla potion locked by its id until the first | used by `tests/client/sides.json` |

## How it is used (D-041)
**Everything the owner tunes is written in this one design file;** the generator writes every mod's settings from it, and nobody edits a mod's settings file by hand.
1. The owner says what he wants in chat ("move the Aether after the Nether"), or edits the YAML.
2. `tools\progression.ps1 -Design <yaml> -Out <dir>` checks the design and writes `<Out>\config\divine_stage.json` (what `divine_stage` reads), `<Out>\config\divine_unlocks.json` (loot by stage), `<Out>\config\divine_worldgen.json` (rates by stage) and `<Out>\map.md` (a Mermaid picture, never edited by hand). It writes nothing on an error: a stage listed twice, one that requires a stage that doesn't exist, stages that require each other in a circle, the same thing opened by two stages, a loot change or a rate it can't read. It doesn't yet know whether an id exists in the pack: that is the checker's (step 7); the game logs a loot rule or a rate that names something it doesn't have. As they are built, it will also write `divine_worldgen.json`'s copies and dimensions, and `divine_scaling.json`.
3. Boot test, then the test player and the client tests (`docs/guides/test-tools.md`).

## Format
One stage per entry. The full reference is the header of `tools\Progression.java`.

```yaml
stages:
  - id: first_blood              # the stage's name
    name: "First blood"          # for the map
    requires: [other_stage]      # stages that must be open first (optional)
    unlock: { kill: minecraft:zombie }   # what opens it
    opens: [alexsmobs, "othermod:some_item", "othermod:*_egg", "#forge:ores/silver"]
    on_unlock: ["say hello"]     # game commands run once when it opens (optional)
always: ["alexsmobs:banana"]     # never locked, whatever their mod's stage
```

- **`unlock`:** `kill`, `enter_dimension`, `enter_biome`, `enter_structure`, `obtain`, `advancement`, raw `criteria`, combined with `any` / `all`. No `unlock`: only a command or a quest opens it.
- **`opens`:** a whole mod, one id, a pattern with `*`, or a `#tag`; the most specific rule wins, so a mod can open in one stage and some of its things in a later one.
- Stages can be grouped in `acts` (each with an `id`, a `name` and its `stages`), for the map.
- **`loot`** (D-043): how loot tables change once the stage is open (`divine_unlocks`; how it works: `docs/systems/unlocks.md`, section 3.2). Under each table id, any of:

```yaml
    loot:
      minecraft:chests/simple_dungeon:
        add: [ { item: minecraft:diamond, weight: 10, count: [1, 3] } ]   # joins the first pool ("pool: 2" for another)
        add_pool: { rolls: 1, entries: [ { item: minecraft:emerald, count: 2 } ] }   # a pool of its own: extra loot
        remove: [minecraft:saddle, "#minecraft:music_discs"]   # every entry giving these, what earlier stages added too
        weight: { minecraft:golden_apple: 2, minecraft:name_tag: 0 }   # 2 = twice as often, 0 = never
      minecraft:entities/zombie:
        add_pool: { rolls: 1, entries: [ { item: minecraft:emerald } ] }
      minecraft:chests/village/village_weaponsmith:
        replace: minecraft:chests/end_city_treasure   # rolls that table instead
```

  An entry's `weight` is how often it is picked against the rest of its pool (1 when left out); `count` is a number or `[min, max]`. A factor is against the pack's own weight. Stages override each other (D-044): on each entry the last word of the open stages wins, in the order they opened (a later stage can bring back what an earlier one removed), and of several open stages replacing a table, the one opened last wins. A `#tag` must be in quotes (an unquoted `#` starts a comment).
- **`spawns`, `structures`, `features`** (step 6, D-043): how world generation changes (`divine_worldgen`; how it works: `docs/systems/worldgen.md`, section 15). Written under a stage, from that stage on; written at the top of the file, from the world's start (so something can start rare and come back later). Each maps what it names (a mod, an id, a pattern with `*`, a `#tag`) to a factor:

```yaml
spawns:                                    # at the top: from the world's start
  minecraft:creeper: 0.5
stages:
  - id: nether_wildlife
    spawns:                                # a mob's weight in the spawn lists, against the others there
      alexsmobs:crimson_mosquito: 2        #   twice its weight (x2 reads the same)
      minecraft:ghast: { factor: 0.5, dimensions: [minecraft:the_nether] }
      minecraft:zombie: { factor: 3, biomes: ["#minecraft:is_forest"] }   # only in forests
      minecraft:sheep: 0                   #   out of the lists
    structures:                            # the share of its spots a structure takes: 0.5 half, 0 none, never above 1
      minecraft:village_desert: 0.5
      minecraft:shipwrecks: 0.5            #   a structure set's id: every structure in it
      dungeons_arise: { factor: 0.25, dimensions: [minecraft:overworld] }
    features:                              # how many times a feature is placed: ores, plants, buildings placed as features
      "minecraft:ore_diamond*": 0.5        #   half the veins
      stalwart_dungeons: 2                 #   its buildings get two tries a chunk
```

  - A value is a factor (`2` or `x2`), or `{ factor, biomes, dimensions }` to limit it (structures take `dimensions` only), or a list of those for the same key. `biomes` take a biome, a mod, a pattern or a `#tag`; `dimensions` take dimension ids (an overworld copy is `divine_worldgen:<id>`).
  - **How factors combine** (D-044): a factor is always against the game's own value (2 = twice what the pack has), never against what an earlier stage set. **Stages override each other: the stage opened last wins.** A thing gets the factor of the last section that names it, the top of the file first and then each open stage in the order it opened; what no open section names keeps the game's own value. A later stage overrides an earlier one however each names the thing (a later `minecraft: 1` brings back sheep an earlier `minecraft:sheep: 0` took out); a rule limited to biomes or dimensions overrides only there. Within one section the rule naming a thing most precisely applies (an id, then a pattern, then a `#tag`, then a whole mod; then one limited to biomes or dimensions; then the one written later). Above, a zombie in a forest gets 3 times its weight; everywhere else its other rules. The generator notes two stages that can open in either order and set the same thing (whichever opens last would win), and `map.md` shows the value in force once each stage is open.
  - **Spawns:** a mob's weight in each spawn list the game picks from, before the pick (so 2 means picked about twice as often against the others there; how many mobs there are at once is the game's cap). A mob a stage still keeps out (`opens`) stays out whatever its factor.
  - **Structures:** the share of its spots a structure takes, chosen evenly over its set's grid (0.5: every other spot, never two side by side; any share to the nearest 1/4096, and never none above 0), never more than the pack places it (above 1 stays at 1; the generator warns). A spot it gives up goes to the rest of its set. New land only.
  - **Features:** a feature as listed in a biome's decorations (`/divineworldgen decorations <biome>`), by its placed id or by what it places (its configured id). New land only. **Buildings a mod places as features** (MCreator mods: Stalwart Dungeons' dungeons, Unearthed Journey's ruined portals) are written here, not under `structures`. **The kinds of a mod's own generator** (D-049: a mod that decorates chunks from code of its own, which a folder of `divine_worldgen` splits into kinds) are written here too, by their names: Chaos Persists' `chaospersists:generator/ores`, `egg_ores`, `crops`, `plants`, `hills`, `rocks` (`docs/systems/worldgen.md`, section 15). A kind runs in a share of the chunks, chosen evenly (0.5 every other chunk), or more than once a chunk (2: twice); the mod's whole rule (`chaospersists: 0.01`) covers every kind at once, and a rule for one kind wins over it within a section.
  - A test design can have a `test:` section, read by the test tools only (`tools\rates-test.ps1`): `blocks` (what each feature rule shows in; an id, a pattern with `*`, or one with `!` to leave out), `ground` (what those blocks are counted against, by biome, instead of rock: grass for what grows on it) and `entities` (the creatures a kind places).
- **`biomes`** (D-058 to D-060): how common each mod's biomes and single biomes are, which biomes a dimension keeps, and how large the patches, per dimension (`divine_worldgen`; how it works: `docs/systems/worldgen.md`, section 18). **At the top of the file only:** the values are read when a world is made and that world keeps them; the generator refuses `biomes` under a stage.

```yaml
biomes:
  minecraft:overworld:                 # a dimension; an overworld copy is divine_worldgen:<id>
    mods:
      terralith: 0.3                   # a share: its biomes keep 3 tenths of their land
      biomesoplenty: 0                 # none of its biomes here
    biome:
      minecraft:desert: 0              # one biome: never
      "#minecraft:is_jungle": 0.5      # a #tag: every jungle, in half the areas
      "terralith:cave/*": 0            # a pattern
    patch_size: 2                      # every kind of patch twice as wide (1 = as the pack has it, 0.5 = half)
  divine_worldgen:dragon_lands:
    only: [iceandfire, "#minecraft:is_forest"]   # a whitelist: every other biome but vanilla's is left out
    share_cell: 2048                   # how wide the areas a share is in or out of, in blocks (1024 unless set)
  minecraft:the_nether:
    mods: { betternether: 0.5 }
    patch_size: { cells: 2 }           # one kind only: regions, slices, cells, climate
```

  - **A share** is a number from 0 to 1: the part of its land a mod's biomes (`mods`) or a biome (`biome`) keep. 1 is the pack as it is, 0.3 is three tenths, 0 is never. It works in every dimension and whatever lays the biomes out (vanilla's list, a datapack's, TerraBlender, Blueprint, BCLib, a mod with no library): it is set on the map's answer, not through a library's dials (D-060). **A biome can be made rarer or taken out, never commoner:** it only gains what others lose. The generator refuses a number above 1.
  - **How a share is laid out:** the dimension is cut into large areas (`share_cell` blocks wide, 1,024 unless set) from the world's seed; a share of 0.3 lets the biome into 3 areas of 10. A mod's share lets all its biomes into the same areas. Where a biome is refused, the next best fitting biome that the area allows takes its place.
  - **`biome`** takes a biome id, a pattern with `*`, or a `#tag` (in quotes: `#` starts a comment in YAML); the entry naming a biome most precisely applies (an id, then a pattern, then a tag). A biome with a share of its own in a mod with one gets both (0.5 in a mod at 0.5: a quarter).
  - **`only`** is a whitelist, like a dimension's: mods, biomes, patterns or `#tags`. Every biome not listed is left out; **vanilla's always stay**, as in a whitelisted dimension. A blacklist is a share of 0.
  - **`biome`:** a factor on one biome's chance, where the dimension's map draws biomes by a chance each (BCLib's: the Nether and the End with BetterNether and BetterEnd); 0 takes the biome out. A single biome under a map laid out by climate (the overworld) is not built yet.
  - **`patch_size`:** one number for every kind of patch, or one per kind: `regions` (TerraBlender's cells), `slices` (Blueprint's), `cells` (BCLib's; the End's four kinds also apart: `cells_land`, `cells_void`, `cells_center`, `cells_barrens`), `climate` (how wide the warm, cold, dry and wet zones are, for any map laid out by climate; the ground's shape, and so oceans and mountains, keeps its size). Regions and slices take sizes in doublings only: 1.5 comes to 2, and the generator says so.
  - The generator's map (`map.md`) lists the values; the world's own record is `data/divine_worldgen_biomes.json` in its folder (`/divineworldgen biomes values`).
- Planned, not in the format yet (D-041): the other values under a stage (mob stats, the player's power) and the settings that don't change with stages (overworld copies and their portals, item stats, starting items to take away).

## One stage, end to end (an example)
The owner's example (2026-12-06): a stage in which Alex's Mobs' Nether creatures appear, with everything of theirs, and some mobs get other stats and spawn rates from then on.

**1. What you write, in this file only.** The creatures are the eight that Alex's Mobs spawns in the Nether (its own spawn settings), plus the warped mosco; their drops come from their loot tables.

```yaml
  - id: nether_wildlife
    name: "Nether wildlife"
    unlock: { enter_dimension: minecraft:the_nether }   # the first player to enter the Nether opens it for everyone
    opens:
      - "alexsmobs:laviathan*"           # each creature, with its spawn egg and what is named after it:
      - "alexsmobs:bone_serpent*"        #   the bone serpent's tooth,
      - "alexsmobs:crimson_mosquito*"
      - "alexsmobs:dropbear*"            #   the dropbear's claw,
      - "alexsmobs:soul_vulture*"
      - "alexsmobs:stradd*"              #   the straddler, straddlite, the straddle helmet, saddle and board,
      - "alexsmobs:stradpole*"           #   the stradpole's bucket
      - "alexsmobs:warped_toad*"
      - "alexsmobs:warped_mosco*"
      - alexsmobs:mosquito_proboscis     # drops not named after their creature,
      - alexsmobs:blood_sprayer          #   and what is made from them
      - alexsmobs:hemolymph_sac
      - alexsmobs:warped_muscle
    loot:                                # from this stage on, a bastion's treasure can hold a straddle saddle
      minecraft:chests/bastion_treasure:
        add: [ { item: alexsmobs:straddle_saddle, weight: 3 } ]
    spawns:  { "alexsmobs:crimson_mosquito": x2, "minecraft:ghast": x0.5 }   # step 6: from this stage on
    mobs:    { "minecraft:piglin_brute": { health: x1.5 } }                  # planned (step 5): mobs that spawn from now on
```

The rest of Alex's Mobs can open in an earlier stage (or be there from the start): these ids are more specific than the whole mod, so they wait for this stage.

**2. What the generator writes.** Today, `divine_stage.json` (this is its real output for the stage):

```json
{ "id": "nether_wildlife",
  "unlock": { "criteria": { "enter_dimension_minecraft_the_nether": {
                "trigger": "minecraft:changed_dimension", "conditions": { "to": "minecraft:the_nether" } } },
              "requirements": [ ["enter_dimension_minecraft_the_nether"] ] },
  "content": ["alexsmobs:laviathan*", "alexsmobs:bone_serpent*", "...", "alexsmobs:warped_muscle"] }
```

And `divine_unlocks.json`, the `loot` lines under the stage's name (its real output):

```json
{ "loot_by_stage": { "nether_wildlife": {
    "minecraft:chests/bastion_treasure": { "add": [ { "item": "alexsmobs:straddle_saddle", "weight": 3 } ] } } } }
```

And `divine_worldgen.json`, the `spawns` line under the stage's name (its real output):

```json
{ "rates": { "from_start": {}, "by_stage": { "nether_wildlife": { "spawns": [
    { "match": "alexsmobs:crimson_mosquito", "factor": 2 }, { "match": "minecraft:ghast", "factor": 0.5 } ] } } } }
```

Once built, also the `mobs` line into `divine_scaling.json` (step 5; format not decided).

**3. Which files change, and who acts on them.**

| File | Changes for this stage | Who acts on it, and how |
|---|---|---|
| `progression.yaml` | the stage, written once | you (or Claude, from what you say) |
| `divine_stage.json` | always: the stage, its trigger, what it opens | `divine_stage` holds the list; `divine_unlocks` and `divine_worldgen` ask it, so **one list makes the creatures and items absent everywhere**: no recipe, JEI page, loot, drop, trade or enchantment of them (`divine_unlocks`), no spawn and no structure of theirs (`divine_worldgen`) |
| `divine_worldgen.json` | only because of `spawns` | `divine_worldgen`: once the stage is open, mosquitoes have twice their weight and ghasts half theirs in every spawn list the game picks from |
| `divine_scaling.json` | only because of `mobs` | planned: piglin brutes that spawn after the stage have half again as much health |
| `divine_unlocks.json` | only because of `loot` (absence comes from `divine_stage.json`) | a bastion's treasure can hold a straddle saddle once the stage is open; the saddle is also one of the things this stage opens, so it would wait for the stage anyway |

**4. In the game.** Before: none of it exists anywhere. The first player through a Nether portal opens the stage for the world: the creatures start spawning in the Nether at once (mobs appear everywhere, not only in new land); their items exist in recipes, JEI, loot and trades; from then on the new spawn rates and stats apply. Nothing tells the player (D-031).

**5. What is left to check.** The checker (step 7) would list what this list misses: an item made only from these things, or a loot table or trade that still gives one of them before the stage.
