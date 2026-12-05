> **ARCHIVED 2026-12-05. Not current.** The plan was carried out on 2026-12-02; results are in `analysis/worldgen/compat-summary.md` and `compat-matrix.md`.

# Plan: test Eyes of Divine's worldgen mods against `divine_worldgen`

Status: **run 2026-12-01 to 2026-12-02; results in `analysis/worldgen/compat-summary.md`. Fixes wait on the owner.** Asked for by the owner: "make a plan for testing the major mods currently planned in Eyes of Divine; I want to see if they would work off the bat."

## Goal
Know, mod by mod, whether `divine_worldgen` handles each worldgen mod of the old instance without any code written for it. The result is one table, `analysis/worldgen/compat-matrix.md`, with a verdict per mod. No fixes are written during the run: failures are recorded, and fixes are proposed afterwards, general ones first.

## What the scan found (2026-12-01)
Of the instance's 173 jars, 68 touch world generation (structures, biomes, features, biome modifiers, dimensions, or vanilla's files). Leaving out libraries, that is about 55 mods. A second scan looked inside each mod's code for the two patterns that have needed attention so far:

- **Names the overworld in code** (may not work in a copy): Born in Chaos (26 places), Cataclysm, Alex's Mobs, Prehistoric Fauna, Rediscovered and Unearthed Journey (4 each), Blue Skies (3), Stalwart Dungeons, Dungeons Plus, Brutal Bosses' towers (`ba_bt`), Majrusz's Difficulty, Undergarden and Twilight Forest (2 each), Aether and Caverns & Chasms (1 each).
- **Made with MCreator** (rules written as code): Born in Chaos, Unearthed Journey, Stalwart Dungeons.
- **Own generator after a chunk loads** (the Chaos Persists way): none of the instance's mods. Three libraries listen to chunk loads for other reasons.

## The checks, per mod
Each mod is tested alone (with what it needs) plus `divine_worldgen`, on the fixed seed, by one command.

| Check | Question | How | Pass |
|---|---|---|---|
| 1. Boots | Does it start with our mod? | fresh server | reaches "Done", no errors from our mod |
| 2. Works in a copy | Is a copy that allows it the same world as its own overworld? | `worldgen-1to1.ps1`: blocks and biomes at 5 places, against the mod's own world compared with itself | same biomes; blocks differ no more than twice the mod's own variation |
| 3. Same content in a copy | Do its mobs, structures and spawn rules match? | surveys of the same land in both; `/divineworldgen spawncheck` | same structures; same spawn lists; spawn rules agree for the same mobs |
| 4. Kept out | Left out of the overworld, is the overworld as if it weren't installed? | `worldgen-test.ps1 -Compare` (four worlds) plus a block count | none of its blocks, mobs or structures; spawn lists equal to the uninstalled world's; no wasted spawn picks |
| 5. Locked, then unlocked | Does it stay out while locked and appear after? | `worldgen-test.ps1` (lock, survey, unlock, survey) | absent while locked, present in land generated after |

Verdicts: **works**, **works with a known gap** (named), **needs a fix** (general or mod-specific, the owner decides), **not applicable** (see tier 4).

## Order
Riskiest and most important first. Each tier ends with a short report to the owner.

1. **Flagged by the scan** (11): Born in Chaos, Unearthed Journey, Stalwart Dungeons, Cataclysm, Alex's Mobs, Prehistoric Fauna, Blue Skies, Rediscovered, Dungeons Plus, Brutal Bosses' towers, Majrusz's Difficulty.
2. **Large content mods** (about 24): Ice and Fire, When Dungeons Arise (and Seven Seas), Towns and Towers, Legendary Monsters, Mowzie's Mobs, Illager Invasion, Biome Makeover, Species, Critters and Companions, Naturalist, Creeper Overhaul, Enderman Overhaul, Unusual Fish, Dungeon Now Loading, Wetlands, Ribbits, Conjurer Illager, Ultris, Frostiful, Waystones, Caverns & Chasms, Galosphere, Quark, Lost Aether Content.
3. **Already tested, run again as a regression** (13): Terralith, Tectonic, BWG, Environmental, Atmospheric, YUNG's seven, Chaos Persists.
4. **Other dimensions only** (about 10): the Aether family, Twilight Forest, Undergarden, Incendium, Nullscape, Better Nether, Better End, Better Fortresses. Copies are overworld copies, so only checks 1 and 4 apply, plus "its own dimension is untouched".
5. **Everything together**: the full instance, with the overworld leaving out a group and copies allowing groups, to catch mods that only misbehave in company.

## Cost
- One mod, all five checks: about 13 server starts, 35 to 45 minutes.
- A lighter first pass (checks 1 to 3 and a short check 4): about 15 minutes per mod, so roughly 12 hours for all tiers. Mods that fail get the full set.
- The test server uses 6 GB and most of the CPU. It runs one server at a time, in the background, and should not run while the owner plays.

## What is needed from the owner
1. Go ahead, or changes to the order.
2. Which of these mods are certain for Divine, so they go first.
3. When the PC is free for long runs.

## What gets built first (about half a day)
- `tools\worldgen-compat.ps1 -Mod <id>`: finds the mod's jar and its required mods in the instance, runs the checks, and writes one row of the matrix; `-Tier <n>` runs a whole tier and resumes after an interruption.
- A short check 4 for the first pass.
