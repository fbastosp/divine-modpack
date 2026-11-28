# Backlog

Items marked **(you)** are the owner's; everything else is Claude's. Newest status at the top of each section.

## Now: M0, workspace and toolchain
- [x] Workspace, git repo, docs skeleton, reference copies of all notes (2026-11-28)
- [x] Content scanner `tools\scan.ps1`, plus a snapshot of the old instance in `analysis/`
- [x] Decompiler with readable Mojang names, `tools\decompile.ps1` (Vineflower 1.11.2 + SRG→official table, 63,880 names)
- [x] Forge 1.20.1-47.4.28 dedicated-server base installed in `.cache\servers\`
- [ ] **(you)** D-003 packwiz: say OK, then I build it and run `packwiz init` on `pack/`
- [ ] **(you)** D-007 EULA: say OK, then I write `tools\server.ps1` (sync pack → boot → report) and prove it on the empty pack
- [ ] **(you)** Connect Miro (claude.ai → Settings → Connectors → Miro). Then I transcribe the previous progression into `docs/progression/`
- [ ] **(you)** Create a CurseForge custom profile "Divine (Dev)" (Minecraft 1.20.1, Forge 47.4.28). Then I write `tools\sync-client.ps1`
- [ ] **(you)** Answer D-008 to D-011

## Next: M1, foundation
- [ ] Reconcile the foundation lists (Foundations mod list, Fantasia Foundations, Performance, Utility, the current instance) into `docs/modlist.md`: one row per mod, with conflicts flagged and a recommendation for each. Known conflicts: Embeddium + Chloride vs Xenon; EMI vs JEI; Connectivity vs Packet Fixer; Recipe Essentials vs Not Enough Recipe Book.
- [ ] **(you)** Approve the list
- [ ] Add the mods to `pack/`, mark client/server sides, boot-test the server, sync the client
- [ ] **(you)** Playtest; record an FPS/RAM baseline with spark
- [ ] Tag `v0.1.0-foundation`

## Later
- M2 progression framework (gating primitives, stages, quest skeleton)
- MDK workspace for custom mods in `mods-src/` (also provides decompiled Minecraft and Forge sources)
- Headless client boot test (HeadlessMC) to catch client-only crashes without you launching
- KubeJS typings (ProbeJS dump) so scripts are written against the real API
- Data dump of every entity's and item's stats for balancing
