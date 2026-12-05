# Principles: the pack's philosophies, in one place

> **Status:** current · **Updated:** 2026-12-05
> **Scope:** everything the owner has said the pack must be or must never do, one line each, with its source.
> **Read when:** before designing, reviewing a mod, or building anything a player will meet.

> What the owner has said the pack must be, gathered from `vision.md` and from the decisions made while building.
> Every design, mod review and piece of code is checked against this page. Each entry says where it comes from;
> the full wording and reasoning stay in the source (`vision.md`, or the entry in `decisions.md`).
> **Only the owner adds or changes a principle.** When he states a new one, it gets a decision id and a line here.

## How to use this page
- Before designing or reviewing anything, read it. It is short on purpose.
- A proposal that bends a principle says so, names the principle, and waits for the owner.
- New principle: record the decision in `decisions.md`, then add it here under the right heading with its id.

## 1. What the pack is (from `vision.md`, the owner's pitch)
| Principle | In short |
|---|---|
| Adventure only, no magic or tech | No self-contained systems that isolate themselves from the base game. |
| No bloat | Everything earns its place; no filler blocks, biomes, items or utility mods. |
| Integration over addition | Mods interact with each other and with vanilla; nothing runs as a parallel island. |
| Rarity and scarcity | Everything rarer, sparser and gated, without becoming frustrating. |
| Smooth, consistent difficulty | Forgiving early game; challenge grows gradually; no mid-game power spike. |
| Minimal convenience | Convenience mods (minimaps and the like) are kept intentionally limited. |
| Grounded, simple feel | Every interaction intentional, exciting and novel; no GUI bloat, not too much at once. |
| Three-part progression | Early, mid and late game; content unlocks as the player advances, mostly behind bosses. |

## 2. How content is gated
| Principle | In short | Source |
|---|---|---|
| **The player never notices a lock** | Content that isn't unlocked yet is hidden or doesn't exist, and appears gradually before the player interacts with it. No lock icons, messages or barriers: "visually locked content kills the sandbox element of the game". | D-031 |
| **Prevent, don't block** | Wherever the game chooses from a set (recipes, spawns, loot, trades, enchantments, structure pieces), a locked thing is taken out of the set before the choice. Refusing after the fact is only an invisible safety net. | D-033 |
| **Whole mod by default, specifics where the design needs them** | A stage opens whole mods; single items, structures, ores and mobs can be placed independently of their mod. | owner's answers, 2026-12-02 (`systems/core.md`, section 6) |
| **Things appear in new land and everywhere at once** | After a stage: structures and ores in newly generated land, mobs everywhere. | owner's answers, 2026-12-02 (`systems/worldgen.md`, section 1) |
| **A locked item that slips through stays usable** | The leak is recorded, the player isn't punished. | owner's answers, 2026-12-02 |
| **Every kind of mod is covered** | The pack is heavily modded; the gates must hold for add-ons (JER, JEP, JEED, Just Enough Breeding) and for Fabric mods running through Sinytra Connector, which will be part of the pack. | owner, after the step 3 playtest and on 2026-12-05 |

## 3. Vanilla
| Principle | In short | Source |
|---|---|---|
| **Vanilla behaviours stay as players know them** | A preference, not absolute. Every mod review lists what the mod changes in vanilla, for the owner to judge. Our own designs leave vanilla mechanics alone where they can and say so where they can't. | D-032 |
| **The Nether is not gated** | It stays reachable as in vanilla; its progression comes from staging the content mods inside it. | D-032 |
| **Modded dimensions with vanilla-material portals are open from the start** | Like the Nether. No portal patches. | owner's answers, 2026-12-02 |

## 4. How we build for it
| Principle | In short | Source |
|---|---|---|
| **General mechanisms, not per-mod fixes** | A solution should work for any mod. Per-mod fixes only for what the general mechanism can't reach, and named as exceptions (D-027, D-028 are the recorded ones). | owner, 2026-11-30 (D-025 to D-028) |
| **Decide from the beginning, don't check as you go** | What is locked is determined when the world loads or a stage changes, never while the player is doing something. "Effective and dynamic". | owner, 2026-12-04 (D-033, D-034) |
| **Everything optimized, on an old PC** | i7-8750H, 16 GB. Cost is measured, and measured on a large pack. | owner, 2026-11-29 (`backlog.md`, performance phase) |
| **Every mod earns its place** | No mod enters `pack/` without a row in `modlist.md`. | `vision.md`, `CLAUDE.md` rule 5 |
| **Least code first** | config → datapack → KubeJS → custom mod, unless performance or capability demands otherwise. | `CLAUDE.md` rule 8 |
| **Design belongs to the owner** | Claude proposes with trade-offs; nothing about progression, theme or mod choice is settled silently. | D-013, `CLAUDE.md` rule 4 |

## Open, to brainstorm with the owner
- Who owns rates and attributes: our mod, existing mods, or both (`systems/core.md`, section 9).
- The guidance system: minimalist; postponed (2026-12-02).
- How the Nether's content is staged (D-032).
