# Decision log

Append-only. Ids are stable; decided entries are never rewritten, only superseded by new entries.
Format: **id · date · decision.** Why. (Alternatives.)

## Decided
- **D-001 · 2026-11-28 · Platform: Minecraft 1.20.1, Forge 47.4.28, Java 17.** Forge marks 47.4.28 "recommended" for 1.20.1, and 1.20.1 Forge is where nearly all the adventure mods live. The old instance ran 47.4.0. (Alternatives: 47.4.29 is newest but only 20 days old; NeoForge and newer Minecraft versions lack the mod ecosystem.)
- **D-002 · 2026-11-28 · Workspace: `Documents/Minecraft Project/Divine/`, a git repo; codename "Divine".** The final pack name stays open.
- **D-003 · 2026-11-28 · Pack-as-code with packwiz (approved by the owner).** Every mod becomes a small text file pinning its exact version, hash and source (CurseForge or Modrinth). Configs and scripts are plain files beside them, and git versions all of it. packwiz exports CurseForge and Modrinth packs and syncs servers and instances. It is built from official source with a portable Go inside `.cache/`. The auto-mode safety check blocks Claude from compiling it, so the owner runs the one-time build: `tools\setup.ps1 -WithPackwiz`.
- **D-004 · 2026-11-28 · Foundation first.** M1 holds only performance, fixes, utility, libraries and tooling. Content mods come only once M1 is stable.
- **D-005 · 2026-11-28 · The owner's originals are read-only.** Reference copies live in `docs/reference/`.
- **D-006 · 2026-11-28 · The "Eyes of Divine" instance is a reference, not the plan.** The owner says the final pack will change a lot. `analysis/` holds a snapshot of it.
- **D-007 · 2026-11-28 · Local headless test server: the owner accepted the Minecraft EULA** for automated boot tests and data dumps.
- **D-008 · 2026-11-28 · Playtesting happens on this PC,** in a CurseForge custom profile "Divine (Dev)" whose files Claude syncs from `pack/`. Don't update or modify mods from inside that profile; changes go through `pack/`.
- **D-009 · 2026-11-28 · Claude may commit and push whenever useful** (owner's standing permission).
- **D-010 · 2026-11-28 · Remote: GitHub; it doesn't need to be private.** Because the repo may be public: never commit mod jars, decompiled code, secrets or invite links. Commits use a neutral author email (`kico@divine.local`). Waiting on the owner to create the repo.
- **D-011 · 2026-11-28 · Notion is retired.** Its export lives in `docs/reference/notion-export/`; the repo docs replace it.
- **D-012 · 2026-11-28 · Miro is retired after a one-time import** of the previous progression board into `docs/progression/`. The import needs the Miro connector, which loads on the next Claude Code start.
- **D-013 · 2026-11-28 · Claude shares creative-direction work.** Claude analyses proposed mods (content, code, bugs) and proposes how they fit the progression; the owner decides.

- **D-016 · 2026-11-28 · Pack initialised with packwiz:** name Divine, version 0.0.1, Minecraft 1.20.1, Forge 47.4.28. The pack accepts files tagged "1.20" as well as "1.20.1", because many 1.20.1 mods on CurseForge are tagged only "1.20" (e.g. Paxi, NetherPortalFix).

- **D-014 · 2026-11-28 · Progression design format (approved by the owner).** `docs/progression/progression.yaml` is the spec, `map.md` is a Mermaid map generated from it, and the same spec generates the pack's gating files. Miro is not used for design anymore.
- **D-017 · 2026-11-28 · The dev client is an official Minecraft Launcher profile, "Divine (Dev)",** with game folder `Documents/Minecraft Project/Divine Dev/`, synced by `tools\sync-client.ps1`. **Supersedes D-008's CurseForge profile:** CurseForge has no command line, while the official launcher's profile file and the Forge client installer can be scripted. The owner asked Claude to set the profile up himself, so this needs no clicks from him. CurseForge remains the distribution format (exported zips).
- **D-018 · 2026-11-28 · GitHub through the official GitHub CLI** (portable, in `.cache\toolchain\gh\`). Public repo `divine-modpack`. Claude creates and pushes it after the owner's one-time `gh auth login`.

- **D-019 · 2026-11-28 · The previous Miro progression is a starting point, not the plan.** The owner confirmed the transcription. The progression stays open, to be revised together, and Claude should propose better ideas where they exist.

- **D-020 · 2026-11-29 · Balance data comes from a dev-only probe mod on the test server** (`mods-src/divine_probe`, never in `pack/`), driven by `tools\balance.ps1` and analysed offline by `tools/Balance.java` (`docs/balance-toolkit.md`). A Java mod rather than KubeJS scripts: it works on any mod set, KubeJS or not, survives mod crashes per entity, and can spawn, fight and kill bosses to measure real damage and drops. Raw dumps stay in `.cache\` (they contain mods' data files); only derived tables and reports are committed. (Alternatives: KubeJS dump scripts, which tie the tool to the pack's KubeJS version and its class filter; static jar reading, which misses configs, code-driven stats and drops.)
- **D-021 · 2026-11-29 · Our Forge mods build with a portable Gradle 8.8 and ForgeGradle 6** (the Forge 47.4.28 MDK's versions) through `tools\build-mod.ps1`, with every cache in `.cache\gradle-home`, never `%USERPROFILE%\.gradle`. Gradle comes checksum-verified from `tools\setup.ps1`; no wrapper jar is committed. One Gradle project per mod in `mods-src/`.
- **D-023 · 2026-11-29 · Overworld copies are reached by nether-style portals, one per copy** (the owner's design). Each copy's portal is a frame of its own block, lit with an item, both set per copy in `config/divine_worldgen.json`; it can be lit only in the overworld; its colour is configurable, light brown (`#C4A484`) by default. Built on Custom Portal API Reforged (MIT), pending its intake. (Alternatives: one shared portal with a selector; portals lightable in any dimension.) **Changed 2026-12-01 (the owner):** portals can be lit in any dimension, and the igniter item itself is the trigger (no fire). A portal lit inside its own copy, or walked through from it, leads back to the overworld.
- **D-024 · 2026-11-29 · The chunk-era hint is a line on the F3 screen** (the owner's pick). Each chunk records the stages unlocked when its land was decorated; the client shows "Divine era: ..." on F3. (Alternatives: an action-bar note when crossing into newer land; an item.)
- **D-025 · 2026-11-30 · Worldgen mods per dimension** (the owner's request: "a copy with tectonic, another with terralith, and the original modded one with no terralith nor tectonic"; "the mod should be able to do this with most worldgen mods"). Each dimension's worldgen is built as if only its allowed mods were installed, mechanism by mechanism:
  - **Data**: a copy's terrain, type and biome layout come from vanilla plus its allowed mods' data, copied under its own name; renamed noises are seeded by their original names. The main overworld's blacklist puts back the vanilla files those mods rewrote, but only the ones the overworld uses.
  - **Biome frameworks**: TerraBlender regions and Blueprint slices go to the dimensions that allow their mod.
  - **Biomes added in code** (Galosphere): left out of layouts that don't allow them.
  - **Code-side changes, per mod:**
    - Vanilla structures that YUNG's mods switch off come back where those mods are left out.
    - Tectonic's monument depth is undone outside its dimensions.
    - Its snow line too (the owner's pick, 2026-12-01: "a very specific one that impacts world generation logic"), on the server and on the client's screen.
  - Also fixed: Blueprint's slice order, which changed between restarts.
- **D-026 · 2026-12-01 · Mods' events and behaviours per dimension stay out of `divine_worldgen`** (the owner's call). Switching a mod's rules off per dimension in general (Born in Chaos's Halloween event, for example) is a grey area that could leave things half-working. `divine_worldgen` keeps to world generation. Where a specific mod's behaviour must not run in a dimension, that goes in a separate core mod of ours, written per behaviour. (Considered: a general switch on Forge's event listeners; a general switch on code patches.)

## Proposed, waiting on the owner
- **D-022 · `divine_worldgen`: one custom mod for progressive generation and overworld copies** (`docs/proposals/divine-worldgen.md`). Structures, features and natural spawns are gated by dimension and stage at generation time, configurable by mod, id or tag. Stages are read from the chosen core. It also adds vanilla overworld copies with their own seeds and whitelists, plus chunk eras for a player hint. Generation leaves the D-015 comparison; History Stages stays the current pick.
- **D-015 · Progression tech stack.** The owner is reviewing all the options in `docs/progression-tech.md`. History Stages is the current pick, AStages the main alternative. Proposed next step: a bake-off between the two on the test server.
