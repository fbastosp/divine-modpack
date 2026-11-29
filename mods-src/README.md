# mods-src/

Our own Forge 1.20.1 mods, one Gradle (Forge MDK) project per folder, mod ids `divine_<name>`.
Build: `tools\build-mod.ps1 <folder>` (portable Gradle 8.8, caches in `.cache\gradle-home`, D-021); the reobfuscated jar lands in `.cache\mods-build\`.

| Project | What | Ships? |
|---|---|---|
| `divine_probe` | dev-only data probe for the headless test server: `/divineprobe dump` exports stats, loot, recipes, spawns and boss trials for the balance toolkit (`docs/balance-toolkit.md`, D-020) | never |
