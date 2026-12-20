# Mods that make structure and biome searches faster: a survey

> **Status:** current · **Updated:** 2026-12-20
> **Scope:** the mods found for this job, by what they do, each judged from its code. Nothing has been installed or run. A mod chosen from here goes through mod intake (`docs/guides/mod-intake.md`) and gets its own evaluation in `docs/mods/`.
> **Asked by:** the owner, 2026-12-20, after approving our own search fix: "there are some mods that might be usefull to improve the search/locate algorthim. mods like BiomeSpy or other canddidates".

## Where a search spends its time
A search finds the nearest structure of a kind. `/locate` searches, and so do explorer and treasure maps, dolphins, eyes of ender and compass mods. It walks the structure's grid ring by ring around the player, up to 100 rings. At each spot of the grid it pays up to three things:
1. **The disk:** has this land been made already? The game opens the spot's region file and creates an empty one if there is none (vanilla bug MC-179688).
   - Measured on vanilla (2026-12-20): one search through all 100 rings, for a structure that isn't there, took 111 s and left 42,825 empty region files. The same search again, with the files already there, took 55 s.
   - Even twelve ordinary searches left 154 empty files.
2. **The prediction:** could the structure start here? The game works out its starting point and the biome there. For a village or any other jigsaw structure, that means laying out the whole structure. In the old instance, biomes come through Blueprint and TerraBlender, and a cartographer's map once searched for over 15 minutes (`docs/backlog.md`, P2).
3. **The main thread:** all of it runs on the server's main thread. While a search runs, the server stops, and in single player so does the game.

**Our search fix** (2026-12-20, `docs/systems/worldgen.md`, section 15) removed the prediction at the spots our rates give up. A mod can help in three other ways:
- make the prediction cheaper;
- skip spots that can't hold the structure;
- move the search off the main thread.

