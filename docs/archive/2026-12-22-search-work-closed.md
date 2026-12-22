# Worklog: the search work closed (D-083; 2026-12-21 and 22)

> **Archive, not current.** How things are today: `docs/systems/patches.md` (searches and new maps off the main thread: the fixes, their switches, how each was tested and measured, the limits), `docs/systems/worldgen.md`, section 15, "Every finder" (the compasses' lists, what can't exist, the reach), `docs/mods/explorers-compass.md`, `natures-compass.md`, `ferrite-core.md` (the intakes), `docs/modlist.md`, D-083; the tests: `docs/guides/test-tools.md` ("The finders").
> **Before it:** D-080 and D-081 (`2026-12-20-search-fix.md`), the search mods' intake (`2026-12-20-search-mods-intake.md`), Async Locator with our fixes (`2026-12-21-async-locator-fixes.md`). **The plan this work followed:** `2026-12-21-search-plan.md`, beside this file.
> **Rules it taught:** T-44 (a tool that measures is shown a fault made on purpose first), T-45 (a new hook into a game method meets the large set's overlap scan before its first run there), T-46 (a remote-console answer can come in several packets, and a server a tool is driving is left alone); C-19 gained what to do when another mod replaces a game method a must-apply hook goes into.

## What the owner asked for
"Finish and close the search work (D-080 to D-083)": the plan's section 6 in order, starting with the measurements on the old instance with and without Structure Layout Optimizer and the intakes of FerriteCore, Explorer's Compass and Nature's Compass; the code principles on every change; every test with the fixes off as its negative control, its moments made and its own setup checked, on vanilla first and then on the old instance; failed runs restarted without asking; anything sizeable the plan doesn't cover asked first; the docs kept current; the playtest steps at the end.

## The checklist (`docs/workflow.md`, part 2)
1. **Who owns it.** Moving a search off the main thread, the land a search asks for and a map's picture are fixes we'd want without our progression: `divine_patches`, each with a switch (the game's own in `fixes/minecraft`, each compass's in its folder, the thread itself general). What a compass lists, what can't exist and the reach follow the stages and the design: `divine_worldgen`, in each compass's folder, with `Reach` general. Every piece has its row in `docs/systems/README.md`, section 6, the Lithium ports' among them.
2. **Found by a test.** Three things came up that the plan didn't cover:
   - Radium replaces the game method one fix hooks: needed for the fix to hold on the old instance at all, small, so built (below) and reported;
   - both compasses keep one search for the whole server, and a compass whose search is gone says "Searching" for good: reported with options, not built (E-14);
   - JER drops three professions' trade pages: reported, not built.
3. **Least code first.** Async Locator's two settings and the compasses' own limits are config; the reach is a part of the design file; the rest needs code (a search loop can't be moved to another thread, nor a list cut by stage, from a settings file).
4. **General before specific.** The search thread names no mod; the land fix and the picture fix serve any search off the main thread and any map, whoever makes it; the reach is by structure and biome, whoever searches. Only what each compass's own code needs is in its folder.
5. **Before the pick, decided early.** A compass's list is cut where the compass gathers it, before the player sees it; a search for what can't exist is given nothing to walk, before it starts.
6. **The player notices nothing, and vanilla stays vanilla.** No lock is shown: what can't exist isn't listed, and a search for it says "not found" as for anything not found. What changes in vanilla: a map made without Async Locator shows its picture a moment after the map (the picture itself is the game's own, colour for colour); nothing else.
7. **Cost.** Measured before and after, as times, with where each is paid: "Where it ended", below.
8. **Another mod's code.** The compasses' hooks are optional, counted (`expect = 1`) and tied to 1.4.0 and 1.12.0; Async Locator's hand-over is called again by reflection, with a fallback that is logged. The classes that load only when a compass is used are proved by the finders test itself (Mixin's export under the count).
9. **Tests.** Read first (both compasses' sources, the game's search, Radium's and Mixin's own code where they mattered), then `tools\finders-measure.ps1` (numbers only, with its control) and `tools\finders-test.ps1` (world A, world B with the switches off, and the build before as the control of `divine_worldgen`'s part), on vanilla, on vanilla with Radium, then on the old instance; the earlier search tests again; one server at a time.
10. **Docs.** Listed at the end.
11. **The code.** The principles each change touches are in its commit message.

## What was built
- **`divine_patches` 1.3.0** (four fixes, a switch each; `docs/systems/patches.md`):
  - `minecraft_search_land_without_waiting`: at a likely spot a search off the main thread asks for that chunk's structure starts, and the game made the main thread wait until the chunk existed. The main thread now only schedules the chunk; the search waits on its own thread.
  - `minecraft_map_picture_off_thread`: a new map's picture (16,384 biome lookups on the main thread) is worked out by the game's worker threads; the game's own drawing method then runs with those answers. Async Locator's finished map waits for its picture; at a stop, waiting maps are drawn before the world is saved.
  - `explorerscompass_search_off_thread`, `naturescompass_search_off_thread`: each compass's own search on a thread of ours (`search/SearchThread`, which names no mod), what it writes into the compass sent back to the main thread.
  - A search off the main thread now stops with the server at any spot it checks, whoever walks the spots.
- **`divine_worldgen` 1.2.0** (`docs/systems/worldgen.md`, section 15):
  - `Reach`: the design's `reach:` values, for the game's own search off the main thread (the rings that cover a distance) and for the compasses, with the safety stop.
  - `compat/explorerscompass`, `compat/naturescompass`: the lists, what can't exist, the reach in place of each compass's own limits.
- **The generator** (`tools\Progression.java`): the design file's `reach:` part, checked and written into `divine_worldgen.json` and the map.
- **Tools:** `tools\finders-measure.ps1`, `tools\finders-test.ps1`; `tools\server.ps1 -Datapacks`; `tools\client-test.ps1` puts a per-world settings file where a new world takes it; `tools\hooked-boot.ps1` lists the classes that load only in play with the test that proves them; every tool's remote-console reader takes an answer's every packet (T-46). The test kit: `testkit ticks`, `compass`, `map`, `holdworkers`, `threads`.
- **Unit tests:** the reach's values, rule order and ring arithmetic (`ReachTest`); a map's middle against the game's own arithmetic (`MapPicturesTest`).
- **The pack:** its first five mods (Async Locator with its settings, Structure Layout Optimizer, Resourceful Config, ModernFix, FerriteCore). Both compasses stay candidates until the owner approves them.

## One departure from the plan
The plan had the compasses search through the game's own search. Read in their 2026 versions: Explorer's Compass 1.4.0 has "search for next" (the next one of a kind, leaving out those found), which the game's search can't do, and it finds structures the game's search can't walk (Twilight Forest's landmarks, placed by a kind of their own). So each compass keeps its own search, moved whole to a thread of ours, and what the plan wanted from the game's search is brought to it: the game's own check at each spot (so every earlier fix reaches it), what can't exist, the reach, the stop with the server. The compass walks the same spots in the same order as the game's search, so both point at the same place.

## What was tried, in order
| Attempt | Result | Kept? |
|---|---|---|
| The compasses searching through the game's own search (the plan's step 3) | dropped at reading: Explorer's Compass 1.4.0's "search for next" and the structures the game's search can't walk would be lost | no: each compass's own search runs on a thread of ours |
| A check of our own, "is this a spot of the structure's grid", before each spot a compass looks at | not built: ModernFix's same check sits inside the game's own check, after the disk read, and the compass calls that check, so it already benefits; one before the disk read would hide structures placed before a stage changed their rate | no |
| The tick watch counting ticks from start to start only, "long" from 50 ms | its control failed: a `/locate` of 0.4 s on the main thread read as "longest tick 0 ms" (the watch was stopped before the next tick began), and a server at rest read as 279 long ticks (timer jitter of a millisecond or two) | fixed: a tick cut by the watch's ends counts, and a tick is long from 55 ms (T-44) |
| The safety stop as "the worker has no more work once the time is up" | read before any run: a compass's worker only ends itself inside its step, so a clock turning between its own last look and the loop's would leave the compass on "searching" | changed: the worker's own "found nothing" is called at that one point |
| The reach followed by a compass wherever it searches | changed before testing: on the main thread (the compass's fix switched off) it keeps its own limit, as every finder there | yes, as changed (tested: world B) |
| Nothing in place of the biome while the game's drawing method is replayed from a picture | replaced by a real biome: another mod's code between the two calls would otherwise find nothing | yes, as changed |
| At a stop, every waiting picture drawn the game's own way at once | changed: each is worked out by the worker threads while the main thread waits, 15 s for them all, then the game's own way | yes, as changed (tested both ways) |
| The land fix hooked in the game's `getChunk` alone | vanilla: works. With Radium: the start stops ("cannot inject into ... merged by ... with priority 1000") | changed: the hook names both places the call can be, from a mixin of priority 1500 (tested with Radium alone, then on the old instance; T-45) |
| `tools\hooked-boot.ps1` to prove the compasses' hooks | six of their classes "never loaded": they load only when a compass or a map is used | the finders test proves them itself (the classes Mixin exports under the count); the tool lists them with the test that does |
| A finders test check asking for the log line "searches stopped with the server" | failed on a run where the search had ended a moment before the server began to stop (no line is written then) | changed: the searches begun are counted against those ended |
| The old instance's runs with the server given 6 GB | stopped twice by the session's low-memory guard while they ran unwatched (this PC has 16 GB) | given 5 GB: every run went through |
| The finders test on the old instance, as it passed on vanilla | stopped at its own setup: `datapack list` there (244 datapacks) answers in three packets, the test's reader took one per command and read every later answer one command late | the reader takes every packet of an answer, in every tool; checked against a stand-in written from the game's own console code (where the reader as it was fails the same way) and against a real server (T-46) |
| A question sent by hand to the server of a measurement in progress, to look at that | the game keeps one answer buffer for every console connection: the answer landed in the tool's own, and that run stopped | the run started again by itself; the rule is T-46 |
| For the playtest, a structure "next to never placed" (trail ruins at 0.0000001) as the search that lasts minutes | found 44,307 blocks away in 0.7 s: a rate above 0 never keeps fewer than one cell of the grid in 4,096 (by design, `docs/progression/README.md`) | the playtest uses the desert pyramid and the mansion at that smallest rate: 37 s and 44 s of searching on the seed `divine`, found 241,698 and 620,536 blocks away |

## Where it ended
**On vanilla** (`analysis/worldgen/finders-vanilla-before.md`, `finders-vanilla-after.md`; the same searches with the build before this work and with this one, the same answers at the same places):

| finder | longest tick before | after |
|---|---|---|
| a chest's map to a village 1,862 blocks away | 1,286 ms (1,246 ms waiting for land, 320 ms in the picture) | 57 ms |
| a chest's map to a pyramid 14,538 blocks away | 327 ms (299 ms in the picture) | 52 ms |
| a cartographer's map trade | 136 ms (133 ms in the picture) | 52 ms |
| Explorer's Compass to a village 1,974 blocks away | 1,681 ms (1,636 ms making land) | 52 ms |
| Nature's Compass, a Nether biome searched in the overworld | 2.4 s of searching, 2.1 s of it the main thread's, in slices | answered at once |

**On the old instance** (155 server jars with Structure Layout Optimizer, the server given 5 GB; `analysis/worldgen/finders-old-before-slo.md`, `finders-old-after-slo.md`; the whole table: `docs/systems/patches.md`):

| finder | the search took, before | after | longest tick before | after |
|---|---|---|---|---|
| a chest's map to a village 616 blocks away | 43.4 s | 43.7 s | 42,908 ms | 65 ms |
| a chest's map to an ancient city 439 blocks away | 3.3 s | 3.7 s | 3,894 ms | 52 ms |
| a chest's map to a desert temple 21,113 blocks away | 52.5 s | 50.6 s | 1,754 ms | 272 ms (the game's own periodic save) |
| Explorer's Compass to a village 2,000 blocks away | 31.7 s | 30.7 s | 26,079 ms | 56 ms |
| Explorer's Compass, a temple not within its 20,000 blocks | 37.4 s | 32.2 s | 182 ms, 416 ticks late (10.8 s in all) | 53 ms, none late |
| Nature's Compass, a Nether biome searched in the overworld | 28.9 s (22.8 s of it the main thread's, in slices) | at once | 270 ms | 52 ms |

The compasses' lists there: 424 structures and 436 biomes before, 295 and 228 in the overworld after.

**Structure Layout Optimizer with the old instance's mods** (one run each): fresh land about 2% faster (9,409 chunks of structure starts in 769 s against 787 s; 289 whole chunks in 215 s against 219 s), with the same structures (114 starts of 41 kinds; 7 of 5 kinds). In the land a search asks for at likely spots, no difference we can see: a map to a village 43.4 s with it and 44.5 s without, Explorer's Compass to a village 31.7 s and 27.0 s, a temple not in reach 37.4 s and 40.2 s (`analysis/worldgen/finders-old-before-slo.md`, `finders-old-before-noslo.md`).

**The tests:**
- `tools\finders-test.ps1` on vanilla: all 49 checks pass, none left unjudged (2026-12-21). The build before (`-Jars`): 30 of its 47 checks fail, every one about this work. Vanilla with Radium: all 47 pass.
- `tools\finders-test.ps1` on the old instance: **pending as this is written (2026-12-22, 01:45): the run is in progress; its setup and its control pass.** One more run on vanilla, with the tool's reader as changed, follows it. Their verdicts replace this line (`docs/backlog.md`, "Next session first").
- In single player (`tests\client\finders.json`, the pack's five mods, both compasses, JEI and JER): every expectation holds (the built-in server's longest tick 68 ms while Explorer's Compass searched); with the compass fix off the one expectation fails (986 ms).
- The earlier tests again: `tools\search-test.ps1` 12 checks, `tools\background-search-test.ps1` 25, the paired hooks balanced with YUNG's ten mods, the hooked-mods boot, the overlap scan (one clash, Radium's, handled), the names check (no mod named in our general code).
- The pack (its five mods with our four): "Done" in 16 s, no error line; a new world takes Async Locator's settings from `pack/defaultconfigs`.

## Found on the way
- **Radium replaces the game method the land fix hooks.** The overlap scan flagged it (a mod replacing a method we hook); the first boot with Radium stopped at start-up, as a must-apply hook should. Radium keeps the same call in a method of its own, so the hook names both places, with the priority Mixin asks for; tested on vanilla with Radium (all 47 checks). Written up as a rule in `docs/guides/code-principles.md` (C-19).
- **Both compasses keep one search for the whole server**, and a compass whose search is gone says "Searching" for good: the mods' own, reported to the owner with options, not built.
- **JER** runs no searches for its trade pages, and has no page for three professions: reported.
- **The measuring instrument was wrong twice** in its first runs (a long tick cut off by the watch's own stop; timer jitter counted as slow ticks): its control caught the first (the `/locate` on the main thread didn't show), and both were fixed before any number was used.
- **Nature's Compass's walk** is half as long as its settings suggest (the distance ends it at about 24,500 points, not its 50,000): measured, where the first reading of its code had the other limit first.
- **The first finders test failed one check of its own making** (it wanted a log line that only appears when a search is still running as the server begins to stop; the search had already ended): the check now counts the searches begun against those ended.
- **The game's remote console** cuts an answer over 4096 bytes into packets and keeps one answer buffer for all connections (read in its code after two runs stopped on it): T-46.
- **With the old instance's mods a search is slow by itself.** A spot's check takes about 9 ms (3,482 spots in 32 s), and the land at one village's spot (that chunk's structure starts) takes 43 s to make, with or without Structure Layout Optimizer; the dimension's one world-generation queue makes no other new land meanwhile. None of it stops the game any more; what it costs a player is the wait for the map, and new land arriving late. For the performance phase.
- **In the old instance a villager's level-2 trades are drawn among more than the game's own two**, so the cartographer's map trade shows in some runs and not in others.
- **This session's low-memory guard** stops unwatched background runs when the PC is short of memory: the old instance's server at 6 GB met it twice, at 5 GB never.

## Left open
In `docs/backlog.md`:
- "Waiting on the owner": his playtest (below); both compasses into `pack/`, with their settings that are design; the two faults of the compasses' own (options A, B, C).
- The generator: a note when a design writes a structure rate below the smallest share.
- `divine_patches`: what a search still costs with many mods, for the performance phase (the slow starts profiled; Async Locator's second thread measured then).
- "Other people's mods": the compasses in an overworld copy (not tested in one); JER's missing trade pages.
- The reach of each required structure and biome comes with the design (P5).
- Not done: CurseForge's comments on the three mods taken in were not read (the browser extension wasn't connected); their issue trackers and code were.

## The owner's playtest
The dev client is synced, once the last runs are in, with the pack's five mods, our four, both compasses (extra jars, with their own settings: coordinates shown, 10,000 blocks of their own) and the design `docs/progression/test-design-finders-playtest.yaml`, made for a world on the seed `divine`. Every step below but the treasure map was first asked of the test player on a server with the same mods, design and seed (a one-off check built from the finders test's own helpers: 16 checks, all held; the treasure map from `/loot` is the client test's); the times are that server's, and single player may be slower.
1. Minecraft Launcher, profile **Divine (Dev)**, Play. Singleplayer, Create New World, Game Mode **Creative**, Allow Cheats **ON**; under **More**, Seed: `divine`. Create.
2. Both compasses: `/give @s explorerscompass:explorerscompass` and `/give @s naturescompass:naturescompass`.
3. **Explorer's Compass, near.** Hold it and right-click: the list. No Monument in it (the ocean monument is behind a stage), and nothing of the Nether. Pick Village Plains and start the search: found about 960 blocks away within a second or two, the game never stopping. The corner of the screen shows where it is and how far.
4. **Far, and long.** Search for the Desert Pyramid (made as rare as a rate can make it): the nearest is about 241,700 blocks away, 24 times the compass's own limit, and the search takes most of a minute (37 s on the server). Keep walking, flying and placing blocks while it searches: nothing may stutter.
5. **Nature's Compass.** Its list has no Nether or End biome. Search Forest (near), then Mushroom Fields.
6. **A cartographer, before the stage.** `/summon villager ~ ~ ~ {VillagerData:{profession:"minecraft:cartographer",level:2,type:"minecraft:plains"}}` and open its trades: glass panes for an emerald, and no Ocean Explorer Map (no monument can exist yet, so no map to one is sold).
7. **A stage.** `/divine stage unlock ocean`, then open Explorer's Compass again: Monument is in the list; search it (about 1,030 blocks away). Summon a second cartographer with the same command: it sells the Ocean Explorer Map, which says "Locating..." for a moment before it becomes the map.
8. **A treasure map.** `/loot give @s loot minecraft:chests/shipwreck_map`: the map comes as "Locating..." and turns into the buried treasure map a moment later, with no stop.
9. **The Nether.** `/execute in minecraft:the_nether run tp @s 0 100 0`, then open both compasses: only the Nether's structures and biomes. Back: `/execute in minecraft:overworld run tp @s 0 120 0`.
10. **Quitting during a search.** Search for the Mansion with Explorer's Compass (as rare as the pyramid, and fewer places suit it: the nearest is about 620,500 blocks away, 44 s of searching on the server). While it searches, Esc, Save and Quit to Title: the world must close at once. Open it again: it loads as usual. The compass may still say "Searching" until it is used again: that is the compass's own fault, listed for the owner's decision.

## Documents
`docs/systems/patches.md` (the fixes, tested, measured), `docs/systems/worldgen.md` (section 15, "Every finder"; section 16, the code), `docs/systems/README.md` (settings; the index of code for other mods), `docs/mods/explorers-compass.md`, `natures-compass.md`, `ferrite-core.md`, `async-locator.md`, `structure-layout-optimizer.md`, `just-enough-resources-jer.md`, `docs/modlist.md`, `docs/guides/test-tools.md` ("The finders"), `docs/guides/mod-intake.md`, `docs/guides/code-principles.md` (C-19), `docs/progression/README.md` (`reach:`; the test and playtest designs), `docs/decisions.md` (D-083, as built), `docs/workflow.md` (T-44 to T-46), `docs/backlog.md`, `docs/roadmap.md` (prompt 14), `CLAUDE.md` (the tools), `pack/README.md`.
