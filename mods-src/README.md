# mods-src/

Our own Forge 1.20.1 mods: one Gradle project (Forge MDK) per folder, mod ids `divine_<name>`. **What each owns and never contains, and where code for another mod goes: `docs/systems/README.md`** (D-040, D-050).

Build: `tools\build-mod.ps1 <folder>` (portable Gradle 8.8, caches in `.cache\gradle-home`, D-021), unit tests included; the finished jar lands in `.cache\mods-build\`. Build `divine_stage` first when it changed: the others compile against it.

| Project | In a few words | Ships? | How it works |
|---|---|---|---|
| `divine_stage` | the stages: what opens each, what belongs to each, which are open | yes | `docs/systems/stage.md` |
| `divine_unlocks` | what a player can make, find, trade and look up follows the stages | yes | `docs/systems/unlocks.md` |
| `divine_worldgen` | what generates and spawns follows the stages, and how often; overworld copies and their portals | yes | `docs/systems/worldgen.md` |
| `divine_scaling` | how strong mobs and the player are, from the start and by stage, and items, once and for all (what mobs and items do beyond their stats: being built) | yes | `docs/systems/scaling.md` |
| `divine_patches` | fixes and tweaks to other mods and to the game, one switch each | yes | `docs/systems/patches.md` |
| `divine_tools` | the test kit (the test player, the client driver) and the balance probe | never | `docs/guides/test-tools.md`, `docs/guides/balance-toolkit.md` |