## What was searched, and where (S-01)
- **The web, by what such mods do:** faster `/locate`; structure search performance; explorer map and cartographer trade lag; finding biomes faster; dolphin and eye of ender freezes; MC-249136; caching structure searches; TerraBlender making `/locate` slow; empty region files. Also the name the owner gave, BiomeSpy.
- **Modrinth's own search**, Forge 1.20.1, in ten wordings: locate, structure search, explorer map, biome search, locate lag, async, find structure, treasure map lag, cartographer, structure finder. Then its API for each project: versions, licence, source.
- **The code of every candidate with a public repository**, cloned read-only into `.cache\src\repos\`: BiomeSpy, Async Locator, Random Optimization, Locator, Structure Layout Optimizer and ModernFix. Also their issue trackers.
- **Not searched:**
  - CurseForge's own search and its comments: only what web search showed of its pages. There is no API key, and the browser wasn't used this time.
  - Reddit and Discord, which are closed to Claude. If the owner wants to look: r/feedthebeast threads on locate lag, explorer maps freezing the server, and BiomeSpy; the BiomeSpy and Structure Layout Optimizer Discords.

## The candidates
| Mod | For Forge 1.20.1 | What it does | With our mods (read in the code) | Verdict |
|---|---|---|---|---|
| **ModernFix** (already in the old instance) | yes | Its `faster_structure_location` (on by default) asks the structure's grid, before the prediction, whether the chunk is a spot at all (vanilla bug MC-249136, fixed by Mojang in 1.20.5) | Our grid answer (D-047) says "no" where every structure of a set gave the spot up. So with ModernFix, most of our search fix was already in force, for sets of one structure | keep, with the pack's performance mods (P2) |
| **Random Optimization** | yes | The same fix as ModernFix's, plus unrelated tweaks | It also cancels named hooks of five other mods on purpose | no: redundant beside ModernFix |
| **Structure Layout Optimizer** (TelepathicGrunt; 1.0.12, 2026-11-14; 9.6M downloads; needs Resourceful Config, already in the old instance) | yes | Lays out jigsaw structures faster (details below). This makes their searches cheaper, and new land too | Our hook on a structure's piece pools (D-029) applies with it, its one option on or off (that option takes the pieces from the same pool method; corrected at intake, 2026-12-20). The option changes layouts, by its own account: keep it off | **the strongest candidate: intake** |
| **Async Locator** (thebrightspark; 1.3.0, 2023-06-22; 7M downloads; MIT) | yes | Runs the game's own search on threads of its own: `/locate`, cartographers' maps, maps in chests, dolphins, eyes of ender. The server keeps running; a map shows as being located until the search ends. A search takes as long as before | Our search hooks read only finished tables (C-04), so they are safe on its threads, and our lock filter applies at the search's start as before. The game's own structure tables are not safe there (intake, `docs/mods/async-locator.md`) | **second: intake**, its open bugs tested |
| **BiomeSpy** (MoePus; 1.3.3, 2026-01-19; LGPL-3.0; 1.55M downloads) | yes (no public code for 1.20.1) | A faster biome check inside the prediction, and its own search loop (details below) | Copies and Blueprint, below | **not now** |
| **Structure Essentials** (someaddon; CurseForge only) | yes | Search time limits, a "fast lookup" switch, search distances; also changes to generation and loading it doesn't describe | No public code. Its page and Async Locator's say only one of the two works at a time | no: closed source and too broad. A time limit makes a search give up where a structure exists |
| **Locate Fixer** | listed | `/locate` and `/tp` only: searches farther, on other threads, with a cache | All Rights Reserved, aimed at NeoForge 1.21.1. Maps, dolphins and eyes of ender are untouched | no |
| **Locator** (Apothicon) | yes | `/locate biome` searches much farther, a little each tick | An `@Overwrite` of the command; not faster | no |
| LocateMore, Maps of the Unknown (BetterMaps), MC-249136 Fix, Async Locator Refined | no (Fabric, NeoForge or 1.21+) | | | not for us. One idea worth keeping, below |
| Explorer's Compass Enhance | yes | A fork of Explorer's Compass that spreads its own searches over ticks | | for the compass choice (`docs/roadmap.md`, prompt 14) |

**Structure Layout Optimizer, what it changes in jigsaw layouts:**
- The overlap checks use a box octree, so a new piece is compared only with the pieces near it, not with every piece.
- A piece already tried at a spot is skipped.
- Jigsaw blocks are matched faster.
- Giant templates are read only for the chunk being made.

Villages, outposts, ancient cities, bastions and trail ruins are jigsaw structures, and so are many modded ones (YUNG's, Dungeons Arise, Towns and Towers). For intake:
- Its many `@Redirect`s into the jigsaw code: the overlap scan shows whether another mod in the pack owns the same calls.
- Its issues are answered and fixed quickly.

**Async Locator's open issues:**
- a loot command producing a broken map (#10);
- breaking a shipwreck chest that holds a treasure map (#8);
- the loot function that names a map (#12).

It has had no update since 2023; a maintained fork exists only for 1.21+, Fabric and NeoForge. The modpack channel's note (MP-28): it took the search off the main thread, but the map's picture was still drawn there.

**BiomeSpy, in detail.**
- **What it does,** read from its public code, which is for 1.21.1; the 1.20.1 code isn't public, and reading it means decompiling the jar:
  - In the prediction, it replaces the biome check with a faster one. It reads the climate at the spot only as far as needed and compares it with the climate ranges of the structure's biomes. It assumes that five of the six climate noises don't change with height.
  - For grid-placed structures it runs its own search loop: a hook cancels the game's method at its start, which counts as an overwrite under C-17. Its loop also skips spots the grid's frequency drops. For three structures (buried treasure, igloo, ruined portals) it answers from the prediction alone, without making the chunk.
  - It speeds up the biome search behind `/locate biome` and Nature's Compass.
- **Copies** (by reading, not tested):
  - A copy keeps vanilla's biomes, and a vanilla structure there takes its biomes from vanilla's own tag (`CopyTags`): mods rewrite those tags (Biome Makeover empties the mansion's, Towns and Towers rewrites the villages').
  - BiomeSpy builds its climate ranges from the pack's tag, and a range with no biome is "impossible". So in a copy it would rule out every spot for exactly those structures: `/locate`, maps and compasses would never find them there.
- **Blueprint:** its open issue #8 reports no speed-up at all with Blueprint installed. That fits its code: it acts only on the game's own kind of biome map (`MultiNoiseBiomeSource`), and Blueprint replaces the overworld's with its own (`ModdedBiomeSource`, checked in the old instance's Blueprint 7.1.3).
- **History:** its issues #3 and #5, fixed in 1.3.3, broke structure searches outside the overworld.
- **Why not now:**
  - its biggest gain, the prediction, is what our fix already skips at the spots our rates give up;
  - its risks fall on copies;
  - with Blueprint it does nothing.
- **When to look again:** if the pack's biome mods leave Blueprint out. Then test it in a copy, with a small hook in `compat/biomespy` if it breaks copies as read.

**Worth remembering:** Maps of the Unknown (Fabric) waits to run an explorer map's search until a player first holds the map, not when the loot is rolled or the trade is offered. Together with MP-28's "maps start blank", that is a possible `divine_patches` fix for map freezes, proposed before it is built (E-14).

## What our own code could still do (proposed, not built)
After our fix, a search for a structure at rate 0 still walks all 100 rings, and the disk check at each spot is the remaining cost: 111 s for the mansion and 181 s for the plains village on vanilla (before the fix: about 320 s each, 2026-12-18).

**The proposal since the owner's question** ("why is it searching for things that dotn exist?", 2026-12-20; `docs/backlog.md`):
- **How the game decides:** it already answers "not found" at once for a structure none of whose biomes the dimension can have. It decides that once, when the world loads, from biomes alone.
- **The proposal,** after the owner's concerns that day (no distance limit, fast, following the stages; `docs/backlog.md`, "Searches the progression can rely on"):
  1. Never search in vain: what can't exist in the dimension right now (locked; at rate 0 with none ever placed there; switched off by a mod there) answers "not found" at once, asked afresh at every search.
  2. Far steps made cheap: no disk read where the land was never generated (option c).
  3. Then a longer reach for the searches the progression uses.

The three earlier options, kept for the record:
- **(a) A structure at rate 0 is left out of searches,** as a locked one is. "Not found" at once. A structure placed before a stage set it to 0 is then not found either, though it stands in the world.
- **(b) At a spot a structure gives up, the disk is read only where the land has a region file.** No empty files there, and structures placed earlier are still found. It needs a new hook before the game's disk read, and the region folder found through the game's internals.
- **(c) The same for every search, as a fix of the vanilla bug** (MC-179688: a search makes an empty region file at every spot it checks). It belongs in `divine_patches` with a switch, since we'd want it without our progression too. It would cover (b) and speed up every far search, maps included.

## Recommendation
**Intake done, 2026-12-20:** `docs/mods/structure-layout-optimizer.md` (recommend: the same structures, piece for piece, tested), `docs/mods/resourceful-config.md` (its library), `docs/mods/async-locator.md` (maybe: it works, but needs fixes first; its search also touches the game's own structure tables from a second thread, which the survey below had not looked at).

1. **Structure Layout Optimizer to mod intake:** general worldgen speed, searches for jigsaw structures included.
2. **Async Locator to mod intake**, after our own fixes are measured: it takes the freeze away without making the search shorter, and its open bugs are about maps.
3. **BiomeSpy not now,** for the reasons above.
4. **For what can't exist, the proposal above** (exact, at once); (c) only if the empty region files themselves become a problem.
5. **ModernFix,** which the owner will probably use, is checked against our mods on its own: `docs/mods/modernfix.md`.
