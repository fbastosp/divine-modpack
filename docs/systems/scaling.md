# `divine_scaling`: how strong mobs, the player and items are (planned)

> **Status:** current, the one document for this system; nothing built yet · **Updated:** 2026-12-29
> **Scope:** what `divine_scaling` will own, the shape its values take, what is decided and what waits on the owner.
> **Read when:** working on mob stats, the player's power, item stats, or difficulty.
> **Code:** none yet (`mods-src/divine_scaling` when its first step is built) · **Decisions:** D-039, D-040, D-043, D-101, D-106 · **Principles:** `docs/vision.md` · **Our mods and who owns what:** `docs/systems/README.md`
> **Not here:** spawn rates, structure rarity and ore amounts (`docs/systems/worldgen.md`); loot by stage (`docs/systems/unlocks.md`); who owns each value, ours or existing mods (`docs/systems/README.md`, "Values by stage").

## 1. What it will be
A mod that follows `divine_stage` like `divine_unlocks` and `divine_worldgen` do (`docs/systems/stage.md`, section 6), and owns how strong things are (D-040):

| What | How | Decided |
|---|---|---|
| Mob stats: health, damage, armour, speed, knockback resistance, follow range | multiply or add, by mob, tag, mod and dimension, by stage; **fixed when the mob spawns** | when the mob spawns: the owner, 2026-12-02; by stage: D-039 |
| The player's own power: caps and bonuses | by stage | D-039 |
| Vanilla's local difficulty (mobs' gear and enchantments rising with the world's age and the time spent in a chunk) | tied to the stages, or left as vanilla has it | **open**: D-039 says difficulty comes from stages only; the owner hasn't decided this one |
| Item stats: attack damage and speed, armour, toughness, durability and related | **a general mechanism of fixed tuning**, by item, tag or mod: an existing item's stats never change with a stage; later stages bring new, stronger items | D-039, D-040 (the owner: "item stats would be part of divine scaling, we should have a general mechanism that tweaks items and related stats") |

| **What a mob or an item does beyond its stats:** projectiles, spells, breath, explosions, effects, healing, summoned helpers, cooldowns, an item's special power | to be listed first, then the owner chooses from options (section 3) | wanted: the owner, 2026-12-29, D-106 |

## 2. The shape of a value by stage
The same everywhere a value changes with the stage (here, in `divine_worldgen` and in `divine_unlocks`): the game's own value, factors from the world's start, and factors from each stage on; a factor is against the game's own value, and where open stages set the same thing the stage opened last wins (D-044, as built for loot and world generation). Each override names its stage; the design file says it once and the generator writes it into this mod's settings, refusing a stage name that doesn't exist. In the game this mod works out what it needs when the world loads and again once when a stage opens, never per spawn or per tick beyond applying what was worked out.

## 3. Decided, and what still waits on the owner
- **Who owns mob stats: ours** (D-043, 2026-12-06), like every value by stage: built now as a tool and proved with a test design, after loot by stage and step 6. Weighed and set aside: In Control! (world-wide "phases" our stages could switch), Majrusz's Progressive Difficulty (its own Normal, Expert and Master stages, against "stages only", D-039) and L2Hostility (the earlier backlog's third candidate); the comparison is in `docs/systems/README.md`, "Values by stage".
- **Vanilla's local difficulty:** keep it, or tie it to the stages. Claude's pick: tie it to the stages (D-039). Open.
- Order within this mod: mobs, then items, then the player's power (D-106).
- **When:** first in what is left of P1 (D-106; D-101 had it after the design file). Built and proved on a made-up design. The real numbers come in P5: from the study of other packs (D-089) and the pack's own mods.
- **Checked on paper, 2026-12-29** (nothing run; the old instance's numbers: `analysis/balance/eyes-of-divine/`):
  - **Health, armour, speed and the other stats:** all 1,056 mobs have them, so one mechanism reaches every mob. 60 have health, damage or armour changed by their own mod as they spawn: ours has to come after.
  - **Damage is the hard part.** Of 93 strong creatures whose real hits were measured, 39 hit for what their damage stat says (within 15%) and 54 don't: spells, projectiles and numbers written in the mod's code. Changing the stat would miss more than half. Forge asks about every hit as it lands (`LivingHurtEvent`), whoever dealt it and however, so damage is changed there, by who dealt it. The stat itself is then left alone, or a plain hit would be changed twice.
  - **Items:** the game asks for a stack's damage, attack speed and armour in one place (`ItemStack.getAttributeModifiers`, with Forge's event) and for its durability in one other (`ItemStack.getMaxDamage`): all 413 weapons and 442 armour pieces with such stats, and their tooltips with them. A special power written in an item's code isn't reached.
  - **Special powers** (read, 2026-12-29; nothing run). The Wither has a damage stat of 2 and skulls that hit for 8; the Ender Dragon has none, and hits for 11; Twilight Forest's Knight Phantom 7, and 16.8 with its own attack; Blue Skies' Starlit Crusher 10, and roots that hit for 3 again and again. What the game offers one general place for: the damage of anything (`LivingHurtEvent`: who dealt it, with what projectile, of what kind), healing (`LivingHealEvent`), an item's cooldown (`ItemCooldowns.addCooldown`: 31 of the old instance's mods use it). Only in part: effects such as poison, since the code that gives one mostly doesn't say who did (45 mods don't, 9 do; the moment of a hit may tell). In no general place: how often a mob uses an ability, how many helpers it calls, how a spell is shaped: a mod's own settings, or work mod by mod.
  - **A mob keeps the strength it spawned with,** so what its hits are multiplied by is fixed at that moment too, not looked up as they land; and a projectile follows its thrower.
  - **Vanilla's local difficulty:** worked out in one place (`Level.getCurrentDifficultyAt`).
  - **To see while building:** bosses with rules of their own (several forms, a limit on the damage they take, health set again by their code).

## 4. Requirements this system will answer
From the owner's list ("full control of the pack", 2026-12-02; the whole list is in `docs/systems/README.md`): 14 to 16, mob attributes, item properties and the player's own power.
