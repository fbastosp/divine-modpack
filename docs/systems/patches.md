# `divine_patches`: fixes and tweaks to other mods

> **Status:** current · **Updated:** 2026-12-11
> **Scope:** `divine_patches`, built 2026-12-07: fixes and tweaks to other mods that we'd want even if our progression didn't exist (D-040, D-046, D-050). What it fixes, its switches, how each fix was tested, its limits.
> **Read when:** another mod misbehaves in a way that isn't about progression: a bug, a freeze, a leak, slowness, two mods clashing, starting items its config can't switch off, a behaviour that must not run in one dimension (D-026). Code that makes one of our features work with another mod stays in that feature's mod, in its folder for that mod (D-050; every piece: `docs/systems/README.md`, section 6).
> **Decisions:** D-026, D-040, D-046, D-050, D-052, D-053.

## 1. What it is
A mod of its own, so changes to other mods' code stay apart from the progression rules. Each fix is aimed at one mod and one behaviour, does nothing when that mod isn't installed, and has a switch.

**One folder per mod it fixes** (`fixes/<mod>/`, D-050): the folder holds everything `divine_patches` knows about that mod: a class that declares its fixes (each fix's switch and what it does) and its hooks into the mod's code (`mixin/`, with the folder's own mixin settings, `divine/patches/fixes/<mod>/mixins.json`). The general class, `DivinePatches`, names no mod: Forge finds each folder's class as the game loads, the folder declares its fixes, and the settings are read once every fix is known. The build lists every folder's mixin settings in the jar by itself, so a new folder needs no line elsewhere.

**Settings:** `config/divine_patches.json`. Under `"fixes"`, each fix's switch, `true` or `false`: a fix is on unless set to `false`. When the file is missing the mod writes it with every fix on, and a line on what each does; a file written before a fix existed gets that fix's switch added, on (and the log says so). Read at mod setup (restart to apply). Later the generator writes it from the design file, as it does the other mods' files (`docs/systems/README.md`, section 3).

The log says at mod setup which fixes are on (`divine_patches: 2 fix(es): blueprint_slice_order on, chaospersists_saving_world_freeze on`), and each fix logs when it steps in.

## 2. The fixes
| Switch | Mod | What goes wrong | The fix |
|---|---|---|---|
| `chaospersists_saving_world_freeze` | Chaos Persists 0.9.2 | A server, or a single-player world, that stops while Chaos Persists is relighting a chunk can wait forever at "Saving world(s)". When the light engine has relit a chunk, Chaos Persists hands the last step (marking the chunk, sending it to players) to the server; while the server stops, that step runs at once on the light engine's own thread and asks for the chunk; if the chunk was already unloaded, loading it needs that same thread, and both wait on each other (a thread dump showed it). | While the server stops, that last step is left out: no player is left to send the chunk to, and the chunk is saved as it is. Logged each time. |
| `blueprint_slice_order` | Blueprint 7.1.3 (the library of Atmospheric, Environmental and the other Abnormals biome mods) | Blueprint picks a dimension's biome slice by walking its slices in list order, and builds that list in a hash order that changes every time the game starts: the same world lays its slices' biomes out differently after a restart, and new land can meet old land at a seam. Found with the overworld copies' tests (2026-12-01); in `divine_worldgen` until 2026-12-08 (D-050). | The slices are put in a fixed order (by id) as soon as the biome source is made; nothing before that depends on their order. Logged once. |

**Tested.**
- `chaospersists_saving_world_freeze` (2026-12-07, test servers with Chaos Persists, our three other mods and its playtest design; a freeze is a server still at "Saving worlds" after 90 s). Stopped right after starting: with the fix, 6 of 6 saved, in 39 s; in the 3 of them with the log line, the moment came each time and the step was left out. Switched off, the moment came and the server froze. Stopped 3 s after starting: 3 of 3 saved with the fix (the moment came once, the step left out) and 3 of 3 with it off (the moment came once: the step ran on the light thread, and the server still saved, as the chunk was still loaded). Before the fix: 3 of 3 froze with our mods, 3 of 4 with Chaos Persists alone. **Again in its folder (2026-12-08):** stopped right after starting, 3 of 3 saved in 39 to 41 s, the moment came twice and the step was left out; switched off, 2 of 2 froze (killed after 90 s), the step run on the light thread each time; 0 errors.
- `blueprint_slice_order` (2026-12-08, `tools\worldgen-1to1.ps1 -Mods environmental`: three fresh worlds, each a new start of the game, with Environmental, Blueprint and our mods). With the fix: a copy allowing Environmental has the same biomes as Environmental's own overworld in every column of 294 chunks at six places, its blocks 0.184% different where the world differs from itself by 0.134% (`analysis/worldgen/onetoone-environmental.md`). Switched off: the copy has other biomes in 20,062 columns, and the world differs from itself by 0.395% (`onetoone-sliceorder-off-environmental.md`): the layout changes with every start.

## 3. Where the code is
Its hooks are optional (`require = 0`: a fix never stops a player's game) and say `expect = 1` (D-053: a fix that no longer applies stops our test boots; section 4). The Chaos Persists fix wraps the call it changes (`@WrapOperation`; MixinExtras, bundled in the jar, D-052), so another mod wrapping the same call chains with it. Version 1.0.1 since 2026-12-11.

| File (`mods-src/divine_patches/src/main/`) | What |
|---|---|
| `java/divine/patches/DivinePatches` | the mod: the fixes the folders declare, the switches (`on(id)`), the settings file |
| `java/divine/patches/fixes/chaospersists/` | `ChaosPersistsFixes` (its fix, declared); `mixin/ChaosPersistsSavingWorldMixin`: Chaos Persists' relight callback (`lambda$relightLoadedChunk$804` in `ChaosPersists`), the last step left out while the server stops |
| `java/divine/patches/fixes/blueprint/` | `BlueprintFixes` (its fix, declared); `mixin/BlueprintSliceOrderMixin`: Blueprint's `ModdedBiomeSource`, its slices sorted when it is made |
| `resources/divine/patches/fixes/<mod>/mixins.json` | each folder's mixin settings, listed in the jar by the build |

## 4. Limits
- A fix names the code it changes in the other mod. A new version of that mod can move or rename it; the fix then stops applying. In a player's game that is silent (fixes are optional, so the game still starts, with or without the mod); in our tests it is an error: every test server and test client starts with Mixin's injection count on (`-Dmixin.debug.countInjections=true`), under which a hook that expected to apply and didn't stops the start (D-053; `expect = 1` on every hook). Check every fix again when its mod is updated: the version each was written for is in the table, and its test in the index (`docs/systems/README.md`, section 6).
- The Chaos Persists fix hooks a method whose name Chaos Persists' compiler made up (`lambda$relightLoadedChunk$804`: a callback, numbered by its place among the mod's callbacks), so any rebuild of the mod can renumber it (C-18). No sturdier spot exists: the call it changes sits inside that callback. It is the fix most likely to stop applying at an update.
- A switch turns the fix's effect off; its code stays loaded and does what the mod did.

## 5. Next
The candidates are in `docs/backlog.md` (`divine_patches`): starting items a mod's config can't switch off, the structure search, a mod's behaviour in one dimension.
