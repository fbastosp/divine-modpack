# Backlog

> **Status:** current · **Updated:** 2026-12-11
> **Scope:** open work only, by system and milestone. Items marked **(you)** are the owner's; everything else is Claude's.
> **Not here:** finished work (worklogs in `docs/archive/`; the complete backlog up to 2026-12-05, with every measurement, is `docs/archive/2026-12-05-backlog-snapshot.md`); how each system works and where it stands (`docs/systems/<name>.md`; who owns what: `docs/systems/README.md`).

## Next session first
1. **(you)** Read what the code audit's run did (2026-12-10 and 11; all eleven steps built: the report Claude left, the worklog `docs/archive/2026-12-10-code-audit.md`, each step in `docs/systems/code-audit-plan.md`, sections 5.1 to 5.3) and answer its two open points, under "Waiting on the owner" below. Nothing else of it waits on you.
2. **Values by stage, our own mechanisms, built now as tools** (D-043; the owner: "just want to make sure we have the system first"), each written in the design file (D-041) and proved with a test design: loot by stage (built 2026-12-06), step 6 (built 2026-12-06: `docs/systems/worldgen.md`, section 15; `tools\rates-test.ps1`); **step 5 next** (`divine_scaling`: mob stats, the player's power, item stats).
3. **(you)** Decide D-045 (structure rarity: the share of its spots a structure takes, chosen evenly, never more than the pack places; as built; D-044 is decided: override, the stage opened last wins). **(you)** Playtest the Chaos Persists knobs (D-049, built 2026-12-08) in the dev client, synced the same day with Chaos Persists, our mods and `docs/progression/test-design-chaos.yaml` (its structures, mobs and features, its own generator's six kinds included, extremely rare; a stage making its mobs very common): the steps are in `docs/archive/2026-12-08-code-for-other-mods.md`, "Steps for the owner's playtest of the knobs".
4. Then the next step that doesn't wait on a brainstorm: step 7 (the checker, with the leak check: the generator and `divine_tools`) or step 8 (advancement tabs of locked mods: `divine_unlocks`), the owner's pick.
5. **(you)** Playtest step 4's trades in the dev client (it holds Chaos Persists alone, our mods with `divine_patches`, and its design since 2026-12-07: Claude puts the 65-mod design back first; it was set up 2026-12-06 with the split mods: the old instance's 173 jars and settings, our build, the 65-mod design: `tools\sync-client.ps1 -ExtraMods <the old instance's jars and ours> -ConfigFrom "..\Eyes of Divine (Copy)" -ExtraConfig .cache\progression\all\config\divine_stage.json`). In a new world with cheats on: `/divine trades "minecraft:cartographer" 2` and `5` (each possible trade, in or out), villagers and wandering traders summoned before and after a zombie kill opens `first_blood`, `/divine nets`. Avoid cartographers at levels 2 and 3 there: their map search can freeze the game for minutes (the open problem in the performance phase). D-038 to see too: a villager summoned before the kill and first opened after it offers a pick from the opened lists; one opened before the kill keeps its trades. A world made before 2026-12-06 keeps its open stages (carried over from `divine_core`'s name), but its villagers count as never seen.

## Waiting on the owner **(you)**
- **The hook check on the whole pack** (the audit's finding X-5, `docs/systems/code-audit-plan.md`, section 5.3). D-053 has our tests start the game with Mixin's own check that every hook applied; that check turned out to cover every mod's hooks, and ModernFix in the old instance fails it, so with the whole pack the test tools fall back (they say so) and our hooks into other mods are proved by a boot of just the mods we hook (it passes) and by their own logs and counters. Options: (a) our own check in the test kit, for any pack, about a session of work, reaching into Mixin's internals; (b) the boot of the hooked mods as a named step of mod intake; (c) leave it as built. Claude's pick: (b) now, (a) only if a hook of ours ever slips through.
- **Potion recipes while the recipe viewer builds, D-055** (picked by Claude on your delegation): a net on the server at the end of every brew, because JEI doesn't read the potion recipes in one place. It leaves one known gap in "the client never writes what the server keeps": for the seconds JEI builds, the client still puts every potion recipe into the lists the built-in server reads (nothing locked can come out of a stand; a stand holding exactly a locked recipe's bottle and ingredient at that moment may show its arrow starting). Closing it fully is option (a): three hooks into JEI's own code, tied to JEI 15.20 like the quiet viewer's. Say if you want (a) on top.
- D-038 (villagers whose trades no player has seen pick again after a stage opens) may be revisited: the owner, 2026-12-06. Treat it as open to change.
- Vanilla's local difficulty (mobs' gear and enchantments rising with world age and time spent in a chunk): tied to the stages, as D-039's "stages only" suggests, or left as vanilla has it.
- Fixed, pack-wide structure tuning (none in `pack/` yet): Sparse Structures or neither (Structurify won't be used, D-048). Read for step 6 (`docs/mods/sparsestructures.md`, `featurify.md`; Structurify's study in `docs/archive/mods/structurify.md`): why Structurify missed the MCreator mods (they place their buildings as features: our feature amounts reach those), and none clashes with our rates. An intake (`tools\intake.ps1`) when the owner wants one in the pack.
- Brainstorm: the guidance system (minimalist; postponed by the owner 2026-12-02). It would probably come from a quest-log mod reading our stages (the owner, 2026-12-06); not designed yet.
- Progression revision sessions: draft `docs/progression/progression.yaml` and its map from the previous board, then iterate together. Claude brings alternative ideas (D-013, D-019).
- ProbeJS (a tool for writing KubeJS scripts, in the old instance): probably not used, still open (the owner, 2026-12-08). If ever used: in the dev client only, or shipped with its aggressive dump off, else a player's first join reloads all the data and JEI rebuilds (`docs/mods/probejs.md`).
- Mod-list decisions that the stage work depends on: EMI or JEI (the owner leans to JEI, 2026-12-08); which JEI version (the quiet viewer's patch is tied to JEI 15.20; Just Enough Breeding 3.1.2 needs a newer JEI).
- Check in the dev client, when convenient: the chunk-era line on F3 (D-024); a portal to an overworld copy (D-023); rain and snow on high hills where Tectonic is left out (D-025; checked by the client test `tests/client/tectonic-snowline.json` since 2026-12-08: snow at y 184 in windswept hills; a look in a real game when Tectonic is in the pack).
- Sign in to GitHub once: `gh auth login` (the steps are in the session handoff).

## `divine_stage` (the stages, D-015, D-040)
How it works and where it stands: `docs/systems/stage.md`.
- [ ] A small link through which quest and guidance mods read our stages, when guidance is designed.
- [ ] Single player is what is tested; a dedicated server with several players is not.

## `divine_unlocks` (what a player can make, find, trade and look up, D-040)
How it works and where it stands: `docs/systems/unlocks.md`.
- [ ] Step 8: advancement tabs of locked mods hidden, and their announcements in chat ("[Unearthed Journey!]" and "[Ice and Fire]" in the owner's playtest of 2026-12-05).
- [ ] Loot by stage with a real design's modded tables: `tools\loot-test.ps1 -Instance` with that design (the test design's vanilla tables passed on the old instance, 2026-12-06). Avoid tables that make maps there: every map searches the world. Its limits, to fix if a design meets them (`docs/systems/unlocks.md`, section 3.2): a locked mod's stand-in table rolls without the table's loot-by-stage changes; `remove` and `weight` don't reach tag entries, table references or loot modifiers.
- [ ] Trades a locked mod's code builds from vanilla's own kinds of trade with vanilla items: the record of whose code built a thing (used for loot entries since 2026-12-05, E-10) could tell them apart too. Not built: no mod in the old instance does it, and vanilla builds its own trade lists in code, which needs care.
- [ ] The frame at the kill is about 0.3 s when a stage brings 65 mods (0.06 s for one mod): entries back in JEI's list 0.11 s, the client's recipe list 0.10 s, the recipe book 0.05 s. Polish; a real stage is far smaller.
- [ ] On a dedicated server's players, the memory of each recipe's stages is still dropped at every stage change (our own "tags updated" signal reaches the tag listener). Correct, only slower; not yet measured on a dedicated server.
- [ ] The quiet viewer's patch and the two places that reach into JEI's hidden record are tied to JEI 15.20 (D-034); redo and re-test for whichever JEI version the pack settles on.
- [ ] Small: whether an operator in creative sees operator-only items in JEI (command blocks, Structure Gel's tools) depends on a race at joining, JEI's start against the permission (`docs/archive/2026-12-06-mod-split.md`). The quiet viewer already holds JEI's start; it could also wait for the permission. Only operators see the difference.

## `divine_worldgen` (progressive generation and overworld copies, D-022)
How it works and where it stands: `docs/systems/worldgen.md`.
- [ ] **(you)** Brainstorm, postponed by the owner (2026-12-05): biome mods and stages. For now a mod's biomes are not locked by stage (D-035, provisional). Why a biome can't simply be locked, and the options: `docs/systems/worldgen.md`, section 14; surveys `analysis/worldgen/wgnether.md`, `wgend.md`.
- [ ] Rates by stage (step 6), open ends, each only if a design needs it (`docs/systems/worldgen.md`, section 15, limits): a structure more common than the pack places it, by stage (a finer grid fixed when the world is made, thinned until the stage; D-045's alternative); spawn entries mods add at the last moment (Forge's potential-spawns event: none in the old instance); feature amounts for generators outside the biomes' lists that no folder splits into kinds yet (Quark through Zeta; Chaos Persists' own dimensions' decoration: its generator elsewhere follows by kinds since 2026-12-08, D-049); how many mobs at once (mob caps) by stage, if the owner wants that knob.
- [ ] **Postponed by the owner (2026-12-09): Chaos Persists is still an uncertain candidate, so its own tests wait until he decides on it.** The Chaos Persists knobs on the old instance's mods, the phases the run of 2026-12-08 didn't reach (the second stage, locked, reopened in reverse, `/reload`; the mechanism passed them on vanilla). The test runs every phase in one session, so it is rerun whole: `tools\rates-test.ps1 -Design docs\progression\test-design-chaos-knobs.yaml -Name chaos-knobs-old -Instance "..\Eyes of Divine (Copy)" -ExtraMods <the Chaos Persists jar> -Settle 60 -LandRadius 6 -NetherRadius 4 -StartsRadius 40`. Second try, 2026-12-09 from 00:11, stopped by the owner after its first phase, to be run another time: memory was fine this time (a 6 GB server; 6.5 GB of the PC's 16 left at the lowest, nothing else running), but a phase takes about 18 minutes (18.4 for the first: its land and Nether in two minutes, the rest its 6,561-chunk square of structure starts, the server 17 to 34 s behind), so the whole run needs about 2.5 hours with the PC free.
- [ ] Rates by stage with a real design's modded things on the old instance (the test design's vanilla things and four mods were run there, 2026-12-06).
- [ ] The old-instance rates test again without Structurify (T-20, when the PC is free and the owner isn't playing): with it, structures there were too rare to judge their shares (2026-12-08: 3,561 checks passing, the shares checked only as the mod reports them).
- [ ] Dungeon spawners: Forge lets mods add their mobs to vanilla dungeon spawners (`DungeonHooks`); no mod in the old instance does (checked 2026-12-05). If a mod in the pack ever does, its mob would appear in vanilla dungeons while locked: a fix in the spawn handling here, and a check for the checker (step 7).
- [ ] **Postponed by the owner (2026-12-02), to pick up later:** the full-instance regression after the five fixes (also the only test of the Waystones fix), a regression pass over mods that passed before, the second pass for 35 mods whose content wasn't at the test places, and the open items in `analysis/worldgen/compat-summary.md` (Dungeons Plus tower, single spawn-list differences).
- [ ] Mods that generate in code (D-027): a left-out mod's blocks and creatures are kept out by what is placed, and a copy answers "the overworld" to its allowed mods' own rules. Limits still open: vanilla blocks a left-out mod's code places aren't caught.
- [ ] Lithostitched's additions in Tectonic's copy (unchecked).
- [ ] Explorer maps and `/locate` in copies follow the shared structure tags and mods' command redirects (unchecked).
- [ ] Existing worlds untested.
- [ ] `tools\worldgen-1to1.ps1`: its blocks check can fail by chance at the spawn place (0 0, generated by many threads while the server starts; big trees land differently run to run: one run of three on BWG failed on that place alone, 2026-12-08). Judge that place by biomes only, or take the larger of two own-world runs.

## `divine_scaling` (how strong mobs, the player and items are; planned, D-040)
What it will own and what is decided: `docs/systems/scaling.md`.
- [ ] Step 5: mob stats by stage, fixed at spawn (ours, D-043), after step 6; then the player's power; then item stats, a general mechanism of fixed tuning (the owner, 2026-12-06).
- [ ] Vanilla's local difficulty, if the owner ties it to the stages.

## `divine_patches` (fixes and tweaks to other mods that we'd want even if our progression didn't exist, one switch per fix; D-040, D-026, D-046, D-050)
Built 2026-12-07 with its first fix, Chaos Persists freezing a stopping world; Blueprint's slice order joined it 2026-12-08, each fix in a folder named after its mod (`docs/systems/patches.md`). Candidates:
- [ ] **Open:** Alex's Mobs gives its guide book to new players before its stage (found by the test tools); in the owner's playtest of 2026-12-05 Unearthed Journey gave its Journey Guide at joining. The owner's rule (2026-12-06): switch starting items off in each mod's own config; where a config can't, a fix here.
- [ ] The structure search (the open problem in the performance phase, below), unless an existing mod covers it.
- [ ] A specific mod's behaviour that must not run in one dimension (D-026), when one is needed.

## Code for other mods (D-050)
How it is organized and every piece: `docs/systems/README.md`, sections 1 and 6 (built 2026-12-08: worklog `docs/archive/2026-12-08-code-for-other-mods.md`). The knobs' playtest: "Next session first", item 3. The search: under the checker, below.

## Our code against the code principles (the audit of 2026-12-09)
All eleven steps were built on 2026-12-10 and 11 (worklog `docs/archive/2026-12-10-code-audit.md`; every step with its tests: `docs/systems/code-audit-plan.md`, section 5). What the run left open, each only when it is needed:
- [ ] Not tested, for lack of a dedicated server with a second game: a client with another build of our mods being refused by the two channels made strict (they use the same Forge call `divine_worldgen`'s channel always used); a player's game on a dedicated server still taking the server's rules and stages; the portal settings' warning between two real files (its wording is unit tested). A two-machine or two-instance test tool would cover all three ("Later": headless client).
- [ ] The hook check's limit with a whole pack (finding X-5): waits on the owner, above.
- [ ] `tools\hook-scan.ps1` doesn't translate the names a Fabric mod run through Sinytra Connector uses (it compares them as written): add the translation if such a mod hooks world generation or loot.
- [ ] The net at the brewing stand keeps what an ingredient leaves behind only when it was the last of its stack (vanilla drops it into the world); no ingredient in the old instance leaves something behind in a stack.
- [ ] Thread notes (C-03) on the classes not touched by the run, when each is next touched. `Loot`'s five jobs in one class (U-5): split when it next grows.
- [ ] Unit tests (D-054) cover rule matching, the rates' pattern and runs, which stage wins and two readers; add one with every piece of pure logic written from now on (`divine_scaling`'s formulas first).

## The generator (D-041: everything the owner tunes is in the design file)
- [ ] Write `divine_worldgen.json`'s overworld copies, their portals and the dimensions from the design file; then mob stats and the player's power into `divine_scaling.json`, each under its stage's name. Loot into `divine_unlocks.json` and rates into `divine_worldgen.json`: done (2026-12-06). Until copies and dimensions come from the design, the generator's `divine_worldgen.json` holds only the rates: a hand-made file with copies is replaced by it.
- [ ] Technical switches that don't change with stages (`quiet_viewer`, `filter_spawns`...): a `settings:` section of the design file, or left at each mod's defaults. Today the generator leaves them out and each mod keeps its default.

## The checker (step 7: the generator and `divine_tools`)
- [ ] Refuse a design with typos, mods in no stage, or stages nothing opens (in the generator); the leak check, a locked item some open recipe, loot table or trade can still produce, as a dev-only command of `divine_tools`.
- [ ] Refuse a design that puts a biome-adding mod's world generation behind a stage, while D-035 stands.
- [ ] Flag a locked mod's villager profession whose job block is a vanilla block (villagers could still take it; none in the old instance: Blue Skies, Ice and Fire and Prehistoric Fauna use their own blocks).
- [ ] Flag mods that add their mobs to vanilla dungeon spawners (see `divine_worldgen`).
- [ ] Take over the D-050 search (`tools\names-check.ps1`): code in our shipping mods that names another mod outside its folders.

## M1, foundation
- [ ] Reconcile the foundation lists (Foundations mod list, Fantasia Foundations, Performance, Utility, the current instance) into `docs/modlist.md`: one row per mod, with conflicts flagged and a recommendation for each. Known conflicts: Embeddium + Chloride vs Xenon; EMI vs JEI; Connectivity vs Packet Fixer; Recipe Essentials vs Not Enough Recipe Book.
- [ ] **(you)** Approve the list
- [ ] Add the mods to `pack/`, mark client/server sides, boot-test the server, sync the client
- [ ] **(you)** Playtest in "Divine (Dev)"; record an FPS/RAM baseline with spark
- [ ] Tag `v0.1.0-foundation`

## Later
- M2 progression framework: `progression.yaml` → generator → each mod's settings (`tools\progression.ps1` writes `divine_stage.json` for the test designs today; the followers' values by stage to come); stage-gating tests
- Headless client boot test (HeadlessMC) to catch client-only crashes without you launching
- KubeJS API docs/typings (ProbeJS or KubeJS Offline)
- **Performance phase** (the owner's goal: everything optimized, on an old PC; i7-8750H, 16 GB). Starting points from the balance runs on the old instance (150 server jars):
  - Boot takes 140-166 s to "Done", and every boot logs about 520 ERROR lines: 278 from a server-side mod loading the client class `BlockModel`, 80 from Frostiful through Sinytra Connector, and BetterX's jar scanner.
  - The server used 3.5-4.5 GB of its 6 GB heap.
  - The only lag warnings came from the probe's own dump, so they aren't gameplay data.
  - With the old instance's mods, a new world's spawn area takes 69 s to generate on this PC.
  - In the client, JEI takes about 9 s to start when joining a world with the old instance's mods (about 5 s more when it starts twice: ProbeJS's first dump reloads the data at the first join in a fresh game folder, `docs/guides/test-tools.md`), and the first inventory opening after joining costs 0.41 s without our mods (`tests/client/big-join-baseline.json`).
  - Still unmeasured: client FPS, world generation speed, tick time in normal play. Tools to use: spark, plus the M1 FPS/RAM baseline.
  - **Open problem (the owner, 2026-12-05): the structure search.** A cartographer levelling up stalls the server in the old instance: its map trades search for a structure, and every candidate spot samples biomes through Blueprint and TerraBlender (one search ran over 15 minutes in the step-4 test before it was stopped; the shipwreck map loot table took 3.2 s per roll; a mod adds treasure maps to five vanilla chests, the dungeon's among them, at 1 to 2 s per roll, found 2026-12-06). It is the same search as `/locate` (the chunk generator's `findNearestMapStructure`), which the game also runs for treasure maps in loot, eyes of ender and dolphins. The owner remembers a mod that fixes or speeds up this search: check whether it covers the search itself, wherever the game runs it, and not only the command (one candidate to check: Async Locator). Otherwise a fix in `divine_patches` (D-040). Vanilla behaviour made slow by the pack; not step 4's.
- Balance toolkit v2: a player-like arena target (a fake player in the world) so bosses that only attack players get measured; hit distributions, not just median and max; chest loot tied to structures and their dimensions; damage caps and immunity phases read from configs; run it on `pack/` once content lands, and diff runs to see what a config change did
- Config round-trip: detect configs changed in-game in the dev client and fold intentional changes back into `pack/`
- Mod evaluations of the owner's list of less-known mods (when that phase starts)
- If Biome Makeover is considered: its Adjudicator hung the test server once (endless loop in `MimicPhase.onEnterPhase`, fought outside its mansion room, 2026-11-29). Check whether it can happen in its real arena
