# `divine_core`: status

> The stage core (D-015): a world-wide set of stages, what opens each one, and making content that belongs to a
> closed stage absent (D-031) by taking it out of what the game picks from (D-033).
> Code: `mods-src/divine_core`. This page is the current state; update it at the end of every step.

Last updated: 2026-12-05.

## Documents
| Document | What it is |
|---|---|
| `design.md` | the design and spec the owner approved (2026-12-02), the build order, his answers, the open question on rates and attributes |
| `requirements.md` | what the progression stack must do, and how the three core options scored |
| `stage-mods-survey.md` | the existing stage mods against our vision (Game Stages family, AStages, History Stages, ...) |
| `tech-options.md` | the earlier survey of all tech options (kept for its research; superseded by D-015) |
| `recipe-viewer.md` | how the recipe viewer catches up when a stage opens: options A to F, measurements, why D (the quiet viewer) was chosen (D-034) |
| `docs/history/2026-12-05-big-stages.md` | worklog of the stage-opening performance round: what was tried, measured, dropped |

Decisions: D-015, D-031, D-032, D-033, D-034. Guides: `docs/guides/test-tools.md`.
Design files for tests: `docs/progression/test-design.yaml` (one mod behind a zombie kill), `docs/progression/test-design-everything.yaml` (65 mods behind it).

## Build steps
| Step | What | State |
|---|---|---|
| 1 | Stages: the list, saving, commands, syncing; `divine_worldgen` reads it | done 2026-12-02 |
| 2 | Triggers: hidden advancements; the generator `tools\progression.ps1` | done 2026-12-02 |
| 3 | Recipes absent, with JEI and its add-ons, the recipe book and brewing following | done; verified by the client tests and by the owner in the large pack (2026-12-05) |
| 4 | Loot, trades and enchantments, by taking locked entries out of what the game picks from | **next: plan first** |
| 5 | Attributes: mobs, then items | to do; waits on the owner's brainstorm (question 4) |
| 6 | Rates by stage in `divine_worldgen`: spawn weights, structure spacing, ore amounts | to do; same |
| 7 | The checker, with the leak check | to do |
| 8 | Advancement tabs of locked mods hidden | to do |

## What is measured (the old instance, about 175 mods, 65 of them behind one kill; 2026-12-05)
| Moment | Longest frame |
|---|---:|
| The kill that opens the stage | about 0.3 s (0.06 s when the stage brings one mod) |
| Inventory opened one second after the kill | 0.2 s |
| Stage opens while the inventory is open | 0.19 s |
| Inventory opened right after a `/reload` | 0.11 s |
| Inventory opened right after joining | about 0.65 s, once (0.41 s without our mods) |
| The usual way, before the quiet viewer (one mod behind the kill) | 4.2 s |

Tests: `tests/client/jei-stage-quiet.json`, `jei-reload-quiet.json` (small set); `big-all.json`, `big-all-open.json`, `big-all-held.json`, `big-join-baseline.json` (large pack).

## Known limits and open items (the work queue is `docs/backlog.md`)
- Alex's Mobs gives its guide book to new players before its stage; starting items of locked mods need a general answer.
- The quiet viewer's patch and the two places that reach into JEI's hidden record are tied to JEI 15.20.
- Single player only is tested; a dedicated server with several players is not.
- Fabric mods through Sinytra Connector: items and recipes tested (BetterEnd, BetterNether, Frostiful, Wetlands); their world generation is not (see `docs/systems/worldgen/README.md`).

## Next
The step 4 plan, written here as `step-4-plan.md`, for the owner's approval before building. It must contain:
1. Where each list lives in the game (loot tables, trade lists, enchantment pools), read from the game's code, and where mods add to them in code instead of data.
2. How locked entries come out of each list and when (world load, stage change), with nothing done during play (E-01, E-02 in `docs/engineering.md`).
3. The hard cases named up front: which mods in the old instance build loot or trades in code, found by reading them, and what happens for each.
4. The tests, written first: what the test player does (kill, open chests, trade, enchant) and what counts as a failure.
5. The cost limits, set before building and measured on the large pack.
6. What it changes in vanilla, if anything (D-032).
7. Questions for the owner.
