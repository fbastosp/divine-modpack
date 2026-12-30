# How strong mobs are, tested: test

> Written by `tools\strength-test.ps1` (`tools\StrengthTest.java`); not edited by hand. What it checks: `docs/guides/test-tools.md`.

Server: vanilla 1.20.1 with `divine_stage`, `divine_scaling` and `divine_tools` only. Design: `docs/progression/test-design-strength.yaml`. 80 kinds of living creature read in each dimension of each phase.

**Every check held** (49347).

| Check | Asked | Failed |
|---|---:|---:|
| every phase read the player | 12 | 0 |
| nothing of ours where the design says nothing | 12906 | 0 |
| the player has what the design says | 207 | 0 |
| vanilla's local difficulty by the world's age | 9 | 0 |
| zombies' gear by the world's age | 18 | 0 |
| notices a player from its distance and no farther | 6 | 0 |
| each stat is what the design says | 13797 | 0 |
| half a second later it still has it | 12150 | 0 |
| it carries the design's number for what it does | 880 | 0 |
| full as without rules, or the same share | 880 | 0 |
| one given sight hunts from that far | 239 | 0 |
| every phase read the creatures | 11 | 0 |
| the Wither is full when it is done charging | 4 | 0 |
| a raid counts what its raiders have | 1 | 0 |
| each hit is what the design makes of it | 496 | 0 |
| the fights had hits | 3 | 0 |
| every item answers as it did | 2510 | 0 |
| each item lasts as long as the design says | 2510 | 0 |
| each item's stats are what the design says, in their order | 118 | 0 |
| what a player holds hits for what it says | 4 | 0 |
| what a player wears protects as it says | 4 | 0 |
| a thing breaks after the uses it says | 1 | 0 |
| a player's game elsewhere would answer the same | 2 | 0 |
| a player comes back at full health | 1 | 0 |
| a player who left hurt comes back as hurt | 1 | 0 |
| without our number, the stat is as with no rules | 2493 | 0 |
| creatures that stay keep their strength | 61 | 0 |
| the log | 1 | 0 |
| a line that names nobody names a mod that isn't there | 12 | 0 |
| the log says what the game's limit cut | 9 | 0 |
| no error of ours in the log | 1 | 0 |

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
| portal | strong_one, strong_two, strong_three | 0 |
| locked | - | 1 |
| restarted | - | 0 |
| reordered | strong_three, strong_two, strong_one | 1 |
| reloaded | strong_three, strong_two, strong_one | 1 |

## Single cases
- The player, norules: 20 of 20 health
- Vanilla's gear, norules (world age as vanilla: day 104): local difficulty 2.5001, should be 2.5001; 67 of 2000 zombies wear armour, about 75.0092 should; 25 of 2000 zombies lead, about 25.0031 should
- norules: minecraft:husk, a player 55 blocks away, should see 35.1218 far: not noticed
- The player, norules2: 20 of 20 health
- Vanilla's gear, norules2 (world age as vanilla: day 104): local difficulty 2.5002, should be 2.5002; 72 of 2000 zombies wear armour, about 75.0259 should; 20 of 2000 zombies lead, about 25.0086 should
- The Wither from blocks, base: born with 400 of 600, done charging with 600 of 600
- A raid, base: counted 144, its 3 raiders have 144
- Fights, base: 228 hits by 41 kinds, 10 of them with a number of the design. By whom, as the game says: a creature 202, a thing 0, nobody 0; effects at work 26
- Fights, base-orphan: 1 hits by 1 kinds, 1 of them with a number of the design. By whom, as the game says: a creature 0, a thing 1, nobody 0; effects at work 0
- Items, base: 1255 read, the stats of 59 and the uses of 66 changed by the design
- The test player, base: diamond_sword hits for 9.45, 1.92 a second; iron_sword hits for 8.1, 1.76 a second; stick hits for 4.5, 4 a second; stone_pickaxe hits for 3.375, 0.6 a second; worn: {armor=16.0, armor_toughness=1.5, knockback_resistance=0.20000000298023224, max_health=26.0}; a wooden sword lasted 1 uses
- The player, base: 22 of 22 health, max_health 22 (+2)
- base: a game told by this server (324 bytes) answers the same for all 1255 items the design names
- Vanilla's gear, base (world age as vanilla: day 104): local difficulty 2.5002, should be 2.5002; 68 of 2000 zombies wear armour, about 75.0371 should; 25 of 2000 zombies lead, about 25.0124 should
- base: minecraft:husk, a player 55 blocks away, should see 68.9491 far: noticed after 7 ticks
- The player, strong_one: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), forge:entity_reach 3.5 (+0.5)
- Vanilla's gear, strong_one (world age 0): local difficulty 1.5, should be 1.5; 0 of 2000 zombies wear armour, about 0 should; 0 of 2000 zombies lead, about 0 should
- The player, strong_two: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- Vanilla's gear, strong_two (world age 1): local difficulty 4, should be 4; 297 of 2000 zombies wear armour, about 300 should; 90 of 2000 zombies lead, about 100 should
- The Wither from blocks, strong_three: born with 700 of 900, done charging with 900 of 900
- Fights, strong_three: 267 hits by 43 kinds, 244 of them with a number of the design. By whom, as the game says: a creature 244, a thing 0, nobody 0; effects at work 23
- The player, strong_three: 20 of 20 health, movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- Vanilla's gear, strong_three (world age 1): local difficulty 4, should be 4; 314 of 2000 zombies wear armour, about 300 should; 100 of 2000 zombies lead, about 100 should
- strong_three: minecraft:husk, a player 55 blocks away, should see 49.105 far: not noticed
- The player, died: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), forge:entity_reach 3.5 (+0.5)
- The player, rejoined: 22.5 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), forge:entity_reach 3.5 (+0.5)
- The player, locked: 22 of 22 health, max_health 22 (+2)
- Vanilla's gear, locked (world age as vanilla: day 104): local difficulty 2.5015, should be 2.5015; 74 of 2000 zombies wear armour, about 75.2271 should; 23 of 2000 zombies lead, about 25.0757 should
- The player, restarted: 22 of 22 health, max_health 22 (+2)
- The player, reordered: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- Vanilla's gear, reordered (world age 0): local difficulty 1.5, should be 1.5; 0 of 2000 zombies wear armour, about 0 should; 0 of 2000 zombies lead, about 0 should
- Items, reloaded: 1255 read, the stats of 59 and the uses of 66 changed by the design
- The player, reloaded: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- reloaded: a game told by this server (324 bytes) answers the same for all 1255 items the design names
- Vanilla's gear, reloaded (world age 0): local difficulty 1.5, should be 1.5; 0 of 2000 zombies wear armour, about 0 should; 0 of 2000 zombies lead, about 0 should

