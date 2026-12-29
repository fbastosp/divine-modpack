# `divine_scaling`: how strong mobs, the player and items are (step 5, started)

> **Status:** current, the one document for this system. The list of special powers is done; mobs' base stats are being built; one choice waits on the owner (section 5) · **Updated:** 2026-12-29
> **Scope:** what `divine_scaling` will own, the shape its values take, what mobs and items do beyond their stats and how much of it one general way reaches, what is decided and what waits on the owner.
> **Read when:** working on mob stats, special powers, the player's power, item stats, or difficulty.
> **Code:** none yet (`mods-src/divine_scaling` when its first step is built) · **Decisions:** D-039, D-040, D-043, D-044, D-101, D-106 to D-109 · **Principles:** `docs/vision.md` · **Our mods and who owns what:** `docs/systems/README.md`
> **The lists behind section 4:** every boss, strong creature and item of the old modpack with its powers, `analysis/balance/eyes-of-divine/powers.md` (made by `tools\powers.ps1`). How it was done and checked: `docs/archive/2026-12-29-mob-and-item-powers.md`.
> **Not here:** spawn rates, structure rarity and ore amounts (`docs/systems/worldgen.md`); loot by stage (`docs/systems/unlocks.md`); who owns each value, ours or existing mods (`docs/systems/README.md`, "Values by stage").

## 1. What it will be
A mod that follows `divine_stage` like `divine_unlocks` and `divine_worldgen` do (`docs/systems/stage.md`, section 6), and owns how strong things are (D-040):

| What | How | Decided |
|---|---|---|
| Mob stats: health, damage, armour, speed, knockback resistance, follow range | multiply or add, by mob, tag, mod and dimension, by stage; **fixed when the mob spawns** | when the mob spawns: the owner, 2026-12-02; by stage: D-039 |
| The damage of everything a mob does: plain hits, projectiles, spells, breath, explosions | by who dealt it, as the hit lands, with what the mob was given when it spawned | wanted: the owner, 2026-12-29, D-106 |
| What a mob or an item does beyond its stats and its damage | section 4: what one general way reaches | **which ones: open** (section 5) |
| Item stats: attack damage and speed, armour, toughness, durability and related | **a general mechanism of fixed tuning**, by item, tag or mod: an existing item's stats never change with a stage; later stages bring new, stronger items | D-039, D-040 (the owner: "item stats would be part of divine scaling, we should have a general mechanism that tweaks items and related stats") |
| The player's own power: caps and bonuses | by stage | D-039 |
| Vanilla's local difficulty (mobs' gear and enchantments rising with the world's age and the time spent in a chunk) | a number for each stage, from 0 (as in a new world) to 1 (as in the oldest); as vanilla where none is written | D-109 |

Built in this order (the owner, 2026-12-29): mobs' base stats, the damage of everything a mob does, items' base stats, the powers he picks, the player's own power. Each is tested before the next, on a made-up design; the real numbers come in P5, from the study of other packs (D-089) and the pack's own mods.

## 2. How a strength is written, and what it means
One number for each thing (D-108):

```yaml
mobs:                                     # at the top: from the world's start
  minecraft:zombie: { health: 1.5, damage: 1.2 }   # one and a half times what the mod gives
  cataclysm: { damage: 0.8 }              # a whole mod; an id, a pattern or a #tag as well
items:                                    # at the top only: never by stage
  cataclysm:the_incinerator: { damage: 0.8, power: 0.5, cooldown: 2 }
stages:
  - id: after_dragon
    mobs:                                 # mobs that spawn from then on
      twilightforest:hydra: { health: 2, effects: 0.5, healing: 0 }
      minecraft:zombie: { armor: +4 }     # added: many mobs have none, and twice nothing is nothing
    player: { health: +4 }
    world_age: 0.5                        # vanilla's better gear: 0 as in a new world, 1 as in the oldest (D-109)
```

- **`1.5`** is one and a half times what the mod gives; **`+4`** adds four.
- **Each number stands on its own:** above, a zombie keeps its 1.5 times health once the later stage adds armour.
- **A helper follows its own line,** not its caller's.

