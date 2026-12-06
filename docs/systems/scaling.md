# `divine_scaling`: how strong mobs, the player and items are (planned)

> **Status:** current, the one document for this system; nothing built yet · **Updated:** 2026-12-06
> **Scope:** what `divine_scaling` will own, the shape its values take, what is decided and what waits on the owner.
> **Read when:** working on mob stats, the player's power, item stats, or difficulty.
> **Code:** none yet (`mods-src/divine_scaling` when its first step is built) · **Decisions:** D-039, D-040 · **Principles:** `docs/vision.md` · **Our mods and who owns what:** `docs/systems/README.md`
> **Not here:** spawn rates, structure rarity and ore amounts (`docs/systems/worldgen.md`); loot by stage (`docs/systems/unlocks.md`); who owns each value, ours or existing mods (`docs/systems/README.md`, "Values by stage").

## 1. What it will be
A mod that follows `divine_stage` like `divine_unlocks` and `divine_worldgen` do (`docs/systems/stage.md`, section 6), and owns how strong things are (D-040):

| What | How | Decided |
|---|---|---|
| Mob stats: health, damage, armour, speed, knockback resistance, follow range | multiply or add, by mob, tag, mod and dimension, by stage; **fixed when the mob spawns** | when the mob spawns: the owner, 2026-12-02; by stage: D-039 |
| The player's own power: caps and bonuses | by stage | D-039 |
| Vanilla's local difficulty (mobs' gear and enchantments rising with the world's age and the time spent in a chunk) | tied to the stages, or left as vanilla has it | **open**: D-039 says difficulty comes from stages only; the owner hasn't decided this one |
| Item stats: attack damage and speed, armour, toughness, durability and related | **a general mechanism of fixed tuning**, by item, tag or mod: an existing item's stats never change with a stage; later stages bring new, stronger items | D-039, D-040 (the owner: "item stats would be part of divine scaling, we should have a general mechanism that tweaks items and related stats") |

## 2. The shape of a value by stage
The same everywhere a value changes with the stage (here, in `divine_worldgen` and in `divine_unlocks`): a base value, and overrides that apply once a stage is open (the latest opened wins). Each override names its stage; the design file says it once and the generator writes it into this mod's settings, refusing a stage name that doesn't exist. In the game this mod works out what it needs when the world loads and again once when a stage opens, never per spawn or per tick beyond applying what was worked out.

## 3. What waits on the owner
- **Who owns mob stats: ours, In Control! or Majrusz's Progressive Difficulty.** Claude's pick: ours, after a fair side-by-side test (build the step, set up the same rule in In Control!, compare the values and the cost per spawn). In Control! (not in the old instance) has world-wide "phases" our stages could switch; Majrusz's (in the old instance) runs its own Normal, Expert and Master stages, to check against "stages only" (D-039); so is L2Hostility, the third candidate on the earlier backlog. The comparison of existing mods is in `docs/systems/README.md`, "Values by stage".
- **Vanilla's local difficulty:** keep it, or tie it to the stages. Claude's pick: tie it to the stages (D-039).
- The steps' order and plan once those are settled: mob stats first (step 5), then the player's power, then item stats.

## 4. Requirements this system will answer
From the owner's list ("full control of the pack", 2026-12-02; the whole list is in `docs/systems/README.md`): 14 to 16, mob attributes, item properties and the player's own power.
