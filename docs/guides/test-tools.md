# Test tools: a player and a game client that test by themselves

> **Status:** current · **Scope:** how to use the test player (`/testkit`) and the automated client test (`tools\client-test.ps1`), the script format, their limits.
> **Read when:** before verifying anything a player does or sees, and before asking the owner for a run (`docs/workflow.md`, T-01 to T-10).

Built 2026-12-04, asked for by the owner ("why can't you run these tests yourself, can't you mimic a player"). Before them, anything that needed a real player or a game window was a run by the owner. Both tools are the test kit of the dev-only mod `mods-src/divine_tools` (until 2026-12-06 a mod of its own, `divine_testkit`), which is never shipped; the test kit keeps its own folder in the game folder, `divine_testkit/`.

| Tool | For | Needs a window | Time |
|---|---|---|---|
| **Test player** | anything a player does on the server: kills, picking things up, travelling, advancements | no | seconds, on the headless test server |
| **Client test** | anything a person sees or feels: JEI, screens, screenshots, frame times | yes, a game window opens on this PC | about 1.5 minutes with a small mod set |

What neither can do: judge whether something is fun, looks good or reads well. That stays with the owner. They replace him as the runner of checks that have a yes or no answer, and they turn "it felt a bit slow" into a number.

## The test player (server)
A real player object joined to the server through a connection that leads nowhere. Because it is the game's own player, everything that happens for a player happens for it: advancements, kill credit, inventory, chunks loading around it, mobs spawning near it. Forge's own "fake player" can't do this: it never joins, and the game refuses it advancements.

Run it on the test server by adding the tools jar (with our mods) and using its commands:

```
tools\server.ps1 -Name coretest -ModsFrom <mods> -ExtraMods .cache\mods-build\divine_stage-1.1.0.jar, .cache\mods-build\divine_unlocks-1.1.0.jar, .cache\mods-build\divine_worldgen-1.1.0.jar, .cache\mods-build\divine_tools-1.1.0.jar `
  -ExtraConfig <divine_stage.json> -Commands 'testkit player spawn Tester', 'testkit kill Tester minecraft:zombie', 'divine stage list'
```

| Command | Does |
|---|---|
| `testkit player spawn NAME` / `remove NAME` | joins or removes a test player |
| `testkit kill PLAYER MOB` | the player kills a mob made next to them; the game credits the kill |
| `testkit give PLAYER ITEM [COUNT]` | puts items in the player's inventory (the game notices, as when picking up) |
| `testkit tp PLAYER X Y Z [DIMENSION]` | moves the player, to another dimension too |
| `testkit advancements PLAYER PREFIX` | the advancements the player has earned under a namespace or path |
| `testkit inventory PLAYER` | what the player carries |

`PLAYER` is a test player's name, a person's name, or `-` for whoever is online (the person, in a client test).

### What a player can get (step 4, `divine_unlocks`)
Commands that do what a player does to get things, many times, and count what came out. Each writes `divine_testkit/LABEL-KIND.json` in the server folder (per source: rolls, stacks, the spread, every item with how often it came out, and anything locked, as `divine_stage` judges it at that moment).

| Command | Does |
|---|---|
| `testkit loot PLAYER ROLLS LABEL WHICH` | rolls loot tables the way the game does (pools, Forge's loot modifiers, what other mods attach to the roll). `WHICH`: words separated by spaces, each `all` (every table but mobs'), a prefix (`minecraft:chests/`) or a table id (only itself). Block tables get a fifth of the rolls; a table that makes treasure maps (a world search per roll) gets a 250 ms budget. Tables of things that don't exist yet are left out |
| `testkit kills PLAYER COUNT LABEL WHICH` | kills `COUNT` of each mob through the game's own death path, each first made ready as in a natural spawn (its equipment); counts what drops, also what mods' code puts into the world nearby as it dies. `WHICH`: words separated by spaces, each `all`, a namespace, a prefix or a mob id (only itself: `minecraft:zombie` is not the zombie villager), and `!id` for mobs never to kill (a stage's trigger). `all` leaves out bosses (the `forge:bosses` tag, or a mob that can't change dimension) |
| `testkit tags LABEL TAGS` | what item tags hold now (`#minecraft:music_discs ...`), written to `divine_testkit/LABEL-tags.json`: for checking a rule written with a `#tag` |
| `testkit villagers PLAYER COUNT LABEL` | raises `COUNT` villagers of every profession through levels 1 to 5 (the game's own `updateTrades`), but not to a level whose possible trades make maps, nor above it: making a map searches the world, and one cartographer took over 15 minutes in the old instance (a single search can't be cut short). Those levels are listed as not raised; `/divine trades PROFESSION LEVEL` checks their lists directly. `testkit villagers PLAYER COUNT LABEL maps` raises every level, for a world where the search is quick (a small set of mods: `tools\absence-test.ps1 -MapLevels`). Any profession stops taking new villagers after 15 s (120 s with `maps`) |
| `testkit merchants PLAYER MOB COUNT LABEL` | meets `COUNT` merchants of a kind (the wandering trader, a mod's goblin...) through the real trading screen: it lives one tick in the world, then the test player opens its screen. Records the offers before the screen (`#set`) and as sent to the player (`#seen`) |
| `testkit enchanting PLAYER COUNT LABEL` | asks the enchanting table's choice for every enchantable item, levels 1 to 30, with and without treasure |
| `testkit repick PLAYER make COUNT` / `testkit repick PLAYER check before\|after` | D-038's test. `make`: COUNT villagers of every profession (not those whose trades up to level 2 make maps) of five kinds, each picking its trades now and standing still beside the player: unseen (no player looks before the stage), firstlook (first looked at in the check before the stage), looked (looked at right away), traded (one trade's experience) and apprentice (level 2). Each keeps its kind and offers in its saved data, so a check also works after a restart. `check`: the player right-clicks each one the real way (not the unseen ones in `before`) and closes the screen; reports how many of each kind picked again, and the mods' things in the unseen ones' new offers. With no stage change, none may pick again; after a stage opens every unseen villager must, and no other |
| `testkit bench PLAYER ROUNDS` | the time of one roll over vanilla's own chest-like tables (the same set in every world; tables that make maps left out, named in the answer): each round timed on its own, reported as the mean, the median round and the fastest |

