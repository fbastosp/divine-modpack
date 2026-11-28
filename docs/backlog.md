# Backlog

Items marked **(you)** are the owner's; everything else is Claude's.

## Next session first
1. [x] GitHub repo created and pushed: https://github.com/fbastosp/divine-modpack (2026-11-28)
2. [x] Miro board imported into `docs/progression/previous-board.md` (597 items); Miro retired (D-012)
3. [x] Owner confirmed the transcription. The progression stays open (D-019)
4. Progression revision sessions with the owner: draft `docs/progression/progression.yaml` + map from the board, then iterate together. Claude brings alternative ideas (D-013, D-019)

5. **Next:** the owner presents 2 custom-mod ideas that touch the progression system; they may change the D-015 choice. First custom mod work: set up the MDK workspace in `mods-src/`.

## Now: M0, workspace and toolchain (nearly done)
- [x] Workspace, git repo, docs, reference copies of all notes
- [x] Content scanner `tools\scan.ps1`; snapshot of the old instance in `analysis/`
- [x] Decompiler with readable Mojang names, `tools\decompile.ps1` (Vineflower 1.11.2 + SRG→official table, 63,880 names)
- [x] packwiz built from source (approved via `/permissions`); `tools\pw.ps1`; `pack/` initialised (D-016)
- [x] `tools\server.ps1` headless test server synced from the pack. Verified: CurseForge fetch with auto-dependency, boot, in-game `/summon` checks, stray-jar cleanup
- [x] `tools\intake.ps1` one-command mod intake. First run: History Stages + Lootr, 67 s, boot passed with 0 errors
- [x] Dev client: Minecraft Launcher profile "Divine (Dev)" + `tools\sync-client.ps1` (D-017)
- [x] GitHub CLI 2.104.0 ready (portable)
- [x] Progression design format approved (D-014); all tech options surveyed in `docs/progression-tech.md`
- [ ] **(you)** Sign in to GitHub once: `gh auth login` (the steps are in the session handoff)
- [ ] **(you)** Pick the progression core (D-015), optionally after the bake-off below

## Next: M1, foundation
- [ ] D-015 bake-off: History Stages vs AStages, each with the same test stage (lock the Nether, a structure including world generation, a mob and an item; one boss kill unlocks it all); compare behaviour, setup effort, logs, performance
- [ ] History Stages code review: fill in `docs/mods/history-stages.md`
- [ ] Reconcile the foundation lists (Foundations mod list, Fantasia Foundations, Performance, Utility, the current instance) into `docs/modlist.md`: one row per mod, with conflicts flagged and a recommendation for each. Known conflicts: Embeddium + Chloride vs Xenon; EMI vs JEI; Connectivity vs Packet Fixer; Recipe Essentials vs Not Enough Recipe Book.
- [ ] **(you)** Approve the list
- [ ] Add the mods to `pack/`, mark client/server sides, boot-test the server, sync the client
- [ ] **(you)** Playtest in "Divine (Dev)"; record an FPS/RAM baseline with spark
- [ ] Tag `v0.1.0-foundation`

## Later
- M2 progression framework: `progression.yaml` → generator → stage files for the chosen core; stage-gating tests
- Difficulty scaling choice: L2Hostility vs Majrusz's Progressive Difficulty vs In Control! + KubeJS
- MDK workspace for custom mods in `mods-src/` (also provides decompiled Minecraft and Forge sources)
- Headless client boot test (HeadlessMC) to catch client-only crashes without you launching
- KubeJS API docs/typings (ProbeJS or KubeJS Offline)
- Data dump of every entity's and item's stats for balancing
- Config round-trip: detect configs changed in-game in the dev client and fold intentional changes back into `pack/`
- Mod evaluations of the owner's list of less-known mods (when that phase starts)
