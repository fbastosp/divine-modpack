# Worklog: searches answer "not here" at a given-up spot before the game's prediction, and the mods that make searches faster (2026-12-20)

> **Archive, not current.** How things are today: `docs/systems/worldgen.md`, section 15 (the hook table, and "Searches and the spots a structure gives up" under the limits); `docs/mods/search-mods.md` (the survey); `docs/decisions.md` (D-080).
> **System:** `divine_worldgen` (`StructureCheckMixin`) · **Decisions:** D-080 (the owner's yes, the same day) · **Before it:** the Sparse Structures intake that found the flaw (`docs/archive/mods/sparsestructures.md`), the catch-all round of the same day (`2026-12-20-catch-all.md`).

## What the owner asked for
His three questions about the fix were answered first:
- It is aimed at our mod, not at `/locate`.
- It is not natural sparseness.
- It is abnormal and ours: the order of two checks.

Then: "yes build the search fix. on this search topic, after the search fix there are some mods that might be usefull to improve the search/locate algorthim. mods like BiomeSpy or other canddidates".

## What was done, in order
| Step | Result | Kept |
|---|---|---|
| The fix | In `StructureCheckMixin`'s wrap around the game's remembered prediction, the rate is asked first. At a spot the structure gives up, the answer is "not here" without calling the prediction, so nothing is remembered and a later stage can keep the spot. At a spot it keeps, the game's own prediction runs, remembered as before. Land already decided answers before this point, from what it holds | yes |
| The build | built with `tools\build-mod.ps1`, unit tests passing. The hook itself needs the game, so it is tested in game | yes |
| Twelve searches from the spawn of new worlds (vanilla, seed `divine`, our four shipping mods), as on 2026-12-18 | no rates 6.2 s; `"*:*"` at 0.25 without the fix 14.5 s (14.4 s on 2026-12-18); with the fix 6.7 s. All twelve found at the same coordinates with and without the fix. The slowest: a swamp hut 2.9 to 1.5 s, the mansion 2.9 to 1.1 s, a monument 2.7 to 0.8 s | yes |
| The same in a copy (`plain`, allowing no mod, the same rates) | 16.8 s without the fix, 8.6 s with it, each found at the same coordinates | yes |
| The mansion and the villages at rate 0, with the fix | the mansion 110.9 s, our `find` for it after that 54.8 s, the plains village 181.0 s, each "not found" (about 320 s each before, 2026-12-18). The world folder held 68,649 empty region files afterwards | the fix works; the disk read is what remains (below) |
| The old instance's mods and settings (152 server jars, its structure-spacing mod left out, T-20), thirteen searches | no rates 170.6 s; `"*:*"` at 0.25 without the fix 167.4 s; with the fix 162.9 s. All thirteen found at the same coordinates with and without the fix. Little changes because ModernFix with our grid answer already skipped those spots. Searches there are slow even with no rates (the mansion 47 to 62 s, a village 24 to 38 s): the P2 problem. Each boot logged about 520 ERROR lines, the same in all three worlds, none from our mods | yes |
| Not run | The rates test: it runs no searches, and the fix touches only searches. The structures test: it checks locks, and with no rates the changed code isn't reached | |
| The survey of mods that make searches faster | `docs/mods/search-mods.md`: searched by what such mods do, on the web and in Modrinth's own search; the code of six candidates read, and their issue trackers | yes |

## Where it ended
- **Ordinary searches with rates are back to the speed of no rates,** in the overworld and in a copy, and find the same places.
- **A structure at rate 0 still takes minutes to be "not found"** (111 to 181 s), down from about 5 minutes. What remains is the game's own disk read at each of the 100 rings' spots, and it leaves an empty region file at each. Three options went to the owner (`docs/backlog.md`).
- **Cost:** nothing added. The same lookups as before, now made before the prediction instead of after it, and the prediction skipped at every given-up spot.
- **The search mods:**
  - Structure Layout Optimizer and Async Locator are proposed for intake.
  - BiomeSpy is not, for now: by its code it would rule out some structures' spots in a copy, and its open issue says it does nothing where Blueprint is.
  - ModernFix (in the old instance) already skips spots its grid rules out.
- **Checklist (workflow part 2):**
  - Owner: `divine_worldgen`, whose rates the search follows.
  - Built on the owner's yes (E-14). No config or datapack reaches the order of the game's checks.
  - General: any structure and any search, no mod named.
  - Before the pick: a given-up spot is ruled out before any work is done for it.
  - Nothing shown to the player; vanilla's searches are unchanged where no rate is in force.
  - Hook: the same wrap as before, now skipping the call it wraps at a given-up spot. C-17 lists "skip it" as what `@WrapOperation` is for; no other mod in the old instance wraps that call, and ModernFix's hook in the same method is on another call and chains.
  - Threads: the server's, or a search mod's own (Async Locator); only finished tables are read (C-03, C-04).
  - Tests: before and after on vanilla, in a copy and on the old instance, the same places found; the build before the fix is the negative control (14.5 s).

## Found on the way
- **Searches make an empty region file at every spot they read the disk** (vanilla bug MC-179688). Twelve ordinary searches with no rates left 154. One search through all 100 rings left 42,825, and the same search again took half the time (55 s against 111 s), the files being there already.
- **ModernFix's `faster_structure_location`** asks the structure's grid before the prediction. With our grid answer (D-047), it already skipped the spots every structure of a set gave up, so on the old instance much of the fix was in force before it.
- **Blueprint's biome map is a class of its own** (`ModdedBiomeSource`, extending the game's base class), not the game's multi-noise kind. A mod that acts only on the game's kind steps aside wherever Blueprint replaces the overworld's map; that explains BiomeSpy's issue #8.
- **The disk filled up during the old instance's third world:** about 125 test servers in `.cache\servers\` held about 72 GB. Removing the 11 servers of the day's finished runs freed 16 GB, and the third world was run again. That gave rule T-39: check the free space before a run that boots several servers.
- **A copy keeps vanilla's biomes on the game's multi-noise kind of map.** A vanilla structure there takes its biomes from vanilla's own tag, through our hook on one call. A mod reading a structure's biomes some other way sees the pack's tag instead.

## Left open
`docs/backlog.md`:
- the rate-0 remainder (options a, b, c), waiting on the owner;
- the search mods' intake (Structure Layout Optimizer, Async Locator), on his yes.
