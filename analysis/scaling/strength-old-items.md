# How strong mobs are, tested: old-items

> Written by `tools\strength-test.ps1` (`tools\StrengthTest.java`); not edited by hand. What it checks: `docs/guides/test-tools.md`.

Server: the mods of `Eyes of Divine (Copy)` but its client-only ones and its structure-spacing mods (T-20), with its settings, and `divine_stage`, `divine_scaling` and `divine_tools`; not restarted in between. Design: `docs/progression/test-design-strength.yaml`. 0 kinds of living creature read in each dimension of each phase.

**Every check held** (51905).

| Check | Asked | Failed |
|---|---:|---:|
| every phase read the player | 10 | 0 |
| nothing of ours where the design says nothing | 245 | 0 |
| the player has what the design says | 295 | 0 |
| every item answers as it did | 24768 | 0 |
| each item lasts as long as the design says | 24768 | 0 |
| each item's stats are what the design says, in their order | 1802 | 0 |
| what a player holds hits for what it says | 4 | 0 |
| what a player wears protects as it says | 4 | 0 |
| a thing breaks after the uses it says | 1 | 0 |
| a player's game elsewhere would answer the same | 2 | 0 |
| a player comes back at full health | 1 | 0 |
| a player who left hurt comes back as hurt | 1 | 0 |
| the log | 1 | 0 |
| the log says what the game's limit cut | 2 | 0 |
| no error of ours in the log | 1 | 0 |

## Phases

| Phase | Stages, in the order they opened | Dimensions read |
|---|---|---:|
| norules | - | 0 |
| norules2 | - | 0 |
| base | - | 0 |
| strong_one | strong_one | 0 |
| strong_two | strong_one, strong_two | 0 |
| strong_three | strong_one, strong_two, strong_three | 0 |
| died | strong_one | 0 |
| rejoined | strong_one | 0 |
| portal | strong_one, strong_two, strong_three | 0 |
| reordered | strong_three, strong_two, strong_one | 0 |
| reloaded | strong_three, strong_two, strong_one | 0 |

## Single cases
- The player, norules: 20 of 20 health
- The player, norules2: 20 of 20 health
- Items, base: 12384 read, the stats of 897 and the uses of 1033 changed by the design
- The test player, base: diamond_sword hits for 9.45, 1.92 a second; iron_sword hits for 8.1, 1.76 a second; stick hits for 4.5, 4 a second; stone_pickaxe hits for 3.375, 0.6 a second; worn: {armor=16.0, armor_toughness=1.5, knockback_resistance=0.20000000298023224, max_health=26.0}; a wooden sword lasted 1 uses
- The player, base: 22 of 22 health, max_health 22 (+2)
- base: a game told by this server (324 bytes) answers the same for all 12384 items the design names
- The player, strong_one: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), forge:entity_reach 3.5 (+0.5)
- The player, strong_two: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- The player, strong_three: 20 of 20 health, movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- The player, died: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), forge:entity_reach 3.5 (+0.5)
- The player, rejoined: 22.5 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), forge:entity_reach 3.5 (+0.5)
- The player, reordered: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- Items, reloaded: 12384 read, the stats of 897 and the uses of 1033 changed by the design
- The player, reloaded: 24 of 24 health, max_health 24 (+4), movement_speed 0.11 (x1.1), armor 3 (+3), forge:entity_reach 3.5 (+0.5)
- reloaded: a game told by this server (324 bytes) answers the same for all 12384 items the design names

