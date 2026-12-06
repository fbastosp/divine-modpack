# mods-src/

Our own Forge 1.20.1 mods, one Gradle (Forge MDK) project per folder, mod ids `divine_<name>`. Who owns what: `docs/systems/README.md` (D-040).
Build: `tools\build-mod.ps1 <folder>` (portable Gradle 8.8, caches in `.cache\gradle-home`, D-021); the reobfuscated jar lands in `.cache\mods-build\`. Build `divine_stage` first: the others compile against its jar.

| Project | What | Ships? | Document |
|---|---|---|---|
| `divine_stage` | the stages: what opens each (hidden advancements), what belongs to each (`Content`), which are open; the other mods ask it and are told of every change in order. Settings: `config/divine_stage.json`, generated from the design file. Until 2026-12-06 `divine_core`, together with `divine_unlocks` | yes | `docs/systems/stage.md` |
| `divine_unlocks` | what a player can make, find, trade and look up follows the stages: recipes, brewing, the recipe book, the quiet JEI viewer, loot, trades, enchantments, the safety nets; loot by stage (D-043). Settings: `config/divine_unlocks.json`, written by the generator from the design file | yes | `docs/systems/unlocks.md` |
| `divine_worldgen` | structures, features (ores, plants, decorations) and natural spawns follow the stages while land generates; rates by stage (spawn weights, the share of their spots structures take, feature amounts; step 6); overworld copies and portals; worldgen mods per dimension; chunk eras. Settings: `config/divine_worldgen.json` (its rates written by the generator); test stages via `/divineworldgen stage`; `/divineworldgen survey` measures what generated. Tested with `tools\worldgen-test.ps1` and `tools\rates-test.ps1` | yes, once approved (D-022) | `docs/systems/worldgen.md` |
| `divine_tools` | dev only: the test kit (`/testkit`: the test player on the server, the client driver for `tools\client-test.ps1`) and the balance probe (`/divineprobe dump` for the balance toolkit, D-020). Until 2026-12-06 two mods, `divine_testkit` and `divine_probe` | never | `docs/guides/test-tools.md`, `docs/guides/balance-toolkit.md` |

Planned (D-040): `divine_scaling` (mob stats, the player's power, item stats; `docs/systems/scaling.md`) and `divine_patches` (fixes and tweaks to other mods, unrelated to stages), each created when its first feature is built.
