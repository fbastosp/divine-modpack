# Backlog

> **Status:** current · **Updated:** 2026-12-06
> **Scope:** open work only, by system and milestone. Items marked **(you)** are the owner's; everything else is Claude's.
> **Not here:** finished work (worklogs in `docs/archive/`; the complete backlog up to 2026-12-05, with every measurement, is `docs/archive/2026-12-05-backlog-snapshot.md`); how each system works and where it stands (`docs/systems/<name>.md`).

## Next session first
1. **(you)** The decisions step 4 left (`docs/systems/core.md`, section 15): merchants that keep their own trade lists, and the version of a table that stands in for a locked mod's.
2. **(you)** The split of our mods (below, under "Waiting on the owner"). If it goes ahead now, the refactor comes before steps 5 to 8.
3. Then the next step that doesn't wait on a brainstorm: step 7 (the checker, with the leak check) or step 8 (advancement tabs of locked mods), the owner's pick.
4. **(you)** Playtest step 4's trades in the dev client (set up 2026-12-05: the old instance's 173 jars and settings, our build, the 65-mod design: `tools\sync-client.ps1 -ExtraMods <the old instance's jars and ours> -ConfigFrom "..\Eyes of Divine (Copy)" -ExtraConfig .cache\progression\all\config\divine_core.json, .cache\progression\all\divine_worldgen.json`). In a new world with cheats on: `/divine trades "minecraft:cartographer" 2` and `5` (each possible trade, in or out), villagers and wandering traders summoned before and after a zombie kill opens `first_blood`, `/divine nets`. Avoid cartographers at levels 2 and 3 there: their map search can freeze the game for minutes (the open problem in the performance phase). D-038 to see too: a villager summoned before the kill and first opened after it offers a pick from the opened lists; one opened before the kill keeps its trades.

