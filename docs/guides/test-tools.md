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
tools\server.ps1 -Name coretest -ModsFrom <mods> -ExtraMods .cache\mods-build\divine_stage-1.0.0.jar, .cache\mods-build\divine_unlocks-1.0.0.jar, .cache\mods-build\divine_worldgen-1.0.0.jar, .cache\mods-build\divine_tools-1.0.0.jar `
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
`tools\loot-test.ps1` tests a design's `loot:` sections (`docs/systems/unlocks.md`, section 3.2) on a server with vanilla and our mods only (about 2 minutes), or with an instance's mods and settings (`-Instance`: its jars but the client-only ones, 5 GB):

```
tools\loot-test.ps1                                       # docs\progression\test-design-loot.yaml
tools\loot-test.ps1 -Design my-design.yaml -Name mine -Rolls 1000
tools\loot-test.ps1 -Instance "..\Eyes of Divine (Copy)" -Name old-instance   # the tables as that pack has them
tools\loot-test.ps1 -CheckOnly -Design docs\progression\test-design-loot-wrong.yaml   # the negative control
```

It generates the design's settings, then the test player rolls every table the design changes (and every table rolled instead of one), 500 times, and kills 30 of every mob whose drops it changes, in each phase: `norules` (the loot rules left out: the yardstick), `base` (the rules read with `/divine reload`, no stage open), one phase per stage of the design opened by command in its order, `locked` (every stage locked again) and `reloaded` (every stage open, then `/reload`). The checks are worked out from the design itself, for any design: what a stage adds comes out once it is open and never before (unless the table gives it on its own); what an open stage removes never comes out (a `#tag`'s items asked of the game with `testkit tags`); a factor of 0 never, 2 or more clearly more often, 0.5 or less clearly less often than with no rules; a replaced table gives what its replacement gives in the same phase (at most 3% of its stacks otherwise) and something the table never gives on its own; an item the design locks in step 4 (`opens:`) waits for that stage even where a stage adds it; a table no rule touches at that moment gives what it gives with no rules (each item in 10% of rolls or more, within half to double); the server log names no table, pool or item the game doesn't have. Report `analysis\core\loot-<Name>.md` (how often each named item came out in each phase, every check, the cost); rolls, phases and the server log in `.cache\loot-test\<Name>\`; exit code 0 = PASS. `-CheckOnly` checks the last run's rolls again against a design, with no server: after changing the checks, or with a design that claims what didn't happen, to see the checks fail (report `check.md` beside the rolls). Mob tables are rolled by killing the mob. A table the test kit could roll only a few times fails plainly: the test kit stops rolling a slow table, and a table that makes a treasure map searches the world at every roll (in the old instance, five vanilla chests, the dungeon's among them). With `-Instance`, what the instance's mods add to a table (in their data or their code) is part of the `norules` yardstick, so the checks still hold; a loot modifier keyed to a replaced table's own id still adds to it (`docs/systems/unlocks.md`, section 3.2), which the replacement check would count against it.

## The client test
`tools\client-test.ps1` starts the installed Forge client by itself (the same one the launcher starts), as an offline player "DivineTest", in a game folder of its own: `.cache\client\<Name>\`. It never touches the owner's dev client or the launcher's profiles; from `%APPDATA%\.minecraft` it only reads. The testkit mod then drives the game from a script: it makes a new world (the test server's seed), runs the steps, writes a result and closes the game.

```
tools\client-test.ps1 -Name jei -ModsFrom .cache\client-mods\jei `
  -ExtraConfig .cache\progression\test\config\divine_stage.json `
  -Script tests\client\jei-stage.json
```

Exit code 0 means the script finished and every expectation held. The summary lists each command's answer, what JEI showed, the frame times after each mark, the failures and the screenshots (PNG files Claude can look at). Our four mods (`divine_stage`, `divine_unlocks`, `divine_worldgen`, `divine_tools`) are built and added automatically.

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
