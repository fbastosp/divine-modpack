# How strong mobs are, tested: test

> Written by `tools\strength-test.ps1` (`tools\StrengthTest.java`); not edited by hand. What it checks: `docs/guides/test-tools.md`.

Server: vanilla 1.20.1 with `divine_stage`, `divine_scaling` and `divine_tools` only. Design: `docs/progression/test-design-strength.yaml`. 0 kinds of living creature read in each dimension of each phase.

**Every check held** (6661).

| Check | Asked | Failed |
|---|---:|---:|
| every phase read the player | 11 | 0 |
| nothing of ours where the design says nothing | 139 | 0 |
| the player has what the design says | 191 | 0 |
| each hit is what the design makes of it | 475 | 0 |
| the fights had hits | 2 | 0 |
| each effect, burning, healing and explosion is what the design makes of it | 306 | 0 |
| every item answers as it did | 2510 | 0 |
| each item lasts as long as the design says | 2510 | 0 |
| a thing's bar shows its wear | 130 | 0 |
| each item's stats are what the design says, in their order | 118 | 0 |
| what a player holds hits for what it says | 4 | 0 |
| what a player wears protects as it says | 4 | 0 |
| a thing breaks after the uses it says | 1 | 0 |
| what an item does beside its plain hit is what the design makes of it | 231 | 0 |
| the tries showed every kind of an item's doing | 4 | 0 |
| a player's game elsewhere would answer the same | 2 | 0 |
| the Wither is full when it is done charging | 2 | 0 |
| a player comes back at full health | 1 | 0 |
| a player who left hurt comes back as hurt | 1 | 0 |
| whose turn it is counts on the server's own thread only | 1 | 0 |
| divine_scaling is asked last of a creature joining, a hit and a healing | 1 | 0 |
| the fights showed every kind of power | 4 | 0 |
| the log | 1 | 0 |
| a line that names nobody names a mod that isn't there | 8 | 0 |
| the log says what the game's limit cut | 3 | 0 |
| no error of ours in the log | 1 | 0 |

## Phases

| Phase | Stages, in the order they opened | Dimensions read |
|---|---|---:|
| norules | - | 1 |
| norules2 | - | 0 |
| base | - | 0 |
| strong_one | strong_one | 0 |
| strong_two | strong_one, strong_two | 0 |
| strong_three | strong_one, strong_two, strong_three | 0 |
| died | strong_one | 0 |
| rejoined | strong_one | 0 |
| portal | strong_one, strong_two, strong_three | 0 |
| locked | - | 0 |
| reordered | strong_three, strong_two, strong_one | 0 |
| reloaded | strong_three, strong_two, strong_one | 0 |

## Single cases
- The player, norules: 20 of 20 health
- The player, norules2: 20 of 20 health
- Fights, base: 218 hits by 41 kinds, 11 of them with a number of the design. By whom, as the game says: a creature 208, a thing 0, nobody 0; effects at work 10
- Beside hits, base: burning 63, 0 with a number of the design, by []; effect 42, 20 with a number of the design, by [cave_spider, stray, witch, wither_skeleton]; explosion 16, 4 with a number of the design, by [creeper, ghast]; healing 34, 12 with a number of the design, by [witch, wither];
- Items, base: 1255 read, the stats of 59 and the uses of 66 changed by the design
- The test player, base: diamond_sword hits for 9.45, 1.92 a second; iron_sword hits for 8.1, 1.76 a second; stick hits for 4.5, 4 a second; stone_pickaxe hits for 3.375, 0.6 a second; worn: {armor=16.0, armor_toughness=1.5, knockback_resistance=0.20000000298023224, max_health=26.0}; a wooden sword lasted 1 uses
- Items tried, base: 179, 179 of them did something that is read, 0 failed by themselves: cooldown 3, 3 with the item's number (chorus_fruit, ender_pearl, goat_horn); effect 83, 17 with the item's number (enchanted_golden_apple, golden_apple, lingering_potion, pufferfish, rotten_flesh, spider_eye, splash_potion); healing 3, 1 with the item's number (potion); hit 196, 7 with the item's number (bow, crossbow, egg, ender_pearl, snowball, trident);
- The player, base: 22 of 22 health, max_health 22 (+2)
- base: a game told by this server (446 bytes) answers the same for all 1255 items the design names
- The player, strong_one: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), forge:entity_reach 3.5 (+0.5)
- The player, strong_two: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- The Wither from blocks, strong_three: born with 700 of 900, done charging with 900 of 900
- Fights, strong_three: 257 hits by 41 kinds, 233 of them with a number of the design. By whom, as the game says: a creature 233, a thing 0, nobody 0; effects at work 24
- Beside hits, strong_three: burning 74, 17 with a number of the design, by [blaze, zombie, zombie_villager]; effect 44, 39 with a number of the design, by [bee, cave_spider, husk, illusioner, shulker, stray, wither, wither_skeleton]; explosion 16, 16 with a number of the design, by [creeper, ghast, wither]; healing 35, 35 with a number of the design, by [allay, camel, witch, wither];
- The player, strong_three: 20 of 20 health, movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- The player, died: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), forge:entity_reach 3.5 (+0.5)
- The player, rejoined: 22.5 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), forge:entity_reach 3.5 (+0.5)
- The player, locked: 22 of 22 health, max_health 22 (+2)
- The player, reordered: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- Items, reloaded: 1255 read, the stats of 59 and the uses of 66 changed by the design
- The player, reloaded: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- reloaded: a game told by this server (446 bytes) answers the same for all 1255 items the design names

