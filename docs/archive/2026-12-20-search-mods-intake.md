# Worklog: the intake of Structure Layout Optimizer, Resourceful Config and Async Locator (2026-12-20)

> **Archive, not current.** How things are today: the three reports, `docs/mods/structure-layout-optimizer.md`, `docs/mods/resourceful-config.md`, `docs/mods/async-locator.md`; the survey that proposed them, `docs/mods/search-mods.md`; what is still open, `docs/backlog.md` ("Mods that make searches faster").
> **Before it:** the survey and the search fixes of the same day (`2026-12-20-search-fix.md`), D-081 steps 1 and 2 (`docs/systems/worldgen.md`, section 15).

## What the owner asked for
"yes, download both and do the intake. tell me needed fixes before implemetnihn them". Before that, he had asked whether background searches would live in `divine_patches`, and why the game doesn't search in the background already.

## What was done
- **Step 0:** all three files passed Modgrade, and the files fetched were byte for byte the ones it checked (SHA-1).
- **Steps 1 to 5:** `tools\intake.ps1` (fetch, atlas, decompile, boot: PASS, the hook check on, no error lines).
- **The code, read in full:** Structure Layout Optimizer's 1.20.1 branch (four hooks, about 950 lines of its own) and Async Locator's 1.20.x branch, both the same as the releases; Resourceful Config decompiled (no hooks; its web editor, off by default).
- **Overlap scan:** none of the three hooks a game method our mods hook (`analysis/hook-overlaps-search-mods.md`); against the old instance's 172 jars, every shared method chains.
- **Known bugs and players:** both GitHub trackers in full, the related fork's tracker (Async Locator Refined), the CurseForge comments of both mods (through the owner's Chrome), searches by what they do.

## What the tests showed
- **Structure Layout Optimizer keeps the game's structures exactly:** three fresh worlds on one seed, two without it and one with it. All 271 overworld and 186 Nether structure starts were identical, every piece. Blocks inside the pieces differed no more than the world differs from itself.
- **Its speed on the old instance's mods:** not measured. Without it, the old instance's fresh land took 0.14 s a chunk for structure starts (1,312 s for 9,409 chunks) and 165 s for 289 full chunks; the run with it was stopped by the system, the PC having run low on memory, before it began. To repeat.
- **Async Locator works as it says:** a 2.6 s far map search ran while the game kept going (94% of full speed, longest stall 0.37 s). The same kind of search the game's own way froze the server for 1.96 s.
- **Async Locator's flaws, each seen in a test:**
  - the loot function `set_name` drops names (its issue #12);
  - a cartographer offers a crossed-out map trade for a structure that can't exist (its setting `removeMerchantInvalidMapOffer` restores vanilla's "no trade");
  - a server stopped during a search never closes (killed after 90 s), and the map it was filling stays "Working..." for good.
- **Read in the code, not tested:** eyes of ender are lost when nothing is found; the game's structure tables are read and written from two threads with no lock.

## What was corrected
The survey said Structure Layout Optimizer's one option would go around our filter of locked mods' pieces (D-029). Reading its code showed it takes the pieces from the same pool method: corrected in `docs/mods/search-mods.md`.

## Learned
- Forge noticed no edit to a server settings file while the server ran here (it watches the file, but no reload came): tests of another mod's settings write the file while the server is stopped.
- RCON's `/locate` is never Async Locator's: it only takes over for a player or the server console, so our test tools keep their answers.
