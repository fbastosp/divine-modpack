# Mods that lift the game's limits on health, armour and damage: a survey

> **Status:** current · **Updated:** 2026-12-30
> **Scope:** mods for Forge 1.20.1 that let a stat go above what the game allows, each judged from its page and, for the main ones, its code. Nothing was run for the survey; the pick then went through mod intake and has its own page: `attributefix.md`.
> **Asked by:** the owner, 2026-12-29: "we need to do a deep search for mods that lift the limit, there is attributefix and others".
> **Serves:** `docs/systems/scaling.md` (mob, item and player strength).

## What the limits are
The game cuts every stat to a maximum, for creatures and players alike, without a word (read in its code, 1.20.1):

| Stat | Most the game allows |
|---|---|
| Health | 1,024 (512 hearts) |
| Armour | 30 |
| Armour toughness | 20 |
| Damage of a plain hit | 2,048 |
| How far a plain hit pushes | 5 |
| Speeds | 1,024 |

**Armour has a second limit,** in the formula, which no limit-lifting mod touches: it never takes off more than 80% of a hit. Points above 30 only help against big hits:

| A hit of | 20 points of armour | 30 | 45 | 60 | 100 |
|---|---|---|---|---|---|
| 20 | 40% off | 80% | 80% | 80% | 80% |
| 50 | 16% off | 24% | 80% | 80% | 80% |
| 100 | 16% off | 24% | 36% | 48% | 80% |

(No toughness; worked out from the game's formula.)

**When it would matter,** by the old modpack's numbers (`analysis/balance/eyes-of-divine/mobs.csv`): nothing there has more than 700 health. Doubling health would push 3 creatures past the limit, tripling it 32. Its strongest armour set adds up to 34, so the limit of 30 already cut 4 points.

## The mods
### Only lift the limits
| Mod | What it does | Last for Forge 1.20.1 | How used, licence, source | What to know |
|---|---|---|---|---|
| **[AttributeFix](https://www.curseforge.com/minecraft/mc-mods/attributefix)** (Darkhax; in the old modpack) | Health, armour, toughness, damage and push up to 1,000,000; any stat, a mod's too, in its settings file | 21.0.5, 2026-02-12, 19 KB, needs nothing | 244 million downloads on CurseForge, LGPL, public source | Code read: it writes the new limits once, as the game finishes loading, and then does nothing, so it costs nothing in play. Its author says the same of a lag report (#45). The `enabled` switch in its settings isn't read by this version: a number written there counts either way. Changes no formula |
| [Attribute Overflow](https://www.curseforge.com/minecraft/mc-mods/attribute-overflow) | Everything to 2,147,483,647 | 1.0, 2025-07-31 | 1,900 downloads, all rights reserved, no source | No settings. Nothing it does that AttributeFix can't |
| [Health Limit Fix](https://www.curseforge.com/minecraft/mc-mods/health-limit-fix) | Everything to the largest number the game can hold | 1.0.0, 2026-10-23 | 1,400 downloads, all rights reserved, no source | Needs AttributeFix. Made for one other mod. Its page: "Very large numbers may break the display or calculations of other mods" |
| [Many Health](https://www.curseforge.com/minecraft/mc-mods/many-health) | Health up to a trillion | 1.0, 2026-07-30 | 300 downloads, MIT, no source linked | Adds an item and a command too |

### Lift them on the way to something else
| Mod | What it is | Verdict |
|---|---|---|
| [Data Attributes](https://modrinth.com/mod/dataattributes) 3.2.0 | Limits, how bonuses add up, and each creature's starting stats, from datapacks and a settings screen | The only real alternative, and much more than we need: it changes how every stat is worked out, needs two libraries, says it can conflict with AttributeFix, and its 1.20.1 Forge version came out on 2026-12-28. Setting creatures' stats is what `divine_scaling` does, by stage |
| [Ascend RPG Core](https://www.curseforge.com/minecraft/mc-mods/ascend-core) | Levels and skills for the player | No: a whole system |
| Dungeon Now Loading 2.11 (in the old modpack) | A dungeon mod that lifts health alone to 1,000,000, for its own bosses (code read) | Fine beside AttributeFix, which acts later and has the last word |

### Change the armour formula
None is needed to make a mob tougher: its health does that. They are for the day the design wants player armour above 30 points to count in full.

| Mod | What it does |
|---|---|
| [Armor Unlocked](https://www.curseforge.com/minecraft/mc-mods/armor-unlocked) (2023; 500,000 downloads; source public) | The game's formula, with at most 90% off instead of 80%, or no limit |
| [Armor Unlimited](https://modrinth.com/mod/armor-unlimited) (2025; under 400 downloads) | The same idea, set by a number |
| [Armor Curve](https://modrinth.com/mod/armor-curve) (2026) | Its own formula, written in its settings: each point gives less than the one before |
| [New Armor System](https://www.curseforge.com/minecraft/mc-mods/new-armor-system) (2026; 330 downloads) | Replaces armour altogether, with weight and wear |
| [Apothic Attributes](https://www.curseforge.com/minecraft/mc-mods/apothic-attributes) (91 million; the library of Apotheosis) | Its own formula; no hook on the limits among its code's files |

### Not for us
Unlimiter (Fabric, up to 1.16), Attribute Reset (NeoForge 1.21.1), AttributesFix (no 1.20.1 version), and mods that sell the player extra stats (Infinite Stats, Infinite Stat System). [Max Health Fix](https://modrinth.com/mod/max-health-fix) is about another fault: a player whose worn items give extra health loses it on joining. To look at when the player's own power is built.

## The pick
**AttributeFix.** Its intake is done (2026-12-30: `attributefix.md`): recommended. It does this one job, costs nothing in play, is what other mods are tested with, and its source is public. Several of the others are built on it or work around it.

Whichever mod lifts the limit, or none, `divine_scaling` says in the log when a number of the design is cut by it, so that a boss never stays weaker than written without anybody knowing.

**Worth borrowing:**
- [Balance Boss](https://www.curseforge.com/minecraft/mc-mods/balance-boss) stays at 1,024 health and makes the boss take less damage for the rest. A way out if no mod could lift the limit.
- Lifting it ourselves takes a few lines in `divine_scaling`. Not worth it while a mod does it well (least code first).

## What was searched
- **Modrinth,** about 110 wordings, 1.20.1: limit, cap, uncapped, unlimited, attribute, stat, health, 1024, armour, toughness, formula, damage reduction, boss health, combat rules, large numbers, and the same in Chinese.
- **CurseForge,** through web search (nine searches), then the pages of the likely ones.
- **GitHub:** projects, and code that writes to the limit's own field, which finds mods that lift it without saying so. Mostly content mods doing it for their own bosses.
- **The old modpack's 173 mods,** their code scanned for the same: AttributeFix and Dungeon Now Loading.
- New wordings stopped bringing new names.
- **Not looked at:** CurseForge comments; MC百科, the Chinese mod encyclopedia (its certificate had expired); Reddit and Discord, closed to Claude. If the owner wants to look there: "AttributeFix alternative 1.20.1", "boss health capped 1024", "armor cap 30 modpack".
