# `divine_scaling`: how strong mobs, the player and items are (step 5)

> **Status:** current, the one document for this system. **Done:** mobs' base stats, the damage of all they do, items' stats, the player's own power, vanilla's better gear by stage, and what mobs and items do beyond their stats (section 4.6). Tested on vanilla and with the old modpack's mods, and read by an agent that didn't write it (D-107). The real numbers come in P5, with the pack's own mods · **Updated:** 2026-12-30
> **Scope:** what `divine_scaling` owns, the shape its values take, what mobs and items do beyond their stats and how much of it one general way reaches, what is decided and what waits on the owner.
> **Read when:** working on mob stats, special powers, the player's power, item stats, or difficulty.
> **Code:** `mods-src/divine_scaling` (section 4) · **Decisions:** D-039, D-040, D-043, D-044, D-101, D-106 to D-110 · **Principles:** `docs/vision.md` · **Our mods and who owns what:** `docs/systems/README.md`
> **The lists behind section 5:** every boss, strong creature and item of the old modpack with its powers, `analysis/balance/eyes-of-divine/powers.md` (made by `tools\powers.ps1`). How it was done and checked: `docs/archive/2026-12-29-mob-and-item-powers.md`.
> **Not here:** spawn rates, structure rarity and ore amounts (`docs/systems/worldgen.md`); loot by stage (`docs/systems/unlocks.md`); who owns each value, ours or existing mods (`docs/systems/README.md`, "Values by stage").

## 1. What it is
A mod that follows `divine_stage` like `divine_unlocks` and `divine_worldgen` do (`docs/systems/stage.md`, section 6), and owns how strong things are (D-040):

| What | How | Decided |
|---|---|---|
| Mob stats: health, armour, toughness, speed, knockback resistance, how far it notices, any other by its id | multiply or add, by mob, tag, mod and dimension, by stage; **fixed when the mob spawns** (section 4.1) | when the mob spawns: the owner, 2026-12-02; by stage: D-039 |
| The damage of everything a mob does: plain hits, projectiles, spells, breath, explosions | by who dealt it, as the hit lands, with what the mob was given when it spawned (section 4.2) | wanted: the owner, 2026-12-29, D-106 |
| What a mob or an item does beyond its stats and its damage | section 5: what one general way reaches | **which ones: open** (section 6) |
| Item stats: attack damage and speed, armour, toughness, durability and related | **a general mechanism of fixed tuning**, by item, tag or mod: an existing item's stats never change with a stage; later stages bring new, stronger items | D-039, D-040 (the owner: "item stats would be part of divine scaling, we should have a general mechanism that tweaks items and related stats") |
| The player's own power: their stats and all they deal | by stage, following the stages as they open (section 4.5) | D-039 |
| Vanilla's local difficulty (mobs' gear and enchantments rising with the world's age and the time spent in a chunk) | a number for each stage, from 0 (as in a new world) to 1 (as in the oldest); as vanilla where none is written | D-109 |

Built in this order (the owner, 2026-12-29): mobs' base stats, the damage of everything a mob does, items' base stats, the powers they pick, the player's own power (built before the powers, which waited for that pick). Each is tested before the next, on a made-up design; the real numbers come in P5, from the study of other packs (D-089) and the pack's own mods.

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
- **Stats:** all 1,056 mobs of the old instance have them, so one mechanism reaches every mob. 60 have health, damage or armour changed by their own mod as they spawn: ours has to come after. The game allows no more than 1,024 health and 30 armour, whatever is asked, unless a mod lifts it. In the pack AttributeFix does, to 1,000,000 (D-111). The old instance had two: AttributeFix, and Dungeon Now Loading for health alone. Every mod that does it, compared: `docs/mods/attribute-limits.md`.
- **Damage:** changing the damage stat would miss most of it. Of the places in the mods' code where a creature hurts another, 196 follow the stat and 190 hold a number of their own (the Hydra's bite: 48). Forge asks about every hit as it lands (`LivingHurtEvent`), whoever dealt it and however, so damage is changed there. The stat itself is then left alone, or a plain hit would be changed twice.
- **Items:** the game asks for a stack's damage, attack speed and armour in one place (`ItemStack.getAttributeModifiers`, with Forge's event) and for its durability in one other (`ItemStack.getMaxDamage`; only the bar under a worn thing is reckoned elsewhere, section 4.4): all 413 weapons and 442 armour pieces with such stats, and their tooltips with them.
- **Vanilla's local difficulty:** worked out in one place (`Level.getCurrentDifficultyAt`), and in one more while land is made (`WorldGenRegion`).

