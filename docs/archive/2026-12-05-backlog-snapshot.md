# The backlog as it stood on 2026-12-05

> A complete, unedited copy of `docs/backlog.md` taken when the docs were reorganised (2026-12-05), so that no
> finished item, measurement or note was lost when the backlog was cut down to open work. Finished work since then
> is recorded in the worklogs next to this file. Paths inside are the ones in use on that day, updated only where a
> document moved.

---


Items marked **(you)** are the owner's; everything else is Claude's.

## Next session first
1. [x] GitHub repo created and pushed: https://github.com/fbastosp/divine-modpack (2026-11-28)
2. [x] Miro board imported into `docs/progression/previous-board.md` (597 items); Miro retired (D-012)
3. [x] Owner confirmed the transcription. The progression stays open (D-019)
4. Progression revision sessions with the owner: draft `docs/progression/progression.yaml` + map from the board, then iterate together. Claude brings alternative ideas (D-013, D-019)

5. [x] Balance toolkit (`tools\balance.ps1`, `docs/guides/balance-toolkit.md`, D-020) and the first report on the previous board: `analysis/balance/previous-board-report.md` (2026-11-29)
6. [x] The owner's 2 mod ideas (progressive generation, vanilla overworld copies): research and proposal `docs/systems/worldgen.md` (D-022). The prototype is built and passes (`analysis/worldgen/wgtest.md`, 2026-11-29)
7. **Next, `divine_worldgen`:**
   - [x] spawn design fixed (the owner's catch): while a mod is locked, spawn lists are rebuilt as if it weren't installed, before the pick; verified equal to an uninstalled world in all 10 biomes tested (`docs/systems/worldgen.md`, "Spawn design"; 2026-11-29);
   - [x] bug fixed: the rules loaded after Minecraft generated a new world's spawn area, so the land where players start ignored every lock. They now load at "server about to start", and the stages when the overworld loads; tested on a fresh world's spawn area (`analysis/worldgen/wgtest-spawn-area.md`, 2026-11-29). The spawn-list rebuild costs about 1.4 ms per biome;
   - performance phase note: with the old instance's mods, a new world's spawn area takes 69 s to generate on this PC;
   - [x] a locked structure appears after its unlock, in new land; locked structures are hidden from `/locate`, maps and eyes of ender, whose searches would otherwise erase their future spots (`analysis/worldgen/wgtest-structures.md`, 2026-11-29);
   - [x] overworld copies, prototype: from config, frozen vanilla terrain, own seed, whitelist, decorations and spawns from pristine vanilla plus the allowed mods; `/divineworldgen tp <copy>` for testing (`analysis/worldgen/wgtest-copies.md`, 2026-11-29);
   - [x] copies, the rest: whitelisting a TerraBlender biome mod per mod (BWG without Quark), vanilla structures with vanilla's own biome rules (mansions, villages), mobs that generation brings in filtered in every dimension; `/divineworldgen structure <id>` explains a structure's presence (2026-11-29). Known limit: blocks in vanilla structure pieces a mod rewrote;
   - [x] chunk eras (D-024): recorded per chunk, shown on F3; server side tested (`analysis/worldgen/wgtest-eras.md`). **(you)** check the F3 line in the dev client;
   - [x] portals (D-023) on Custom Portal API Reforged (intake: `docs/archive/mods/custom-portal-api-reforged.md`): one per copy, frame and igniter and colour from config, lit in the overworld; tested on the server (2026-11-29). **(you)** try one in the dev client;
   - [x] worldgen mods per dimension (D-025; the owner's request: a Tectonic copy, a Terralith copy, a main overworld with neither; "most worldgen mods"), handled by mechanism (`docs/systems/worldgen.md`, "Worldgen mods per dimension"; `analysis/worldgen/wgtest-terrain.md`, 2026-11-30):
     - data rewrites (Terralith, Tectonic);
     - TerraBlender regions and Blueprint slices;
     - biomes added in code (Galosphere);
     - vanilla structures YUNG's mods switch off in code;
     - Tectonic's monument depth.
     
     - Tectonic's snow line (2026-12-01, server and client; **(you)** look at rain and snow on high hills once Tectonic is in a client you can run).
     
     - [x] compatibility run of the old instance's worldgen mods and the five fixes it called for (D-029, D-030; `analysis/worldgen/compat-summary.md`, 2026-12-02). **Postponed by the owner (2026-12-02), to pick up later:** the full-instance regression after the fixes (also the only test of the Waystones fix), a regression pass over mods that passed before, the second pass for 35 mods whose content wasn't at the test places, and the open items in the summary (Dungeons Plus tower, single spawn-list differences);
     
     Also fixed: Blueprint's slice layout changed at every restart. Mods' events and behaviours per dimension are out of this mod's scope (D-026): a separate core mod, per behaviour, when needed. Open: Mods that generate in code (D-027): a left-out mod's blocks and creatures are kept out by what is placed, and a copy answers "the overworld" to its allowed mods' own rules; Chaos Persists' own generator in a copy still needs a fix aimed at it.
     - [x] a copy's own decorations (2026-12-01): vanilla biomes, features and carvers a mod rewrote (Terralith's plains) are that copy's mods' versions; colours and weather stay shared;
     - Lithostitched's additions in Tectonic's copy (unchecked);
     - explorer maps and `/locate` in copies follow the shared structure tags and mods' command redirects;
     - existing worlds untested;
   - then wire in the core's stages after D-015 (now a three-way bake-off: History Stages, AStages, our own core; `docs/archive/core-tech-options.md`).

## Now: M0, workspace and toolchain (nearly done)
- [x] Workspace, git repo, docs, reference copies of all notes
- [x] Content scanner `tools\scan.ps1`; snapshot of the old instance in `analysis/`
- [x] Decompiler with readable Mojang names, `tools\decompile.ps1` (Vineflower 1.11.2 + SRG→official table, 63,880 names)
- [x] packwiz built from source (approved via `/permissions`); `tools\pw.ps1`; `pack/` initialised (D-016)
- [x] `tools\server.ps1` headless test server synced from the pack. Verified: CurseForge fetch with auto-dependency, boot, in-game `/summon` checks, stray-jar cleanup
- [x] `tools\intake.ps1` one-command mod intake. First run: History Stages + Lootr, 67 s, boot passed with 0 errors
- [x] Dev client: Minecraft Launcher profile "Divine (Dev)" + `tools\sync-client.ps1` (D-017)
- [x] GitHub CLI 2.104.0 ready (portable)
- [x] Balance toolkit: client-only detection (`tools/Sides.java`), probe mod `divine_probe` (stats, loot, recipes, spawns, boss arena and kill trials, datapack bosses), analyzer `tools/Balance.java`, stage files. First run on the old instance: 150 server jars, 1,049 living entities, 143 boss trials, 0 crashes
- [x] MDK workspace: portable Gradle 8.8 + ForgeGradle 6, `tools\build-mod.ps1`, caches in `.cache\gradle-home` (D-021)
- [x] Progression design format approved (D-014); all tech options surveyed in `docs/archive/core-tech-options.md`
- [ ] **(you)** Sign in to GitHub once: `gh auth login` (the steps are in the session handoff)
- [x] Progression core picked (D-015, 2026-12-02): our own `divine_core`
- [x] Design `docs/archive/2026-12-06-core.md` approved by the owner (2026-12-02); question 4 (who owns rates and attributes) stays open, to brainstorm

## Next: M1, foundation
- [x] Test tools (2026-12-04, `docs/guides/test-tools.md`): a test player for the headless server and an automated client test with JEI inspection, screenshots and frame times. First scripted test: `tests/client/jei-stage.json` (passes)
- [ ] **Open:** Alex's Mobs gives its guide book to new players before its stage (found by the test tools). Starting items of locked mods need handling at the source (D-033)
- [x] The pause when a stage opens (2026-12-05): measured in the old instance at 4.2 s the usual way; the quiet viewer (option D, `docs/archive/core-recipe-viewer-options.md`) brings it to 0.1 s. Built behind `"quiet_viewer": true`, chosen by the owner as the way forward. Tied to JEI 15.20's start-up code
- [x] The stray brewing page in the old instance (2026-12-05): it was the background check not having reached it yet; closed by finishing the check when a screen opens. The trace also found 55 Just Enough Breeding pages showing, fixed
- [x] Opening the inventory right after joining a large world waited up to 4.3 s for the JEI page check (2026-12-05): JEI's own pages are now judged without laying each one out; 0.35 s in the old instance
- [x] One stage bringing 65 mods at once in the old instance (2026-12-05, `tests/client/big-all.json`, design `docs/progression/test-design-everything.yaml`): nothing locked visible before, Fabric mods through Sinytra Connector caught like any other (rules go by mod id); 450 locked items outside JEI's list hidden from tag slots; pages coming back 4.2 s -> 0.25 s of work (JEI's removeAll was searching a list per page) and never hurried by a screen opening (the owner hit a 2.9 s freeze)
- [x] The owner's freeze when opening the inventory right after a big stage (2026-12-05): JEI tells its on-screen list about every entry brought back, one by one, and the list sorts all 22,000 entries each time (3 ms an entry with the inventory open; 3.4 s reproduced). All but one are now taken off JEI's hidden record silently first, so it refreshes once: 0.18 s. The tests had never opened the inventory near the kill; they do now (`big-all-open.json` one second after, `big-all-held.json` already open, right after joining, after /reload), each with a frame limit. Baseline without our mods (`big-join-baseline.json`): the first inventory opening after joining costs 0.41 s in that pack by itself
- [ ] Rule for every client change: measure with the inventory closed, open, and opened right after, on the large pack, before handing a build to the owner
- [x] Each recipe's stages are worked out once, when the rules or tags load (2026-12-05). In the old instance with 65 mods behind one kill the server's recipe step at the opening went from 0.15-0.27 s to 0.02 s and the client's from 0.26 s to 0.10 s. It did nothing at first: a player in their own world is sent the rules the game already holds, and receiving them threw the memory away; the same rules arriving again now change nothing
- [ ] The frame at the kill is about 0.3 s when a stage brings 65 mods (0.06 s for one mod): entries back in JEI's list 0.11 s, the client's recipe list 0.10 s, the recipe book 0.05 s. Polish; a real stage is far smaller
- [ ] **Open:** locking BetterEnd/BetterNether worldgen (Fabric, through Connector) boots and runs, but the Nether and End were not surveyed
- [ ] Build `divine_core` in the order of `docs/archive/2026-12-06-core.md`: steps 1 (stages), 2 (triggers, generator) and 3 (recipes; server side) done 2026-12-02; next is step 4 (loot and trades)
- [ ] Reconcile the foundation lists (Foundations mod list, Fantasia Foundations, Performance, Utility, the current instance) into `docs/modlist.md`: one row per mod, with conflicts flagged and a recommendation for each. Known conflicts: Embeddium + Chloride vs Xenon; EMI vs JEI; Connectivity vs Packet Fixer; Recipe Essentials vs Not Enough Recipe Book.
- [ ] **(you)** Approve the list
- [ ] Add the mods to `pack/`, mark client/server sides, boot-test the server, sync the client
- [ ] **(you)** Playtest in "Divine (Dev)"; record an FPS/RAM baseline with spark
- [ ] Tag `v0.1.0-foundation`

