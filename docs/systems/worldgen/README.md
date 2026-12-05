# `divine_worldgen`: status

> Progressive generation and overworld copies (D-022, the owner's two mod ideas): a mod's structures, ores,
> features and mobs appear only after its stage, in new land; and extra overworlds each allow a chosen set of
> worldgen mods. Code: `mods-src/divine_worldgen` (needs `divine_core`, whose stages it reads).
> This page is the current state; update it at the end of every step.

Last updated: 2026-12-05.

## Documents
| Document | What it is |
|---|---|
| `design.md` | the proposal and everything built on it: how generation works, the spawn design, structures, copies, worldgen mods per dimension, portals, chunk eras |
| `compat-test-plan.md` | the plan for testing the old instance's worldgen mods against the mod |
| `analysis/worldgen/compat-summary.md`, `compat-matrix.md` | the results of that run, per mod |
| `analysis/worldgen/wg*.md`, `onetoone-*.md` | the test reports (regenerable with `tools\worldgen-test.ps1`, `tools\worldgen-1to1.ps1`) |

Decisions: D-022 (the mod; prototype approved), D-023 (portals), D-024 (chunk eras on F3), D-025 (worldgen mods per dimension), D-026 (mods' behaviours per dimension stay out), D-027 (mods that generate in code), D-028 (the Chaos Persists exception), D-029 (libraries, and what is placed in new land), D-030 (a kept-out mod's removals come back).

## What is built
| Piece | State |
|---|---|
| Rule engine and hooks; locks by mod or id | done 2026-11-29 |
| Spawns: lists rebuilt as if the mod weren't installed, before the pick | done; equal to an uninstalled world in the biomes tested |
| Rules in place before a new world's spawn area | done |
| Structures: hidden from searches while locked, generated in new land after the unlock | done |
| Overworld copies: frozen vanilla terrain, own seed, whitelist | done (prototype) |
| Chunk eras, shown on F3 | done; the owner hasn't looked at the F3 line yet |
| Portals to the copies (Custom Portal API Reforged) | done on the server; the owner hasn't walked through one yet |
| Worldgen mods per dimension (Terralith, Tectonic, TerraBlender, Blueprint, Galosphere, YUNG's, ...) | done, by mechanism |
| Stages read from `divine_core` | done 2026-12-02 |
| Compatibility run of the old instance's worldgen mods, and the five fixes it called for | done 2026-12-02 |
| Rates by stage (spawn weights, structure spacing, ore amounts) | to do: step 6 of the core's build order |

## Known limits and open items (the work queue is `docs/backlog.md`)
- **Fabric mods through Sinytra Connector:** locking BetterEnd and BetterNether boots and runs, but the Nether and the End were never surveyed. Whether their biomes and structures are held back is unknown.
- Postponed by the owner (2026-12-02): the full-instance regression after the five fixes, a regression pass over mods that passed before, the second pass for 35 mods whose content wasn't at the test places, the Dungeons Plus tower and single spawn-list differences.
- Vanilla blocks placed by a left-out mod's own code aren't caught (D-027).
- Lithostitched's additions in Tectonic's copy, explorer maps and `/locate` in copies, and existing worlds are unchecked.
- With the old instance's mods, a new world's spawn area takes 69 s to generate on the owner's PC.
