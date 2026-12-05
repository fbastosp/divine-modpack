# Mod intake: how a new mod gets evaluated

> **Status:** current · **Scope:** how a new mod is evaluated with `tools\intake.ps1`, and the report template.
> **Read when:** the owner proposes a mod. Reports go in `docs/mods/`; a rejected mod's report moves to `docs/archive/mods/`.

You name a mod (a CurseForge or Modrinth link, or just its name). I run it through this pipeline and come back with a report and a proposal for where it fits. Nothing enters `pack/` until you approve it.

**One command runs steps 1 to 6 and writes the report skeleton:** `tools\intake.ps1 <link | cf:slug | mr:slug> ... [-Batch <name>] [-Commands '<console command>', ...]`.
The first run, on 2026-11-28, was History Stages plus its dependency Lootr: fetch, atlas, decompile and a passing boot test in 67 s.

## Pipeline
| Step | What happens | Tool | Status |
|---|---|---|---|
| 1. Fetch | Resolve the 1.20.1 Forge file and its required dependencies from CurseForge or Modrinth into a scratch copy of the pack | packwiz (`tools\pw.ps1`) | ready |
| 2. Inspect | Content atlas: bosses, mobs, dimensions, structures and their spacing, gear, advancements, license, dependencies | `tools\scan.ps1` | ready |
| 3. Read the code | The source repo if public, otherwise decompiled with official names. Review the mixins and **list what the mod changes in vanilla** (mechanics, recipes, loot, mobs, files it rewrites), for the owner to judge (D-032), the configs, and risky patterns. For worldgen mods, note how they hook in (data, TerraBlender, Blueprint, code) and any code-side change that reaches every dimension, since `divine_worldgen` keeps each dimension to its own mods only for the ways it knows (D-025) | `tools\decompile.ps1` | ready |
| 4. Known bugs | The mod's issue tracker: open crashes, compatibility reports, maintenance activity | GitHub / Modrinth APIs | ready |
| 5. Boot test | Foundation plus the mod on the headless server with a fresh world: crashes, missing dependencies, errors | `tools\server.ps1` | ready |
| 6. Targeted checks | `/locate` its structures, summon its bosses, dump stats | `tools\server.ps1 -Commands` | ready |
| 7. Client check | You launch the dev instance (later: an automated headless client) | sync tool | waiting on the CurseForge profile |
| 8. Report | Written to `docs/mods/<mod>.md` using the template below | Claude | |

## Report template: `docs/mods/<slug>.md`
- **Verdict:** recommend / maybe / reject, in one line
- **Facts:** version, license, last update, downloads, dependencies, side (client / server / both)
- **What it adds:** bosses, mobs, dimensions, structures, gear, mechanics (from the atlas)
- **Quality:** boot test result, errors, mixins and what they touch, open issues, maintenance
- **Worldgen, per dimension** (worldgen mods only): how it adds or changes generation, and what `divine_worldgen` can keep out of dimensions that don't allow it (D-025)
- **Overlaps and conflicts** with mods already in the pack
- **Fit in the progression:** which act and stage, what gates it, what it unlocks, config changes needed for rarity and scarcity, integration hooks (recipes, loot, quests)
- **Against the principles:** adventure only, no bloat, integration, rarity, smooth difficulty, minimal convenience
