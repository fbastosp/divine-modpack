# Worklog: Async Locator with our fixes, and the game's search made safe off the server thread (2026-12-21)

> **Archive, not current.** How things are today: `docs/systems/patches.md` (the fixes, their switches, how each was tested, the limits), `docs/mods/async-locator.md` (the mod, "Fixes, built"), `docs/modlist.md` (approved), D-082; the test, `docs/guides/test-tools.md` ("Searches in the background").
> **Before it:** the intake of 2026-12-20 (`2026-12-20-search-mods-intake.md`), which proposed the fixes.

## What the owner asked for
On the intake's two options, Async Locator with its fixes or our own background search in `divine_patches`, Claude's recommendation was the first. The owner: "very good, yes! lets go with A" (D-082).

## The checklist (`docs/workflow.md`, part 2)
1. **Who owns it:** Async Locator's own bugs go to `divine_patches`, `fixes/asynclocator` (D-046, D-050). The game's own flaws that a search off the server thread shows go to `fixes/minecraft` (D-081), since we'd want them fixed for any background search, ours too. The index row is in `docs/systems/README.md`, section 6.
2. **Found by a test:** yes, at intake; the owner chose the fix (E-14).
3. **Least code first:** the two settings are config (`tests/background-search/asynclocator-server.toml`, for `pack/defaultconfigs/`); everything else needs code.
4. **General before specific:** the two game fixes work for any mod that searches off the server thread; only Async Locator's own bugs name it, in its folder.
5. **Before the pick:** not a lock of ours. A structure that can't exist is still answered at once (D-081 step 1 runs on Async Locator's thread too), and with the pack's setting its trade is taken away as vanilla does.
6. **The player notices nothing:** without the setting, a trade for a structure that can't exist would show crossed out; with it, none (tested). Vanilla changes: maps, dolphins and `/locate` answer a moment later (Async Locator's purpose); a stand-in map shows "Working..." until its search ends.
7. **Cost:** below, measured.
8. **Another mod's code:** hooks into Async Locator are optional and counted (`require = 0`, `expect = 1`), tied to 1.3.0. Its search is started again through its public method, by reflection, with the game's own search as the fallback (C-28).
9. **Tests:** read first (the intake), then `tools\background-search-test.ps1`, written for this, with its negative control. Also `tools\search-test.ps1` again, the overlap scan and the names check.
10. **Docs:** listed at the end.
11. **The code:** the principles it touches are in the commit message.

## What was built
- **`fixes/minecraft`:**
  - `minecraft_search_tables_lock` (`StructureTables`, `StructureCheckTablesMixin`): one lock per level around every read and write of the game's structure tables, in five places. The predictions map of each structure becomes a locked one whose prediction runs outside the lock, so `divine_worldgen`'s rarity draw on that call still comes first.
  - `minecraft_search_stops_with_server` (`SearchesOffThread`, `ChunkGeneratorSearchStopMixin`): a search off the server thread stops at its next spot once its server stops; the stopping server first answers the chunk requests waiting on it.
