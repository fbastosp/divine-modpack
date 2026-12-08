# Our mods: who owns what

> **Status:** current · **Updated:** 2026-12-08
> **Scope:** our six mods, what each owns and never contains, where code for another mod goes (D-050), how they connect, the settings each offers, the values that change with the stage and who owns them, the requirements each answers, and the index of the code we have for other mods.
> **Read when:** deciding where a feature belongs (ask the owner unless it's obvious: E-11), or before working on any of our mods. Each mod's own document says how it works.
> **Decisions:** D-015, D-026, D-039, D-040, D-046, D-050.

## 1. The six mods (D-040)
| Mod | Owns | Never contains | State | Document |
|---|---|---|---|---|
| `divine_stage` | the stages, what opens each (hidden advancements), what belongs to each (`Content`), which are open (saved with the world, sent to players), the stage commands | anything that changes the game itself; code aimed at one mod | built | `stage.md` |
| `divine_unlocks` | what a player can make, find, trade and look up: recipes, brewing, the recipe book, the recipe viewer (JEI), loot, trades and the villager rule, enchantments, the safety nets, loot by stage; later advancement tabs | world generation; a list of what belongs to each stage | built (steps 3 and 4, loot by stage); step 8 to do | `unlocks.md` |
| `divine_worldgen` | what generates and spawns, where and how often: structures, ores, features, natural spawns; overworld copies and portals; worldgen mods per dimension; biome mods once decided; chunk eras; spawn rates, structure rarity and ore and feature amounts by stage | a list of what belongs to each stage; mods' behaviours per dimension (D-026) | built (rates by stage: step 6) | `worldgen.md` |
| `divine_scaling` | how strong mobs, the player and items are: mob stats by stage (fixed at spawn), the player's power by stage, vanilla's local difficulty if tied to stages, item stats as fixed tuning (D-039) | what exists (that's `divine_unlocks`); how often things spawn (that's `divine_worldgen`) | to build | `scaling.md` |
| `divine_patches` | fixes and tweaks to other mods that we'd want even if our progression didn't exist (D-050): performance (the structure search, unless an existing mod covers it), bugs, memory leaks, two mods clashing, starting items where a mod's config can't, a mod's behaviour in one dimension (D-026); one switch per fix (D-046) | progression rules; code that makes one of our features work with another mod (it stays with the feature, D-050) | built 2026-12-07: two fixes (Chaos Persists freezing a stopping world; Blueprint's slice order, moved from `divine_worldgen` 2026-12-08), each in a folder named after its mod (`fixes/<mod>/`) | `patches.md` |
| `divine_tools` | dev only, never shipped: the test kit (test player, client driver) and the balance probe | anything a player's game needs | built | `docs/guides/test-tools.md`, `docs/guides/balance-toolkit.md` |

