# mods-src/

Our own Forge 1.20.1 mods, one Gradle (Forge MDK) project per folder, mod ids `divine_<name>`.
Build: `tools\build-mod.ps1 <folder>` (portable Gradle 8.8, caches in `.cache\gradle-home`, D-021); the reobfuscated jar lands in `.cache\mods-build\`.

| Project | What | Ships? |
|---|---|---|
| `divine_worldgen` | **prototype** (D-022): structures, features (ores, plants, decorations) and natural spawns gated by stage and dimension while land generates; rules by mod, id, glob or tag in `config/divine_worldgen.json`; test stages via `/divineworldgen stage`; `/divineworldgen survey` measures what generated. Tested with `tools\worldgen-test.ps1` | not yet (needs approval) |
| `divine_probe` | dev-only data probe for the headless test server: `/divineprobe dump` exports stats, loot, recipes, spawns and boss trials for the balance toolkit (`docs/guides/balance-toolkit.md`, D-020) | never |