`tools\absence-test.ps1` runs them in up to three fresh worlds with the same seed and compares them with `tools/Absence.java`:

```
tools\absence-test.ps1 -Instance "..\Eyes of Divine (Copy)" -Design docs\progression\test-design-everything.yaml -Name all65 -Reload
tools\absence-test.ps1 -Instance "..\Eyes of Divine (Copy)" -Lock quark -Name quark -Merchants minecraft:wandering_trader, goblintraders:goblin_trader
```

| World | What it is |
|---|---|
| `rules` | the design's rules in force: the tests run, then the stage opens by killing its trigger mob (the real way) and they run again |
| `yardstick` | the locked mods not installed at all: what "as without them" means (as much, and the same things) (a mod that needs a locked one is left out too: found from the failed boot's "requires" line, then booted again) |
| `norules` | every mod, no rules: what the world holds once everything is open |

Checks: nothing locked comes out before the stage; every loot table, mob, profession level and merchant gives as much and the same things as in the yardstick (4.5 standard errors per source, 5.0 item by item: a locked mod's pool of vanilla things must be gone too); after the stage, as much and the same things as with no rules. In the rules world it also checks D-038 (section 5 of the report): villagers made with `testkit repick` before the stage may not pick their trades again when right-clicked; after the stage every one whose trades no player had seen must, and no other. The test player stands on the same spot in every world (T-14): the first world's spawn (X, Y and Z, kept in `spot.txt` in the run's folder), on a 9 by 9 stone floor built there in every world with the space above it cleared, and it is put back on it as each phase starts. What a mob is and drops follows the biome under it, and each world's own spawn can sit elsewhere when its mods differ (3 blocks across and 14 down, into another biome, on 2026-12-06); a spawn on a tree over a river also once left the player drifting 35 blocks downstream during a phase. Each phase prints where the player stands. What a kill leaves is gathered within 6 blocks of the player and, for a mob that moved itself before dying (Alex's Mobs' enderiophage drops to the ground below it), within 3 blocks of where it died; such mobs are named in the server log. The bench times 200 rounds of vanilla's chest-like tables one by one and reports the mean, the median round and the fastest (one garbage-collection pause can move a short mean by half). The record of `divine_unlocks`' safety nets (`/divine nets`), the roll bench and the step's timings are in the report. Records in `.cache\absence\<Name>\<Label>\`, the report in `analysis\core\<Name>-<Label>.md`; exit code 0 = PASS. `-Worlds` reruns some worlds and keeps the others' records; `-BeforeOnly` runs only the first half of the `rules` world (a baseline of what leaks); `-StageJar`/`-UnlocksJar`/`-WorldgenJar` test given jars instead of building `mods-src`. A full run on the old instance takes about 40 minutes: rolling every table with every mod open is the slow part (tables that make maps render a biome preview per roll).

### Loot by stage (`divine_unlocks`, D-043)
`tools\loot-test.ps1` tests a design's `loot:` sections (`docs/systems/unlocks.md`, section 3.2) on a server with vanilla and our mods only (about 2 minutes), or with an instance's mods and settings (`-Instance`: its jars but the client-only ones and the structure-spacing mods, T-20; 5 GB):

```
tools\loot-test.ps1                                       # docs\progression\test-design-loot.yaml
tools\loot-test.ps1 -Design my-design.yaml -Name mine -Rolls 1000
tools\loot-test.ps1 -Instance "..\Eyes of Divine (Copy)" -Name old-instance   # the tables as that pack has them
tools\loot-test.ps1 -CheckOnly -Design docs\progression\test-design-loot-wrong.yaml   # the negative control
```

It generates the design's settings, then the test player rolls every table the design changes (and every table rolled instead of one), 500 times, and kills 30 of every mob whose drops it changes, in each phase: `norules` (the loot rules left out: the yardstick), `base` (the rules read with `/divine reload`, no stage open), one phase per stage of the design opened by command in its order, `locked` (every stage locked again), `reordered` (every stage open again in the reverse order) and `reloaded` (then `/reload`). The checks are worked out from the design itself, for any design, with stages overriding each other (D-044: on each entry the last word of the open stages wins, in the order the phase opened them): what a stage adds comes out once it is open and no later stage took it out, and never before (unless the table gives it on its own); what a remove is the last word on never comes out (a `#tag`'s items asked of the game with `testkit tags`); an item a rule names that the table gives on its own still comes out while nothing in force takes it out (judged when the phase's rolls should give it 10 times or more; a rarer one is listed in the report as not judged); a factor of 0 never, 2 or more clearly more often, 0.5 or less clearly less often than with no rules; a replaced table gives what the replacement of the stage opened last gives in the same phase (at most 3% of its stacks otherwise) and something the table never gives on its own; an item the design locks in step 4 (`opens:`) waits for that stage even where a stage adds it; a table no rule touches at that moment gives what it gives with no rules (each item in 10% of rolls or more, within half to double); the server log names no table, pool or item the game doesn't have. Report `analysis\core\loot-<Name>.md` (how often each named item came out in each phase, every check, what was too rare to judge, the cost); rolls, phases and the server log in `.cache\loot-test\<Name>\`; exit code 0 = PASS. `-CheckOnly` checks the last run's rolls again against a design, with no server: after changing the checks, or with a design that claims what didn't happen, to see the checks fail (report `check.md` beside the rolls). Mob tables are rolled by killing the mob. A table the test kit could roll only a few times fails plainly: the test kit stops rolling a slow table, and a table that makes a treasure map searches the world at every roll (in the old instance, five vanilla chests, the dungeon's among them). With `-Instance`, what the instance's mods add to a table (in their data or their code) is part of the `norules` yardstick, so the checks still hold; a loot modifier keyed to a replaced table's own id still adds to it (`docs/systems/unlocks.md`, section 3.2), which the replacement check would count against it.

### Rates by stage (`divine_worldgen`, step 6, D-043)
`tools\rates-test.ps1` tests a design's `spawns:`, `structures:` and `features:` (`docs/systems/worldgen.md`, section 15) on a server with vanilla and our mods only (a few minutes), or with an instance's mods and settings (`-Instance`: its jars but the client-only ones and the structure-spacing mods, Structurify and Sparse Structures, T-20; 6 GB, smaller squares):

```
tools\rates-test.ps1                                       # docs\progression\test-design-rates.yaml
tools\rates-test.ps1 -Instance "..\Eyes of Divine (Copy)" -Name old-instance
tools\rates-test.ps1 -CheckOnly -Design docs\progression\test-design-rates-wrong.yaml   # the negative control
tools\rates-test.ps1 -Design docs\progression\test-design-chaos-knobs.yaml -Name chaos-knobs -ExtraMods <the Chaos Persists jar> -Settle 30 -LandRadius 16 -NetherRadius 8
```

**A mod's own generator** (D-049, the kinds a folder of `divine_worldgen` declares: Chaos Persists'): `-ExtraMods` adds the mod to vanilla or to an instance, and `-Settle S` has the full land surveys count the land `S` seconds after it is made (`/divineworldgen survey NAME X Z R settle S`), once the mod's generator has decorated it from its own queue. Then the checker also checks, for every kind the dump lists (`facts.kinds`): its rate as the mod reports it in every dimension; the general answer's counters (in how many chunks it was asked, ran, ran again: the share given an extra run against the rest of the factor, whole runs exactly); every hook into the mod's generator (named `KIND|METHOD`: called, skipped, run again, against the kind's factor there; each must have been called, E-08); that the generator decorated every chunk of the land before it was counted (its hook's `ran`); its blocks against the ground the test section names (`ground`: grass for what grows on it, by biome; `cut: height` for blocks the mod places by rock and height alone, as Chaos Persists' ores), against a yardstick pooled from every phase's land where the kind ran as the mod makes it (the no-rates land alone may lack the biomes it grows in); its creatures (`entities`: none at 0, otherwise noted); and the game's spot question asked by its buildings (none refused where the set's structures take all their spots).

It generates the design's settings, boots, and in each phase dumps what `divine_worldgen` has in force (`/divineworldgen rates dump NAME`: every spawn list of every biome and of every structure that has its own, the rates of every structure and feature, and the game's facts the checks need) and surveys fresh land, far from every other phase's: a square of the overworld and one of the Nether generated in full (every block, by biome, by height in bands of 16, and by both; the animals placed with the land; what the rates did) and a large square of the overworld only as far as structure starts (`/divineworldgen survey NAME X Z R starts`: structures counted cheaply). Phases: `norules` (the design's stages, no rates: the yardstick for land), `norules_open` (every stage open, no rates, dump only: the yardstick for spawn lists, every mob in them), `base` (the rates read with `/divine reload`, no stage open: only the start's), one per stage opened by command in the design's order, `locked` (every stage locked again), `reordered` (every stage open again in the reverse order: where stages set the same thing, the one opened last wins, D-044) and `reloaded` (then `/reload`). Then `tools/RatesTest.java` works every rate out again from the design, by itself (the same rules: the last section in force naming a thing wins, the start's first and then the stages in the order the phase opened them; within a section the most precise rule), with the game's facts from the dump, and checks: the order the game has the stages opened in, against the order the test opened them; every spawn list exactly (each mob's share is its weight times its factor; a mob a stage keeps out isn't there); the rate the mod reports for every structure and feature in every dimension; what the rates did while land generated (the share of a structure's spots it took, of the spots it could have been at, judged from 10 such spots on; the share of the places a feature's placement picked that were kept: within 4.5 standard errors, 0 and 1 exactly); what came out in the land (structures: none at 0, clearly fewer at 0.5 or less, within half to double at 1, each against the yardstick's count over as much land of the biomes it can start in as this land has (the structure-starts survey records each chunk's biome at the land's surface; a structure whose biomes either land has too little of is noted, not compared: T-16; so is one with under 20 in as much land with no rates, a rated one then judged by its spots alone); how evenly a set on a grid kept its spots, from where each structure started: at most half its spots, no two in cells side by side; at most a quarter, no two in neighbouring cells, corners included; with no rate thinning a set, its pairs side by side are noted, as the control; the blocks of the features the design's `test:` section names, against what this land would hold with no rates: the yardstick's density per block of rock, part by part, weighed by this land's rock in each part (an ore follows the rock at its own heights and in its own biomes: coal high in mountains, gold denser in the basalt deltas, and in the old instance silver in place of gold in cold biomes; T-16), cut the finest way the two lands share at least half their rock (biome and height, then height, then biome, then the whole land); where a rule names biomes, the biomes of each factor apart: none at 0 (in any cut), within 0.6 to 1.6 of the factor otherwise, judged only when the two lands share their biomes (a cut by height alone reports the ratio as a note); animals placed with new land: none of a mob at 0); and the log (no ERROR from our mods; a rule naming nothing must name a mod not installed). Report `analysis\worldgen\rates-<Name>.md`, with the cost of each phase, including the game's spot question (D-047): how often it was asked per chunk, one answer in nanoseconds (asked by the game, by other code, and the set's grid alone, measured warmed up), and how often other code asked and was refused; dumps, surveys, phases and the server log in `.cache\rates-test\<Name>\`; exit code 0 = PASS. `-CheckOnly` checks the last run again against another design (`check.md` beside it). A test design's `test:` section (the blocks each feature rule shows in) is for the test only; the generator passes it on as `test.json`. Rules about mods not installed are reported and left unchecked, so one design serves vanilla and the old instance.

### Biome maps and biome values (`divine_worldgen`, D-058 to D-060)
`tools\biome-test.ps1` measures a pack's biome maps and tests a design's `biomes:` part: shares (how much of its land a mod's biomes or a biome keep), `only`, and patch sizes (`docs/systems/worldgen.md`, section 18). It boots a server with an instance's mods (all of them with its settings: 6 GB; or only the jars `-Jars` names, with their own defaults: 3 GB) and ours, and reads each dimension's map **as the land is made from it, shares included**, with `/divineworldgen biomes map` (a point every `-Step` blocks over a square 2 x `-Half` across, no land generated: seconds):

```
tools\biome-test.ps1 -Name old-instance                    # no design: where a pack stands (each mod's and each biome's share, patch widths)
tools\biome-test.ps1 -Name old-instance -Design docs\progression\test-design-biomes-old.yaml -DesignB docs\progression\test-design-biomes-old-b.yaml -UnstableMaps minecraft:the_nether,minecraft:the_end -Land 4   # the whole old instance: four large starts, PC free (T-09); run it before calling a change to biome values built (T-26)
tools\biome-test.ps1 -Name share-terralith -Jars 'Terralith*','tectonic-*','lithostitched-*' -Design docs\progression\test-design-biomes-terralith.yaml -Dimensions minecraft:overworld,divine_worldgen:plain -CopiesFrom tests\biome-test\copy-plain.json -Half 8000 -Step 32 -Land 6   # biomes with no library behind them, and shares in an overworld copy
tools\biome-test.ps1 -Name share-bop -Instance .cache\instances\foolish -Jars 'foolish-*','geckolib-*','TerraBlender-*','BiomesOPlenty-*','GlitchCore-*' -Design docs\progression\test-design-biomes-bop.yaml -Dimensions minecraft:overworld,minecraft:the_nether -Half 8000 -Step 32 -Land 6   # TerraBlender's regions, an MCreator mod, "only"
tools\biome-test.ps1 -Name small -Jars 'Oh-The-Biomes-*','Oh-The-Trees-*','TerraBlender-*','Corgilib-*','geckolib-*','blueprint-*','environmental-*' -Late 'environmental-*' -Design docs\progression\test-design-biomes.yaml -DesignB docs\progression\test-design-biomes-b.yaml -Land 6
tools\biome-test.ps1 -Name small -CheckOnly -Design docs\progression\test-design-biomes-wrong.yaml   # the negative control
tools\biome-test.ps1 -Name nether-end -Jars 'Connector-*','ConnectorExtras-*','fabric-api-*','bclib-*','better-nether-*','better-end-*' -Design docs\progression\test-design-biomes-nether.yaml -DesignB docs\progression\test-design-biomes-nether-b.yaml -Half 8000 -Step 32 -UnstableMaps minecraft:the_nether -Land 6
tools\biome-test.ps1 -Name mix -Instance .cache\instances\biome-mix -Jars 'Connector-*','ConnectorExtras-*','fabric-api-*','bclib-*','better-nether-*','better-end-*','TerraBlender-*','blueprint-*','BiomesOPlenty-*','GlitchCore-*','RegionsUnexplored*','TheOuterEnd-*','endergetic-*' -Design docs\progression\test-design-biomes-mix.yaml -Half 8000 -Step 32 -UnstableMaps minecraft:the_nether,minecraft:the_end   # other mods' Nether and End biomes beside BetterNether's and BetterEnd's (jars fetched into .cache\instances\biome-mix, not in the pack)
tools\biome-test.ps1 -Name climate -Jars 'TerraBlender-*' -Design docs\progression\test-design-biomes-climate.yaml -DesignB docs\progression\test-design-biomes-climate-b.yaml
```

Biome values are fixed when a world is made, so **every phase is a server start**: `none` (a new world with no values: the yardstick), `a` (a new world made with `-Design`), `kept` (the same world started again with `-DesignB` in the pack), `b` (a new world made with `-DesignB`), and with `-Late`, `early` (a new world without those jars) and `late` (the same world with them). `tools/BiomeTest.java` then checks:

- **The record:** the world's record holds the design's shares exactly, and its patch sizes; every weight of a biome library's draw is the pack's own (a share never goes through a library's draw, D-060); each library's draw as measured is its weights' (each region's or slice's share of the map's cells), and the cells' width its recorded size.
- **The shares in force:** each value names at least one biome the dimension can have (a value that names nothing does nothing: it fails); the shares refused something; every refused place found another biome (at most 2 in 100 may keep their own).
- **The land, against the world with no values on the same seed:** a biome at 0, or left out by `only`, is gone (not one point); a mod's land is near what its biomes' shares come to (it lost 0.7 to 1.35 times what was asked: the cells in the square are few); a single biome between 0 and 1 has less land. Tags are judged too: the measure reports which biomes each `#tag` names in the dimension.
- **Searches:** every biome the design takes out by its id is looked for with `/locate biome` in both worlds, and each `-LocateStructures 'dimension=structure'` with `/locate structure`: found with no values, not found with the design.
- **The same world:** `kept` and `late` against the map before, point for point (`.grid`), at every height, with the record unchanged and the pack holding the other design.
- **The log:** no error of ours; each library's hooks said they applied.

What it can't judge it lists with the reason (T-18): too few cells in the square, too little of a biome in it, a library whose cells the measure can't read (BCLib). Report: `analysis\worldgen\biomes-<Name>.md`, and for each dimension a picture of the map before, after and what changed (`biomes-<Name>-<dimension>.png`, drawn by `tools\BiomeGridPng.java`); the maps and logs stay in `.cache\biome-test\<Name>\`.

**Cost** (reported, not judged; the report's "Cost" table). The shares act only when a chunk is made for the first time. Two measures, each in absolute time, in the world with no values and in the world made with the design: **the biome step** (the questions one chunk asks its map, for 256 chunks spread over the square: the map alone, then with the shares, in the same server start, so the difference is the shares'), and with `-Land R` **whole chunks** of new land ((2R + 1) squared chunks generated around `-LandAt`, every step of generation, `/divineworldgen survey`). The two worlds' land differs, so the whole-chunk numbers are the scale to read the biome step against, not a difference to read to the percent.

`-CopiesFrom <file>`: a JSON file with a `copies` list (as in `divine_worldgen.json`), added to every phase's settings: shares in an overworld copy (`tests\biome-test\copy-plain.json`: a copy that allows no mod). `-UnstableMaps <dimensions>`: for a dimension whose map changes between two starts of a world by its library's own fault (BetterNether's, BCLib 3.0.14: `docs/systems/worldgen.md`, section 18.6), "the same map" is reported and not judged. `-ExtraConfig`: settings files for every phase. `-Dimensions`: the dimensions read (default: those the designs name, or the three vanilla ones).

### Paired hooks (`divine_worldgen`, C-06)
Many of `divine_worldgen`'s hooks note "this thread is now doing X" when a game method starts and take the note back when it ends (`docs/systems/worldgen.md`, section 17). `tools\pairs-test.ps1` checks that no end is ever skipped, whatever the other mods' hooks do:

```
tools\pairs-test.ps1 -Mods .cache\audit\yung-mods -Name yung                 # vanilla with a folder of jars (YUNG's ten: about 3 minutes)
tools\pairs-test.ps1 -Instance "..\Eyes of Divine (Copy)" -Name old-instance -Radius 5
```

It boots a server with two overworld copies (`plain` allowing nothing, `allowed` allowing `-Allow`, by default YUNG's mods) and `-Lock` (by default `betterdungeons`) behind a closed stage, so that our own gates refuse things too; generates a square of fresh land in the overworld and in each copy, opens the stage and generates another; waits until nothing generates and reads `/divineworldgen pairs`. That command lists, for every paired hook, how many times its start and its end ran, and for every thread what is still open: scope frames (with the deepest any thread's stack has been, of the 16 it keeps), working-for notes, placements found left behind when the next one began, and layout notes set over one left behind. **Pass:** every pair's starts equal its ends and nothing is left open on any thread. Then the negative control (T-15): `/testkit plant unended` leaves one start, one scope frame and one working-for note open on a worker thread on purpose, and the same report must show exactly that. Report: `analysis\worldgen\pairs-<Name>.md`. `-JvmArgs` passes Java options to the server (`-Dmixin.debug.export=true` writes every class as the hooks left it to `.mixin.out\` in the server folder, to read with `javap -c -p`: how the order of two mods' hooks was first seen).

The default mods are YUNG's because seven of them leave `ChunkGenerator.tryGenerateStructure` at its start for the vanilla structure each replaces, the case that first showed an end being skipped. Their jars are not in the repository (D-010): `.cache\audit\yung-mods` is a copy of the old instance's ten `Yungs*.jar`.

### The two sides in single player (C-02)
In single player the client and the built-in server are one program, and the client must never rewrite what the server keeps. Three commands show whether it did, since the game started:

| Command | Says |
|---|---|
| `divine stage sides` (`divine_stage`) | the server's open stages, the stages "locked" is judged by, how many times what belongs to each stage was written from outside the server thread while this game's own server ran, and how many of those left the two different |
| `divine brewing` (`divine_unlocks`) | how many potion recipes are in the game's lists, how many of them are of things that don't exist yet, and how many times the lists were rewritten from outside the server thread while this game's own server ran (and how many of those put every recipe in place for the recipe viewer); and in how many ticks a brewing stand was kept from starting on something that doesn't exist yet |
| `testkit brewwatch start BOTTLE INGREDIENT`, `testkit brewwatch report` | asks the game every server tick what a brewing stand asks ("does this bottle brew with this ingredient?") and reports in how many ticks the answer was yes, and in how many the question failed |
| `testkit brewstand start BOTTLE INGREDIENT`, `testkit brewstand report` | a real brewing stand block, placed in the air beside whoever gives the command with the bottle, the ingredient and one blaze powder, and left to the game's own tick; the report says in how many ticks its arrow was running, how much fuel it has left (a started brew uses one charge of 20), what its bottle is now and how many ingredients are left |
| `testkit brewstand bench BOTTLE INGREDIENT ROUNDS` | the game's own tick of a stand that holds the bottle and the ingredient but no fuel (it asks every tick whether it could brew and changes nothing), timed over ROUNDS ticks: what our hook at a stand's start costs, compared between a world with locks and one without |

`tests\client\sides.json` uses them with the design `docs\progression\test-design-sides.yaml` (two stages in a chain; the potion of swiftness locked until the first): while JEI builds itself again after `/reload`, the locked potion must not be brewable in any tick and nobody but the server may have rewritten the potion recipes; after both stages open in one call, nobody but the server may have written what belongs to each stage; and once the stage is open the watch must say yes (it can). A real brewing stand goes through the same (D-056): with a potion no rule names its arrow must run and one fuel charge be used (so the watch can see a start); with the locked potion's bottle and ingredient its arrow must not run in any tick across the reload, its fuel must be untouched, and `divine brewing` must say the stand was held back in some ticks (so the pass isn't a window that never came); once the stage opens the same waiting stand must start by itself (run with JEI alone so far; with the old instance's mods this step is still to be run, `docs/backlog.md`), and a fresh one must finish a whole brew (400 ticks) into the potion. Run it with JEI alone (about a minute) or with the large pack's mods:

```
tools\progression.ps1 -Design docs\progression\test-design-sides.yaml -Out .cache\progression\sides
tools\client-test.ps1 -Name sides -ExtraMods .cache\client-mods\jei\jei-1.20.1-forge-15.20.0.118.jar `
  -ExtraConfig .cache\progression\sides\config\divine_stage.json, .cache\progression\sides\config\divine_unlocks.json -Script tests\client\sides.json
```

## Unit tests (D-054)
Logic that needs no running game has small tests beside the code, in each mod's `src/test/java` (JUnit 5): `divine_stage`'s `ContentTest`, `divine_worldgen`'s `RatesTest`, `divine_unlocks`' `LootByStageTest`. `tools\build-mod.ps1 <mod>` runs them with every build, in under a second, and a failing test fails the build (the report: `mods-src\<mod>\build\reports\tests\test\index.html`; the failing test and what it expected are printed). They catch a slip in rule matching, in which stage wins, in the even pattern or in reading a settings section in seconds; what the game does with it stays the business of the tools above. A test may use only what exists without a game: names, numbers, the settings' JSON. Where the code asks the game (is this an item?), the test answers the question itself.

## The client test
`tools\client-test.ps1` starts the installed Forge client by itself (the same one the launcher starts), as an offline player "DivineTest", in a game folder of its own: `.cache\client\<Name>\`. It never touches the owner's dev client or the launcher's profiles; from `%APPDATA%\.minecraft` it only reads. The testkit mod then drives the game from a script: it makes a new world (the test server's seed), runs the steps, writes a result and closes the game.

```
tools\client-test.ps1 -Name jei -ModsFrom .cache\client-mods\jei `
  -ExtraConfig .cache\progression\test\config\divine_stage.json `
  -Script tests\client\jei-stage.json
```

Exit code 0 means the script finished and every expectation held. The summary lists each command's answer, what JEI showed, the frame times after each mark, the failures and the screenshots (PNG files Claude can look at). Our mods (`divine_stage`, `divine_unlocks`, `divine_worldgen`, `divine_patches`, `divine_tools`) are built and added automatically. For screenshots of land: put the player in spectator mode first (`gamemode spectator @s`: a creative player who isn't flying falls during a wait, and the camera ends up against a block), set the camera by the ground's height (`execute positioned X 0 Z positioned over motion_blocking run tp @s ~ ~90 ~33 180 70`), wait about 25 s for a new place to load (more with Tectonic), and pass `-NoClouds` (the clouds at y 192 hide land seen from above; learned 2026-12-13, the list trial).

### The script
A JSON file: `{"steps": [ ... ]}`, optionally `"world": {"seed": "divine", "mode": "creative"}` (or `false` for no world) and `"timeoutTicks"`. Each step is an object with one of:

| Step | Does |
|---|---|
| `"wait": N` | waits N game ticks (20 a second) |
| `"waitFor": "jei"`, `"timeout": N` | waits until JEI is running |
| `"command": "..."`, with optional `"expect": "text"`, `"expectNot": "text"` | runs a server command with full rights at the player's place; its answer goes to the report and can be checked |
| `"mark": "label"` | starts a new stretch of the frame timeline |
| `"expectFrames": {"mark": "label", "maxFrameMs": N}` | the longest frame after that mark must not exceed N ms |
| `"screenshot": "name"` | saves `screenshots\name.png` |
| `"open": "inventory"`, `"close": true` | opens the inventory (with JEI beside it), closes any screen |
| `"jeiSearch": "text"` | types in JEI's search box |
| `"jei": "name"`, with optional `"expect": {...}` | writes everything JEI shows to `divine_testkit\jei-name.json` and checks it |

JEI expectations, each a number with an optional `=`, `<`, `<=`, `>`, `>=` in front:

| Key | Counts |
|---|---|
| `entries.MOD` | entries in JEI's lists that are that mod's or carry something of it (a potion, an enchantment) |
| `pages.CATEGORY` | pages shown in a category |
| `pages.CATEGORY.MOD` | shown pages in which a person can see something of that mod, or that are about something of it (a mob) |
| `hidden.CATEGORY` | pages hidden in a category |
| `blank`, `blank.CATEGORY` | pages shown with a hole: a slot whose every entry JEI has hidden |
| `starts` | how many times JEI has started in this run (it goes up when JEI restarts) |

### The hook check (D-053)
Both `tools\server.ps1` (so every test that boots a server) and `tools\client-test.ps1` start the game with `-Dmixin.debug.countInjections=true`. With it, Mixin treats a hook that expected to apply and didn't as an error and the game stops at that class, naming the hook; without it (a player's game) an optional hook that no longer finds its target is skipped without a word. So a hook of ours into another mod (`require = 0, expect = 1`) that an update of that mod broke fails our tests instead of going unnoticed. A hook whose mod isn't installed is never looked at, and doesn't fail. **The count is Mixin's own and concerns every mod's hooks, not only ours**, and Mixin expects every hook to apply once unless it says otherwise. A pack can hold a mod with a hook of its own that doesn't apply: the old instance's ModernFix 5.25.1 has one (`perf.fast_registry_validation.ForgeRegistryMixin`), which stops the boot under the count. So when a start stops on a hook that isn't ours, the tool says so, remembers it for that set of jars (`.cache\hookcheck-off\`) and starts again without the count; its summary line says "hook check: on" or why it is off. A hook of ours never falls back: it fails the test. With the old instance's whole mod set the count is therefore off, and our hooks into other mods are proved there by their own counters and logs (`divine_worldgen: hook NAME applies in DIM`, `/divineworldgen cost`, the checks of the rates test) and, under the count, by **the hooked-mods boot** (D-057, below). `-NoHookCheck` leaves the count off from the start. `-JvmArgs` passes other Java options (`-Dmixin.debug.export=true` writes every class as the hooks left it to `.mixin.out\`; `-Dmixin.dumpTargetOnFailure=true`). The owner's dev client (`tools\sync-client.ps1`) is a player's game and starts without it.

Seen to fail (T-15, 2026-12-10): with one optional hook pointed at a method that doesn't exist (`TerraBlenderLevelUtilsMixin` on `initializeBiomesGone`, TerraBlender installed), the boot stopped with "Injection validation failed: @Inject annotation on divine$enter could not find any targets"; the same jars with `-NoHookCheck` booted to "Done" as if nothing were wrong.

**The hooked-mods boot (D-057; `tools\hooked-boot.ps1 -Mods <dir> [-Also <jar patterns or jars>]`).** The count where it does work: vanilla, our four mods and only the mods our hooks go into. The tool asks the overlap scan for the classes of other mods our hooks go into and the jar of `-Mods` holding each (`tools\hook-scan.ps1 -Targets`), copies those jars, the jars their `mods.toml` names as needed and whatever `-Also` names (a name pattern in `-Mods`, or a jar elsewhere) to `.cache\hooked-boot\`, and boots them with our mods under the count, Mixin exporting every class it changed. PASS means the boot reached "Done", the count stayed on, and every hooked class a dedicated server uses was exported, that is, loaded with our hooks counted in it; a hooked class that never loaded proves nothing and fails the run (add the mod that makes it load with `-Also`). Listed as not checked: classes no jar of the set holds, and classes hooked on the game client only (the recipe viewer's `JeiStarter`: the client test with JEI runs under the count and proves it). Report `analysis\hooked-boot.md`. Run it when a mod our code hooks enters the pack or is updated (mod intake, step 5b) and when one of our hooks into another mod changes.

```
tools\hooked-boot.ps1 -Mods "..\Eyes of Divine (Copy)\mods" -Also <the Chaos Persists jar>, <its library's jar>, 'Connector-*','fabric-api-*','better-nether-*','better-end-*'
```

The old instance's mods with Chaos Persists added (2026-12-11): 11 jars booted with ours, count on, 11 of 12 hooked classes proved (Blueprint's biome source, Zeta's generator, TerraBlender's four, Chaos Persists' four, BCLib's biome source, which loads only with BetterNether or BetterEnd and Connector in the set), the twelfth being JEI's client hook. ConnectorExtras stays out of the set: a mod it carries (reach-entity-attributes) has a hook that fails the count, as ModernFix's does. Seen to fail (T-15): with ModernFix added to the set (`-Also 'modernfix*'`) the count fell back and the tool said FAIL, "nothing is proved"; with one of our hooks pointed at a method that doesn't exist (`TerraBlenderLevelUtilsMixin` again) the boot stopped and the tool said FAIL, naming the two TerraBlender classes as never loaded.

### Who asked for a reload
A datapack reload while a player is in the world (what `/reload` does) reloads every recipe, tag and loot table and makes JEI rebuild itself. The test kit logs, for every one, the chain of calls that asked for it (`divine_testkit: the server reads its data packs again during play ... asked by:`, in the game's log; `ReloadWatch`): the first frames outside the game and Forge name the mod. A test step's own `reload` shows up there too.

With the old instance's mods, **ProbeJS** (a tool for people writing KubeJS scripts: it dumps the game's contents for a code editor) asks for one at the first join in a game folder where it has never run: its default settings have its "aggressive" dump on, which runs `/reload` when a player with cheats joins a single-player world and the mod list differs from its last dump; after that first dump it switches the setting off in `kubejs\config\probejs.json`. So a run in a fresh game folder starts JEI twice and a run with `-Keep` (the world removed) once (found 2026-12-08: `big-all.json`, fresh folder: one reload, from `ProbeJSEvents.playerJoined`; kept folder: none, JEI started once).

### Frame times
Every frame's length is recorded. For each mark the report gives the number of frames, the longest, how many were over 50 and 100 ms, and when the long ones happened. A pause is a single long frame.

## What they found on their first day
- **A real kill opens a stage** through the game's own advancement path, on the headless server. This was the one link only the owner could check.
- **A bug in step 3:** when a stage opened, every player's advancements were re-read from disk, so what they had earned since the last save was lost. Fixed.
- **A leak in JEI:** JEI builds a tipped-arrow recipe for every potion installed, 15 of them for Alex's Mobs, and they were shown before the stage. Fixed.
- **A build trap:** a partial recompile of `divine_worldgen` emptied Mixin's name table and the game refused to start. Fixed in its build file.
- **The stage-opening pause, as a number:** one frame of 531 ms (JEI restarting), with JEI 15.20, Alex's Mobs, JER, JEP and JEED.
- **Still open:** Alex's Mobs gives its guide book to every new player, before its stage. Seen in the test player's inventory and in the client's screenshot.

## Limits
- The client test opens a window and uses the graphics card; it should run when the PC is free.
- It plays in single player. Two players on a real server aren't covered.
- The test player doesn't see or click: it has no screen. It does what the commands tell it.
- Frame times depend on this PC; they compare runs on the same machine, not machines.