## Cut by the game's limits
- minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed
- minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed
- minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; 2000 wanted, 1024 allowed

## What it cost
- The note of whose turn it is (Turn), around every creature's and thing's turn: a turn: 19.7 ns as the game runs it with the mods, 4.8 ns by itself: 14.9 ns more. For 1000 creatures: 0.298 ms of every second.
- norules: 0 kind(s) of mob named by the design, 0 of them changed now, worked out in 0.2 ms, 0.2 of them to find who is named (stages); given to 0 mob(s) as they spawned; looked up for 373 more, 1.53 microseconds each; cut by the game's limits: nothing; vanilla's local difficulty as vanilla has it; 0 item(s) named by the design, worked out in 0.0 ms (the world starts); the player as the game has them
- norules2: 0 kind(s) of mob named by the design, 0 of them changed now, worked out in 0.2 ms, 0.2 of them to find who is named (stages); given to 0 mob(s) as they spawned; looked up for 457 more, 1.32 microseconds each; cut by the game's limits: nothing; vanilla's local difficulty as vanilla has it; 0 item(s) named by the design, worked out in 0.0 ms (the world starts); the player as the game has them
- base: 79 kind(s) of mob named by the design, 78 of them changed now, worked out in 7.8 ms, 3.5 of them to find who is named (/divine reload); given to 243 mob(s) as they spawned, 50.9 microseconds each; looked up for 463 more, 1.38 microseconds each; cut by the game's limits: minecraft:warden, minecraft:generic.max_health: 2000 wanted, 1024 allowed; vanilla's local difficulty as vanilla has it; 1255 item(s) named by the design, worked out in 27.1 ms (/divine reload); the player: {damage=x0.9, minecraft:generic.max_health=+2}
- strong_one: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 1.3 ms, 0.0 of them to find who is named (stages); given to 508 mob(s) as they spawned, 28.7 microseconds each; looked up for 466 more, 1.4 microseconds each; cut by the game's limits: minecraft:warden, minecraft:generic.max_health: 2000 wanted, 1024 allowed; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest); 1255 item(s) named by the design, worked out in 27.1 ms (/divine reload); the player: {damage=x0.9, minecraft:generic.movement_speed=x1.1, minecraft:generic.max_health=+4, forge:entity_reach=+0.5}
- strong_two: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 1.8 ms, 0.0 of them to find who is named (stages); given to 589 mob(s) as they spawned, 59.0 microseconds each; looked up for 467 more, 1.4 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; vanilla's mobs as in a world of age 1 (0 new, 1 the oldest); 1255 item(s) named by the design, worked out in 27.1 ms (/divine reload); the player: {forge:entity_reach=+0.5, minecraft:generic.max_health=+4, minecraft:generic.armor=+3, minecraft:generic.movement_speed=x1.1, damage=x1.5}
- strong_three: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 2.4 ms, 0.0 of them to find who is named (stages); given to 835 mob(s) as they spawned, 44.9 microseconds each; looked up for 470 more, 1.39 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; vanilla's mobs as in a world of age 1 (0 new, 1 the oldest); 1255 item(s) named by the design, worked out in 27.1 ms (/divine reload); the player: {damage=x1.5, minecraft:generic.movement_speed=x1.1, minecraft:generic.armor=+3, forge:entity_reach=+0.5}
- locked: 79 kind(s) of mob named by the design, 78 of them changed now, worked out in 0.4 ms, 0.0 of them to find who is named (stages); given to 1079 mob(s) as they spawned, 37.0 microseconds each; looked up for 483 more, 1.42 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 2000 wanted, 1024 allowed; vanilla's local difficulty as vanilla has it; 1255 item(s) named by the design, worked out in 27.1 ms (/divine reload); the player: {damage=x0.9, minecraft:generic.max_health=+2}
- reordered: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 2.5 ms, 0.0 of them to find who is named (stages); given to 82 mob(s) as they spawned, 82.5 microseconds each; looked up for 78 more, 9.36 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest); 1255 item(s) named by the design, worked out in 24.9 ms (the world starts); the player: {minecraft:generic.movement_speed=x1.1, damage=x1.5, forge:entity_reach=+0.5, minecraft:generic.max_health=+4, minecraft:generic.armor=+3}
- reloaded: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 3.6 ms, 1.8 of them to find who is named (datapack reload); given to 166 mob(s) as they spawned, 60.4 microseconds each; looked up for 79 more, 9.26 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest); 1255 item(s) named by the design, worked out in 23.1 ms (datapack reload); the player: {minecraft:generic.movement_speed=x1.1, damage=x1.5, forge:entity_reach=+0.5, minecraft:generic.max_health=+4, minecraft:generic.armor=+3}
