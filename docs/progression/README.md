# The game's progression design

> **Status:** current · **Updated:** 2026-12-29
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
| `test-design-everything.yaml` | a stress-test design: 65 content mods of the old instance behind one zombie kill | used by `tests/client/big-all*.json`, `big-advancements.json` and `tools\advancements-test.ps1` |
| `test-design-advancements.yaml` | a locked mod's advancements (step 8, D-103): a part of a mod opened first, by the ids of things and no advancement named, then whole mods, then a part that stays away longer | used by `tests/client/advancements.json` |
| `test-design-loot.yaml` | loot by stage on vanilla's tables: every kind of change, and the ways they meet, over three stages | used by `tools\loot-test.ps1` |
| `test-design-loot-wrong.yaml` | the negative control: claims what `test-design-loot.yaml` never did; each claim must fail | `tools\loot-test.ps1 -CheckOnly` |
| `test-design-rates.yaml` | rates by stage (step 6): spawns, structures and features over three stages and from the start, every way they meet; vanilla's things plus a few of the old instance's mods | used by `tools\rates-test.ps1` |
| `test-design-chaos.yaml` | rates by stage on one mod: Chaos Persists' structures, mobs and features (its own generator's kinds included, D-049) at 0.01 from the start, one stage (`chaos_swarm`) making its mobs ten times as common as the mod has them | the owner's playtest (2026-12-08; the first version, 2026-12-07: structures at 0.1, mobs at 4) |
| `test-design-chaos-knobs.yaml` | Chaos Persists' own generator by its six kinds (D-049): every way a kind's rate can be written (the mod-wide rule, a share, none, twice, a dimension, biomes), two stages | used by `tools\rates-test.ps1 -ExtraMods <Chaos Persists> -Settle 30` |
| `test-design-chaos-knobs-wrong.yaml` | the negative control: claims what `test-design-chaos-knobs.yaml` never did; each claim must fail | `tools\rates-test.ps1 -CheckOnly` |
| `test-design-rates-wrong.yaml` | the negative control: claims what `test-design-rates.yaml` never did; each claim must fail | `tools\rates-test.ps1 -CheckOnly` |
| `test-design-search.yaml` | searches (D-080, D-081): structures at 0 and never placed (the mansion, the pillager outpost), one placed and then set to 0 by a stage (the igloo, "thaw"), one a stage brings in (the mansion, "woodland"), a rare one for a far search (the desert pyramid at 0.02) | `tools\search-test.ps1` |
| `test-design-finders.yaml` | the finders (D-083): a rare structure for far searches (the desert pyramid at 0.02, and YUNG's desert temple where it is installed), one that can't exist until a stage brings it in (the mansion, "woodland") | `tools\finders-measure.ps1` |
| `test-design-finders-reach.yaml` | the finders test (D-083): the same rare pyramid and the mansion at 0 until "woodland", with a `reach:` part (the pyramid, the mansion, the test datapack's never-placed structure and a far biome unlimited; `stop_after` set by the test). The test runs its searches twice, with the `reach:` part taken out and with it | `tools\finders-test.ps1` |
| `test-design-finders-playtest.yaml` | the owner's playtest of the search work (D-083, 2026-12-22), for a world on the seed `divine`: the ocean monument at 0 until the stage "ocean" (no finder lists it, no cartographer sells its map), the desert pyramid and the mansion at the smallest rate with an unlimited reach (the nearest pyramid 241,698 blocks away, found after 37 s on a test server; the nearest mansion 620,536 blocks away, after 44 s: the searches to keep playing during, and to quit the world during), mushroom fields at any distance | the dev client, synced with it 2026-12-22 (`tools\sync-client.ps1 -ExtraConfig`); its steps: `docs/archive/2026-12-22-search-work-closed.md`. For the second playtest (D-084) the same design, with an overworld copy written into its generated `divine_worldgen.json` by hand (`"copies": [ { "id": "copy", "allow": [] } ]`: the design file doesn't write copies yet): `docs/archive/2026-12-22-compass-fixes.md` |
| `test-design-catchall.yaml` | the catch-all `*:*` (D-079): exceptions beside it as a #tag and a whole mod, a later stage's catch-all over them, one naming another mod's dimension; with a copy and The Undergarden | `tools\rates-test.ps1 -Copy plain -StartsIn undergarden:undergarden -ExtraMods <YUNG's API, Better Mineshafts, The Undergarden>`; its negative control is the build before (`-WorldgenJar`) |
| `test-design-biomes.yaml`, `test-design-biomes-b.yaml` | biome values in the lists (D-061 to D-065): never, times, land in the overworld (vanilla, Terralith, Foolish, Tectonic) and `only` with `times` in the plain copy; a world made with the first must keep its map when the pack holds the second | `tools\biome-test.ps1 -Design ... -DesignB ...` |
| `test-design-biomes-wrong.yaml` | the negative control: claims what `test-design-biomes.yaml` never did; each claim must fail | `tools\biome-test.ps1 -CheckOnly -Design ...` |
| `test-design-biomes-bwg.yaml` (and `-b`), `-tropics.yaml` (and `-b`), `-nether.yaml` (`-b`, `-wrong`), `-blueprint.yaml`, `-old.yaml` (and `-b`), `-dense.yaml`, `-climate.yaml` (and `-b`) | TerraBlender's regions (Biomes We've Gone); the owner's example (a copy with Tectonic and commoner Biomes We've Gone biomes); BCLib's chances; Blueprint's slices; the old instance; the measure's dense spread; climate zones' width | `tools\biome-test.ps1` (`docs/guides/test-tools.md`) |
| `test-design-strength.yaml` | how strong mobs, items and the player are (step 5, D-108): every way a line can be written and two can meet, from the start and over three stages; vanilla's mobs plus a few of the old instance's | used by `tools\strength-test.ps1` |
| `test-design-strength-lies.yaml` | the negative control: claims what `test-design-strength.yaml` never did; each claim must fail | `tools\strength-test.ps1 -CheckOnly` |
| `test-design-strength-wrong.yaml` | one mistake a line: the generator must refuse each with its reason | the start of every `tools\strength-test.ps1`, or `-GeneratorOnly` |
| `test-design-strength-playtest.yaml` | the owner's look at step 5: a few mobs, items and one stage, with numbers large enough to see; Cataclysm's Ignis and The Incinerator among them | `tests/client/strength-playtest.json`; the owner's dev game |
| `test-design-sides.yaml` | single player, the client and the built-in server kept apart (C-02): two stages in a chain (the second opens in the same call as the first) and one vanilla potion locked by its id until the first | used by `tests/client/sides.json` |

