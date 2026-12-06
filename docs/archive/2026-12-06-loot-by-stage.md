# Worklog: loot by stage (2026-12-06)

> **Archive, not current.** How loot by stage works today: `docs/systems/unlocks.md`, section 3.2; how a design writes it: `docs/progression/README.md`; the test: `docs/guides/test-tools.md`.
> **System:** `divine_unlocks`, the generator, `divine_tools` · **Decisions:** D-041, D-043 · **Rules:** E-13 (backslashes are changed with the editor), T-15 (see a test fail before trusting its pass)

## What the owner asked for
Step 4 had built absence only, and loot that changes as stages open had been left "for when he designs values by stage". The owner (2026-12-06): "why does it need my design? just want to make sure we have the system first ... its just a mechanism that should work and be tweakable. you do realise that we are still laying the foundations phase and making the tools right? ... the same way we got the trades and some worldgen working, why is it different here?? ... my concern is only regarding those mods limitation and compatibility with our stages system". Recorded as D-043: every value by stage gets our own mechanism, built now as a tool and proved with a test design; loot by stage first, then step 6, then step 5. (D-043 went into commit 4282bde, whose message by mistake repeats the one before it, D-042's.)

## What was built
| Part | What |
|---|---|
| `divine_unlocks`: `LootByStage` | reads `loot_by_stage`; when the loot loads, puts in the entries and pools stages add, finds the entries stages remove or reweight (added ones too) and the tables stages replace; when stages change, sets the marks, weights and replacements; undoes everything when the loot is reloaded or the server stops |
| mixins | `LootPoolMixin`: a pool's entries can be replaced (an added entry joins the array); `LootPoolSingletonContainerMixin`: a second mark (closed by loot by stage, beside step 4's locked) read by the same "can this entry run?" check, and a writable weight; `LootTableMixin`: writable pools (an added pool), and a replacement rolled before step 4's stand-in, at most 4 tables deep (tables replacing each other in a circle); `LootItemAccessor` (new): which item a single item entry gives |
| `Loot` | runs loot by stage inside step 4's pass, before step 4 judges the entries (so added entries are judged too), and adds its state to `/divine loot` |
| `UnlocksConfig` | reads `loot_by_stage` beside `quiet_viewer` |
| the generator (`tools/Progression.java`) | `loot:` under a stage: checked (keys, ids, weights, counts, pools, factors, a table replacing itself; a warning when a table is replaced by another kind) and written into `<Out>/config/divine_unlocks.json` |
| `divine_tools` | `/testkit loot` and `/testkit kills` take several names separated by spaces, a full id meaning only itself (`minecraft:zombie` no longer also kills zombie villagers and zombie horses); `/testkit tags`, what item tags hold |
| `tools\loot-test.ps1` | the test, for any design; `-CheckOnly` checks a finished run against another design |
| designs | `docs/progression/test-design-loot.yaml` (three stages, every kind of change and the ways they meet), `test-design-loot-wrong.yaml` (the negative control) |

