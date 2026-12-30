# How strong mobs are, tested: test

> Written by `tools\strength-test.ps1` (`tools\StrengthTest.java`); not edited by hand. What it checks: `docs/guides/test-tools.md`.

Server: vanilla 1.20.1 with `divine_stage`, `divine_scaling` and `divine_tools` only. Design: `docs/progression/test-design-strength.yaml`. 80 kinds of living creature read in each dimension of each phase.

**2 of 52893 checks failed.**

| Check | Asked | Failed |
|---|---:|---:|
| every phase read the player | 13 | 0 |
| nothing of ours where the design says nothing | 12967 | 0 |
| the player has what the design says | 225 | 0 |
| vanilla's local difficulty by the world's age | 9 | 0 |
| zombies' gear by the world's age | 18 | 0 |
| notices a player from its distance and no farther | 6 | 0 |
| each stat is what the design says | 13797 | 0 |
| half a second later it still has it | 12262 | 0 |
| it carries the design's number for what it does | 3520 | 0 |
| full as without rules, or the same share | 880 | 0 |
| one given sight hunts from that far | 239 | 0 |
| every phase read the creatures | 11 | 0 |
| the Wither is full when it is done charging | 4 | 0 |
| a raid counts what its raiders have | 1 | 0 |
| each hit is what the design makes of it | 495 | 0 |
| the fights had hits | 3 | 0 |
| each effect, burning, healing and explosion is what the design makes of it | 340 | 1 |
| every item answers as it did | 2510 | 0 |
| each item lasts as long as the design says | 2510 | 0 |
| a thing's bar shows its wear | 130 | 0 |
| each item's stats are what the design says, in their order | 118 | 0 |
| what a player holds hits for what it says | 4 | 0 |
| what a player wears protects as it says | 4 | 0 |
| a thing breaks after the uses it says | 1 | 0 |
| what an item does beside its plain hit is what the design makes of it | 230 | 1 |
| the tries showed every kind of an item's doing | 4 | 0 |
| each single case comes out right | 6 | 0 |
| a player's game elsewhere would answer the same | 2 | 0 |
| a player comes back at full health | 1 | 0 |
| a player who left hurt comes back as hurt | 2 | 0 |
| without our number, the stat is as with no rules | 2487 | 0 |
| every dimension's table of creatures is ready as the world starts | 1 | 0 |
| divine_scaling is asked last of a creature joining, a hit and a healing | 1 | 0 |
| the fights showed every kind of power | 4 | 0 |
| creatures that stay keep their strength | 61 | 0 |
| the log | 1 | 0 |
| a line that names nobody names a mod that isn't there | 12 | 0 |
| the log says what the game's limit cut | 9 | 0 |
| no error of ours in the log | 1 | 0 |
| the log says which lines on items do nothing | 4 | 0 |