**By stage,** the same everywhere a value changes with the stage (here, in `divine_worldgen` and in `divine_unlocks`): the game's own value, factors from the world's start, and factors from each stage on; a factor is against the game's own value, and where open stages set the same thing the stage opened last wins (D-044, as built for loot and world generation). Each override names its stage; the design file says it once and the generator writes it into this mod's settings, refusing a stage name that doesn't exist. In the game this mod works out what it needs when the world loads and again once when a stage opens, never per spawn or per tick beyond applying what was worked out.

## 3. Decided
- **Who owns mob stats: ours** (D-043), like every value by stage. Weighed and set aside: In Control!, Majrusz's Progressive Difficulty and L2Hostility; the comparison is in `docs/systems/README.md`, "Values by stage".
- **A mob keeps the strength it spawned with,** so what its hits are multiplied by is fixed at that moment too, not looked up as they land; and what it throws or places follows it.
- **What the design doesn't write stays as the mod made it.**
- **First in what is left of P1** (D-106). Before it is called finished, an agent that didn't write the code checks it against our principles (D-107).

What reading the game's code settled (2026-12-29; nothing run):
- **Stats:** all 1,056 mobs of the old instance have them, so one mechanism reaches every mob. 60 have health, damage or armour changed by their own mod as they spawn: ours has to come after. The game allows no more than 1,024 health and 30 armour, whatever is asked, unless a mod lifts it. The old instance had two: AttributeFix, and Dungeon Now Loading for health alone. Every mod that does it, compared: `docs/mods/attribute-limits.md`.
- **Damage:** changing the damage stat would miss most of it. Of the places in the mods' code where a creature hurts another, 196 follow the stat and 190 hold a number of their own (the Hydra's bite: 48). Forge asks about every hit as it lands (`LivingHurtEvent`), whoever dealt it and however, so damage is changed there. The stat itself is then left alone, or a plain hit would be changed twice.
- **Items:** the game asks for a stack's damage, attack speed and armour in one place (`ItemStack.getAttributeModifiers`, with Forge's event) and for its durability in one other (`ItemStack.getMaxDamage`): all 413 weapons and 442 armour pieces with such stats, and their tooltips with them.
- **Vanilla's local difficulty:** worked out in one place (`Level.getCurrentDifficultyAt`).

## 4. What mobs and items do beyond their stats
Read from the code of every mod in the old instance: 1,039 creatures and 12,335 items. Nothing was run. Checked against the hits the test arena measured: the list explains 89 of 93 creatures; the other four are of the kinds it can't see (a held weapon, two bosses made of a datapack's commands, a creature another mod brings to life).

**The one idea that makes it general: whose turn is it?** The game gives every creature, projectile and item its turn. Most effects are given without saying by whom (337 places in the code, against 38 that say it), but nearly always in the giver's own turn. So our mod would note whose turn it is; whatever happens in it is that mob's or that item's doing, and what it brings into the world carries its strength along. The price: a note at every creature's turn, 20 times a second, the busiest place there is. Expected too small to notice, **not measured yet**; measured first when it is built.