Outside the mods: the design file and its generator (`tools\progression.ps1`, `docs/progression/`), the checker (step 7: its design checks in the generator, its leak check a dev-only command of `divine_tools`), mod intake and the dev client sync (scripts in `tools\`). Quests come from an existing mod (FTB Quests can open a stage with one command); guidance is postponed by the owner.

**Code for another mod** (D-050, the owner, 2026-12-08). Rules stay general (E-05): code written for one mod is an exception the owner approves. One question decides where it goes: **would we want it even if our progression didn't exist?**
- **Yes:** it fixes or tweaks the other mod for its own sake (its bug, its performance, two mods clashing, starting items its config can't remove, its behaviour in one dimension), whichever test finds it. It goes in `divine_patches`, with a switch (D-046).
- **No:** it exists so one of our features works with that mod: copies with a biome library, locks and rates reaching a mod's own generator, the recipe viewer, the copies' portals on the library they are built on. It goes in the mod that owns that feature, in a folder named after the other mod (`compat/<mod>/`).
- **Either way:** our general code never names a mod (a search shows it); code for another mod holds no stage logic (it reports what the mod does and asks our general code what to do); every hook shows that it applied (a log line or a counter) and a test covers it; and it has a row in the index (section 6), with the version it was checked against.

Getting there from today (folders, one fix to move, one tangle to undo): `docs/systems/code-for-other-mods-plan.md`.

**A new feature** goes in a mod only after asking the owner which one, unless it's obvious (E-11).

## 2. How they connect
`divine_stage` changes nothing in the game itself. The mods that follow it ask it ("is this stage open?", "which stage does this belong to?") and are told of every change in a fixed order: before players' games are told, after, and after a datapack reload; their own data can ride on its message to each player. Details and the order of a stage opening: `stage.md`, section 6.

A value that changes with the stage lives in the settings of the mod that applies it, tied to a stage by its name. The design file stays the one place where everything is written; the generator files each value into the right mod's settings and refuses a stage name that doesn't exist.

Splitting costs nothing in play: the mods call each other directly, as parts of one mod do.

## 3. The settings each mod offers
Every mod reads one file in `config/`. **Everything you tune is written in one place, the design file** (`docs/progression/progression.yaml`, D-041): the stages, what each opens, the values that change when each opens, and the settings that don't change with stages (overworld copies, item stats, starting items to take away). The generator checks it and writes every mod's file; nobody edits a mod's file by hand. Until the generator writes a mod's file, that file keeps its defaults and is edited only for tests. A worked example, one stage from the design file to the game: `docs/progression/README.md`.

**Two moments.** The files are written while we build the pack, with every stage's rules in them, and ship with it; they change only with a new version. While playing nothing is rewritten: each mod reads its file once when the game starts, the world keeps its own list of open stages (a new world starts with none), and when a stage opens `divine_stage` adds it to that list and tells the mods, and each applies what its file already says for that stage.

| Mod | File | Written by | Holds today | Will hold |
|---|---|---|---|---|
| `divine_stage` | `divine_stage.json` | the generator, from the design file; never by hand | the stages: what opens each, what each requires, the commands each runs, what belongs to each; the `always` list | nothing more: it stays the stages only |
| `divine_unlocks` | `divine_unlocks.json` | the generator, from the design file (the mod writes its defaults when the file is missing) | loot by stage: entries and pools added, entries removed or made more or less likely, tables swapped, each tied to a stage (the design file's `loot:`); `quiet_viewer` (the recipe viewer keeps up without restarting; its default, until the design file has technical switches) | |
| `divine_worldgen` | `divine_worldgen.json` | the generator, from the design file (rates); copies and dimensions still the mod's defaults or a test's | rates by stage: spawn weights, the share of their spots structures take, feature amounts, from the start and from each stage on (the design file's `spawns:`, `structures:`, `features:`); dimensions (which mods may generate in each), overworld copies and their portals, how spawns are filtered | copies and dimensions from the design file |
| `divine_scaling` | `divine_scaling.json` | the generator (to build) | | mob stats and the player's power by stage, local difficulty (from the design file); item stats, fixed |
| `divine_patches` | `divine_patches.json` | the mod, with every fix on, when the file is missing (the generator: later) | one switch per fix, so any fix can be turned off: `blueprint_slice_order`, `chaospersists_saving_world_freeze` (a file from before a fix existed gets its switch added, on) | lists such as the starting items to take away |
| `divine_tools` | none in the pack | | the test scripts and the balance toolkit's options, set by the tools that run them | |

## 4. Values by stage (D-039)
Every value below must be tweakable per stage when the progression is traced; scaling comes from stages only, never from distance to spawn or time played; an existing item's stats never change with a stage (D-039). The shape is the same everywhere: the game's own value, factors from the world's start, and factors from each stage on. A factor is always against the game's own value (2: twice what the pack has), never against what an earlier stage set. **How several open stages combine (D-044, the owner's rule): they override each other, and the stage opened last wins.** A thing gets the factor of the last section that names it: the start's first, then each open stage's in the order the stages opened (`divine_stage` keeps the order, saved with the world). What no open section names keeps the game's own value; within one stage the rule naming a thing most precisely applies. The generator notes two stages that can open in either order and set the same thing, and its map shows the value in force once each stage is open.

| What | Mod | State |
|---|---|---|
| Mob spawn weights, by mob, mod, biome and dimension | `divine_worldgen` | built 2026-12-06 (step 6), tested with a test design (`worldgen.md`, section 15) |
| Structure rarity (the share of its spots a structure takes, chosen evenly), by structure, set and dimension; new land only | `divine_worldgen`, on top of any fixed tuning (Sparse Structures, if chosen; Structurify won't be used, D-048) | built 2026-12-06 (step 6); never more common than the pack places it |
| Ore and feature amounts (buildings mods place as features too), by feature, biome and dimension; new land only | `divine_worldgen` | built 2026-12-06 (step 6); the kinds of a mod's own generator (Chaos Persists') since 2026-12-08 (D-049) |
| Loot: entries and pools added, entries removed or reweighted, tables swapped | `divine_unlocks` | built 2026-12-06, tested with a test design (`unlocks.md`, section 3.2) |
| Mob stats at spawn | `divine_scaling` | to build (step 5) |
| The player's own power | `divine_scaling` | to build |
| Vanilla's local difficulty | `divine_scaling` | open: tie it to the stages or keep vanilla's |
| Item stats | `divine_scaling`, fixed (not by stage) | to build |

**Decided (D-043): every value by stage gets our own mechanism,** built now as a tool and proved with test designs, like trades and world generation; the real values come with the progression design. Order: loot by stage (built 2026-12-06), then step 6 (built 2026-12-06), then step 5. Existing mods can still serve for fixed, pack-wide tuning; read for step 6 (`docs/mods/sparsestructures.md`, `featurify.md`; Structurify, not used since D-048: `docs/archive/mods/structurify.md`): none reaches the buildings mods place as features (why Structurify missed the MCreator mods), none works by dimension or stage, and none clashes with ours. The comparison that led here, read in their source on 2026-12-02 (not tested in game):

| Job | Existing mod | What it does, and its limits | Ours |
|---|---|---|---|
| Mob attributes at spawn | In Control! | sets, multiplies or adds, by mob, mod, dimension, biome. Dynamic: world-wide "phases" switched by command or its own events. Evaluates its rules on every spawn | the same mechanism; a small amount of code |
| Mob attributes, by its own difficulty | Majrusz's Progressive Difficulty (in the old instance) | its own Normal, Expert and Master stages: to check against "stages only" | |
| Mob attributes, fixed | AttributeSetter | defaults from datapack files; not by stage | covered by the first row |
| Mob spawning | In Control! | allows or denies after the game picked the mob, which wastes the pick (the "empty world" problem). No spawn weights | already better: lists rebuilt before the pick |
| Structure spacing | Structurify (**not used**, D-048) | mature, with special handling for many mods. Pack-wide and fixed: not by dimension or stage. Doesn't reach buildings mods place as features (what the owner saw with MCreator mods). In the old instance it makes the game's structure-spot answer 16 times as slow as vanilla's | built (step 6): the share of its spots a structure takes, by stage and dimension, for every kind of placement; spots never move |
| Structure spacing | Sparse Structures | one spread factor, set by set, edited into the data as it loads; pack-wide and fixed | read 2026-12-06 (`docs/mods/sparsestructures.md`) |
| Features and ores | Featurify | early development: on and off, no amounts | built (step 6): amounts by stage, biome and dimension |
| Loot | KubeJS with LootJS | scripts; can check a condition at each roll | one filter plus rules by stage |

## 5. Requirements, and which mod answers each
The owner's list ("full control of the pack", 2026-12-02).

| # | Requirement | Mod | State |
|---|---|---|---|
| 1 | One world-wide list of stages, saved with the world and sent to clients | `divine_stage` | done |
| 2 | Unlock triggers: boss kill, advancement, entering a place, obtaining an item, a quest; a late joiner sees the world as it is; one player unlocks for all | `divine_stage` | done (quests through the command) |
| 3 | Admin commands: set, reset, inspect | `divine_stage`, `divine_unlocks` | done |
| 4 | One place every gate asks "is this unlocked?" | `divine_stage` | done |
| 5 | Items can't be obtained by any route: crafting, chests, drops, trades, bartering, fishing, archaeology, mob equipment, spawners | `divine_unlocks`; structures' spawners `divine_worldgen` | done (steps 3 and 4): crafting, brewing, chests, drops, bartering, fishing, archaeology, gifts, villagers' and the wandering trader's trades, enchanting, mob equipment; merchants with their own lists by the net; spawners: structures' are `divine_worldgen`'s, and no mod in the old instance adds mobs to vanilla dungeons' |
| 6 | Recipes absent, and not shown in JEI or the recipe book; later changing recipes and unifying duplicates | `divine_unlocks` | absent and hidden: done |
| 7 | Modded dimensions out of reach for an in-world reason; vanilla's stay reachable as in vanilla | design rule (`unlocks.md`, section 3) | |
| 8 | Structures, ores, features and mobs absent from generation, then present in new land | `divine_worldgen` | done |
| 9 | Knowledge hidden: advancements, guide books, item lists | `divine_unlocks`; guide books: mods' configs, then `divine_patches` | item lists done; advancements step 8; guide books open |
| 10 | Nothing visible about a lock | all | by design |
| 11-13 | Rates of mob spawns, structures, ores and features, by stage and dimension | `divine_worldgen` | built (step 6, 2026-12-06), tested with a test design |
| 14-16 | Mob attributes, item properties, the player's own power, by stage | `divine_scaling` | step 5 and after |
| 17 | Every kind of loot, able to change with the stage | `divine_unlocks` | locked loot absent: done (step 4); loot by stage: done (tested with a test design) |
| 18 | One design file, generated into each tool's format, with a checker | the generator, `divine_tools` | generator done; checker step 7 |
| 19 | Each control's cost measured | all | done for what is built |
| 20 | Changes to other mods' code kept apart from progression | `divine_patches` for fixes and tweaks; code that makes our features work with other mods in a folder per mod inside the feature's mod (D-050) | built 2026-12-07 (one fix so far); every piece listed in section 6 |
| 21 | A very minimalist guidance system | postponed by the owner | |

## 6. Code for other mods (the index)
Every piece of code in our mods written for one particular mod (D-050), found by searching the code of the four mods that ship on 2026-12-08. When a mod updates or leaves the pack, its rows are the checklist. The test kit (`divine_tools`) never ships and isn't listed: its client driver reads JEI's contents to check the viewer.

| Mod | What we have for it | Kind | Where (today) | Checked against | Test |
|---|---|---|---|---|---|
| Chaos Persists | a stopping world no longer freezes in its relight (D-046) | fix | `divine_patches`, `fixes/chaospersists` (switch `chaospersists_saving_world_freeze`) | 0.9.2 | stopped right after starting: 3 of 3 saved, switched off 2 of 2 froze (`patches.md`) |
| Chaos Persists | its own generator skipped where a lock keeps it out; told "the overworld" in a copy that allows it; its relight given the copy's real name (D-028) | compatibility: locks, copies | `divine_worldgen`, `compat/chaospersists` (`ChaosWorldMixin` on `generate`, `ChaosPersistsRelightMixin`) | 0.9.2 | `tools\worldgen-1to1.ps1 -Mods chaospersists -Settle 30`: the same biomes in every column; left out of the overworld, none of its blocks; locked, none; unlocked, its blocks (the generator's hook counts each: `worldgen.md`, section 15) |
| Chaos Persists | its buildings follow the structure rules | none of its own: the general answer to other code asking for spots (D-047) | `divine_worldgen`, general | 0.9.2 | the Chaos Persists checks (`worldgen.md`, section 15) |
| Chaos Persists | its generator's six kinds (ores, egg ores, crops, plants, hills, rocks) following rates by stage (D-049) | compatibility: rates | `divine_worldgen`, `compat/chaospersists` (`ChaosWorldMixin` on ten of its parts, `ChaosPackConfigMixin` and `ChunkOreGeneratorMixin` for the parts inside one method, `Generator`; the general answer `Rates.runs`) | 0.9.2 | `tools\rates-test.ps1 -Design docs\progression\test-design-chaos-knobs.yaml -ExtraMods <it> -Settle 30` (vanilla: all 3,705 checks, the negative control fails 157 of 3,721; the old instance's mods, `-Instance`: all 2,971 checks of the phases it ran before it was stopped for low memory) |
| Zeta (Quark and the mods built on it) | their generators skipped where their mod is kept out; told "the overworld" in a copy that allows it (D-029) | compatibility: locks, copies | `divine_worldgen`, `compat/zeta` (`ZetaGeneratorMixin`, `ZetaCompat`) | Zeta 1.0-30, Quark 4.0-462 | `tools\worldgen-compat.ps1 -Mods quark -Redo` (`analysis/worldgen/compat-matrix.md`): left out 0 blocks, 0 mobs, 0 structures; locked 0, unlocked 72 (its own world 72); a copy the same biomes, structures and spawn lists |
| TerraBlender | a copy gets only its allowed mods' biomes; vanilla's layout read without them (D-025) | compatibility: copies | `divine_worldgen`, `compat/terrablender` (`TerraBlenderCompat`; two hooks, `TerraBlenderLevelUtilsMixin`, `TerraBlenderRegionsMixin`; its tag in the copies' datapack, through the copies' list of helpers). Vanilla's layout without the biomes mods add to it in code is general (`VanillaLayout`, with the hook on vanilla's builder): Minecraft's own definitions need it whether TerraBlender is installed or not; the folder names its placeholder biome as always kept | 3.0.1.10 | `tools\worldgen-test.ps1 -Copies` (the same biomes by mod in all four dimensions as before; the BWG copy has BWG's biomes and not Quark's; Galosphere's caves left out of each copy), `-Terrain`; `tools\worldgen-1to1.ps1 -Mods biomeswevegone` (the same biomes in every column; blocks 0.067% different where BWG's own world differs from itself by 0.064%) |
| Blueprint | its biome slices in a fixed order, so a world lays out the same after a restart | fix | `divine_patches`, `fixes/blueprint` (switch `blueprint_slice_order`) | 7.1.3 | `tools\worldgen-1to1.ps1 -Mods environmental`: the same biomes in every column across three starts; switched off, 20,062 columns differ (`patches.md`) |
| Blueprint | a copy's slices laid out like the overworld's; its slice files written for the copies (D-030) | compatibility: copies | `divine_worldgen`, `compat/blueprint` (`BlueprintCompat`: its slice files, through the copies' list of helpers; one hook, `BlueprintCopySlicesMixin`) | 7.1.3 | `-Terrain` with Environmental; `tools\worldgen-1to1.ps1 -Mods environmental` (the same biomes in every column; blocks 0.191% different where its own world differs from itself by 0.137%) |
| Tectonic | its lower ocean monuments and higher snow line undone where it isn't allowed, the snow line on the player's game too (D-025) | compatibility: worldgen mods per dimension | `divine_worldgen`, `compat/tectonic` (`TectonicCompat`: reads its settings, says how far to move the line and the monument back; three hooks on vanilla code, `BiomeMixin`, `FrozenTemperatureMixin`, `StructurePieceMixin`; its command `/divineworldgen snowline`, there while Tectonic is installed). It reads which dimension the thread works for from the general `WorkingFor` (recorded by the general hooks), and on the player's game what the server told it (`LeftOut`, the mods the player's dimension leaves out, for any mod a folder watches) | 3.0.17 | `-Terrain` (the snow line in windswept hills at y 119 in the main overworld and the vanilla copy, 247 in Tectonic's; monuments at y 39 in the vanilla copy, 9 in Tectonic's); `tests/client/tectonic-snowline.json` (the overworld leaving Tectonic out: the player's game is told and draws snow at y 184 in windswept hills; the same script with Tectonic allowed fails: its line at y 254, rain) |
| JEI | nothing locked shown, add-ons' pages included; no rebuild when a stage opens (D-034) | library: the viewer `divine_unlocks` drives | `divine_unlocks`, `compat/jei` (`JeiCompat`, its plugin, which names JEI's own classes to the general page search `client/Subjects`; `mixin/JeiStarterMixin`, the one hook into its inner code, logging the first time each part applies) | 15.20.0.118 | the client tests (`tests/client/`): `jei-stage-quiet.json` (1 Alex's Mobs entry before the stage, 337 after, 3,289 pages, none with a hole, JEI started once, the longest frame at the opening 59 ms), `jei-reload-quiet.json`, `big-all.json` (the old instance's 173 mods: nothing of the 65 locked mods before the kill, all of them after, 41,356 pages, none with a hole; the stage opening didn't restart JEI) |
| Custom Portal API Reforged | the copies' portals (D-023), optional | library: the copies' portals | `divine_worldgen`, `compat/customportalapi` (`CustomPortalApiCompat`: its calls, by reflection; it sets itself as the portals' library when installed). The portals' settings and the igniter's click stay general (`Portals`) | 1.0.2 | `/divineworldgen testportal` on the test server: lit in the overworld and the Nether with each copy's frame and item, a copy reusing another's frame block gets no portal and a clear error; without the library, the log says to use `/divineworldgen tp` |