## 4. How it works
### 4.1 Mobs' base stats (step 1, built 2026-12-29)
**A mob gets its strength once, as it joins the world for the first time, and keeps it.** Then the numbers in force for its kind, in that dimension, are put on it the way the game itself raises a stat (a modifier), and the game saves them with it. A stage that opens later changes the mobs that spawn from then on.

| When | What happens | Where |
|---|---|---|
| the world loads, `/divine reload`, `/reload` | which lines of the design name which kind of creature (its id, its `#tags`, its mod). A line that names nobody, or a stat nobody has, is said in the log | `Mobs.name` |
| then, and each time a stage opens | what each named kind gets now, in each dimension of the world (dimensions the same lines reach share one table) | `Mobs.follow` |
| a creature joins the world | one lookup by its kind. A kind no line ever names: nothing more. A named one, the first time: its numbers, its health, its mark | `Spawned.joining`, last among Forge's listeners to that moment, so that what its own mod does to it comes before |

- **The mark:** a mob that crosses a portal is a new creature to the game, with everything copied. So a mob of a kind the design names carries a small note, saved with it, that it has had its strength, also when that was "nothing now". Mobs that were in a world before the design named them stay as they were, through a portal too.
- **Times is the game's last step:** it multiplies whatever the stat comes to, also when the mob's own mod sets it later (a slime's size, a dragon that grows).
- **Current health:** full stays full; a wounded one keeps its share. The Wither, summoned at a third of its health and gaining 220 while it charges, misses the same amount instead, so that it is full when the fight starts.
- **`sight`:** the game copies the distance into a mob's hunting behaviour before its stats can change, so the behaviour is told again (also each time the mob is read from disk).
- **A raid's bar** counts its raiders before they join the world; it is told what they got.
- **The game's limits** (`docs/mods/attribute-limits.md`): a number cut by one is said in the log as the tables are made, once for each kind and stat, and by `/divine strength`. It goes by what a kind starts from: a creature that its own mod makes stronger as it spawns may be cut without a word.
- **Not changed:** the player (section 4.5), the armour stand.

**What it doesn't reach:** creatures moved by their own code instead of the speed stat; creatures that hunt by a distance of their own (`sight` then only makes them follow longer; ten in the old modpack: five of Alex's Mobs', the five golems of Brass-Amber BattleTowers; and vanilla's piglins, piglin brutes, hoglins and zoglins, which look for players 16 blocks around them); "bosses" that aren't living creatures to the game.

**What it costs,** with every one of the old modpack's 1,047 kinds named: 22 thousandths of a second as the world loads, 8 to 21 as a stage opens, 8 to 9 millionths of a second for each mob that spawns.

### 4.2 The damage of everything a mob does (step 2, built 2026-12-29)
`damage: 1.5` makes each hit one and a half times what the mod's code gives it: plain hits, projectiles, spells, breath, explosions. **As a hit lands,** last among Forge's listeners to that moment and before armour, its amount is changed by the number of whoever dealt it:

1. the creature the hit names as behind it (nearly always); a dragon's wing counts for the dragon;
2. else the thing it names: an arrow whose shooter is gone, a spell without a caster;
3. else whose turn it is: a boss's breath that hurts "by magic", in the boss's own turn. What a creature does to one it holds comes in the held one's turn, and counts as the holder's all the same (Cataclysm's Ignis burns its catch and heals off it).

- **The number is the one the mob spawned with.** It carries it in the game's own saved data, under the same mark, and hands it to what it brings into the world (arrows, clouds, fangs, lightning), so a thing is as strong as its maker was, also when the maker is gone.
- **The game's comparisons come first:** of two hits within half a second the weaker counts for nothing, by what the mods gave; then the number. A shield likewise wears by the hit as the mod gave it.
- **Left alone:** what a creature does to itself, and an effect at work (poison, burning): that comes in the victim's own turn. How long an effect lasts is a power of its own (section 5).
- **A helper follows its own line,** not its caller's: with an evoker at 3, its fangs hit three times as hard and its vexes don't.
- **The damage stat isn't touched:** half of the places where the mods' creatures hurt don't follow it, and a plain hit would be changed twice.

**Whose turn it is** (`Turn`) is noted by one hook around the game's own turn of every creature and thing, 20 times a second each. **Measured:** 12 to 15 billionths of a second a turn; with 1,000 of them, 0.2 to 0.3 thousandths of a second in every second.

Measured, each kind for ten seconds against a still villager: on vanilla 501 hits by 43 kinds, each what the design says. **With the old modpack's mods 3,622 hits by 532 kinds; of the 3,417 that should change, all but two did.** 45 of them name nobody (the Lich's bolts, Umvuthi's sunbeam, the Invoker's burst): whose turn it was found them.