### 4.1 What one general way reaches
| Power | How it works | Reached |
|---|---|---|
| **Damage of anything a mob does** | a hit passes one place in the game | 546 of the 547 places where a creature attacks: 483 say who did it, 63 don't but happen in its turn (Frostmaw's ice breath, the Invoker's burst). No creature takes a player's health in any other way |
| **Effects it leaves on others:** poison, slowness, wither, burning | one place each; how long they last can be changed (their level is a whole number, too coarse for a factor) | 243 creatures give effects, 90 set on fire. Not: about 60 places that act while the mob is being struck, most of them on itself (Born in Chaos) |
| **Healing itself** | one place in the game (`LivingHealEvent`) | 170 creatures (the Wither, the Naga, Ignis). Not: healing written as "set my health", such as all of Prehistoric Fauna's dinosaurs (66) |
| **The size of its explosions** | one place, unless a mod built its own explosion (Ignis) | 49 creatures. Their damage is in the first row |
| **An item's special power:** beams, thrown things, spells, an extra hit | in the item's turn | 533 of the 576 items that have one, 18 of them arrows, which follow their bow (The Incinerator's flames, Void Forge's runes, dragonsteel's extra hit) |
| **An item's cooldown** | one place in the game, by item | all 171 items that have one, in 27 mods |
| **How far a hit throws you** | one place for the usual way, none for the rest | in part: 167 creatures push, by one way or the other |

### 4.2 What needs work mod by mod
- **How often a mob uses a power, and how many helpers it calls.** Numbers in each mod's code (Ignis waits 100 to 1,800 ticks, by the move; the Lich calls 9 helpers, 3 at a time). No general place. "Helpers" can't be counted in general either: to the game, the pieces of the Void Worm's body and Lord Pumpkinhead's next form are creatures it calls.
- **A limit on the hits a boss takes.** Seven of Cataclysm's bosses take at most 20 to 22 a hit, however strong the weapon, and less for a moment after each.
- **Item powers outside the item's turn:** 43 items (Ignitium armour's key, the Holy Sword's bonus against the undead), and more that a mod keeps in its event handlers without the item's own code (Undergarden's Forgotten tools, Legendary Monsters' shields). Their cooldown is reached, their power isn't.
- **A mod's own systems:** Mowzie's freezing bar, Ice and Fire's stone statues.
- **Settings come first.** Eight of the old instance's mods let some of this be set: Cataclysm (each boss's health, damage, healing and hit limit; its items' cooldowns); health and damage in Mowzie's Mobs, Legendary Monsters, Ice and Fire, Alex's Mobs (the Void Worm), Majrusz's, Dragonfight and Brutal Bosses.

### 4.3 What can't be done
- **Making certain death milder.** A Gorgon's stare hits for two billion: half of it still kills.
- **The shape and number of a spell's projectiles, a boss's phases,** in general.
- **Bosses made of a datapack's commands** (Ultris: 947 functions), beyond their stats and the hits that say who (`damage ... by`): "instant damage" handed to everyone nearby has no owner and no turn.

## 5. Waiting on the owner
1. **Which powers are worth building,** beside damage. Claude's pick: effects, healing and explosion size for mobs; power, cooldown, effects and healing for items. Not picked: how far a hit throws you (reached only in part) and how fast a projectile flies (an arrow's damage follows its speed, so it would change twice). What section 4.2 lists waits for a design that needs it, a mod's own settings first.

   How it works, in the owner's words "register the instant that happens" (2026-12-29): one number is changed, once, as it passes through the game. A cave spider's code says "poison this player for 7 seconds"; every mod gives that order through the same door in the game; there we see who gave it, look up its line, and with `effects: 2` the game gives 14 seconds. Nothing is raised for a while, nothing of ours runs on afterwards, and no other mob is touched. Each kind of thing has its door: a hit, an effect, a healing, an explosion, a cooldown.
2. **Which mod lifts the game's limits** (1,024 health, 30 armour). Claude's pick: AttributeFix, through its intake (`docs/mods/attribute-limits.md`). It holds nothing up: whichever mod does it, or none, a number of the design that the limit cuts is said in the log.
## 6. To see while building
- Bosses with rules of their own: several forms, a limit on the damage they take, health set again by their code, strength set by the number of players (Dungeon Now Loading).
- Creatures that grow (Ice and Fire's dragons) or are born with land, not beside a player.
- A shield wears by the hit before our change, since the game counts it earlier.
- Something else in the old instance makes many mobs' hits 1.2 times their stat (seen in the arena: Minoshroom 13.2 of 11, the game's own Warden 36 of 30). Which mod isn't known; it says why ours has to come last.

## 7. Requirements this system will answer
From the owner's list ("full control of the pack", 2026-12-02; the whole list is in `docs/systems/README.md`): 14 to 16, mob attributes, item properties and the player's own power.
