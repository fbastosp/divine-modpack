# Worklog: after the owner's playtest of the search work (D-084; 2026-12-22)

> **Archive, not current.** How things are today: `docs/systems/patches.md` (the seven switches of D-084, how each was tested, the limits), `docs/systems/worldgen.md`, section 15 (the compasses in an overworld copy), `docs/mods/explorers-compass.md`, `natures-compass.md`, `async-locator.md`, `docs/modlist.md` (both compasses in the pack), `docs/guides/test-tools.md` (the finders test's new parts, the client test of a find's dimension). The decision: D-084.
> **Before it:** the search work closed (`2026-12-22-search-work-closed.md`), whose playtest this follows.
> **Rules it taught:** T-47 (what the game changes again by itself is counted over time, never read once; a moment is made only once what was just placed has settled) and T-48 (a step added in the middle of a test leaves what later steps rely on as it found it; the test kit's stand-in for a person does what the game does for a person).

## What the owner said
He played the ten steps in the dev client the same morning (started without the launcher: an Xbox sign-in outage kept the launcher from signing in; the game was started directly, offline, with the profile's own settings). "very impressive! everything is working", and:
- "the compasses still point to a nether biome when coming back to the overworld and not redoing a search";
- "the save and quit worked properly. but when i came back to the world the search was still halted instead of resuming. dont know if this is intentional or not";
- "we need to test this nether logic with our copies";
- "i say yes to both compasses in the pack!", and on the options put to him: "the plan looks good i will go with your picks". He asked what the two points left with him meant for a server with friends (one search for the whole server; Async Locator's second thread); both were explained in plain terms, and the first became part of the work.

## The checklist (`docs/workflow.md`, part 2)
1. **Who owns it.** All of it is a fault of another mod that we'd want fixed without our progression: `divine_patches`, each mod's part in its folder, a switch for each fix (seven). What the two compasses' fixes share (each compass's own search, the notes in a compass, the event at a player's joining) names no mod: `search/Compasses`.
2. **Found by a test, or by the owner's play.** The dimension and the search not begun again: his playtest. One search for the whole server: the intake. The chest not told it changed: the old-instance run of the finders test. Each was put to him with options before anything was built (E-14).
3. **Least code first.** None of the four has a setting in the mods; the code is hooks into the compasses' items (a value changed where it is read, a method wrapped) and one call after Async Locator's hand-over.
4. **General before specific.** These are the mods' own faults, so their fixes are theirs; what could be shared is (`search/Compasses`), and the search thread they run on was general already.
5. **Before the pick.** Not a rule about what exists: nothing is refused or hidden.
6. **The player notices nothing; vanilla stays vanilla.** Nothing of the game's own changes. A compass in another dimension behaves as the game's lodestone compass does there, which players know.
7. **Cost.** No work per tick: a map lookup when a search starts or answers, a loop over a joining player's inventory, one call when a chest's map is handed over. A search begun again costs what the search costs, on its own thread (with the old instance's mods a village's search takes 30 to 45 s).
8. **Another mod's code.** Optional hooks, each with its expected count, tied to Explorer's Compass 1.4.0, Nature's Compass 1.12.0 and Async Locator 1.3.0; the client-only ones counted by the client test. Two classes of the compasses had to be named as types: stand-ins for the compiler only (`src/stubs`), never in the jar.
9. **Tests.** Vanilla first, then the old instance; world B with the switches off shows each fault, and the client script has its own control run.
10. **Docs.** The documents named at the top.
11. **The code principles:** named in each commit.

## What was built
- **Both compasses in `pack/`** by their reviewed versions, with their own settings (the design ones wait for the coordinates, prompt 6). A server booted from the pack with our mods reaches "Done".
- **A search of its own for each compass** (`explorerscompass_search_per_compass`, `naturescompass_search_per_compass`): the item object keeps one search for every compass on the server; wherever its code reads that one search for a compass, it is given that compass's own. First idea: the field swapped around each call. Dropped: in single player the client's right-click runs on the same item object from another thread. The read is changed instead, and on the client's thread it gives nothing of the server's.
- **A search begun again** (`..._search_resumes`): when a player joins, each compass they carry that says "Searching" begins that search again through the compass's own code. A "search for next" needed a note of what it was the next of: the compass writes the group over what it found when that search begins.
- **A find kept to its dimension** (`..._found_dimension`): the dimension a search begins in is noted in the compass; on the client, the direction its needle turns to and whether its screen text shows numbers ask that note.
- **The chest told it changed** (`asynclocator_chest_saved`): one call after Async Locator's hand-over.
- **The test kit:** `compass hold` and `held`, a search with the compass the player carries, `player remove` as the game does it, `holdsearches release`, `unsaved X Z` with `watch`, the client driver's step `"compass"`.
- **The finders test:** the parts "own", "resume", "chest" and "copy"; world B with eleven switches off.

## What the tests found on the way
- **The test kit's "a player leaves" skipped a step of the game's** (the player marked as disconnected), so the search of a player who had left ran on in the test. In the game it ends within a second (T-48).
- **The chest check was wrong twice, in opposite directions** (T-47). First it saved the world the moment the stand-in was in the chest: the comparator's own tick then marked the chunk, in both worlds, and the control "showed" a marked chest without the fix. Then it waited for that and read the flag once after the map was in: with the fix on it read "not waiting", because the game had saved the marked chunk within that tick. The test kit now counts, at every tick's start, whether the chunk waits; with the fix it waited at one tick's start, without it at none.
- **The copies block left the test player in the copy,** and two older checks that search from the test's own dimension failed (T-48).
- **A check written too strictly:** after a restart the search begun again had already answered at the compass's own limit (a kept world starts without the design's reach); it is judged by the worker that started and by what the compass then says.

## Results
- **Vanilla:** `tools\finders-test.ps1`, PASS, 76 checks, none unjudged (`analysis/worldgen/finders-test-vanilla.md`). The numbers: `docs/systems/patches.md`.
- **The control of `divine_worldgen`'s part** (the build before D-083, with today's test kit): the copy's lists fail as they must (34 structures in the copy as in the overworld, the Nether's and the test datapack's among them; the structure the copy doesn't allow walked for 29 s).
- **The client:** `tests\client\compass-dimension.json`, every expectation held with Mixin's count on; with the two dimension fixes off, exactly the four expectations in the other dimension failed.
- **Hooks:** the hooked-mods boot passes; the overlap scan finds no other mod's hook in the compasses' classes.
- **The background search test** (Async Locator's hand-over gained a step): PASS, 25 checks.
- **The build before D-083, with today's test kit:** fails 47 of 74, as it must. Its second stop scenario left a stand-in in the saved chest: the fault the chest fix removes, met on vanilla too. (It took 57 minutes: with that build a compass made to say "Searching" never answers, and the test waits its full 20 minutes for each. A control run of that build is slow by nature.)
- **The old instance** (its mods and settings, 4.5 GB, the safety stop at 180 s, its Nether gate opened for the test player): PASS, all 76 checks hold, 2 not judged (the same two as on 2026-12-22 morning: Mixin's count off for that set; the near map's picture empty in both worlds). The copy there lists 28 structures against the overworld's 297 and 53 biomes against 228. 76 minutes.
- **The launcher:** not part of the work; its sign-in failure was Microsoft's (one Xbox sign-in server didn't answer; reports of an outage from 10:43 local time).