**What it doesn't reach:** a creature that strikes back from inside its own "I was hurt" and names nobody (those two: Born in Chaos' thornshell crab, Unearthed Journey's diodon); their hits stay as the mod made them.

### 4.3 How old vanilla takes the world to be (D-109, built 2026-12-29)
Vanilla gives its mobs more and better gear, and its zombies leaders, by the days played and the time somebody has spent in a place. It works that out in one place, and in one more while land is made; there, a design's `world_age` stands in for both: 0 as in a new world, 1 as in the oldest. Everything that asks for it follows: zombies' and skeletons' gear and its enchantments, zombie leaders, phantoms, big slimes, and mods' mobs that go by it. Where no open stage (nor the start) says a number, vanilla's own sum stands. In new land, 1 is what vanilla has there in its oldest world: it never counts time spent where nobody has been. (`WorldAge`, `mixin/LevelMixin`, `mixin/WorldGenRegionMixin`.)

Measured on Normal, in a world 104 days old: at 0 none of 2,000 zombies wears armour; at 1, 292 do and 110 lead others. A leader has up to five times a zombie's health but isn't filled up to it: vanilla's own way, kept.

### 4.4 Items' own stats (step 3, built 2026-12-30)
**The same from the first day to the last** (D-039): one list at the top of the design, no stages, no dimensions. What a weapon hits for and how fast it is ready, what armour takes off, how many uses a thing has, or any stat an item gives, by its id.

- **In the numbers people see.** A diamond sword holds "+6 damage" and "-2.4 speed", and its tooltip says 7 and 1.6, the player's own 1 and 4 counted in. `damage: 1.5` makes it 10.5, `attack_speed: 1.2` makes it 1.92: a faster sword is faster.
- **Nothing is written into the item.** The game asks a stack for its stats in two places (what it gives to whoever wears or holds it; how many uses it has), and there the answer is changed, after every other mod's say in it; and in a third, the bar under a worn thing, which the game reckons from the item's own number. So tooltip, bar and use agree, and an item found before the design changed is as one found after.
- **Something it doesn't have:** a line that names the item by its id can give it (a stick with `damage: +4` is a weapon of 5; an elytra with `armor: +3` protects). A wider line (a mod, a pattern, a `#tag`, `*:*`) adds only to items that have it: `cataclysm: { armor: +1 }` is that mod's armour, not every block of it held in the hand. What doesn't wear out never starts to. A line that changes nothing, since none of the items it names has that stat (a bow has no `damage`), is said in the log.
- **`*:*`** is every item.
- **While tuning:** after `/divine reload` tooltips and uses are new at once; what somebody wears or holds counts anew once it is put on or taken in hand again. A stat whose line was deleted stays on whoever held the thing until they hold another weapon, die or join again.
- **In a mob's hands too.** The game counts an item for whoever holds or wears it: a zombie with the sword hits harder by it, a husk born in the helmet of the test design can hold four more health. That comes on top of the mob's own line.
- **A player's game elsewhere** (a server on another PC) is told the design's lines with the stages, and works out the same answers for its tooltips; once more when the server's `#tags` arrive, which at joining is after. In single player there is one table for both. (That such a game answers the same is asked in every test; a real second game was never tried.)

**What it costs:** once as the world loads, with a design that names every item: 25 thousandths of a second for vanilla's 1,255, 55 to 160 for the old modpack's 12,384. While playing, 10 to 60 billionths of a second each time the game asks for a thing's uses, and 0.1 to 0.3 millionths when it asks what a thing gives, which is when it is put on, taken in hand or its tooltip shows.

**What it doesn't reach:** a bow's and a crossbow's damage, which is the arrow's (with the item powers, section 5); mods that read an item's numbers from its class instead of asking the stack (a mob choosing the better of two swords; one library's helper among the old modpack's mods); what is worn in a slot that another mod adds (Curios), if it gives its stats that mod's own way: a line on the Aether's gloves changes nothing. And one fault of the game's own, for any mod's item: extra hearts given by something worn are empty after joining the world again. Max Health Fix mends it (`docs/mods/attribute-limits.md`); only needed if the design gives hearts that way. Read, not tested.

