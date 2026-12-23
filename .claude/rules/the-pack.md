---
paths:
  - "pack/**"
  - "docs/modlist.md"
  - "docs/mods/**"
---

# What ships: `pack/`, the mod list, the mods' reports

`pack/` is what players get. Test servers and game folders are made from it and thrown away, so a setting found while playing comes back here, never stays in an instance.

- **Every change goes through `tools\pw.ps1`** (packwiz): add, remove, update, refresh. It pins each mod's version and fingerprint. Links or slugs work better than search terms.
- **A mod enters after its intake** (the `intake` skill) **and the owner's yes,** with a row in `docs/modlist.md`: what it is for, the principle it serves, its side, notes. Which mods are in the pack is his choice.
- **At most ten at a time,** each batch booted, one batch per commit: with more, a crash can't be traced to one.
- **One mod per job** (MP-20). A material or a gear line that repeats across mods is judged case by case (D-075). Between two of similar value: the Forge-native, better-kept one (D-074).
- **What each costs, against the budget** (about 8 GB for the game, 60 frames a second on average, on the owner's PC): memory and loading, the server's tick, the frame (MP-02). Try a heavy mod's settings before removing it (MP-23).
- **A performance mod is still a mod:** the same intake, and it stays only if a measurement shows it pays (MP-07).
- **Versions are updated one at a time** (MP-42). A mod our code hooks into gets `tools\hooked-boot.ps1` when it enters or changes version.
- **It is handed out** as CurseForge zips that packwiz exports.
- **Tools for us stay out** (profilers, probes, WorldEdit, `divine_tools`): the testing-only list of `docs/modlist.md`.
- **No jar enters the repo:** most mods are All Rights Reserved. The commit hook refuses one.
- **Scripts:** which tool edits recipes (KubeJS, CraftTweaker or our own) is open, the owner's choice in P1. If it is KubeJS: one concern per file, `kubejs/server_scripts/<area>/<topic>.js`, with a first line saying what it is for and its decision.

More on choosing mods: `docs/guides/modpack-principles.md`, section 6, and its checklists in section 17.
