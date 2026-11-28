# Backlog

Items marked **(you)** are the owner's; everything else is Claude's.

## Now: M0, workspace and toolchain
- [x] Workspace, git repo, docs skeleton, reference copies of all notes (2026-11-28)
- [x] Content scanner `tools\scan.ps1`, plus a snapshot of the old instance in `analysis/`
- [x] Decompiler with readable Mojang names, `tools\decompile.ps1` (Vineflower 1.11.2 + SRG→official table, 63,880 names)
- [x] Forge 1.20.1-47.4.28 dedicated-server base
- [x] `tools\server.ps1` headless test server (assemble → boot → RCON commands → stop → report). Verified 2026-11-28: bare Forge passes (36 s); Mowzie's Mobs without GeckoLib fails with "1 mandatory missing"; Mowzie's Mobs with GeckoLib passes (39 s)
- [x] Decisions D-003 and D-007 to D-013 recorded; Notion and Miro retired
- [x] Proposals written: progression format (D-014), tech stack (D-015), mod intake pipeline (`docs/mod-intake.md`)
- [x] packwiz built from source (owner approved the build via `/permissions`); `tools\pw.ps1` wrapper
- [x] `pack/` initialised: Divine 0.0.1, Minecraft 1.20.1, Forge 47.4.28; also accepts files tagged "1.20" (D-016)
- [x] `server.ps1` syncs from the pack (packwiz-installer, server side, incremental, stray jars removed). Verified: Mowzie's Mobs 1.8.2 fetched from CurseForge with GeckoLib auto-added; boot passed; `/summon` + `/data get` read the Wroughtnaut's health (40)
- [x] `tools\intake.ps1`: mod intake steps 1 to 6 in one command. First run: History Stages + Lootr, 67 s, boot passed with 0 errors
- [ ] History Stages code review: fill in `docs/mods/history-stages.md` (worldgen-lock mixins, KubeJS events, real command syntax, the 371 warnings)
- [ ] **(you)** Create a CurseForge custom profile "Divine (Dev)" (Minecraft 1.20.1, Forge 47.4.28). Then I write `tools\sync-client.ps1`
- [ ] **(you)** Create an empty GitHub repo (it can be public) and send me its URL. Then I add the remote and push
- [ ] Next session: import the old Miro board into `docs/progression/previous-board.md` (the connector loads on restart)
- [ ] **(you)** Approve or adjust D-014 (progression format) and D-015 (tech stack)

## Next: M1, foundation
- [ ] First intake: History Stages + Lootr, to confirm D-015
- [ ] Reconcile the foundation lists (Foundations mod list, Fantasia Foundations, Performance, Utility, the current instance) into `docs/modlist.md`: one row per mod, with conflicts flagged and a recommendation for each. Known conflicts: Embeddium + Chloride vs Xenon; EMI vs JEI; Connectivity vs Packet Fixer; Recipe Essentials vs Not Enough Recipe Book.
- [ ] **(you)** Approve the list
- [ ] Add the mods to `pack/`, mark client/server sides, boot-test the server, sync the client
- [ ] **(you)** Playtest; record an FPS/RAM baseline with spark
- [ ] Tag `v0.1.0-foundation`

## Later
- M2 progression framework: `progression.yaml` → generator → History Stages files; stage-gating tests
- MDK workspace for custom mods in `mods-src/` (also provides decompiled Minecraft and Forge sources)
- Headless client boot test (HeadlessMC) to catch client-only crashes without you launching
- KubeJS API docs/typings (ProbeJS or KubeJS Offline)
- Data dump of every entity's and item's stats for balancing
- Config round-trip: detect configs changed in-game in the dev instance and fold intentional changes back into `pack/`