### 4.5 The player's own power (built 2026-12-30)
The same words and numbers as a mob's, for every player alike, at the top or under a stage. Unlike a mob's, **it follows the stages as they open:** put on whoever is there when one does, and on whoever joins or comes back to life. `damage` is of all they deal, by the number in force as the hit lands: also a hit that names nobody, when the code of an item they use deals it, or a thing they brought into the world.

- **Hearts:** more come full to someone at full health and empty to someone who is hurt; fewer take only what no longer fits. After dying a player comes back full; back from the End, or joining again, as hurt as before.
- **Saved with the player,** since the game reads a player's health before any mod acts, and would cut it to 20 if the extra hearts weren't there yet.
- **Not here:** caps, enchantment levels, a death penalty (section 6).

### 4.6 What mobs and items do beyond their stats (step 4, D-110, built 2026-12-30)
**It doesn't look around while people play.** The game itself runs a step each time something is poisoned, set on fire, healed, blown up or put on cooldown, whichever mod asks for it. At that step the number of whoever does it is applied, once: a mob carries its own since it spawned, an item's is in the table made when the settings loaded. Where nothing happens, nothing runs.

| In the design | What changes | "Plus" is in | Where |
|---|---|---|---|
| mob, item: `effects` | how long what it leaves lasts: poison, slowness, a potion's effect, burning. `0`: not given at all. Not how strong it is | seconds | `LivingEntity.addEffect` and `forceAddEffect`; `Entity.setSecondsOnFire` |
| mob, item: `healing` | how much a mob heals itself, or whoever it heals; how much an item heals | health | Forge's event for a healing |
| mob: `explosion` | how big its explosions are. A bigger one hits harder too, by the game's own sum (as a charged creeper's); `damage` is on top | blocks | `ServerLevel.explode` |
| item: `power` | every hit that isn't its plain one: arrows, what it throws, a beam, an extra hit | health | as a hit lands (4.2) |
| item: `cooldown` | how long it takes to be ready again | seconds | `ItemCooldowns.addCooldown`, on the server, which tells the player's game |