## Waiting on the owner **(you)**
- D-038 (villagers whose trades no player has seen pick again after a stage opens) may be revisited: the owner, 2026-12-06. Treat it as open to change.
- The split of our mods by responsibility (the owner's proposal, 2026-12-06, reviewed by Claude): `divine_stage` (today's `divine_core` renamed: the stages, what opens each, what belongs to each, which are open); followers that ask it: `divine_unlocks` (recipes, the viewer, loot, trades, enchantments, nets; later loot by stage and advancement tabs), `divine_worldgen` (which drops its own copy of what belongs to each stage) and a proposed `divine_scaling` (mob stats, player power, vanilla's local difficulty); a mod for fixes and tweaks to other mods unrelated to stages (the `divine_patches` planned by D-026; the owner proposes the name `divine_core`); and `divine_tools`, dev only (the generator, the test player and the balance probe merged, intake, sync). Open: the split itself (six mods, or five with scaling inside unlocks), the fixes mod's name, chunk eras (Claude: stay in `divine_worldgen`; the owner suggested `divine_stage`), and when (Claude: now, before steps 5 to 8). Nothing moves until he decides; then a decision, and `CLAUDE.md`, the systems' documents, the tools and the tests follow the new names.
- Brainstorm: who owns rates and attributes, ours or existing mods or both (`docs/systems/core.md`, section 9); and whether vanilla's local difficulty (mobs' gear and enchantments rising with world age and time spent in a chunk) is tied to stages, as D-039's "stages only" suggests.
- Brainstorm: the guidance system (minimalist; postponed by the owner 2026-12-02).
- Progression revision sessions: draft `docs/progression/progression.yaml` and its map from the previous board, then iterate together. Claude brings alternative ideas (D-013, D-019).
- Mod-list decisions that the stage work depends on: EMI or JEI; which JEI version (the quiet viewer's patch is tied to JEI 15.20; Just Enough Breeding 3.1.2 needs a newer JEI).
- Check in the dev client, when convenient: the chunk-era line on F3 (D-024); a portal to an overworld copy (D-023); rain and snow on high hills once Tectonic is in a client you can run (D-025).
- Sign in to GitHub once: `gh auth login` (the steps are in the session handoff).

## `divine_core` (the stage core, D-015)
How it works and where it stands: `docs/systems/core.md`.
- [ ] **(you)** Merchants that keep their own trade lists (Goblin Traders, Ice and Fire's myrmex, Rediscovered's pigmen, Blue Skies' Gatekeeper): today the net at the trading screen removes a locked offer, so such a merchant can show one offer fewer than without the locked mod. Taking locked trades out of their lists before the pick needs one hook aimed at each mod (an exception to E-05, the owner's call). Their lists hold only their own and vanilla items in the old instance, so nothing is caught today.
- [ ] **(you)** Answer 1's stand-in table gets what other mods add through Forge's load event, but not changes made outside it (KubeJS editing table files, PuzzlesLib's and Blueprint's own loot changes, what open Fabric mods add through Fabric's loot event, which runs once when the tables load). Accept, or look for a general way (`docs/systems/core.md`, section 15). In the old instance it makes no difference: the stand-ins match a world without the locked mods item by item (Quark's 17 glass tables, the 65-mod design's 22 tables), and its KubeJS scripts change no loot.
- [ ] The absence test: put the test player on fixed coordinates in every world, not on each world's spawn (which sat 3 blocks apart between worlds whose mods differ, T-14). Every comparison passed as it is.
- [ ] Trades a locked mod's code builds from vanilla's own kinds of trade with vanilla items: the record of whose code built a thing (used for loot entries since 2026-12-05, E-10) could tell them apart too. Not built: no mod in the old instance does it, and vanilla builds its own trade lists in code, which needs care.
- [ ] Steps 5 to 8, in the order of `docs/systems/core.md`: values that change with the stage (attributes, rates), the checker with its leak audit, advancement tabs.
- [ ] Dungeon spawners: Forge lets mods add their mobs to vanilla dungeon spawners (`DungeonHooks`); no mod in the old instance does (checked 2026-12-05). If a mod in the pack ever does, its mob would appear in vanilla dungeons while locked: a check for the checker (step 7), and a fix in `divine_worldgen`'s spawn handling.
- [ ] A locked mod's villager profession whose job block is a vanilla block could still be taken by villagers (none in the old instance: Blue Skies, Ice and Fire and Prehistoric Fauna use their own blocks). For the checker (step 7) to flag.
- [ ] **Open:** Alex's Mobs gives its guide book to new players before its stage (found by the test tools); in the owner's playtest of 2026-12-05 Unearthed Journey gave its Journey Guide at joining, with "[Unearthed Journey!]" and "[Ice and Fire]" announced as advancements (step 8's ground). Starting items of locked mods need handling at the source (D-033). The owner's direction (2026-12-06): switch them off in each mod's own config; where a config can't, a per-mod fix in our mod for fixes and tweaks to other mods (in the proposed split, `divine_core`).
- [ ] The frame at the kill is about 0.3 s when a stage brings 65 mods (0.06 s for one mod): entries back in JEI's list 0.11 s, the client's recipe list 0.10 s, the recipe book 0.05 s. Polish; a real stage is far smaller.
- [ ] On a dedicated server's players, the memory of each recipe's stages is still dropped at every stage change (our own "tags updated" signal reaches the tag listener). Correct, only slower; not yet measured on a dedicated server.
- [ ] The quiet viewer's patch and the two places that reach into JEI's hidden record are tied to JEI 15.20 (D-034); redo and re-test for whichever JEI version the pack settles on.

## `divine_worldgen` (progressive generation and overworld copies, D-022)
How it works and where it stands: `docs/systems/worldgen.md`.
- [ ] **(you)** Brainstorm, postponed by the owner (2026-12-05): biome mods and stages. For now a mod's biomes are not locked by stage (D-035, provisional). Why a biome can't simply be locked, and the options: `docs/systems/worldgen.md`, section 14; surveys `analysis/worldgen/wgnether.md`, `wgend.md`.
- [ ] The design checker (step 7 of the core) should refuse a design that puts a biome-adding mod's world generation behind a stage, while D-035 stands.
- [ ] **Postponed by the owner (2026-12-02), to pick up later:** the full-instance regression after the five fixes (also the only test of the Waystones fix), a regression pass over mods that passed before, the second pass for 35 mods whose content wasn't at the test places, and the open items in `analysis/worldgen/compat-summary.md` (Dungeons Plus tower, single spawn-list differences).
- [ ] Mods that generate in code (D-027): a left-out mod's blocks and creatures are kept out by what is placed, and a copy answers "the overworld" to its allowed mods' own rules. Limits still open: vanilla blocks a left-out mod's code places aren't caught.- [ ] Lithostitched's additions in Tectonic's copy (unchecked).
- [ ] Explorer maps and `/locate` in copies follow the shared structure tags and mods' command redirects (unchecked).
- [ ] Existing worlds untested.
- Mods' events and behaviours per dimension are out of this mod's scope (D-026): a separate core mod, per behaviour, when needed.

## M1, foundation
- [ ] Reconcile the foundation lists (Foundations mod list, Fantasia Foundations, Performance, Utility, the current instance) into `docs/modlist.md`: one row per mod, with conflicts flagged and a recommendation for each. Known conflicts: Embeddium + Chloride vs Xenon; EMI vs JEI; Connectivity vs Packet Fixer; Recipe Essentials vs Not Enough Recipe Book.
- [ ] **(you)** Approve the list
- [ ] Add the mods to `pack/`, mark client/server sides, boot-test the server, sync the client
- [ ] **(you)** Playtest in "Divine (Dev)"; record an FPS/RAM baseline with spark
- [ ] Tag `v0.1.0-foundation`

## Later
- M2 progression framework: `progression.yaml` → generator → the core's config (`tools\progression.ps1` does this for the test designs today); stage-gating tests
- Difficulty scaling choice: L2Hostility vs Majrusz's Progressive Difficulty vs In Control! + KubeJS
- Headless client boot test (HeadlessMC) to catch client-only crashes without you launching
- KubeJS API docs/typings (ProbeJS or KubeJS Offline)
- **Performance phase** (the owner's goal: everything optimized, on an old PC; i7-8750H, 16 GB). Starting points from the balance runs on the old instance (150 server jars):
  - Boot takes 140-166 s to "Done", and every boot logs about 520 ERROR lines: 278 from a server-side mod loading the client class `BlockModel`, 80 from Frostiful through Sinytra Connector, and BetterX's jar scanner.
  - The server used 3.5-4.5 GB of its 6 GB heap.
  - The only lag warnings came from the probe's own dump, so they aren't gameplay data.
  - With the old instance's mods, a new world's spawn area takes 69 s to generate on this PC.
  - In the client, JEI takes about 9 s and then about 5 s to start when joining a world with the old instance's mods (it starts twice), and the first inventory opening after joining costs 0.41 s without our mods (`tests/client/big-join-baseline.json`).
  - Still unmeasured: client FPS, world generation speed, tick time in normal play. Tools to use: spark, plus the M1 FPS/RAM baseline.
  - **Open problem (the owner, 2026-12-05): the structure search.** A cartographer levelling up stalls the server in the old instance: its map trades search for a structure, and every candidate spot samples biomes through Blueprint and TerraBlender (one search ran over 15 minutes in the step-4 test before it was stopped; the shipwreck map loot table took 3.2 s per roll). It is the same search as `/locate` (the chunk generator's `findNearestMapStructure`), which the game also runs for treasure maps in loot, eyes of ender and dolphins. The owner remembers a mod that fixes or speeds up this search: check whether it covers the search itself, wherever the game runs it, and not only the command (one candidate to check: Async Locator). Vanilla behaviour made slow by the pack; not step 4's.
- Balance toolkit v2: a player-like arena target (a fake player in the world) so bosses that only attack players get measured; hit distributions, not just median and max; chest loot tied to structures and their dimensions; damage caps and immunity phases read from configs; run it on `pack/` once content lands, and diff runs to see what a config change did
- Config round-trip: detect configs changed in-game in the dev client and fold intentional changes back into `pack/`
- Mod evaluations of the owner's list of less-known mods (when that phase starts)
- If Biome Makeover is considered: its Adjudicator hung the test server once (endless loop in `MimicPhase.onEnterPhase`, fought outside its mansion room, 2026-11-29). Check whether it can happen in its real arena