## What it cost
- norules: 0 kind(s) of mob named by the design, 0 of them changed now, worked out in 0.3 ms, 0.3 of them to find who is named (stages); given to 0 mob(s) as they spawned; looked up for 38 more, 1.42 microseconds each; cut by the game's limits: nothing; vanilla's local difficulty as vanilla has it; 0 item(s) named by the design, worked out in 0.0 ms (the world starts); the player as the game has them
- norules2: 0 kind(s) of mob named by the design, 0 of them changed now, worked out in 0.3 ms, 0.3 of them to find who is named (stages); given to 0 mob(s) as they spawned; looked up for 38 more, 1.42 microseconds each; cut by the game's limits: nothing; vanilla's local difficulty as vanilla has it; 0 item(s) named by the design, worked out in 0.0 ms (the world starts); the player as the game has them
- base: 1047 kind(s) of mob named by the design, 1046 of them changed now, worked out in 52.3 ms, 27.2 of them to find who is named (/divine reload); given to 0 mob(s) as they spawned; looked up for 38 more, 1.42 microseconds each; cut by the game's limits: nothing; vanilla's local difficulty as vanilla has it; 12384 item(s) named by the design, worked out in 162.4 ms (/divine reload); the player: {minecraft:generic.max_health=+2, damage=x0.9}
- strong_one: 1047 kind(s) of mob named by the design, 1047 of them changed now, worked out in 16.1 ms, 0.0 of them to find who is named (stages); given to 4 mob(s) as they spawned, 91.4 microseconds each; looked up for 38 more, 1.42 microseconds each; cut by the game's limits: nothing; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest); 12384 item(s) named by the design, worked out in 162.4 ms (/divine reload); the player: {forge:entity_reach=+0.5, damage=x0.9, minecraft:generic.movement_speed=x1.1, minecraft:generic.max_health=+4}
- strong_two: 1047 kind(s) of mob named by the design, 1047 of them changed now, worked out in 37.8 ms, 0.0 of them to find who is named (stages); given to 4 mob(s) as they spawned, 91.4 microseconds each; looked up for 38 more, 1.42 microseconds each; cut by the game's limits: nothing; vanilla's mobs as in a world of age 1 (0 new, 1 the oldest); 12384 item(s) named by the design, worked out in 162.4 ms (/divine reload); the player: {minecraft:generic.armor=+3, minecraft:generic.movement_speed=x1.1, damage=x1.5, forge:entity_reach=+0.5, minecraft:generic.max_health=+4}
- strong_three: 1047 kind(s) of mob named by the design, 1047 of them changed now, worked out in 23.2 ms, 0.0 of them to find who is named (stages); given to 4 mob(s) as they spawned, 91.4 microseconds each; looked up for 38 more, 1.42 microseconds each; cut by the game's limits: nothing; vanilla's mobs as in a world of age 1 (0 new, 1 the oldest); 12384 item(s) named by the design, worked out in 162.4 ms (/divine reload); the player: {forge:entity_reach=+0.5, damage=x1.5, minecraft:generic.movement_speed=x1.1, minecraft:generic.armor=+3}
- reordered: 1047 kind(s) of mob named by the design, 1047 of them changed now, worked out in 20.4 ms, 0.0 of them to find who is named (stages); given to 6 mob(s) as they spawned, 183.6 microseconds each; looked up for 40 more, 1.55 microseconds each; cut by the game's limits: minecraft:pillager, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest); 12384 item(s) named by the design, worked out in 162.4 ms (/divine reload); the player: {minecraft:generic.armor=+3, minecraft:generic.movement_speed=x1.1, damage=x1.5, forge:entity_reach=+0.5, minecraft:generic.max_health=+4}
- reloaded: 1047 kind(s) of mob named by the design, 1047 of them changed now, worked out in 29.0 ms, 9.8 of them to find who is named (datapack reload); given to 12 mob(s) as they spawned, 167.6 microseconds each; looked up for 40 more, 1.55 microseconds each; cut by the game's limits: minecraft:blaze, minecraft:generic.knockback_resistance: 10.1 wanted, 1 allowed; minecraft:pillager, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest); 12384 item(s) named by the design, worked out in 54.6 ms (datapack reload); the player: {minecraft:generic.armor=+3, minecraft:generic.movement_speed=x1.1, damage=x1.5, forge:entity_reach=+0.5, minecraft:generic.max_health=+4}

## Noted, not failed
- minecraft:blaze, minecraft:generic.knockback_resistance: the log says it was cut; none of those read was (a rider, or what one wears by chance)
- minecraft:pillager, minecraft:generic.knockback_resistance: the log says it was cut; none of those read was (a rider, or what one wears by chance)