- **Whose doing it is:** a mob's, as for its damage (4.2). An item's, while the game runs the item's own code (somebody uses it, hits with it, holds, wears or carries it), and by what that code brings into the world, which carries the item's numbers as an arrow carries its shooter's. An item's code runs in the turn of whoever uses it, so a hit in it that names nobody is theirs.
- **What answers a blow isn't the striker's.** In a mob's turn, a good effect or a healing that a player gets and that names nobody comes from what they wear or hold: a Totem of Undying gives what it always gives, whoever struck. And thorns, as an arrow lands, hurt the archer as they always do: they don't take the bow's number.
- **One number, once:** an effect that brings another as it takes hold, for as long as it lasts itself (Born in Chaos' Lifesteal brings Wither), was changed already; the second is left as asked.
- **The item's number comes first, then that of whoever uses it:** with a bow at `power: 2` and the player at `damage: 0.9`, an arrow of 6 hits for 10.8.
- **A weapon's plain hit is its `damage`,** never its power.
- **What a creature does to itself stays as it is** (a witch's own potion lasts what it lasts), also through a thing it brought into the world, which notes whose it is: an ender pearl's fall doesn't go by its thrower's `damage`. What an item does to its own user counts, by the item's number (a golden apple, that fall).
- **The Wither's filling up before its fight isn't healing:** with `healing: 0` it would start at a third of its health.
- **What works in an instant** (a healing potion) has no length; what never ends still doesn't.

**What it doesn't reach:** section 5.1, "Not", row by row; what no item's own code does: an arrow or a potion from a dispenser, a skeleton shooting with a bow (its arrows follow the skeleton alone); a projectile that acts as a player touches it instead of as it lands (two of Stalwart Dungeons', the only ones in the old modpack).

**Tried with the old modpack's mods** (2026-12-30): each of the 2,204 items with code of their own used by a player, and all 1,047 kinds of creature fighting. Of what they did, all but what is said here came out as the design says: 192 items' effects, 142 items' hits, 113 items' waits; 100 creatures' effects, 29 creatures' explosions, 24 creatures healing themselves. A creature that strikes back from inside its own "I was hurt" and names nobody isn't reached here either (four: those of 4.2, Alex's Mobs' platypus and sunbird).

**What to know when writing numbers** (found by the second reader, 2026-12-30):
- **An effect that a mod renews from what is left of it** counts the number again at each hit. With `effects: 2`, seven quick hits of Born in Chaos' Frostbitten Blade come to 24 minutes instead of 7 seconds; Species' Wicked Dope does the same with every effect its user has. Two items among twenty mods searched; nothing in the game tells such a renewal from a new effect. Leave `effects` off those.
- **A bad effect that a worn thing gives its own wearer** as it answers a blow, and names nobody, goes by the striker's number.
- **A weapon whose special goes by its wielder's attack damage** (Cataclysm's Infernal Forge and a few more) gets `damage` and `power` both.
- **A potion's tooltip** goes on showing the mod's time when `effects` changes how long it lasts. A small hook could mend it, if the pack ever changes potions.
- **The game's own debug screen (F3)** works out "Local Difficulty" by itself: it shows vanilla's number whatever `world_age` says.

**What it costs,** measured with a design that names everything: an effect given takes 0.17 to 0.24 millionths of a second instead of 0.05; for each thing a player carries 20 billionths of a second a tick, 34 when the design names it, so with full pockets at most 25 millionths of a second in every second. A creature set on fire, an explosion or a cooldown takes less than an effect, a healing about as much, and all of them are rarer.

### 4.7 Asking it, and the code
**What lasts.** Which stages are open is kept in the world; a mob's strength and a player's hearts are the game's own numbers, saved with them; items and what each number does are read from the settings each time the world starts. So a world left and opened again, a game closed, a server restarted: all as before (tested with a stage open, 2026-12-31).

`/divine strength` (what is in force, what it cost, what the limits cut), `/divine strength mob KIND [DIMENSION]` (what one that spawns now gets, and from which line), `/divine strength of TARGETS` (what these mobs carry), `/divine strength item ITEM` (what the design makes of it), `/divine strength told` (whether a game told by this server would answer the same). Operators only.

**Code** (`mods-src/divine_scaling/src/main/java/divine/scaling/`): `DivineScaling` (set-up, the moment a creature joins, commands), `ScalingConfig` (reads `config/divine_scaling.json`), `Strengths` (the lines, and which number is in force: pure logic), `Target` (what a line names), `Change` (one number), `Mobs` (who is named, what each gets), `Spawned` (gives it), `Deeds` and `Turn` (4.2), `WorldAge` (4.3), `Items` and `ItemNumbers` (4.4), `Players` (4.5), `mixin/`: small openings into the game (a hunting behaviour's distance, a raid's count, how long an effect lasts), and the hooks: whose turn it is (`ServerLevelMixin`, 4.2; explosions too; and `EntityMixin`, for one that holds another), the world's age (`LevelMixin`, `WorldGenRegionMixin`, 4.3), an item's stats and its bar (`ItemStackMixin`, `ItemMixin`, 4.4), and for the powers (4.6) effects (`LivingEntityMixin`), burning (`EntityMixin`), cooldowns (`ItemCooldownsMixin`) and whose doing an item's code is (`ItemDoingMixin`, `InventoryMixin`, `ForgeHooksMixin`, and two in `LivingEntityMixin`). Unit tests: `ChangeTest`, `StrengthsTest`, `SpawnedTest`, `WorldAgeTest`, `ItemNumbersTest`, `PlayersTest`, `DeedsTest`, `ScalingConfigTest`. The test in the game: `tools\strength-test.ps1` (`docs/guides/test-tools.md`).

### 4.8 What it costs while playing
**Nothing that can be measured** (2026-12-30): the same crowded fight in the game window with the old modpack's 172 mods, twice without this mod and twice with it at work on every creature and item, the second time with the powers too. Frames a second: 111 and 113 without, 114 and 113 with. The server's tick: 26 and 25 thousandths of a second without, 24 and 27 with (it has 50). Two runs differ by chance more than by the mod. What it does pay is paid once, as the world loads (about a sixth of a second for that pack) and as a stage opens (up to 21 thousandths). `tests\client\big-strength-cost.json`; the numbers: the worklog, `docs/archive/2026-12-29-mob-and-item-strength.md`.

## 5. What mobs and items do beyond their stats
Read from the code of every mod in the old instance: 1,039 creatures and 12,335 items. Nothing was run. Checked against the hits the test arena measured: the list explains 89 of 93 creatures; the other four are of the kinds it can't see (a held weapon, two bosses made of a datapack's commands, a creature another mod brings to life).

**The one idea that makes it general: whose turn is it?** The game gives every creature, projectile and item its turn. Most effects are given without saying by whom (337 places in the code, against 38 that say it), but nearly always in the giver's own turn. So our mod would note whose turn it is; whatever happens in it is that mob's or that item's doing, and what it brings into the world carries its strength along. The price: a note at every creature's turn, 20 times a second, the busiest place there is. Measured when it was built: 12 to 15 billionths of a second a turn, far too little to notice (section 4.2).

### 5.1 What one general way reaches
| Power | How it works | Reached |
|---|---|---|
| **Damage of anything a mob does** (built: 4.2) | a hit passes one place in the game | 546 of the 547 places where a creature attacks: 483 say who did it, 63 don't but happen in its turn (Frostmaw's ice breath, the Invoker's burst). No creature takes a player's health in any other way |
| **Effects it leaves on others:** poison, slowness, wither, burning (built: 4.6) | one place each; how long they last can be changed (their level is a whole number, too coarse for a factor) | 243 creatures give effects, 90 set on fire. Not: about 60 places that act while the mob is being struck, most of them on itself (Born in Chaos) |
| **Healing itself** (built: 4.6) | one place in the game (`LivingHealEvent`) | 170 creatures (the Wither, the Naga, Ignis). Not: healing written as "set my health", such as all of Prehistoric Fauna's dinosaurs (66) |
| **The size of its explosions** (built: 4.6) | one place, unless a mod built its own explosion (Ignis) | 49 creatures. Their damage is in the first row |
| **An item's special power:** beams, thrown things, spells, an extra hit (built: 4.6) | in the item's turn | 533 of the 576 items that have one, 18 of them arrows, which follow their bow (The Incinerator's flames, Void Forge's runes, dragonsteel's extra hit) |
| **An item's cooldown** (built: 4.6) | one place in the game, by item | all 171 items that have one, in 27 mods |
| **How far a hit throws you** | one place for the usual way, none for the rest | in part: 167 creatures push, by one way or the other |

### 5.2 What needs work mod by mod
- **How often a mob uses a power, and how many helpers it calls.** Numbers in each mod's code (Ignis waits 100 to 1,800 ticks, by the move; the Lich calls 9 helpers, 3 at a time). No general place. "Helpers" can't be counted in general either: to the game, the pieces of the Void Worm's body and Lord Pumpkinhead's next form are creatures it calls.
- **A limit on the hits a boss takes.** Seven of Cataclysm's bosses take at most 20 to 22 a hit, however strong the weapon, and less for a moment after each.
- **Item powers outside the item's turn:** 43 items (Ignitium armour's key, the Holy Sword's bonus against the undead, the bandages of Majrusz's Difficulty), and more that a mod keeps in its event handlers without the item's own code (Undergarden's Forgotten tools, Legendary Monsters' shields). Their cooldown is reached, their power isn't.
- **A mod's own systems:** Mowzie's freezing bar, Ice and Fire's stone statues.
- **Settings come first.** Eight of the old instance's mods let some of this be set: Cataclysm (each boss's health, damage, healing and hit limit; its items' cooldowns); health and damage in Mowzie's Mobs, Legendary Monsters, Ice and Fire, Alex's Mobs (the Void Worm), Majrusz's, Dragonfight and Brutal Bosses.

### 5.3 What can't be done
- **Making certain death milder.** A Gorgon's stare hits for two billion: half of it still kills.
- **The shape and number of a spell's projectiles, a boss's phases,** in general.
- **Bosses made of a datapack's commands** (Ultris: 947 functions), beyond their stats and the hits that say who (`damage ... by`): "instant damage" handed to everyone nearby has no owner and no turn.

## 6. Waiting on the owner
1. **What else the player's own power should cover.** Built: their stats and all they deal, by stage. The old list of wishes (2026-12-02) also names caps, enchantment levels and a death penalty; each would be a mechanism of its own, so none is built without a word.

## 7. To see while building
- Bosses with rules of their own: several forms, a limit on the damage they take, health set again by their code, strength set by the number of players (Dungeon Now Loading).
- Creatures that grow (Ice and Fire's dragons) or are born with land, not beside a player.
- Something else in the old instance makes many mobs' hits 1.2 times their stat (seen in the arena: Minoshroom 13.2 of 11, the game's own Warden 36 of 30). Which mod isn't known; it says why ours has to come last.

## 8. Requirements this system answers
From the owner's list ("full control of the pack", 2026-12-02; the whole list is in `docs/systems/README.md`): 14 to 16, mob attributes, item properties and the player's own power.
