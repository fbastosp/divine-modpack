# `divine_patches`: fixes and tweaks to other mods

> **Status:** current · **Updated:** 2026-12-07
> **Scope:** `divine_patches`, built 2026-12-07: fixes and tweaks to other mods that have nothing to do with the stages (D-040, D-046). What it fixes, its switches, how each fix was tested, its limits.
> **Read when:** another mod misbehaves in a way that isn't about progression: a bug, a freeze, a leak, slowness, starting items its config can't switch off, a behaviour that must not run in one dimension (D-026). Code that makes another mod follow one of our rules stays with that rule's mod instead (`docs/systems/README.md`, section 1).
> **Decisions:** D-026, D-040, D-046. **Proposed (D-050, wording approved 2026-12-08):** everything written for one particular mod would live here, including adapters that split a mod's own way of doing things into named things our stage mods drive; first one planned: Chaos Persists' generator (D-049). Plan, and what moves here: `docs/systems/patches-adapters-plan.md`.

## 1. What it is
A mod of its own, so changes to other mods' code stay apart from the progression rules. Each fix is aimed at one mod and one behaviour, does nothing when that mod isn't installed, and has a switch.

**Settings:** `config/divine_patches.json`. Under `"fixes"`, each fix's switch, `true` or `false`: a fix is on unless set to `false`. When the file is missing the mod writes it with every fix on, and a line on what each does. Read when the game starts (restart to apply). Later the generator writes it from the design file, as it does the other mods' files (`docs/systems/README.md`, section 3).

The log says at the start which fixes are on (`divine_patches: 1 fix(es): chaospersists_saving_world_freeze on`), and each fix logs when it steps in.

## 2. The fixes
| Switch | Mod | What goes wrong | The fix |
|---|---|---|---|
| `chaospersists_saving_world_freeze` | Chaos Persists 0.9.2 | A server, or a single-player world, that stops while Chaos Persists is relighting a chunk can wait forever at "Saving world(s)". When the light engine has relit a chunk, Chaos Persists hands the last step (marking the chunk, sending it to players) to the server; while the server stops, that step runs at once on the light engine's own thread and asks for the chunk; if the chunk was already unloaded, loading it needs that same thread, and both wait on each other (a thread dump showed it). | While the server stops, that last step is left out: no player is left to send the chunk to, and the chunk is saved as it is. Logged each time. |

**Tested** (2026-12-07, test servers with Chaos Persists, our three other mods and its playtest design; a freeze is a server still at "Saving worlds" after 90 s). Stopped right after starting: with the fix, 6 of 6 saved, in 39 s; in the 3 of them with the log line, the moment came each time and the step was left out. Switched off, the moment came and the server froze. Stopped 3 s after starting: 3 of 3 saved with the fix (the moment came once, the step left out) and 3 of 3 with it off (the moment came once: the step ran on the light thread, and the server still saved, as the chunk was still loaded). Before the fix: 3 of 3 froze with our mods, 3 of 4 with Chaos Persists alone.

## 3. Where the code is
| File (`mods-src/divine_patches/src/main/java/divine/patches/`) | What |
|---|---|
| `DivinePatches` | the mod: the list of fixes, the switches (`on(id)`), the settings file |
| `mixin/ChaosPersistsSavingWorldMixin` | Chaos Persists' relight callback (`lambda$relightLoadedChunk$804` in `ChaosPersists`): the last step left out while the server stops |

## 4. Limits
- A fix names the code it changes in the other mod. A new version of that mod can move or rename it; the fix then stops applying, silently (fixes are optional, so the game still starts without the mod). Check every fix again when its mod is updated: the version each was written for is in the table.
- A switch turns the fix's effect off; its code stays loaded and does what the mod did.

## 5. Next
The candidates are in `docs/backlog.md` (`divine_patches`): starting items a mod's config can't switch off, the structure search, a mod's behaviour in one dimension.