- **`fixes/asynclocator`:**
  - `asynclocator_loot_names` (`SetNameFunctionMixin`): a wrap around the call Async Locator's own hook takes in `set_name`.
  - `asynclocator_stand_ins` (`StandIns`, `SearchBook`, three hooks into Async Locator, a trading screen's accessor): the stand-in carries its search in Async Locator's own mark; met with no search running, it is searched again; a failed search is logged.
- **Unit tests** (the first in `divine_patches`): the book of searches; the locked predictions map (its prediction runs with the lock free, the first stored answer kept, eight threads at once).
- **The test kit:** `testkit open`, `trade`, `use`, `close` (a player's right-click on a block, a villager, in the air).
- **`tools\server.ps1`:** a test settings file named `*-server.toml` goes to `defaultconfigs\`.
- **`tools\background-search-test.ps1`:** written for this; its test datapack and Async Locator's settings in `tests/background-search/`.

## What the runs found
### The first run (build 1.1.0 of `divine_patches`)
Every check of world A passed but one, and world B showed every fault but one:
- **The witness reported 51,094 overlaps with the lock on, and no wait for the lock.** The flaw was in the witness, not the lock. It counted one thread entering the tables inside its own operation as a second visitor: recording a chunk drops its predictions from each structure's map, a table operation inside a table operation. Corrected: a visitor is counted once, however deep it goes.
- **World B's witness saw no overlap in 71,508 operations.** On vanilla, a search and the server thread meet inside a table about once a minute, too rarely for a short run to show the race. The witness now lengthens each visit by 20 microseconds, in both worlds.
- **The tool missed the word "killed".** `tools\server.ps1` says it with `Write-Host`, which the tool didn't capture. Corrected: it takes every stream.
- **The tables' lock took 7 real waits** in world A's second start, the longest 0.29 ms (no witness lengthening in that build). The race is real, and rare.

### The second run (1.2.0, the witness corrected)
Every check passed in both worlds:
- world A, 173,133 table operations and no overlap;
- world B, 101 overlaps in 110,150 operations: the race shown, and gone with the lock.

It also showed a flaw the fixes didn't yet cover. In world B, the chest's map came back after the restart half made: a map number, but still marked as waiting.
- **The cause, in its log:** "Location found - updating treasure map in chest" was written by Async Locator's own thread, 4 s after "Stopping server". A stopping server runs what it is handed at once, on the thread that hands it (`MinecraftServer.scheduleExecutables`), so Async Locator made the map on its own thread while the server thread saved that very chunk.
- **Without the fixes,** the search runs on through the stop: the server answers its waiting chunk requests while it saves.
- **With the fixes,** the search stops at its next spot, so the window is small. But a search can finish its last spot just as the server stops.
- **The fix:** `asynclocator_stand_ins` now leaves alone an answer that comes back off the server thread, which only a stopping server does. The stand-in is saved whole and searched again after the restart.
- **Its test:** world C, every fix on but the stop fix, so the answer comes back during the stop.

### The runs on the second build
- **Vanilla, all three worlds:** all 26 checks pass (the report since replaced by the final run's).
  - World A: 173,367 table operations, no overlap; the stop during a search took 6.8 s.
  - World B shows every fault: 175 overlaps; the server killed after 90 s; the maps still waiting after the restart.
  - World C: the answer that came back during the stop was left alone, and its map saved whole and filled after the restart.
- **The search test again** (`analysis/worldgen/search-lock.md`): all 12 checks of D-081 pass with the lock. The far search took 2.6 s (2.9 s in D-081's run, without it), at the same place.
- **The overlap scan** (`analysis/hook-overlaps.md`, the old instance's 173 jars; `analysis/hook-overlaps-search-mods.md`, Async Locator, Structure Layout Optimizer, Resourceful Config and ModernFix 5.28.14): no pair of a kind that clashes.
  - ModernFix hooks `StructureCheck` too: it attaches its search state to the same object, and its early skip reads only finished data, so the lock holds with it.
  - Async Locator's `@Redirect` in `set_name` and our wrap of the same call chain.
- **The names check** (`analysis/names-check.md`, 189 mod ids): no code of ours outside the mods' folders names a mod.
- **The old instance** (`-Instance`, world A only, 4 searches, land of radius 6): two attempts showed faults in the test, not in the fixes.
  - **The reload:** the first attempt stopped at its start. The test waited 3 s for the test datapack after `/reload`; the old instance's reload takes about 5 s. The test now waits for it, and stops its server whatever stops a run (T-19).
  - **The second attempt** failed five checks, each the test's:
    - the named stick was never found: the steps' spot at 0 0 isn't loaded there (the world's spawn is elsewhere). It is force-loaded now.
    - The mansion map's tag holds other mods' structures there, and found one at 992 0. "No map trade" is a vanilla-only claim; it is judged only when the search answers "nothing".
    - A check waited for "a search ended" and read another map's answer: the old instance's searches take 26 to 59 s each, one at a time. Each step now waits for its own search's answer, read from Async Locator's log, and starts only once it is idle.
    - "No error lines from our mods" matched BCLib's complaint about every jar's missing `fabric.mod.json`, its path through the project folder `Divine`. Only our loggers and our messages count now.
  - Both lessons are rules now: T-40 and T-41.
  - **The fixes' own checks passed in that attempt:**
    - the hopper's copy filled;
    - the stop during a search in 14.0 s, "stopped with the server" in the log;
    - the chest's map filled after the restart;
    - the tables: 94,596 operations, no overlap;
    - our hooks into Async Locator applied (its three classes changed; Mixin's count off there, T-23: the old instance's ModernFix fails it).
- **The third attempt** failed two checks, again the test's:
  - **Entities show up late.** A chunk just force-loaded shows its entities seconds after the chunk itself with these mods, so the dropped stick and the villagers weren't found when read. A villager's offers, and so its map search, began only at a later read, and the step then read a search still running. Each spot is now made ready first: a marker summoned there must be found.
  - **The `/loot` map got 20 s** after its search's answer, while Async Locator's drawing of the original map alone held the server 6.4 s. It now gets 120 s.
  - **The fixes' own checks passed again:**
    - the hopper's copy filled;
    - the stop during a search in 13.6 s, "stopped with the server";
    - the chest's map filled after the restart;
    - the tables: 94,067 operations, no overlap.
  - A log line was added for when a copy gets its original's answer, so that step shows in the log as every other one does.
- **The fourth attempt, and vanilla again on that build,** showed three more faults of the test, none of the fixes:
  - **The old instance:** one check failed and three weren't judged.
    - **The `/loot` copy wasn't filled:** the test player had drowned 40 s before that step. Back from the Nether it was teleported onto the spot before the stone floor was placed, fell into the sea there, and a dead player isn't ticked, so what it carries was never met. The floor now comes first, and the test player is kept alive (resistance, water breathing, fire resistance).
    - The two cartographers' map trades weren't picked (the old instance's mods change their trades): not judged, as they should be.
    - The chest's map after the restart wasn't judged ("That position is not loaded"), the same fault as in vanilla below.
    - The fixes' own checks passed again: the hopper's copy filled; the stop during a search in 4.5 s, "stopped with the server"; the cartographer's trade left waiting filled after the restart; the tables 45,733 operations, no overlap.
  - **Vanilla:** every check held, but seven weren't judged, among them every check after the restart.
    - **The forced chunks weren't kept.** No world had its list of forced chunks saved. The game marks the list as changed only when a `forceload add` adds a chunk, and an add of a chunk already forced clears the mark (`ServerLevel.setChunkForced` calls `setDirty(flag)`). The new readiness step forced the chest's chunk, then the chest itself forced it again; on vanilla no autosave came in between, so the restarted world loaded neither the chest nor the villager. Each chunk is now forced once (T-43). It is a flaw of the game's own: a player meets it through `/forceload`, and a mod that forces chunks through that method again and again could lose its forced chunks at a restart (to check when the pack's chunk loaders are chosen: the backlog).
    - **The step's searches ended before the stop.** A vanilla search takes a few hundred milliseconds. Now that step 7 waits for an idle search thread, the chest's and the cartographer's searches both ended before the stop reached the server, so nothing was left waiting to check after the restart. The test kit now holds Async Locator's thread (`testkit holdsearches stopping`): the step's searches wait behind the hold however fast a search is, and run as the server stops (T-42).
    - **World C's moment didn't come.** Its search waited on the stopping server for land, and the server was killed after 90 s. It had come in one run of two. Now the test kit holds Async Locator's thread until the server has stopped, and world C's chest map points at a structure whose search answers "nothing" at once, so the stopped game hands that answer back on Async Locator's thread every time.
  - **The next vanilla run** passed every check of worlds A and B, the restart checks included (the step's maps were waiting at the stop in both, and the far search was mid-way). World C failed: its map then pointed at a mansion, which the design rules out, and its search, run after the server had stopped, walked its spots and waited for land. Once the server has stopped, `divine_worldgen` no longer holds the world's rules (C-08), so the mansion looked possible again. Its map now points at the Nether's fortress, which the game keeps no placement for in the overworld: "nothing" before any spot, whatever our mods know. In a player's game such a search is stopped at its first spot by `minecraft_search_stops_with_server`. The map in that run was still saved whole and answered after the restart.
  - **In the code, while there:**
    - The witness moved to a package of its own (`testing/TablesWitness`, C-39).
    - An answer that comes back off the server thread is no longer written in the book of searches: it may come after the server stopped, once the book was emptied (C-08).
    - Two full class names became imports (C-39).

### The final runs (the build committed)
- **Vanilla, all three worlds** (`analysis/worldgen/background-background.md`): all 25 checks pass, none left unjudged.
  - World A: every check, the two after the restart included. The server stopped in 6.0 s with the far search mid-way and the chest's map and the trade waiting behind the test kit's hold; both were filled after the restart. The tables: 176,821 operations, no overlap.
  - World B shows every fault: 373 overlaps in 115,439 operations; the server killed after 90 s; the maps still waiting after the restart.
  - World C: the fortress map's "nothing", handed back on Async Locator's thread once the server had stopped, was left alone (the log says so); the server stopped in 1.8 s; the map was whole after the restart, and became the loot's empty map when the chest was opened.
- **The old instance** (`analysis/worldgen/background-old.md`): 11 checks pass, one not judged (the mansion map's tag found another mod's structure there). The stop with the far search mid-way took 9.8 s; the chest's map and the trade were filled after the restart; the tables 101,312 operations, no overlap; no error line from our mods.
- **Search times:** the tool read Async Locator's times only below a second: above it, Async Locator groups the digits as the system writes numbers (a no-break space in pt-PT), and those searches were dropped. Corrected, and the two reports' lines recomputed from their logs: vanilla's searches took a median of 0.61 s, the longest 2.8 s (not 0.29 s and 0.94 s, as an earlier run had it); the old instance's a median of 46 s, the longest 83 s.

## Learned
- A test witness must count visitors, not visits: a guarded structure's own code can enter it again from inside (here, a table operation that calls another).
- A race too rare to show in a short run needs its window widened in the test, the same in both worlds. Then the lock must still show no overlap while the run without it shows many.
- A check that needs a moment (a search still running at a stop; an answer coming back once the server has stopped) makes that moment, by holding the thread the work runs on, instead of waiting for it to come by chance (T-42).
- A test's own setup can vanish without a word: the game saves its list of forced chunks only when marked as changed, and a repeated `forceload add` clears the mark; a dead test player isn't ticked (T-43).
- `@Pseudo` hooks into another mod can name the game's methods inside that mod's code by their readable names. The build's name table turns them into the runtime names the mod's jar uses (`findNearestMapStructure` became `m_215011_`), as long as the `@At` itself asks for remapping and the hook doesn't.

## Docs
- `docs/systems/patches.md`: the four fixes, their switches, how each was tested (vanilla and the old instance), the limits, where the code is (the witness in `testing/`).
- `docs/mods/async-locator.md` ("Fixes, built"), `docs/modlist.md` (approved), `docs/decisions.md` (D-082).
- `docs/systems/README.md`: the row for Async Locator in section 6, and the test kit's reach into it.
- `docs/guides/test-tools.md`: the background search test, and `testkit open`, `trade`, `use`, `close`, `holdsearches`.
- `docs/workflow.md`: T-40 to T-43.
- `CLAUDE.md`: the tool's line in the tools table.
