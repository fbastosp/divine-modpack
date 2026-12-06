> **ARCHIVED 2026-12-05. Not current.** The first survey of tech options; superseded by D-015 (our own core). None of the stage mods here is used.

# Progression tech: all the options (D-015, decided 2026-12-02: our own core)

> **Decided:** our own `divine_core`. See `docs/archive/2026-12-06-core.md`, `docs/archive/core-stage-mods-survey.md` and `docs/archive/2026-12-06-core.md`. The rest of this document is the earlier survey, kept for reference.

Researched 2026-11-28 on Modrinth, CurseForge and GitHub, for Forge 1.20.1 only.
Goal: one consistent toolset with one owner per job, data-driven and versioned in `pack/`.

## Update 2026-11-29: world generation moved to our own mod
`divine_worldgen` (D-022) now keeps locked structures, ores, features and mobs out of world generation, which is more than any option below does. That was History Stages' main advantage, so the choice is reopened (the owner asked: "aren't there lighter options, or could we build it ourselves?").

**Do we still need a stage system?** Yes, exactly one: something has to remember what's unlocked (world-wide, the owner's choice) and decide when it unlocks, and every gate (items, recipes, dimensions, loot, trades, and our world generation) must read that same list. What we don't need any more from it: structure or ore gating at generation.

**Lighter options found in a new search:**
- **AStages** (option B): already the light option; server-wide stages; latest 1.20.1 build 2.5.3.
- **NoreStages:** datapack-driven, global or team stages, gates recipes, item use, block breaking, dimensions, mob stats and spawns; FTB Quests and JEI support. A 1.20.1 Forge build isn't confirmed.
- **OtherStages:** Forge 1.20.1; locks items and tags, dimensions, structures and mobs per stage, with JSON per stage, advancement unlocks and JEI/REI hiding. Appears to be per player, which doesn't fit world-wide unlocks.

**Building our own is now realistic.** `divine_worldgen` already holds world-wide stages (a stand-in) and the generation gates. World-wide stages also make the remaining gates simpler than in a per-player mod: a locked recipe can simply be off for the whole server, machines included, with no player to check. What's left to build: unlock triggers (advancement, boss kill, entering a place, quest reward), item use, recipes (with JEI hiding), dimension entry, loot and trades. Roughly a few sessions plus maintenance, against a mod that does exactly what we need with nothing extra running.

**Proposed decision method (replaces the A-vs-B bake-off below):** build the same small test stage three ways (History Stages, AStages, and a minimal own core on top of `divine_worldgen`), then compare setup effort, what each covers, boot time, memory and tick cost. The owner picks with the numbers in hand.

## The jobs a progression system has to do
1. **Track stages:** what has the server, a team or a player unlocked?
2. **Gate content:** items and recipes, dimensions, structures (entry, and ideally *world generation*), mob spawns, loot, trades and enchantments, ores
3. **Trigger unlocks:** boss kill, advancement, entering a place, quest completion
4. **Guide the player:** quest book, a progression map
5. **Shape spawns:** rarity and where things spawn (separate from "is it unlocked")
6. **Scale difficulty** across the acts
7. **Glue:** recipes, events and custom logic between mods

Jobs 1 to 3 are the core, and the options below differ mainly there. Jobs 4 to 7 use the same tools whichever core we pick.

## The core options

### A. History Stages: data-driven, everything built in (Claude's current pick)
One mod covers every gate type, **including keeping locked structures out of world generation**, the roadmap's "structure generation progression mod". Stages can be server-wide, per player or per FTB team, and many unlock triggers are built in (kill, advancement, entering a biome/dimension/structure, statistics...). It has an in-game editor over plain JSON files, native FTB Quests tasks and rewards, KubeJS events, JEI/EMI lock icons, and a player-facing Stage Graph.
**Risks:** young (first release Feb 2026), one developer, requires Lootr.

### B. AStages: lightweight, script- and command-driven
Also covers most gate types: items, recipes, dimensions (including visit caps and timers), mob spawns, ores, loot, enchantments, effects, crops, pets, regions, screens. Stages are per player or server-wide, and can be temporary. It's configured through commands or KubeJS presets, integrates with JEI/EMI, In Control! and Jade, and has an FTB Quests addon. No extra dependencies.
**Gaps:** structures can only be fenced off after they generate (a collision boundary), not kept out of world generation. No in-game editor, no team stages, and unlock triggers must come from scripts or quests.

### C. KubeJS only (+ FTB Quests)
KubeJS's built-in player stages, with every lock hand-written in scripts: item and recipe events, dimension-travel cancelling, spawn-check cancelling, JEI hiding.
**Gaps:** everything is custom code, and world generation can't be gated at all. Hot-path scripts (spawn checks, ticks) cost performance, which was a real issue in the old `gated_nether.js`.

### D. The Game Stages family
Darkhax's Game Stages API plus add-ons: Item Stages, Recipe Stages, Ore Stages Reborn, Loot Stages, the unofficial Re-Dimension Stages, and SDM Mob Stages.
**Gaps:** fragmented across 6+ mods, most last updated in 2024, no structure or worldgen gating, and no single place to see what's locked.

### E. Decursio Stages
JSON or KubeJS gating of items, blocks, mobs, structures, dimensions and containers.
**Gaps:** closed source, two releases, about 2,000 downloads, and you tried it in 2025. Unverified details are marked "?" below.

### F. Our own `divine_core` mod
Full control and it fits exactly, but it takes months to rebuild what A or B already do. Better kept for the gaps the chosen core leaves.