## Later
- M2 progression framework: `progression.yaml` → generator → stage files for the chosen core; stage-gating tests
- Difficulty scaling choice: L2Hostility vs Majrusz's Progressive Difficulty vs In Control! + KubeJS
- Headless client boot test (HeadlessMC) to catch client-only crashes without you launching
- KubeJS API docs/typings (ProbeJS or KubeJS Offline)
- **Performance phase** (the owner's goal: everything optimized, on an old PC; i7-8750H, 16 GB). Starting points from the balance runs on the old instance (150 server jars):
  - Boot takes 140-166 s to "Done", and every boot logs about 520 ERROR lines: 278 from a server-side mod loading the client class `BlockModel`, 80 from Frostiful through Sinytra Connector, and BetterX's jar scanner.
  - The server used 3.5-4.5 GB of its 6 GB heap.
  - The only lag warnings came from the probe's own dump, so they aren't gameplay data.
  - Still unmeasured: client FPS, world generation speed, tick time in normal play. Tools to use: spark, plus the M1 FPS/RAM baseline.
- Balance toolkit v2: a player-like arena target (a fake player in the world) so bosses that only attack players get measured; hit distributions, not just median and max; chest loot tied to structures and their dimensions; damage caps and immunity phases read from configs; run it on `pack/` once content lands, and diff runs to see what a config change did
- Config round-trip: detect configs changed in-game in the dev client and fold intentional changes back into `pack/`
- Mod evaluations of the owner's list of less-known mods (when that phase starts)
- If Biome Makeover is considered: its Adjudicator hung the test server once (endless loop in `MimicPhase.onEnterPhase`, fought outside its mansion room, 2026-11-29). Check whether it can happen in its real arena