## Failed
- what an item does beside its plain hit is what the design makes of it: base, minecraft:ender_pearl: hit fall on the player by - with - (the item's doing): 5 became 6.75, should be 7.5 (item x1.5, then null)
- each effect, burning, healing and explosion is what the design makes of it: strong_three, minecraft:camel fights: burning on minecraft:camel by - with - (its own doing): 5 became 8, should be 5 (null)

## Phases

| Phase | Stages, in the order they opened | Dimensions read |
|---|---|---:|
| norules | - | 3 |
| norules2 | - | 1 |
| base | - | 3 |
| strong_one | strong_one | 1 |
| strong_two | strong_one, strong_two | 1 |
| strong_three | strong_one, strong_two, strong_three | 3 |
| died | strong_one | 0 |
| rejoined | strong_one | 0 |
| fromtheend | strong_one | 0 |
| portal | strong_one, strong_two, strong_three | 0 |
| locked | - | 1 |
| restarted | - | 0 |
| reordered | strong_three, strong_two, strong_one | 1 |
| reloaded | strong_three, strong_two, strong_one | 1 |

## Single cases
- The player, norules: 20 of 20 health
- Vanilla's gear, norules (world age as vanilla: day 104): local difficulty 2.5001, should be 2.5001; 77 of 2000 zombies wear armour, about 75.0093 should; 27 of 2000 zombies lead, about 25.0031 should
- norules: minecraft:husk, a player 55 blocks away, should see 35.4518 far: not noticed
- The player, norules2: 20 of 20 health
- Vanilla's gear, norules2 (world age as vanilla: day 104): local difficulty 2.5002, should be 2.5002; 68 of 2000 zombies wear armour, about 75.0261 should; 22 of 2000 zombies lead, about 25.0087 should
- The Wither from blocks, base: born with 400 of 600, done charging with 600 of 600
- A raid, base: counted 144, its 3 raiders have 144
- Fights, base: 219 hits by 40 kinds, 12 of them with a number of the design. By whom, as the game says: a creature 208, a thing 0, nobody 0; effects at work 11
- Beside hits, base: burning 84, 0 with a number of the design, by []; effect 42, 21 with a number of the design, by [cave_spider, stray, witch, wither_skeleton]; explosion 16, 4 with a number of the design, by [creeper, ghast]; healing 33, 12 with a number of the design, by [witch, wither];
- Fights, base-orphan: 1 hits by 1 kinds, 1 of them with a number of the design. By whom, as the game says: a creature 0, a thing 1, nobody 0; effects at work 0
- Items, base: 1255 read, the stats of 59 and the uses of 66 changed by the design
- The test player, base: diamond_sword hits for 9.45, 1.92 a second; iron_sword hits for 8.1, 1.76 a second; stick hits for 4.5, 4 a second; stone_pickaxe hits for 3.375, 0.6 a second; worn: {armor=16.0, armor_toughness=1.5, knockback_resistance=0.20000000298023224, max_health=26.0}; a wooden sword lasted 1 uses
- Items tried, base: 179, 179 of them did something that is read, 0 failed by themselves: cooldown 3, 3 with the item's number (chorus_fruit, ender_pearl, goat_horn); effect 82, 16 with the item's number (enchanted_golden_apple, golden_apple, lingering_potion, pufferfish, spider_eye, splash_potion); healing 3, 1 with the item's number (potion); hit 196, 7 with the item's number (bow, crossbow, egg, ender_pearl, snowball, trident); Missed: {hit=[minecraft:ender_pearl]}
- Single case, base, threads: in its turn effect 200, burning 120, healed 2.0; from another thread effect 100, burning 60, healed 1.0
- Single case, base, totem: regeneration 900, absorption 100, fire resistance 800, healed 4.0, the striker's weakness 200
- Single case, base, chain: the first 200, the one made as long 200, the one with a time of its own 80
- Single case, base, answer: the arrow takes 6.0 and leaves an effect of 200; what strikes back takes 2.0 and leaves one of 100
- Single case, base, item: 3 became 4.05, 2 by what it brought became 2.7
- Single case, base, older: 20.0 health, 20.0 beyond a portal
- The player, base: 22 of 22 health, max_health 22 (+2)
- base: a game told by this server (456 bytes) answers the same for all 1255 items the design names
- Vanilla's gear, base (world age as vanilla: day 104): local difficulty 2.5002, should be 2.5002; 69 of 2000 zombies wear armour, about 75.0374 should; 28 of 2000 zombies lead, about 25.0125 should
- base: minecraft:husk, a player 55 blocks away, should see 67.1068 far: noticed after 32 ticks
- The player, strong_one: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), forge:entity_reach 3.5 (+0.5)
- Vanilla's gear, strong_one (world age 0): local difficulty 1.5, should be 1.5; 0 of 2000 zombies wear armour, about 0 should; 0 of 2000 zombies lead, about 0 should
- The player, strong_two: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- Vanilla's gear, strong_two (world age 1): local difficulty 4, should be 4; 283 of 2000 zombies wear armour, about 300 should; 91 of 2000 zombies lead, about 100 should
- The Wither from blocks, strong_three: born with 700 of 900, done charging with 900 of 900
- Fights, strong_three: 275 hits by 42 kinds, 242 of them with a number of the design. By whom, as the game says: a creature 242, a thing 0, nobody 0; effects at work 33
- Beside hits, strong_three: burning 89, 18 with a number of the design, by [blaze, zombie, zombie_villager]; effect 45, 41 with a number of the design, by [bee, cave_spider, husk, illusioner, shulker, stray, witch, wither, wither_skeleton]; explosion 16, 16 with a number of the design, by [creeper, ghast, wither]; healing 35, 35 with a number of the design, by [allay, horse, llama, witch, wither]; Missed: {minecraft:camel burning=1}
- The player, strong_three: 20 of 20 health, movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- Vanilla's gear, strong_three (world age 1): local difficulty 4, should be 4; 310 of 2000 zombies wear armour, about 300 should; 110 of 2000 zombies lead, about 100 should
- strong_three: minecraft:husk, a player 55 blocks away, should see 49.1325 far: not noticed
- The player, died: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), forge:entity_reach 3.5 (+0.5)
- The player, rejoined: 22.5 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), forge:entity_reach 3.5 (+0.5)
- The player, fromtheend: 21.5 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), forge:entity_reach 3.5 (+0.5)
- The player, locked: 22 of 22 health, max_health 22 (+2)
- Vanilla's gear, locked (world age as vanilla: day 104): local difficulty 2.5019, should be 2.5019; 78 of 2000 zombies wear armour, about 75.2801 should; 26 of 2000 zombies lead, about 25.0934 should
- The player, restarted: 22 of 22 health, max_health 22 (+2)
- The player, reordered: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- Vanilla's gear, reordered (world age 0): local difficulty 1.5, should be 1.5; 0 of 2000 zombies wear armour, about 0 should; 0 of 2000 zombies lead, about 0 should
- Items, reloaded: 1255 read, the stats of 59 and the uses of 66 changed by the design
- The player, reloaded: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- reloaded: a game told by this server (456 bytes) answers the same for all 1255 items the design names
- Vanilla's gear, reloaded (world age 0): local difficulty 1.5, should be 1.5; 0 of 2000 zombies wear armour, about 0 should; 0 of 2000 zombies lead, about 0 should
- The tables, ready as the world started: 3 of 3 dimensions

