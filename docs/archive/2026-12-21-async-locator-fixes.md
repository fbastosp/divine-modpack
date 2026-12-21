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

### The final runs
- **Vanilla, all three worlds** (`analysis/worldgen/background-background.md`): all 26 checks pass.
  - World A: 173,367 table operations, no overlap; the stop during a search took 6.8 s.
  - World B shows every fault: 175 overlaps; the server killed after 90 s; the maps still waiting after the restart.
  - World C: the answer that came back during the stop was left alone, and its map saved whole and filled after the restart.
- **The search test again** (`analysis/worldgen/search-lock.md`): all 12 checks of D-081 pass with the lock. The far search took 2.6 s (2.9 s in D-081's run, without it), at the same place.
- **The overlap scan** (`analysis/hook-overlaps.md`, the old instance's 173 jars; `analysis/hook-overlaps-search-mods.md`, Async Locator, Structure Layout Optimizer, Resourceful Config and ModernFix 5.28.14): no pair of a kind that clashes.
  - ModernFix hooks `StructureCheck` too: it attaches its search state to the same object, and its early skip reads only finished data, so the lock holds with it.
  - Async Locator's `@Redirect` in `set_name` and our wrap of the same call chain.
- **The names check** (`analysis/names-check.md`, 189 mod ids): no code of ours outside the mods' folders names a mod.
- **The old instance:** (below).

## Learned
- A test witness must count visitors, not visits: a guarded structure's own code can enter it again from inside (here, a table operation that calls another).
- A race too rare to show in a short run needs its window widened in the test, the same in both worlds. Then the lock must still show no overlap while the run without it shows many.
- `@Pseudo` hooks into another mod can name the game's methods inside that mod's code by their readable names. The build's name table turns them into the runtime names the mod's jar uses (`findNearestMapStructure` became `m_215011_`), as long as the `@At` itself asks for remapping and the hook doesn't.
