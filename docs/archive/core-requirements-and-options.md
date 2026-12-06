> **ARCHIVED 2026-12-05. Not current.** The requirements are now section 16 of `docs/archive/2026-12-06-core.md`; the scoring of History Stages and AStages led to D-015 (our own core) and neither mod is used.

| 7 | Modded dimensions out of reach for an in-world reason; vanilla's stay reachable as in vanilla (D-032) | the Nether's progression is in its content |
# Progression stack: what it must do

Status: **draft 2026-12-02, with the owner.** From the owner's list ("full control of the pack") plus Claude's additions, which he accepted. Used to choose the stage core (D-015). Guidance is postponed: the owner still has to brainstorm it.

## The rule everything follows (D-031)
**The player never notices a lock.** Content that isn't unlocked yet is hidden or doesn't exist, and it appears gradually in the world. No lock icons, no "locked" messages, no barriers, no items that exist but can't be used. The owner: visibly locked content "kills the sandbox element of the game".

What this means in practice:
- **Gate by absence.** The thing doesn't generate, can't be crafted, isn't in any loot, trade or drop, and isn't shown anywhere.
- **Every gate has an in-world reason.** A dimension is out of reach because a key ingredient of its portal doesn't exist yet, not because the portal refuses to light.
- **Knowledge is content too.** JEI/EMI, the recipe book, advancement tabs, guide books and the creative-style item lists must not show what doesn't exist yet.
- **Unlocks are quiet.** No "stage unlocked" toast by default; how an unlock is felt is a design choice per stage.

## The second rule (D-032)
**Vanilla behaviours stay as players know them.** A preference, not absolute. Gates and controls should leave vanilla mechanics alone; where one can't, it is said and the owner decides.

## The third rule (D-033)
**Prevent, don't block.** Where the game chooses from a set of possibilities (spawns, loot, trades, recipes, enchantments), a locked thing is taken out before the choice. Nothing is removed or refused afterwards, so the world is never emptier than vanilla and there is nothing for a player to meet.

