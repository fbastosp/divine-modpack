> **ARCHIVED 2026-12-20. Not current.** The owner: "yes i do agree to skip spare structures" (D-078). Structures are made rarer, where a design wants it, by our own rates (`docs/systems/worldgen.md`, section 15; how a design writes them, and what to watch for with `"*:*"`: `docs/progression/README.md`). Kept for the measurements and for why. Tests on an instance leave it out (T-20).

# Sparse Structures

> **Intake, 2026-12-18.** The owner: "about the sparse structures i want you verdict on it. analyse the mod well. check if tis worth adding it". His open question (`docs/backlog.md`, P1): Sparse Structures "to make sure all the strucures are overall rarer", or `divine_worldgen` for this. Replaces the reference study of 2026-12-06 (read for step 6), whose findings are kept here; one of them was wrong (YUNG's strongholds, below).
> **Read:** the public repo (`MaxenceDC/sparsestructures`, MIT), branch `1.20.1` at its last commit (`a57c7b0`, 2025-04-25), in full (15 classes), cloned in `.cache\src\repos\sparsestructures`; its classes are the released jar's. All 71 issues on GitHub (the ones that bear on us in full), the 140 comments on CurseForge, the mod page's notes, and other mods doing the same job, searched by what they do (S-01). Nothing copied.
> **Tested** (vanilla with our four shipping mods, Forge 47.4.28, seed `divine`, new worlds): the boot under Mixin's injection count; the overlap scan; the structure starts of the same 66,049 chunks with neither, with it as it ships, with our one-rule equivalent and with both; twelve ordinary searches, timed, with neither, it and ours; searches for structures switched off, its way and ours; a flight recording of our run. Throwaway scripts; the results are below.
> **Decided 2026-12-20 (D-078):** not added.

## Verdict
**Reject: don't add it. Make structures rarer with our own rates (`divine_worldgen`, D-045), after one small fix of ours.**
- **The same effect, with one line:** `"*:*": 0.25` at the top of the design left 23% of the structures in the same land; Sparse Structures as it ships left 24%.
- **Ours does what it can't:** a share by stage (rare early, back later), by dimension, and for one structure of a shared set; spots that never move, so a played world can change its rates and searches keep finding what old land holds; and nothing changes until a design says so.
- **Where it does better today, and why:** searches. At the same rarity, twelve ordinary searches took 6.4 s with it (as with neither) and 14.4 s with our rates, because our hook still runs the game's own check at every spot a structure gives up. That is a flaw of ours, found by this comparison, with a fix of a few lines (`docs/backlog.md`, `divine_worldgen`): proposed, built on the owner's yes. A structure switched off freezes searches for minutes in both (its factor 0, as its page warns; our rate 0, through the same flaw), and the fix ends that for ours too.
- **Its one real extra:** a structure commoner than its mod places it (a factor below 1). Nobody has asked for it, and our own route is planned (a finer grid fixed when the world is made, thinned until the stage: `docs/backlog.md`, P5). Its other extras are small: a salt of its own for every set (two pairs of the old instance's 244 sets share a grid; two data files fix those without moving every structure), and the distance `/locate` prints past about 46,000 blocks (cosmetic).
- **Good on every other count:** safe (Modgrade passed, this very file), small, no clash with our hooks, boots with our mods, cheap where land is made.

## Facts
| | |
|---|---|
| File | `sparsestructures-forge-1.20.1-3.0.jar`, 2025-04-22: the only file for Forge 1.20.1 (sha1 `3a14160106a66c54ce47c5e26d8a20c70b44d4c1`) |
| Licence | MIT |
| Who made it | the author's own release (MaxenceDC); official on Forge since 3.0, before that an unofficial port ("Sparse Structures Reforged", deprecated since) |
| Upkeep | kept up for new versions of Minecraft (26.3, 2026-10-03; Forge dropped from 26.1), but its 1.20.1 branch hasn't changed since 2025-04-25; the author answers issues and comments |
| Downloads | 8.9 million on Modrinth (770,000 of this file), 21.9 million on CurseForge |
| Side | server only: a client needs nothing |
| Needs | nothing; it carries no libraries |
| Safety (step 0) | Modgrade: passed (last check 2026-10-16; none of its 46 files with malware). This file's fingerprint is the one Modgrade lists as passed. The site is searched by the mod's page (`modgrade.com/minecraft/mods/<slug>`, its files under `/files`), not by upload |

## What it does
When the game starts, before it reads any mod's structure data, it rewrites each structure set's spacing and separation (the grid the set's structures are placed on), times its "spread factor". As it ships: every set ×2 (the mansion ×2 again, as an example) and a new salt for every set, made from its name. Twice the spacing in both directions leaves a quarter of the spots, not half: in the same land, 113 structures instead of 470. A factor below 1 makes a set denser; 0 switches it off. A rule names a set, or a structure (which changes its whole set). Also: it lifts the game's limit of 4,096 chunks on spacing; it fixes the distance `/locate` prints past about 46,000 blocks (MC-177381: vanilla squares the distances in whole numbers, which overflow); and `/dumpstructuresets` lists the sets for its settings.

**Not reached:** vanilla's strongholds (placed on rings: skipped on purpose); Twilight Forest's landmarks (no spacing in their data); mods that place their structures by a library's settings at run time (CristelLib's, by players' reports and #71; Moog's library has a multiplier of its own); buildings mods place as features (MCreator mods: Stalwart Dungeons, Unearthed Journey).
**Reached, though not always wanted:** every other placement with a `spacing` field, whatever it means to its mod: YUNG's strongholds (spacing 85, separation 50, on rings of their own; the study of 2026-12-06 said they had no spacing, and they do), YUNG's temples, Cataclysm's, and Structure Gel's grid (Blue Skies, Dungeons Plus: a spacing and an offset; a factor below 1 could put the spacing under the offset, untested). And "structures" that aren't buildings: Alex's Caves carves its cave biomes with six structures, which a factor breaks into pieces (#47, #63; the mod page's advice: keep them at 1); a Cobblemon player reported its Apricorn trees thinned out (not checked).

## What it costs
Against the budget of D-073 and D-077:
- **Memory and loading:** nothing measurable. No blocks, items or models; at start it edits a few numbers of each set once. The server reached "Done" in 23 s with it, 20 to 25 s in the runs without it.
- **Server time, while land is made:** fewer structures to build. Deciding the structure starts of 66,049 chunks took 21.0 s with it and 47.2 s with neither (0.32 against 0.72 ms a chunk), a step of making a chunk, on the threads that make land. Ours at the same rarity took 35.2 s as the test measured it, but 73% of that was the test's own check at the spots given up (a flight recording of the same survey: 648 of 893 samples of that step), so about 10 s without it, an estimate from samples. Why ours would come out below it isn't explained: read both as cheaper than no rule, neither as cheaper than the other.
- **Server time, in searches:** none of its own; its coarser grids are searched as fast as vanilla's (below).
- **Frame time:** none (server only).

## Quality
- **Boot:** passes with our four mods under the injection count (D-053): its hooks apply on Forge 47.4.28, with no error or warning of its own (31 warnings with it, 31 without).
- **Overlap scan** (`tools\hook-scan.ps1`): its five hooks touch none of the 84 game methods ours hook.
- **Open issues that bear on us** (19 open of 71): a search for a structure switched off (`/locate`, and any search: maps, dolphins, compasses) freezes the server on 1.20 (#60, and the mod page's known issues; fixed for 1.21 only): measured below. Structures of different sets still overlap and cluster near spawn, since it only spaces structures of the same set (#50, #58, #61; the author: a salt makes overlaps rarer, not impossible). No rule by dimension or by mod (#16, #26, #59, open since 2023 and 2024: a player is told to set every Nether and End structure to 1 by hand). A mistake in the settings' JSON stops the game at start, with a clear message; a wrong id is ignored without a word (a player's settings on CurseForge write `alexscaves : acid_pit`, which matches nothing). Not ours: a start-up hang on 26.1 (#69: loading in parallel; 1.20.1 loads on one thread), a crash on Fabric 1.21.1 where the limit lift didn't apply (#68: Supplementaries' galleons doubled past 4,096), Distant Horizons lag (#62, unconfirmed).
- **What players say** (CurseForge's 140 comments, GitHub's issues): thanks from builders of large packs, for whom it's the one mod of its kind; many find the default far too strong (at 1 the world feels full, at 2 they find nothing; a Forge 1.20.1 server with Moog's and Ancient Structures got 10,000 to 20,000 blocks between structures); terrain mods (Tectonic) work with it. The author advises against adding or removing it in a played world, and says a change reaches new land, with `/locate` then unreliable.

**The code checklist** (`docs/guides/mod-intake.md`):
1. **Upkeep and source:** public, MIT, the author's own release, issues answered; no tests; 1.20.1 frozen since 2025-04 (the #60 fix went to newer versions only); not MCreator.
2. **Client and server:** no client code. One static list of set names, filled while loading (on one thread in 1.20.1) and read only by its command; in single player it keeps names from earlier worlds (only that command shows them).
3. **Hooks:** three kinds, five hooks. An `@Inject` into the game's registry loading (`RegistryDataLoader.loadRegistryContents`) that captures ten local variables and fails hard if they differ (another mod changing that method's locals would stop the start: fragile, but the boot shows it at once). A `@ModifyConstant` on the spacing codec's limit (it owns those constants: Structurify does the same, #40; Structurify won't be used, D-048). An `@Overwrite` of `LocateCommand.dist` (a whole vanilla method, but only the sum behind the distance `/locate` prints). None touches ours.
4. **Performance:** no work per tick or per chunk; one pass at start. Very low factors (0.01) make generation much slower, its page warns; we wouldn't use those.
5. **Threads and world generation:** it doesn't touch the world; its static list isn't thread-safe (#69 on 26.1; harmless on 1.20.1).
6. **Compatibility:** no code for other mods, no dependencies; blind to what a mod's spacing means (above).
7. **What it changes in vanilla** (D-032): every vanilla structure set's spacing (as it ships, a quarter of the villages, temples, ruined portals, shipwrecks, mineshafts, buried treasure and the rest, all but strongholds); with its salt (on as it ships) every vanilla structure leaves the place the seed gives it; the codec's limit; the distance `/locate` prints; a command for operators.
8. **Data and settings:** one file, read once at start (a change needs a restart); pack-wide, not per world, so a change in a played world moves every spot in new land.

## Against our structure rates (D-045)
| | Sparse Structures | our rates (`divine_worldgen`) |
|---|---|---|
| How | stretches each set's grid (spacing): every spot moves | takes a share of the grid's spots, chosen evenly; the spots never move |
| What a rule names | a whole set (a structure's rule changes its set; a player made separate packs only to split Dungeons Arise's two big sets) | a structure, a set, a mod, a pattern or a tag |
| Dimensions | all the same | each its own (overworld copies included) |
| Stages | fixed for the whole game | by stage (rare early, back later); a raised share only adds spots |
| Commoner than the mod | yes (below 1) | not yet (above 1 stays at 1); a route planned (P5) |
| Kinds of placement | those with a `spacing` field | every kind (the game's own structure start); buildings placed as features under `features:` |
| Searches at the same rarity | as fast as with neither | about twice as slow today; the fix proposed would match it |
| Switched off | factor 0: a search holds the server for minutes (#60) | rate 0: the same today; at once with the fix |
| Changed in a played world | every spot in new land moves: structures cut at the edge of old land, searches unreliable | old land keeps what it has; new land follows the new share, on the same spots |
| As it ships | ×2 everywhere (a quarter), new salts | nothing changes until a design says so |

### Measured
Vanilla and our four mods, seed `divine`, new worlds.

**Structure starts** in a square of 257 × 257 chunks (centre chunk 0, −375):

| | neither | Sparse Structures as it ships | ours: `"*:*": 0.25` | both |
|---|---|---|---|---|
| structures | 470 | 113 (24%) | 110 (23%) | 24 (5%) |
| mineshafts | 263 | 59 | 62 | 13 |
| cold ocean ruins | 67 | 12 | 16 | 3 |
| shipwrecks | 46 | 17 | 11 | 5 |
| ruined portals | 28 | 6 | 5 | 0 |
| villages (plains, taiga) | 13 | 3 | 3 | 1 |
| deciding the starts | 47.2 s | 21.0 s | 35.2 s with our test's own check (73% of it, by a flight recording); about 10 s without | 19.7 s, with that check |

The two multiply (24% × 23% is about 5%): with both, a design's shares apply to the stretched grid. Our rates' own decisions took 3.8 ms in all (2,776 spots asked, 2,187 given up).

**Twelve ordinary searches** from the spawn (`/locate` for a plains village, a pillager outpost, a desert and a jungle temple, a swamp hut, an igloo, a monument, a mansion, a shipwreck, trail ruins, an ancient city, a ruined portal), each timed: while a search runs the server does nothing else, and in single player the game stops.

| | neither | Sparse Structures as it ships | ours: `"*:*": 0.25` |
|---|---|---|---|
| all twelve | 6.4 s | 6.4 s | 14.4 s |
| the slowest | jungle temple 2.1 s | jungle temple 2.3 s | mansion 3.1 s, swamp hut 3.0 s, monument 2.6 s |
| plains village found at | 954 blocks | 3,322 | 954 |
| mansion found at | 6,053 blocks | 10,721 | 10,513 |

Rarer structures are farther, so a search looks farther; with Sparse Structures each step of the search covers a stretched grid cell, with ours a cell of the pack's own grid, four times as many, and at each the game predicts whether the structure could start there before our share answers "not here" (`docs/systems/worldgen.md`, section 15, limits).

**Structures switched off** (the mansion and the villages: its factor 0, our rate 0), searched from the spawn:

| | Sparse Structures, factor 0 | ours, rate 0 |
|---|---|---|
| villages | 328 s, then "could not find" | 326 s, then "could not find" |
| the mansion, and our `find` after it | 640 s together | 635 s together |

With neither, the same searches took 0.8 s and 1.2 s (both found). Both run through all 100 rings of the grid around the player, predicting at every spot. The test server's watchdog is off; a dedicated server with the game's default settings stops itself after 60 s of one tick, and in single player the game stays frozen that long.

## What to do instead of each extra
1. **Everything rarer, as the old pack had it** (its leftover settings: ×2): at the top of the design, `structures: { "*:*": 0.25 }` (a quarter, as its ×2), then the exceptions after it (`"alexscaves:*": 1` if Alex's Caves comes, `minecraft:stronghold: 1` if strongholds should keep their rings), and any stage can bring structures back. The generator takes it (checked); the mod reads `*:*` as a pattern matching every id; the surveys above measured it. Searches stay slower than they need to be until the fix (`docs/backlog.md`, `divine_worldgen`).
2. **A structure commoner than its mod places it:** not asked for. Our route: a finer grid fixed when the world is made, thinned until the stage (`docs/backlog.md`, P5). Or Sparse Structures limited to the sets named (factor 1 for the rest, salts off), or a data file replacing that set (least code, but it hides the mod's later changes to the set). Decided when it comes.
3. **Sets on the same grid** (their structures land on the same spots): two pairs in the old instance, Wetlands' elder golem dungeon on the trail ruins' grid, and Legendary Monsters' ancient stronghold and ruined pyramid on one grid (a throwaway scan of every set's spacing, separation and salt in its 174 jars and vanilla's). If those mods come, a data file each gives one of them a salt of its own (or a fix in `divine_patches`, one switch, built only on the owner's yes: E-14). Overlaps between different grids, the common kind, are another question, with mods of their own (StructureOverlapless, Structure Breather).
4. **The distance `/locate` prints past 46,000 blocks:** cosmetic; not worth a hook.

## Overlaps, conflicts and other mods
- **A second system for one job** (MP-20; the owner's rule, one system per job): our rates already decide how rare structures are; two layers would multiply, and "why is this structure so rare?" would have two answers.
- **Structurify** (won't be used, D-048): both own the same codec constants; they clash (#40).
- **Mods doing the same job** (searched by what they do, S-01): Structure Essentials (spacing and separation for every structure), Structure Declutter (a pack-wide multiplier and a minimum distance between structures), Better Sparse Structures (spacing by structure size; its Forge 1.20.1 version lags behind): the same kind of tool, pack-wide on the grid, so none answers what Sparse Structures doesn't.

## Worldgen, per dimension
It edits the sets before any dimension exists: every dimension, the overworld copies included, gets the same spacing; `divine_worldgen` can't keep its change out of a dimension.

## Fit in the progression, and the principles
Nothing to fit: it adds no content. Against the principles: **rarity** is already ours, by stage (D-045); **vanilla stays vanilla** (D-032): as it ships it thins and moves every vanilla structure; **one system per job** (MP-20).

## If the owner wants it anyway
- Settings: `spreadFactor` 1 and `idBasedSalt` false (structures stay where their mods put them; only the sets named change); never a factor of 0 (our rate 0 instead, once fixed); Alex's Caves' six structures at 1 if they come.
- Our tests on an instance's mods leave it out (T-20); `tools\server.ps1 -KeepStructureTuning` keeps it.
- A row in `docs/modlist.md`; tested with the pack's structure mods.