## Comparison
| | A. History Stages | B. AStages | C. KubeJS only | D. Game Stages family | E. Decursio |
|---|---|---|---|---|---|
| Items & recipes | ✅ | ✅ | ✅ scripted | ✅ (2 add-ons) | ✅ |
| Dimensions | ✅ | ✅ + visit caps/timers | ✅ scripted | ⚠️ unofficial port (2024) | ✅ |
| Structures: entry | ✅ force-field zones | ✅ collision boundary | ⚠️ scripted | ❌ | ✅ |
| **Structures: world generation** | **✅ kept out until unlocked, or capped** | ❌ | ❌ | ❌ | ? |
| Mob spawns | ✅ with conditions | ✅ | ✅ scripted | ⚠️ SDM Mob Stages (2024) | ✅ |
| Loot | ✅ (needs Lootr) | ✅ | ✅ LootJS | ⚠️ Loot Stages (2024) | ? |
| Ores hidden until unlocked | ✅ disguises | ✅ | ⚠️ | ⚠️ Ore Stages Reborn (2024) | ? |
| Trades / enchantments | ✅ / ✅ | ❌ / ✅ | ⚠️ MoreJS | ❌ | ? |
| Scope | server, player, FTB team | server, player | anything (scripted) | player | ? |
| Built-in unlock triggers | many | via commands, KubeJS, quests | scripted | via scripts and quests | JSON / KubeJS |
| How you set it up | in-game editor + JSON | commands + KubeJS | JavaScript | several configs + scripts | JSON / KubeJS |
| FTB Quests | native | add-on | via FTB XMod Compat | via FTB XMod Compat | ? |
| JEI/EMI shows locks | ✅ | ✅ | manual hiding | ✅ (items) | ? |
| Player-facing progression map | ✅ Stage Graph | ❌ | ❌ | ❌ | ❌ |
| Extra dependencies | Lootr | none | none | API + add-ons | ? |
| Latest 1.20.1 build | 6.2.0 (2026-11-22) | 2.5.3 (2026-09-09) | KubeJS build.26 (2026-05) | 2024 | 0.1.1b (2025-10) |
| Modrinth downloads | 6.7k | 28.6k | 23M (KubeJS) | 1.5M (API) | 2k |
| Source | public; ARR, modpacks allowed | public; ARR | LGPL | LGPL | closed; ARR |

## Same in every option (jobs 4 to 7)
| Job | Tool | Notes |
|---|---|---|
| Glue and custom logic | **KubeJS 6** (2001.6.5-build.26) + LootJS / MoreJS / EntityJS as needed | one scripting language; no CraftTweaker |
| Player guidance | **FTB Quests + FTB Teams** | |
| Spawn rarity and placement | **In Control!** 9.5.1 (2026-10) | the core decides *whether* a mob is unlocked; In Control decides *how often and where* |
| Structure rarity | Structurify | already in your toolkit |
| Difficulty scaling | to decide in M2 | candidates: **L2Hostility** (adaptive enemy levels and traits; 3M downloads, updated 2026-03), **Majrusz's Progressive Difficulty** (in your old pack), or In Control! rules plus a small KubeJS hook |
| Dev only: exact KubeJS API | ProbeJS 7.0.0 or KubeJS Offline 5.2.0 | never shipped to players |

Single-purpose tools also exist (Restricted Portals for dimensions, 2023; Item Restrictions for items; Easy Mob Spawn Control). They're only worth it if the chosen core leaves a gap.

## Rules that keep it consistent (whatever we pick)
1. **One stage system.** Every gate lives in the chosen core; no second stage mod.
2. **One scripting language:** KubeJS.
3. KubeJS decides only **when** something unlocks and **how it feels**, never **what** is locked.
4. Stage files are generated from `docs/progression/progression.yaml` wherever possible (D-014).

## How we decide: a bake-off
Put **A** and **B** through mod intake, then build the same small test stage in each on the test server: lock the Nether, one structure (including world generation), one mob and one item, and unlock it all with one boss kill. Compare how it behaves, the setup effort, the error logs and the performance. About one session of work. Then you pick.

## Sources
- History Stages: [Modrinth](https://modrinth.com/mod/history-stages) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/history-stages) · [GitHub](https://github.com/Flix100000/History-Stages/blob/forge-1.20.X/README.md) · [wiki](https://historystages.github.io/)
- AStages: [Modrinth](https://modrinth.com/mod/astages) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/astages) · [GitHub](https://github.com/Alessandro-Casale/AStages)
- Decursio Stages: [CurseForge](https://www.curseforge.com/minecraft/mc-mods/decursio-stages)
- Game Stages family: [Game Stages 1.20.1](https://www.curseforge.com/minecraft/mc-mods/game-stages/files/4648424) · [Item Stages](https://www.curseforge.com/minecraft/mc-mods/item-stages/files/all) · [Re-Dimension Stages](https://www.curseforge.com/minecraft/mc-mods/re-dimension-stages/files/all) · [SDM Mob Stages](https://www.curseforge.com/minecraft/mc-mods/sdm-mob-stages/files/all)
- Others: [In Control!](https://modrinth.com/mod/in-control) · [L2Hostility](https://modrinth.com/mod/l2hostility) · [KubeJS](https://modrinth.com/mod/kubejs) · [LootJS](https://modrinth.com/mod/lootjs) · [EntityJS](https://modrinth.com/mod/entityjs)