## Cut by the game's limits
- minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed
- minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed
- minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; 2000 wanted, 1024 allowed

## What it cost
- What is noted as creatures and items act, and the powers: without a design: a turn: 16.3 ns as the game runs it with the mods, 5.2 ns by itself: 11.1 ns more. For 1000 creatures: 0.222 ms of every second. A carried thing's tick: 24.9 ns as the game runs it, 5.4 past the hook: 19.5 more. For one player with full pockets: 0.0141 ms of every second. An effect given: 50 ns by one with a number, 45 by nobody; a creature set on fire: 37 ns; healed: 220 ns

with one: a turn: 17.5 ns as the game runs it with the mods, 5.3 ns by itself: 12.2 ns more. For 1000 creatures: 0.244 ms of every second. A carried thing's tick: 39.6 ns as the game runs it, 5.6 past the hook: 34.0 more. For one player with full pockets: 0.0245 ms of every second. An effect given: 171 ns by one with a number, 57 by nobody; a creature set on fire: 41 ns; healed: 244 ns.
- norules: 0 kind(s) of mob named by the design, 0 of them changed now, worked out in 0.2 ms, 0.2 of them to find who is named (stages); cut by the game's limits: nothing; given to 0 mob(s) as they spawned; looked up for 371 more, 1.56 microseconds each; vanilla's local difficulty as vanilla has it; 0 item(s) named by the design, worked out in 0.0 ms (the world starts); the player as the game has them
- norules2: 0 kind(s) of mob named by the design, 0 of them changed now, worked out in 0.2 ms, 0.2 of them to find who is named (stages); cut by the game's limits: nothing; given to 0 mob(s) as they spawned; looked up for 458 more, 1.38 microseconds each; vanilla's local difficulty as vanilla has it; 0 item(s) named by the design, worked out in 0.0 ms (the world starts); the player as the game has them
- base: 79 kind(s) of mob named by the design, 78 of them changed now, worked out in 9.3 ms, 3.9 of them to find who is named (/divine reload); cut by the game's limits: minecraft:warden, minecraft:generic.max_health: 2000 wanted, 1024 allowed; given to 238 mob(s) as they spawned, 13.3 microseconds each; looked up for 464 more, 1.43 microseconds each; vanilla's local difficulty as vanilla has it; 1255 item(s) named by the design, worked out in 29.8 ms (/divine reload); the player: {minecraft:generic.max_health=+2, damage=x0.9}
- strong_one: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 1.6 ms, 0.0 of them to find who is named (stages); cut by the game's limits: minecraft:warden, minecraft:generic.max_health: 2000 wanted, 1024 allowed; given to 688 mob(s) as they spawned, 9.7 microseconds each; looked up for 486 more, 1.48 microseconds each; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest); 1255 item(s) named by the design, worked out in 29.8 ms (/divine reload); the player: {damage=x0.9, minecraft:generic.movement_speed=x1.1, minecraft:generic.max_health=+4, forge:entity_reach=+0.5}
- strong_two: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 5.0 ms, 0.0 of them to find who is named (stages); cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed, minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed, minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; given to 769 mob(s) as they spawned, 10.7 microseconds each; looked up for 487 more, 1.48 microseconds each; vanilla's mobs as in a world of age 1 (0 new, 1 the oldest); 1255 item(s) named by the design, worked out in 29.8 ms (/divine reload); the player: {minecraft:generic.movement_speed=x1.1, damage=x1.5, forge:entity_reach=+0.5, minecraft:generic.max_health=+4, minecraft:generic.armor=+3}
- strong_three: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 2.7 ms, 0.0 of them to find who is named (stages); cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed, minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed, minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; given to 1013 mob(s) as they spawned, 12.4 microseconds each; looked up for 490 more, 1.48 microseconds each; vanilla's mobs as in a world of age 1 (0 new, 1 the oldest); 1255 item(s) named by the design, worked out in 29.8 ms (/divine reload); the player: {damage=x1.5, minecraft:generic.movement_speed=x1.1, minecraft:generic.armor=+3, forge:entity_reach=+0.5}
- locked: 79 kind(s) of mob named by the design, 78 of them changed now, worked out in 0.5 ms, 0.0 of them to find who is named (stages); cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed, minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed, minecraft:warden, minecraft:generic.max_health: 2000 wanted, 1024 allowed; given to 1263 mob(s) as they spawned, 12.4 microseconds each; looked up for 504 more, 1.52 microseconds each; vanilla's local difficulty as vanilla has it; 1255 item(s) named by the design, worked out in 29.8 ms (/divine reload); the player: {minecraft:generic.max_health=+2, damage=x0.9}
- reordered: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 3.2 ms, 0.0 of them to find who is named (stages); cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed, minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed, minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; given to 85 mob(s) as they spawned, 40.8 microseconds each; looked up for 88 more, 2.84 microseconds each; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest); 1255 item(s) named by the design, worked out in 44.5 ms (the world starts); the player: {minecraft:generic.movement_speed=x1.1, minecraft:generic.armor=+3, minecraft:generic.max_health=+4, forge:entity_reach=+0.5, damage=x1.5}
- reloaded: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 4.8 ms, 2.6 of them to find who is named (datapack reload); cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed, minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed, minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; given to 170 mob(s) as they spawned, 31.5 microseconds each; looked up for 89 more, 2.83 microseconds each; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest); 1255 item(s) named by the design, worked out in 24.7 ms (datapack reload); the player: {minecraft:generic.movement_speed=x1.1, minecraft:generic.armor=+3, minecraft:generic.max_health=+4, forge:entity_reach=+0.5, damage=x1.5}
