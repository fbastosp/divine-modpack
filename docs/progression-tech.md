# Progression tech stack (proposal, D-015)

Goal: one consistent toolset with one owner per job, everything data-driven and versioned in `pack/`.
Researched 2026-11-28 on Modrinth and GitHub. Versions are the latest Forge 1.20.1 builds.

## The stack
| Job | Tool | 1.20.1 Forge version | Why this one |
|---|---|---|---|
| **Stages and gating.** The single source of truth for "what is unlocked". It locks items, recipes, dimensions, structures, **world generation**, biomes, mobs and spawns, loot, trades and enchantments | **History Stages** | 6.2.0 (2026-11-22) | Data-driven JSON, so it's versioned in git and Claude can generate it. Stages can be server-wide, per player, or per FTB team. Unlocks come from boss kills, advancements, FTB Quests or KubeJS. It keeps locked structures out of world generation, which covers the roadmap's "structure generation progression" idea. 75 of 75 issues closed, and the license allows modpack use. Requires Lootr. |
| **Scripting glue:** recipes, events, custom unlock logic, boss hooks | **KubeJS 6** | 2001.6.5-build.26 (2026-05) | The standard. History Stages exposes 4 KubeJS events and stage checks |
| Loot edits | LootJS | 2.13.1 (2026-01) | A KubeJS addon in the same language |
| Custom mob behaviour (only if needed) | EntityJS | 0.7.5 (2026-09) | A KubeJS addon |
| Extra events: villager trades, enchanting, brewing (only if needed) | MoreJS | 0.10.1 (2025-05) | A KubeJS addon |
| **Player guidance:** quest book and milestones | **FTB Quests + FTB Teams** | CurseForge | Native History Stages task and reward types; team progress |
| **Natural spawn shaping:** rarity, distance, height, biome and time rules | **In Control!** | 9.5.1 (2026-10) | JSON rules. History Stages owns *whether* a mob is unlocked; In Control owns *how often and where* it spawns |
| Structure rarity and spacing | Structurify | config | Already part of your toolkit |
| Dev only: the exact KubeJS API, so scripts are written correctly | ProbeJS or KubeJS Offline | 7.0.0 / 5.2.0 | Never shipped to players |
| Anything nothing else covers | our own `divine_core` mod | n/a | Only on demand |

## Rules that keep it consistent
1. **One stage system: History Stages.** No KubeJS stages, Game Stages, FTB Quests stages, or a second difficulty-stage system.
2. **One scripting language: KubeJS (JavaScript).** No CraftTweaker.
3. Every gate is a History Stages entry, so the in-game editor, the JEI/EMI lock icons and the Stage Graph always show the truth.
4. KubeJS decides only **when** something unlocks (complex triggers) and **how it feels** (messages, effects, recipe changes), never **what** is locked.
5. Stage files are generated from the progression spec wherever possible (see `docs/progression/`), so design and implementation can't drift apart.

## Open questions
- **Difficulty scaling** (mobs getting stronger across the acts): In Control! rules plus a small KubeJS hook that reads the current act, or a dedicated scaling mod. Decide in M2.
- **History Stages is young** (first release Feb 2026, one developer). Before M2 it goes through the mod intake pipeline as its first case: source review, boot test, and a test of each lock type we need.

## Rejected
- **Game Stages + Item/Recipe Stages:** the API dates from 2024, the addons are fragmented, and there's no dimension, structure or worldgen gating on 1.20.1.
- **Decursio Stages:** closed source, two releases, very little adoption. You tried it in 2025.
- **KubeJS-only gating:** everything hand-written, no worldgen gating, and a performance cost on hot paths such as spawn checks.
- **A custom gating mod from scratch:** months of work to rebuild what History Stages already does.