## What it cost
- What is noted as creatures and items act, and the powers: without a design: a turn: 14.5 ns as the game runs it with the mods, 5.8 ns by itself: 8.7 ns more. For 1000 creatures: 0.174 ms of every second. A carried thing's tick: 20.6 ns as the game runs it, 6.0 past the hook: 14.6 more. For one player with full pockets: 0.0105 ms of every second. An effect given: 56 ns by one with a number, 51 by nobody; a creature set on fire: 40 ns; healed: 235 ns

with one: a turn: 14.3 ns as the game runs it with the mods, 5.0 ns by itself: 9.3 ns more. For 1000 creatures: 0.185 ms of every second. A carried thing's tick: 28.9 ns as the game runs it, 5.4 past the hook: 23.5 more. For one player with full pockets: 0.0169 ms of every second. An effect given: 204 ns by one with a number, 86 by nobody; a creature set on fire: 40 ns; healed: 221 ns.
- norules: 0 kind(s) of mob named by the design, 0 of them changed now, worked out in 0.2 ms, 0.1 of them to find who is named (stages); given to 0 mob(s) as they spawned; looked up for 155 more, 2.01 microseconds each; cut by the game's limits: nothing; vanilla's local difficulty as vanilla has it; 0 item(s) named by the design, worked out in 0.0 ms (the world starts); the player as the game has them
- norules2: 0 kind(s) of mob named by the design, 0 of them changed now, worked out in 0.2 ms, 0.1 of them to find who is named (stages); given to 0 mob(s) as they spawned; looked up for 157 more, 2.0 microseconds each; cut by the game's limits: nothing; vanilla's local difficulty as vanilla has it; 0 item(s) named by the design, worked out in 0.0 ms (the world starts); the player as the game has them
- base: 79 kind(s) of mob named by the design, 78 of them changed now, worked out in 9.9 ms, 4.9 of them to find who is named (/divine reload); given to 0 mob(s) as they spawned; looked up for 157 more, 2.0 microseconds each; cut by the game's limits: nothing; vanilla's local difficulty as vanilla has it; 1255 item(s) named by the design, worked out in 32.6 ms (/divine reload); the player: {damage=x0.9, minecraft:generic.max_health=+2}
- strong_one: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 1.1 ms, 0.0 of them to find who is named (stages); given to 359 mob(s) as they spawned, 23.9 microseconds each; looked up for 168 more, 2.25 microseconds each; cut by the game's limits: minecraft:warden, minecraft:generic.max_health: 2000 wanted, 1024 allowed; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest); 1255 item(s) named by the design, worked out in 32.6 ms (/divine reload); the player: {minecraft:generic.movement_speed=x1.1, damage=x0.9, forge:entity_reach=+0.5, minecraft:generic.max_health=+4}
- strong_two: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 2.1 ms, 0.0 of them to find who is named (stages); given to 359 mob(s) as they spawned, 23.9 microseconds each; looked up for 168 more, 2.25 microseconds each; cut by the game's limits: minecraft:warden, minecraft:generic.max_health: 2000 wanted, 1024 allowed; vanilla's mobs as in a world of age 1 (0 new, 1 the oldest); 1255 item(s) named by the design, worked out in 32.6 ms (/divine reload); the player: {forge:entity_reach=+0.5, damage=x1.5, minecraft:generic.movement_speed=x1.1, minecraft:generic.armor=+3, minecraft:generic.max_health=+4}
- strong_three: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 2.2 ms, 0.0 of them to find who is named (stages); given to 359 mob(s) as they spawned, 23.9 microseconds each; looked up for 168 more, 2.25 microseconds each; cut by the game's limits: minecraft:warden, minecraft:generic.max_health: 2000 wanted, 1024 allowed; vanilla's mobs as in a world of age 1 (0 new, 1 the oldest); 1255 item(s) named by the design, worked out in 32.6 ms (/divine reload); the player: {minecraft:generic.movement_speed=x1.1, damage=x1.5, forge:entity_reach=+0.5, minecraft:generic.armor=+3}
- locked: 79 kind(s) of mob named by the design, 78 of them changed now, worked out in 0.5 ms, 0.0 of them to find who is named (stages); given to 522 mob(s) as they spawned, 56.5 microseconds each; looked up for 179 more, 2.26 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; vanilla's local difficulty as vanilla has it; 1255 item(s) named by the design, worked out in 32.6 ms (/divine reload); the player: {damage=x0.9, minecraft:generic.max_health=+2}
- reordered: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 1.3 ms, 0.0 of them to find who is named (stages); given to 522 mob(s) as they spawned, 56.5 microseconds each; looked up for 179 more, 2.26 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest); 1255 item(s) named by the design, worked out in 32.6 ms (/divine reload); the player: {forge:entity_reach=+0.5, damage=x1.5, minecraft:generic.movement_speed=x1.1, minecraft:generic.armor=+3, minecraft:generic.max_health=+4}
- reloaded: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 3.1 ms, 1.7 of them to find who is named (datapack reload); given to 522 mob(s) as they spawned, 56.5 microseconds each; looked up for 179 more, 2.26 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest); 1255 item(s) named by the design, worked out in 16.7 ms (datapack reload); the player: {forge:entity_reach=+0.5, damage=x1.5, minecraft:generic.movement_speed=x1.1, minecraft:generic.armor=+3, minecraft:generic.max_health=+4}

## Noted, not failed
- minecraft:iron_golem, minecraft:generic.knockback_resistance: the log says it was cut; none of those read was (a rider, or what one wears by chance)
- minecraft:warden, minecraft:generic.knockback_resistance: the log says it was cut; none of those read was (a rider, or what one wears by chance)
- minecraft:warden, minecraft:generic.max_health: the log says it was cut; none of those read was (a rider, or what one wears by chance)