## The owner's second playtest
The dev client is synced from the pack (which now brings both compasses) with our four mods and the playtest's design, plus an overworld copy. Each step was first asked of the test player on a server with the same mods, design and seed (`.cache\finders\playtest2-check.ps1`: every expectation held); what the needle does is from the client test.

1. Profile **Divine (Dev)**. **A new world** (a copy is made with its world): Creative, cheats on, seed `divine`.
2. `/give @s explorerscompass:explorerscompass` and `/give @s naturescompass:naturescompass`.
3. **A find and its dimension.** Explorer's Compass, Village Plains: found about 960 blocks away, the needle points, coordinates and distance show. `/execute in minecraft:the_nether run tp @s 0 100 0`: the needle wanders, the corner says "Found" and "Village Plains" with no numbers.
4. **The other way round.** In the Nether, Nature's Compass, Crimson Forest (about 140 blocks): it points. `/execute in minecraft:overworld run tp @s 0 120 0`: Nature's Compass wanders; Explorer's Compass points at the village again.
5. **The copy.** `/execute in divine_worldgen:copy run tp @s 0 120 0`. Explorer's Compass's list there has the overworld's structures and nothing of the Nether; Village Plains is found about 1,060 blocks away. Back in the overworld that compass wanders.
6. **Quit during a search.** Explorer's Compass, Mansion (about 620,500 blocks away; 45 s). After ten seconds, Save and Quit to Title; open the world again: the compass says "Searching" and finds the mansion about 45 s later, by itself (it starts again from the beginning).

Not for one player: two players searching at once (a search per compass). Tested with two test players.

## After the report (2026-12-23)
- **Structures of the copy only, for the playtest** (the owner: "make it so that there are exclusive structures in the copy world for me to playtest. maybe like a jungle temple"): the dev client's `divine_worldgen.json` gained `"dimensions": { "minecraft:overworld": { "mode": "blacklist", "match": ["minecraft:jungle_pyramid", "minecraft:igloo", "minecraft:pillager_outpost"] } }`. Checked first on a server with the same mods, settings and seed: none of the three in the overworld's compass list or found by `/locate` there; in the copy all three listed and found from 0, 0 (the jungle temple at 2240, -1792; the igloo at -480, 1760; the outpost at 576, -208), each search 3 s or less. The buildings themselves were not looked at. A dev setting only: nothing in `pack/`.
- **The same behind a stage** (his question): tested, `docs/systems/worldgen.md`, section 15.
- **The "experimental settings" warning** he saw when opening the world: the copy's dimension, most likely; in the backlog.

## Left open
In `docs/backlog.md`: the compasses' settings that are design (with the coordinates, prompt 6); a copy that allows mods, with their structures in the compasses' lists; the teleport button's dimension; Async Locator's second thread and whether two search threads of ours are enough for a server (P2).