## Requirements
| # | Requirement | Notes |
|---|---|---|
| **Stage core** | | |
| 1 | One world-wide list of stages, saved with the world and sent to clients | world-wide is the owner's earlier choice |
| 2 | Unlock triggers: boss kill, advancement, entering a place, obtaining an item, a quest | plus the rules: a player who joins late, one player unlocking for all |
| 3 | Admin commands: set, reset, inspect | |
| 4 | One place every gate asks "is this unlocked?" | our mods, scripts and data all read it; nothing keeps its own list |
| **Gates, by absence** | | |
| 5 | Items can't be obtained by any route: crafting, chests, mob drops, trades, bartering, fishing, archaeology, mob equipment, spawners | a leak anywhere breaks the rule |
| 6 | Recipes absent, and not shown in JEI/EMI or the recipe book | also changing recipes and unifying duplicates (several mods' copper, silver) |
| 7 | Dimensions out of reach for an in-world reason | |
| 8 | Structures, ores, features and mobs absent from generation, then present in new land | done: `divine_worldgen` |
| 9 | Knowledge hidden: advancements, guide books, item lists | |
| 10 | Nothing visible about a lock: no icon, message, barrier or sound | |
| **Rates** | | |
| 11 | Mob spawn rates, by stage, dimension and biome | |
| 12 | Structure rates (spacing, rarity), by stage and dimension | |
| 13 | Ore and feature rates, by stage and dimension | |
| **Attributes** | | |
| 14 | Mob attributes (health, damage, armour, speed...), able to change with the stage | |
| 15 | Item properties (damage, durability, armour, enchantability...) | |
| 16 | The player's own power: caps, enchantment levels, death penalty | difficulty is mobs against this |
| **Loot** | | |
| 17 | Every kind of loot, able to change with the stage | chests, drops, fishing, archaeology, bartering, gifts |
| **Keeping it under control** | | |
| 18 | One design file (`progression.yaml`, D-014), generated into each tool's format, with a checker | the checker fails on ids that don't exist and on **leaks**: a locked item reachable through some recipe, loot or trade |
| 19 | Each control's cost measured | the worldgen rules cost 0.02% of generation |
| 20 | Changes to other mods' code (optimizations, fixes, behaviours per dimension) kept apart from progression | one patch per mod, each switchable (D-026) |
| **Later** | | |
| 21 | A very minimalist guidance system | postponed |

## Who does what
One rule: everything asks the core; nothing else keeps a stage list.

| Piece | Owns | Never contains |
|---|---|---|
| **Core** | the stage list, triggers, syncing, the question "is this unlocked?", hiding from JEI/EMI and advancements | anything about one specific mod |
| **Worldgen** (`divine_worldgen`) | everything that generates, and its rates per stage and dimension | a stage list of its own |
| **Data**, generated from the design file | recipes, loot, attributes, per stage | code |
| **Patches** (a separate mod) | changes to other mods' code | progression rules |

## The three core options against the list
From each mod's documentation, source and config options. **Not tested yet**: a "yes" means the mod has the feature, not that we have seen it work.

| # | Requirement | History Stages 6.2.0 | AStages 2.5.3 | Our own core |
|---|---|---|---|---|
| 1 | World-wide stages | yes | yes | yes, a stand-in already exists in `divine_worldgen` |
| 2 | Triggers | many built in | none: commands, KubeJS or quests | to build |
| 3 | Admin commands | yes | yes | partly (worldgen's) |
| 4 | One place to ask | its API and KubeJS events | its API and KubeJS | by design |
| 5 | Items absent by every route | **no: its model is "exists but blocked"** (blocks use, pickup, crafting; locks loot and trades). An item obtained anyway sits unusable in the inventory | same model | to build, as data: remove recipes, filter loot and trades |
| 6 | Recipes absent and hidden | yes (options to hide locked recipes and items in JEI and the recipe book) | yes (JEI/EMI) | to build |
| 7 | Dimensions, in-world reason | blocks entry | blocks entry, visit caps | a design matter: the portal's key item is itself gated |
| 8 | Absent from generation | structures yes, capped or kept out; ores only disguised as stone | no | **done** |
| 9 | Knowledge hidden | partly (advancements option) | unknown | to build |
| 10 | Nothing visible | icons, messages, toasts and zone borders can each be switched off by config; its pedestal, scrolls and stage graph are built around showing stages | messages; unknown how far they switch off | by design |
| 11 to 13 | Rates per stage | no | no | to build in `divine_worldgen` |
| 14 to 16 | Attributes per stage | no | mob stats: no; some effects | to build (data plus a small part of the core) |
| 17 | Loot per stage | locks loot (needs Lootr) | yes | to build, as data |
| 18 | One design file, checker | its own JSON and in-game editor | commands and KubeJS presets | by design |
| 19 | Cost | 1,438 classes, to measure | light, to measure | only what we use |
| 20 | Patches apart | not its job | not its job | separate mod |

## What the table says
- **Neither mod is built around absence.** Both lock things that exist. History Stages can be made quiet by config, but an item that slips through is still "there and unusable", which is exactly what D-031 rules out.
- **Whichever core we pick, we build rows 5, 9, 11 to 18 ourselves.** An existing mod would give us the stage list, triggers, and recipe hiding.
- **The core we need is small:** a stage list (exists), triggers, commands, syncing, and hiding in JEI/EMI and advancements. The heavy parts (recipes, loot, attributes) are data generated from the design file, not code.

**Claude's recommendation:** our own core, grown from the stage list `divine_worldgen` already has, with History Stages' trigger list and JEI hiding as the reference for what to cover. The owner decides (D-015).

## Design questions
Answered by the owner (2026-12-02):
- **Old land:** structures and ores appear only in land generated after their unlock; mobs appear everywhere. Confirmed as the intended gradual appearance.
- **How an unlock feels:** belongs to the guidance system, still to be brainstormed.
- **Late joiners** on an advanced world see everything at once: fine.

- **Vanilla's dimensions:** the Nether is not gated (D-032: vanilla behaviours stay as players know them). Its progression comes from staging the content mods inside it, to be brainstormed.