## How it is used (D-041)
**Everything the owner tunes is written in this one design file;** the generator writes every mod's settings from it, and nobody edits a mod's settings file by hand.
1. The owner says what he wants in chat ("move the Aether after the Nether"), or edits the YAML.
2. `tools\progression.ps1 -Design <yaml> -Out <dir>` checks the design and writes `<Out>\config\divine_stage.json` (what `divine_stage` reads), `<Out>\config\divine_unlocks.json` (loot by stage), `<Out>\config\divine_worldgen.json` (rates by stage), `<Out>\config\divine_scaling.json` (how strong mobs, items and the player are) and `<Out>\map.md` (a Mermaid picture, never edited by hand). It writes nothing on an error: a stage listed twice, one that requires a stage that doesn't exist, stages that require each other in a circle, the same thing opened by two stages, a loot change, a rate or a strength it can't read. It doesn't yet know whether an id exists in the pack: that is the checker's (step 7); the game logs a loot rule, a rate or a line on mobs that names something it doesn't have. As they are built, it will also write `divine_worldgen.json`'s copies and dimensions, and the rest of `divine_scaling.json` (what mobs and items do beyond their stats).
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
- **`opens`:** a whole mod (its id: everything it brings and does goes with it, a datapack offered as a mod included, D-105), one id, a pattern with `*`, or a `#tag`; the most specific rule wins, so a mod can open in one stage and some of its things in a later one. An advancement follows by itself what it asks for (the creature to kill, the item to hold); where it says nothing of that, a pattern can name it too (`docs/systems/unlocks.md`, section 3.3).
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
  - **Structures:** the share of its spots a structure takes, chosen evenly over its set's grid (0.5: every other spot, never two side by side; any share to the nearest 1/4096, and never none above 0), never more than the pack places it (above 1 stays at 1; the generator warns). A spot it gives up goes to the rest of its set. New land only. **Every structure at once:** the pattern `"*:*"` (a bare `*` is refused); `"*:*": 0.25` at the top of the file leaves about a quarter of them, as Sparse Structures' factor 2 does (measured: `docs/archive/mods/sparsestructures.md`; the pack makes structures rarer this way, not with that mod: D-078). **`*:*` is the weakest rule** (D-079): an exception beside it wins whatever its form, an id, a pattern, a `#tag` or a whole mod (`"#minecraft:village": 1`, `alexscaves: 1`). Naming no dimensions, **it reaches only the three vanilla dimensions and the overworld copies**: other mods' dimensions (Twilight Forest, the Aether, the Undergarden...) keep their own balance; to reach one, name it (`"*:*": { factor: 0.5, dimensions: [undergarden:undergarden] }`). The same holds for `*:*` under `spawns:` and `features:`. Worth deciding for each design: strongholds (`minecraft:stronghold: 1`; at 0.25 the first ring has none in about 4 worlds in 10), the Nether's fortresses (blaze rods) and End cities (elytra), and "structures" that aren't buildings (Alex's Caves carves its cave biomes with six: `alexscaves: 1`). In a set of several structures an exception also takes the spots its set-mates give up (bastions at 1 beside fortresses at 0.25: about 1.5 times vanilla's bastions); which sets that can happen in: `analysis/worldgen/shared-sets.md`.
  - **Features:** a feature as listed in a biome's decorations (`/divineworldgen decorations <biome>`), by its placed id or by what it places (its configured id). New land only. **Buildings a mod places as features** (MCreator mods: Stalwart Dungeons' dungeons, Unearthed Journey's ruined portals) are written here, not under `structures`. **The kinds of a mod's own generator** (D-049: a mod that decorates chunks from code of its own, which a folder of `divine_worldgen` splits into kinds) are written here too, by their names: Chaos Persists' `chaospersists:generator/ores`, `egg_ores`, `crops`, `plants`, `hills`, `rocks` (`docs/systems/worldgen.md`, section 15). A kind runs in a share of the chunks, chosen evenly (0.5 every other chunk), or more than once a chunk (2: twice); the mod's whole rule (`chaospersists: 0.01`) covers every kind at once, and a rule for one kind wins over it within a section.
  - A test design can have a `test:` section, read by the test tools only (`tools\rates-test.ps1`): `blocks` (what each feature rule shows in; an id, a pattern with `*`, or one with `!` to leave out), `ground` (what those blocks are counted against, by biome, instead of rock: grass for what grows on it) and `entities` (the creatures a kind places).
- **`mobs`** (step 5, D-108): how strong mobs are (`divine_scaling`; how it works: `docs/systems/scaling.md`). At the top of the file: from the world's start; under a stage: mobs that spawn from that stage on. **A mob keeps what it spawned with.** One number for each thing:

```yaml
mobs:                                      # at the top: from the world's start
  minecraft:zombie: { health: 1.5, damage: 1.2, armor: +4 }   # one and a half times what the mod gives; four more
  cataclysm: { health: 0.8 }               # a whole mod; also a pattern with * or a #tag (in quotes)
  minecraft:enderman:                      # a line for some dimensions, another for the rest
    - { health: 2, dimensions: [minecraft:the_end] }
    - { health: 1.25 }
stages:
  - id: after_dragon
    mobs:
      minecraft:zombie: { health: 2 }      # twice what the mod gives, not twice 1.5; its armour stays +4
```

  - **The numbers:** `1.5` (or `x1.5`) is times what the mod gives; `+4` adds four, `-4` takes four away. Many mobs have no armour: twice nothing is nothing, so add. `1` puts a thing back as the mod made it.
  - **The things:** `damage` (of everything it does: plain hits, projectiles, spells, breath, explosions; not a helper it calls, which follows its own line), `health`, `armor`, `toughness` (armour's, against big hits), `speed` (walking and flying), `knockback_resistance` (0 is pushed by any hit, 1 by none), `sight` (from how far it notices you, in blocks: a zombie 35), or any other stat by its id, a mod's own included (`"minecraft:horse.jump_strength": 1.5`). And what it does beyond them: `effects` (how long the poison, slowness, burning... it leaves last; `0`: none), `healing` (how much it heals itself), `explosion` (how big its explosions are; a bigger one hits harder too). There `+3` is three seconds, three health, three blocks. How they work: `docs/systems/scaling.md`, section 4.6.
  - **Which number a mob gets:** each stands on its own. For each thing, the stage opened last that says it for the mob wins (D-044), however it names the mob; within a stage, the line naming the mob most precisely among those that say it (an id, a pattern, a `#tag`, a whole mod, `"*:*"`; one for some dimensions before one for all). So `cataclysm: { health: 1.5 }` and `cataclysm:ignis: { armor: +5 }` give Ignis both.
  - **Dimensions:** where the mob spawns. `"*:*"` means what it does for spawns and structures: the three vanilla dimensions and the overworld copies, unless the line names dimensions (D-079).
  - **The game's limits:** 1,024 health, 30 armour, 20 toughness, unless a mod lifts them (`docs/mods/attribute-limits.md`). A number cut by one is said in the server's log.
  - The generator notes two stages that can open in either order and set the same thing, and `map.md` shows what a mob gets once each stage is open.
- **`items`** (step 5, D-039): items' own stats, **at the top of the file only:** an item is the same from the first day to the last, and later stages bring stronger ones (`divine_scaling`; how it works: `docs/systems/scaling.md`, section 4.4).

```yaml
items:
  minecraft:diamond_sword: { damage: 1.5, attack_speed: 1.2, durability: 2 }   # its tooltip: 10.5 and 1.92
  minecraft:stick: { damage: +4 }          # it had none: a weapon of 5
  cataclysm: { damage: 0.9, armor: +1 }    # a whole mod: its weapons, its armour
  "*:*": { durability: 1.5 }               # everything that wears out
```

  - **The things:** `damage` (a weapon's own hit), `attack_speed`, `armor`, `toughness`, `knockback_resistance`, `durability` (how many uses), or any stat an item gives, by its id (`"minecraft:generic.max_health": +4`). And what it does beside its plain hit: `power` (how hard its arrows, what it throws, its beams and extra hits are: a bow has this, not `damage`), `cooldown` (how long until it is ready again), `effects` and `healing` (those it gives, to its user too). `+2` is two health, or two seconds.
  - **The numbers** as for mobs, on what the tooltip shows. Each stands on its own; the line naming the item most precisely wins, thing by thing.
  - Only a line with the item's own id can give it what it doesn't have; a wider one adds to those that have it.
- **`player`** (step 5, D-039): every player's own power, at the top or under a stage; it follows the stages as they open (`docs/systems/scaling.md`, section 4.5): `player: { health: +4, damage: 1.1 }`. The things: `health`, `damage` (of all they deal), `armor`, `toughness`, `speed`, `attack_speed`, `knockback_resistance`, or any stat by its id (`"forge:entity_reach": +0.5`). For each, the stage opened last that says it wins, against what the game gives: `+2` at the start and `+4` in a stage is four, not six.
- **`world_age`** (step 5, D-109): how old vanilla takes the world to be for its mobs: what they wear, zombie leaders, phantoms (`divine_scaling`). A number from `0` (as in a new world) to `1` (as in the oldest), at the top of the file or under a stage; the stage opened last that says one wins. **Without any, as vanilla has it:** better with the days played and the time spent in a place, which D-039 rules out for this pack, so the real design will want `world_age: 0` at the top and more from later stages.
- **`reach`** (D-083): how far the finders look for a structure or a biome (`divine_worldgen`; how it works: `docs/systems/worldgen.md`, section 15). **At the top of the file only.** Every finder has a limit of its own (a map and a player's `/locate` walk 100 rings of the structure's grid, each compass its own radius), so an encounter the progression requires can be out of reach by bad luck; the design sets a distance in blocks, or `unlimited`:

```yaml
reach:
  structures:
    minecraft:mansion: unlimited         # searched until found (or the safety stop)
    "#minecraft:village": 20000          # blocks
  biomes:
    minecraft:mushroom_fields: unlimited
  stop_after: 600                        # seconds; 600 when left out
```

  - The key is a mod, an id, a pattern with `*` or a `#tag`; the most precise rule wins. What isn't named keeps each finder's own limit, and a value below a finder's own limit shortens it.
  - **Who follows it:** a search that runs off the server's main thread: a treasure map's and a cartographer's (with Async Locator), a dolphin's, a player's `/locate` (Async Locator), Explorer's Compass and Nature's Compass (with `divine_patches` moving their searches). A search on the main thread keeps its own limit: a longer one there would freeze the game.
  - Structures searched together (a map's tag, a compass's "search for group") share the farthest reach among them; one with no reach set counts for the finder's own limit.
  - **The safety stop:** every search whose reach is set ends after `stop_after` seconds, answering "not found" (said in the log): without it, a structure that can exist but stands nowhere near would be searched for across the whole world.
- **`biomes`** (D-058, D-061 to D-065): how common each biome is, which biomes a dimension keeps, and how large the patches, per dimension (`divine_worldgen`; how it works: `docs/systems/worldgen.md`, section 18; in plain words: `docs/guides/biome-maps-explained.md`, section 3). **At the top of the file only:** the values are read when a world is made and that world keeps them; the generator refuses `biomes` under a stage.
  - **Parked (D-066, 2026-12-18): off unless the design says `biome_values: on`.** Without it (or with `biome_values: off`) nothing of biome values runs, every biome map is as the pack makes it, and a `biomes:` part is ignored (the generator notes it). The test designs `test-design-biomes*.yaml` say `on`.

```yaml
biome_values: on                       # the switch: off when absent (D-066)
biomes:
  minecraft:overworld:                 # a dimension; an overworld copy is divine_worldgen:<id>
    never: [minecraft:dark_forest]     # no land at all (an id, a pattern, a #tag or a whole mod)
    times:
      terralith:lavender_valley: 2     # twice what the pack gives
      biomeswevegone: 0.5              # a whole mod: each of its biomes at half
    land:
      foolish:aspen_forest: 0.5        # half a percent of the ground: one biome by its id, also one with no land today
    heirs:
      minecraft:dark_forest: minecraft:forest   # taste: where a biome's land goes, or who gives land to it first
    patch_size: 2                      # every kind of patch twice as wide (1 = as the pack has it, 0.5 = half)
  divine_worldgen:tropics:
    only: ["#minecraft:is_jungle", biomeswevegone]   # keep these (and vanilla's oceans, rivers and shores); the rest's land goes to the most alike kept one
    times: { biomeswevegone:jacaranda_jungle: 3 }    # after "only": three times what it has once the others are left out
  minecraft:the_nether:
    times: { betternether:magma_land: 2 }            # BCLib's map: the biome's chance in its draw
    patch_size: { cells: 2 }           # one kind only: regions, slices, cells, climate
```

  - **What a number becomes**, by the kind of map (D-061): in a dimension's own list (vanilla's, a datapack's like Terralith's, entries a mod lays over it) and in TerraBlender's region lists, whole entries handed from one biome to another; in BCLib's map (the Nether and the End with BetterNether and BetterEnd), each biome's chance; in Blueprint's slices, each slice's weight (a slice holding several biomes moves them together). What each number gives is measured when a world is made, with that world's mods and terrain: `/divineworldgen biomes plan` shows what the pack gave, what was asked and what the world got. Numbers are reached in steps of one entry's land (whole entries only, D-062).
  - **Who gives and who takes** (D-062, D-065): never across the climate fence (the biome's own temperature: snowy with snowy, hot with hot; its rainfall: dry with dry; and what it is: land never with water, shores or caves, where a biome is water, a shore or a cave by its tags and land otherwise); heirs first, then the biome's own kind, then entries touching its own, the ground's shape, the climate. Where nothing inside the fence can take a biome's land, the climate gives way first and what it is last; a cave biome with nothing kept at its depth is taken out (the land above reaches down). A giver keeps at least half its land. A biome with no kind tag is placed by its climate and its entries' readings alone (the plan lists such biomes).
  - **`never`, `times`, `only`** take a biome id, a pattern with `*`, a `#tag` (in quotes: `#` starts a comment in YAML) or a whole mod; where several of `times` name a biome, the most precise wins (an id, a pattern, a tag, a mod). **`land`** names one biome by its id, in percent of the ground (0.5 = half of one percent); the shares of a dimension add up to 100 at most. A name a dimension doesn't have is noted, not an error (one design serves several packs).
  - **A biome not named** keeps what the pack gives; **a biome a mod laid over the list** (every MCreator biome mod's) keeps, by default, the land it has today by luck at ties, now by rule and in whole patches (D-063).
  - **`patch_size`:** one number for every kind of patch, or one per kind: `regions` (TerraBlender's cells), `slices` (Blueprint's), `cells` (BCLib's; the End's four kinds also apart: `cells_land`, `cells_void`, `cells_center`, `cells_barrens`), `climate` (how wide the warm, cold, dry and wet zones are, for any map laid out by climate; the ground's shape, and so oceans and mountains, keeps its size). Regions and slices take sizes in doublings only: 1.5 comes to 2, and the generator says so.
  - The generator refuses shares' old words (`mods`, `biome`, `share_cell`: shares are deleted, D-062), a factor of 0 (write `never`), a biome named never and given land or a factor, shares of the ground over 100%. `measure: { step, half }` is a test's knob (how the measure spreads its places).
  - The generator's map (`map.md`) lists the values; the world's own record is `data/divine_worldgen_biomes.json` in its folder (`/divineworldgen biomes values`).
- Planned, not in the format yet (D-041): what mobs and items do beyond their stats and their damage, and the settings that don't change with stages (overworld copies and their portals, starting items to take away).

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
    mobs:    { "minecraft:piglin_brute": { health: 1.5 } }                   # step 5: mobs that spawn from now on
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

And `divine_scaling.json`, the `mobs` line under the stage's name:

```json
{ "mobs": { "from_start": [], "by_stage": { "nether_wildlife": [
    { "match": "minecraft:piglin_brute", "gives": { "health": { "times": 1.5 } } } ] } } }
```

**3. Which files change, and who acts on them.**

| File | Changes for this stage | Who acts on it, and how |
|---|---|---|
| `progression.yaml` | the stage, written once | you (or Claude, from what you say) |
| `divine_stage.json` | always: the stage, its trigger, what it opens | `divine_stage` holds the list; `divine_unlocks` and `divine_worldgen` ask it, so **one list makes the creatures and items absent everywhere**: no recipe, JEI page, loot, drop, trade or enchantment of them (`divine_unlocks`), no spawn and no structure of theirs (`divine_worldgen`) |
| `divine_worldgen.json` | only because of `spawns` | `divine_worldgen`: once the stage is open, mosquitoes have twice their weight and ghasts half theirs in every spawn list the game picks from |
| `divine_scaling.json` | only because of `mobs` | `divine_scaling`: piglin brutes that spawn after the stage have half again as much health |
| `divine_unlocks.json` | only because of `loot` (absence comes from `divine_stage.json`) | a bastion's treasure can hold a straddle saddle once the stage is open; the saddle is also one of the things this stage opens, so it would wait for the stage anyway |

**4. In the game.** Before: none of it exists anywhere. The first player through a Nether portal opens the stage for the world: the creatures start spawning in the Nether at once (mobs appear everywhere, not only in new land); their items exist in recipes, JEI, loot and trades; from then on the new spawn rates and stats apply. Nothing tells the player (D-031).

**5. What is left to check.** The checker (step 7) would list what this list misses: an item made only from these things, or a loot table or trade that still gives one of them before the stage.