## Choices made while building (how the mechanism behaves, not what the pack contains)
- **Ours, not KubeJS with LootJS,** for the owner's concern: it sits on step 4's marks, so one mechanism decides what a roll can pick, for absence and for loot by stage alike; an added entry is judged by step 4 with nothing more to do (a locked mod's item added by a stage still waits for that mod), and nothing is worked out during a roll. LootJS's scripts run at each roll, after the pick: a locked item a script added would be caught only by the net.
- Adds first, then removes and weights on every entry, added ones included: a later stage can take away what an earlier one added.
- Several open stages replacing one table: the one written last in the design wins. Factors of several open stages multiply.
- `add` goes into the first pool unless an entry names another; a mob's first pool is usually its main drop, so mobs' tables mostly want `add_pool`.
- A setting the design doesn't write (today `quiet_viewer`) keeps the mod's default; the generator always writes the file, so a design without loot clears earlier loot rules.

## Tests
| # | What | Result |
|---|---|---|
| 1 | `tools\loot-test.ps1`: vanilla with our mods, three stages, seven phases (no rules, no stage, each stage, all locked again, after `/reload`), 500 rolls per table and 30 kills per mob in each; the design's chest was then the dungeon's | **pass**, 84 checks. Golden apples in 19% of dungeon chests with no rules, 69% at x4, 83% at x8 (66% and 82% worked out from the weights); the emerald added to the third pool at weight 20 against 40, in 71% (70% worked out); diamonds 38% while their stage is open, never after the stage that removes them; the heart of the sea, added by the first stage but locked by step 4 until the third, never before the third; the weaponsmith's chest gave only the end city's loot, then the bastion's (the stage written last); zombies dropped emeralds in 30 of 30 kills while the pool's stage was open, none after the stage that removes it |
| 2 | the same rolls against a design of false claims (`-CheckOnly`) | first "PASS: 2 of 2 checks": the rerun had read one phase of seven (PowerShell 5.1 passes a JSON array on as one object). Fixed; then **fail** on each false claim, 17 of 44 checks (T-15) |
| 3 | the real design again from the same rolls | **pass**, 84 checks |
| 4 | the generator on a design with 8 mistakes (a misspelt key, an id without its mod, a count of [3, 1], an unknown entry key, a negative factor, a factor that isn't a number, a table replacing itself, a table id with spaces) | 8 errors, nothing written; a warning for a mob's table replaced by a chest's |
| 5 | the worked example of `docs/progression/README.md` through the generator | the JSON the document shows |
| 6 | step 4 on the large pack with these patches: the absence test with Quark locked (`analysis/core/quark-lootstage.md`) | **pass**, every check, as before the patches (`quark-split.md`): nothing locked from 7,843 tables, 939 mobs, villagers, merchants or the enchanting table; as without Quark (worst 3.7 standard errors, before 2.9) and, after the stage, as with no rules (worst 4.1, before 3.5; the limit is 4.5); Quark's 17 stand-in tables rolling; villagers per D-038. One roll: 10.6 µs with the rules, 10.2 and 10.8 µs in the other two worlds (before: 9.7, against 11.1 and 10.5), so no cost a roll can show; step 4 at the world's start 638 ms (before 620), at the stage 0 ms (0) |
| 7 | the loot test on the old instance's mods (`-Instance`, new), with tests 1 to 3's design | **fail**, 13 of 66: the dungeon's chest was rolled twice per phase instead of 500 times. A mod of the old instance adds a treasure map to it, every map searches the world (1 to 2 seconds a roll), and the test kit stops rolling a slow table, so every share was meaningless. Also a false alarm in the log check: BetterX logs an error for every jar in `mods\`, and the project's folder is called "Divine". Fixed: the design moved to the mineshaft's chest (no map in either pack), the test fails plainly on a table rolled too few times, and errors count as ours by our loggers' and classes' names only |
| 8 | the loot test again, with the mineshaft's chest: vanilla (`loot-test.md`), the negative control, the old instance (`loot-old-instance.md`) | **pass**, 92 checks on vanilla; the negative control **fails** on each false claim (17 of 44); **pass**, 89 checks on the old instance. Golden apples in 29% of mineshaft chests with no rules, 64% at x4, 75% at x8 on vanilla (61% and 78% worked out from the weights); 24%, 53% and 74% on the old instance, whose mods add their own things to the chest. Ender pearls in the third pool, 94% (92% worked out); every kind of rail gone by their tag; the replaced weaponsmith's chest gave the old instance's own End city and bastion loot (BetterEnd's and BetterNether's things among it) |

## Cost
When a stage opens: 1 ms or less, on vanilla and on the old instance (only marks, weights and replacements are set). At `/divine reload` (settings read again, the tables changed again, step 4's walk again): 14 ms on vanilla, 194 ms on the old instance. At a datapack reload: 16 ms and 167 ms. At the world's start on the old instance, step 4 with loot by stage: 674 ms.

## Found on the way
- PowerShell 5.1's `ConvertTo-Json` fails with "argument types do not match" on objects holding a typed string array; the phases are saved as plain strings.
- Backslashes eaten between shells: `\\s+` reached PowerShell as `\s+`, and `analysis\core` written by `sed` became a control character (E-13).
- `/testkit kills ... minecraft:zombie` used to kill every mob whose id starts with it (zombie villagers, zombie horses): a full id now means only itself.
- In the old instance, five vanilla chest tables give a treasure map (the jungle temple's, the shipwreck's map chest, the dungeon's and both underwater ruins'), and every map searches the world when the chest is rolled: one to two seconds for the dungeon's in the test world. A player opening such a chest feels it; it belongs to the structure search, the open problem of the performance phase (`docs/backlog.md`).
