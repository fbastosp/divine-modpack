> **ARCHIVED 2026-12-05. Not current.** Research that led to D-015 (our own core). None of the mods surveyed here is used.

# Stage mods for Forge 1.20.1 against our vision

Researched 2026-12-02 for the owner ("there are still a few mods out there and I want to understand their limitations regarding our vision, for instance Game Stages and more"). Judged against `requirements.md`, above all the two rules: **the player never notices a lock** (D-031) and **vanilla stays as players know it** (D-032), plus world-wide stages.

How to read "how it gates": **blocks** means the thing exists and the player is stopped from using it (a visible lock). **Absent** means it doesn't exist or isn't shown.

Where the facts come from: each mod's own description on Modrinth or CurseForge, and its source where we have it (History Stages decompiled, AStages' public repo). **Nothing here was tested in game.** Points I could not confirm are marked "unconfirmed".

## Summary
| Mod | On Forge 1.20.1 | Last update | Stages are | How it gates | Verdict against our vision |
|---|---|---|---|---|---|
| **Game Stages** family | yes, in 6+ separate mods | 2024 | per player only | blocks, visibly | does not fit |
| **AStages** | yes, 2.5.3 | 2026-09 | per player or world-wide | blocks; messages can be turned off | closest of the usable ones, still a blocking model |
| **History Stages** | yes, 6.2.0 | 2026-11 | world-wide, player or team | blocks; most displays can be turned off | most complete, built around showing stages |
| **OtherStage** | yes | 2026-11 | per player | blocks, with overlay, tooltips and warnings | does not fit |
| **Decursio Stages** | yes | 2025-10 | per player | blocks | does not fit; closed source |
| **NoreStages** | **no** (NeoForge 1.21.1 only) | 2026-06 | world-wide or local | mixes blocking with changing the world | closest to our vision on paper, not usable |
| **Simple Stages** | **no** (NeoForge only) | 2026-08 | per player | blocks; ores masked as stone | not usable |

## Game Stages family (the one the owner named)
**Game Stages** itself is only a list of flags per player; it gates nothing. Each kind of gate is a separate add-on:

| Add-on | 1.20.1 | What it does |
|---|---|---|
| Item Stages | yes (2024-03) | a locked item is dropped when held or equipped, can't be clicked with, its tooltip is replaced by a "restricted" message, and it is hidden in JEI |
| Recipe Stages | yes (2024-03) | locks crafting-table recipes |
| Ore Stages Reborn | yes (2024-08, 3,700 downloads) | a locked ore looks and drops like another block until the stage |
| Loot Stages | yes (2024-08, 1,500 downloads) | swaps loot tables or items by stage: chests, mobs, blocks, fishing |
| Generation Stages | yes (CurseForge) | ties biomes, features and structures to stages. How it decides while a chunk generates is unconfirmed |
| Dimension Stages, Mob Stages (the originals) | **no 1.20.1 build** | unofficial ports exist (Re-Dimension Stages, SDM Mob Stages, both from 2024). Mob Stages lets a mob spawn only if a player within 256 blocks has the stage |

Limitations for us:
- **Stages are per player.** World-wide stages would have to be faked by giving every stage to every player, including each one who joins later. Generation can't be per player at all.
- **Item Stages is the opposite of D-031:** the item exists, falls out of your hands and says it is restricted.
- **Configured with CraftTweaker,** a second scripting language next to KubeJS (our rule is one).
- **Six or more mods, mostly not updated since 2024,** some of them unofficial ports with a few thousand downloads.
- **Nothing for rates or attributes per stage,** and no single place to see what is gated.

## AStages
Covers items, recipes, dimensions, mobs, ores, loot, enchantments, effects, crops, pets, regions, screens and structures, with world-wide stages. Its messages have a "none" setting (seen in its source), so it can be quiet.

Limitations for us:
- **Still a blocking model:** the restriction stops an action on something that exists.
- **No unlock triggers of its own:** stages are granted by commands, KubeJS or quests.
- **Structures are fenced off after they generate,** not kept out (ours already does better).
- **Nothing for rates or attributes per stage.**

## History Stages
The most complete: items, recipes, fluids, trades, structures, biomes, dimensions, mobs and loot, many built-in triggers, world-wide stages. Its config has switches to turn off lock icons, messages, toasts and borders, and to hide locked items and recipes in JEI and the recipe book.

Limitations for us:
- **Built around showing stages:** a research pedestal, scrolls, a stage graph, an in-game editor. We would switch most of the mod off.
- **Still a blocking model** for items: it blocks use and pickup, and can drop items from locked slots.
- **Ores are disguised, not absent,** and its structure gating duplicates ours.
- **Nothing for rates or attributes per stage.** Requires Lootr. 1,438 classes for the few parts we would keep.

## OtherStage
Blocks items (use, placing, attacking, mining, crafting results, loot rolls), mobs, structures, dimensions and villager trade levels; has triggers (advancements, kills, item counts, FTB Quests).

Limitations for us: **per player; designed around visible locks** (an unlock overlay, tooltip warnings on blocked items, warnings and teleporting away from restricted dimensions, stopping interaction inside blocked structures). Closed source, 312 downloads.

## Decursio Stages
Gates items, blocks, mobs, structures, dimensions and containers from JSON files.

Limitations for us: **per player** (its commands grant stages to a named player); its predecessor showed locked items as "Unknown Item" and dropped them. Closed source, 2,000 downloads, last update 2025-10. The owner tried it in 2025.

## NoreStages (not available for our version)
On paper the closest to what we want: global stages for the whole server, driven by datapacks, with triggers (advancement, kill, item obtained, crafted or used, entering a dimension, server age) and effects that **change the world rather than lock it**: mob stats, spawn weights, new mob spawns, mob drops, attributes, raids. It also has ordinary blocking gates (item use, block breaking, dimension entry).

**NeoForge 1.21.1 only**, 152 downloads. Not usable, but its feature list is a good reference for our own core.

## What the survey says
1. **Every usable mod gates by blocking.** None is designed so that locked content simply doesn't exist. Two can be made quiet (AStages, History Stages), but an item that slips through is still there and unusable.
2. **Most are per player.** Only AStages and History Stages have world-wide stages on our version.
3. **None covers rates or attributes that change with the stage** on our version. The one that does (NoreStages) is for another loader and Minecraft version.
4. **Worth borrowing as ideas:** History Stages' list of unlock triggers; NoreStages' "stages change the world" effects; Loot Stages' swap of whole loot tables by stage.

This supports the earlier recommendation (our own small core), now with the wider field checked. Still untested in game: how quiet AStages and History Stages really are with every display turned off.

## Sources
- Game Stages family: https://modrinth.com/mod/game-stages · https://modrinth.com/mod/item-stages · https://modrinth.com/mod/recipe-stages · https://modrinth.com/mod/ore-stages-reborn · https://modrinth.com/mod/loot-stages · https://modrinth.com/mod/mob-stages · https://modrinth.com/mod/dimension-stages · https://curseforge.com/minecraft/mc-mods/generation-stages
- AStages: https://modrinth.com/mod/astages · https://github.com/Alessandro-Casale/AStages
- History Stages: https://modrinth.com/mod/history-stages
- OtherStage: https://modrinth.com/mod/otherstage · https://www.curseforge.com/minecraft/mc-mods/otherstage
- Decursio Stages: https://modrinth.com/mod/decursio-stages · https://modrinth.com/mod/totally-harmonious-item-stages
- NoreStages: https://modrinth.com/mod/norestages
- Simple Stages: https://modrinth.com/mod/simple-stages
