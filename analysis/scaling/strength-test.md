# How strong mobs are, tested: test

> Written by `tools\strength-test.ps1` (`tools\StrengthTest.java`); not edited by hand. What it checks: `docs/guides/test-tools.md`.

Server: vanilla 1.20.1 with `divine_stage`, `divine_scaling` and `divine_tools` only; not restarted in between. Design: `docs/progression/test-design-strength.yaml`. 80 kinds of living creature read in each dimension of each phase.

**5 of 46445 checks failed.**

| Check | Asked | Failed |
|---|---:|---:|
| vanilla's local difficulty by the world's age | 9 | 0 |
| zombies' gear by the world's age | 18 | 0 |
| notices a player from its distance and no farther | 3 | 0 |
| nothing of ours where the design says nothing | 13553 | 0 |
| each stat is what the design says | 13797 | 0 |
| half a second later it still has it | 13983 | 0 |
| it carries the design's number for what it does | 880 | 0 |
| full as without rules, or the same share | 880 | 0 |
| one given sight hunts from that far | 239 | 0 |
| every phase read the creatures | 11 | 0 |
| the Wither is full when it is done charging | 4 | 0 |
| a raid counts what its raiders have | 1 | 0 |
| each hit is what the design makes of it | 501 | 0 |
| the fights had hits | 3 | 0 |
| without our number, the stat is as with no rules | 2508 | 0 |
| creatures that stay keep their strength | 41 | 5 |
| the log | 1 | 0 |
| a line that names nobody names a mod that isn't there | 6 | 0 |
| no error of ours in the log | 1 | 0 |
| the log says what the game's limit cut | 6 | 0 |

## Failed
- creatures that stay keep their strength: strong_one: 7 of 9 are there
- creatures that stay keep their strength: strong_two: 7 of 9 are there
- creatures that stay keep their strength: strong_three: 7 of 9 are there
- creatures that stay keep their strength: portal: 7 of 9 are there
- creatures that stay keep their strength: reloaded: 7 of 9 are there

## Phases

| Phase | Stages, in the order they opened | Dimensions read |
|---|---|---:|
| norules | - | 3 |
| norules2 | - | 1 |
| base | - | 3 |
| strong_one | strong_one | 1 |
| strong_two | strong_one, strong_two | 1 |
| strong_three | strong_one, strong_two, strong_three | 3 |
| portal | strong_one, strong_two, strong_three | 0 |
| locked | - | 1 |
| reordered | strong_three, strong_two, strong_one | 1 |
| reloaded | strong_three, strong_two, strong_one | 1 |

## Single cases
- Vanilla's gear, norules (world age as vanilla: day 104): local difficulty 2.5001, should be 2.5001; 75 of 2000 zombies wear armour, about 75.0097 should; 15 of 2000 zombies lead, about 25.0032 should
- norules: minecraft:husk, a player 55 blocks away, should see 35 far: not noticed
- Vanilla's gear, norules2 (world age as vanilla: day 104): local difficulty 2.5002, should be 2.5002; 78 of 2000 zombies wear armour, about 75.0263 should; 19 of 2000 zombies lead, about 25.0088 should
- The Wither from blocks, base: born with 400 of 600, done charging with 600 of 600
- A raid, base: counted 144, its 3 raiders have 144
- Fights, base: 242 hits by 43 kinds, 10 of them with a number of the design. By whom, as the game says: a creature 220, a thing 0, nobody 0; effects at work 22
- Fights, base-orphan: 1 hits by 1 kinds, 1 of them with a number of the design. By whom, as the game says: a creature 0, a thing 1, nobody 0; effects at work 0
- Vanilla's gear, base (world age as vanilla: day 104): local difficulty 2.5002, should be 2.5002; 72 of 2000 zombies wear armour, about 75.0374 should; 15 of 2000 zombies lead, about 25.0125 should
- base: minecraft:husk, a player 55 blocks away, should see 70 far: noticed after 3 ticks
- Vanilla's gear, strong_one (world age 0): local difficulty 1.5, should be 1.5; 0 of 2000 zombies wear armour, about 0 should; 0 of 2000 zombies lead, about 0 should
- Vanilla's gear, strong_two (world age 1): local difficulty 4, should be 4; 290 of 2000 zombies wear armour, about 300 should; 85 of 2000 zombies lead, about 100 should
- The Wither from blocks, strong_three: born with 700 of 900, done charging with 900 of 900
- Fights, strong_three: 258 hits by 42 kinds, 237 of them with a number of the design. By whom, as the game says: a creature 237, a thing 0, nobody 0; effects at work 21
- Vanilla's gear, strong_three (world age 1): local difficulty 4, should be 4; 303 of 2000 zombies wear armour, about 300 should; 94 of 2000 zombies lead, about 100 should
- strong_three: minecraft:husk, a player 55 blocks away, should see 52.5 far: not noticed
- Vanilla's gear, locked (world age as vanilla: day 104): local difficulty 2.5014, should be 2.5014; 67 of 2000 zombies wear armour, about 75.216 should; 26 of 2000 zombies lead, about 25.072 should
- Vanilla's gear, reordered (world age 0): local difficulty 1.5, should be 1.5; 0 of 2000 zombies wear armour, about 0 should; 0 of 2000 zombies lead, about 0 should
- Vanilla's gear, reloaded (world age 0): local difficulty 1.5, should be 1.5; 0 of 2000 zombies wear armour, about 0 should; 0 of 2000 zombies lead, about 0 should

## Cut by the game's limits
- minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed
- minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed
- minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; 2000 wanted, 1024 allowed

## What it cost
- The note of whose turn it is (Turn), around every creature's and thing's turn: a turn: 16.9 ns as the game runs it with the mods, 5.3 ns by itself: 11.6 ns more. For 1000 creatures: 0.232 ms of every second.
- norules: 0 kind(s) of mob named by the design, 0 of them changed now, worked out in 0.8 ms, 0.7 of them to find who is named (stages); given to 0 mob(s) as they spawned; looked up for 375 more, 1.31 microseconds each; cut by the game's limits: nothing; vanilla's local difficulty as vanilla has it
- norules2: 0 kind(s) of mob named by the design, 0 of them changed now, worked out in 0.8 ms, 0.7 of them to find who is named (stages); given to 0 mob(s) as they spawned; looked up for 458 more, 1.29 microseconds each; cut by the game's limits: nothing; vanilla's local difficulty as vanilla has it
- base: 79 kind(s) of mob named by the design, 78 of them changed now, worked out in 11.1 ms, 6.3 of them to find who is named (/divine reload); given to 242 mob(s) as they spawned, 53.6 microseconds each; looked up for 464 more, 1.35 microseconds each; cut by the game's limits: minecraft:warden, minecraft:generic.max_health: 2000 wanted, 1024 allowed; vanilla's local difficulty as vanilla has it
- strong_one: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 1.5 ms, 0.0 of them to find who is named (stages); given to 505 mob(s) as they spawned, 30.7 microseconds each; looked up for 467 more, 1.38 microseconds each; cut by the game's limits: minecraft:warden, minecraft:generic.max_health: 2000 wanted, 1024 allowed; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest)
- strong_two: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 2.4 ms, 0.0 of them to find who is named (stages); given to 591 mob(s) as they spawned, 45.7 microseconds each; looked up for 468 more, 1.38 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; vanilla's mobs as in a world of age 1 (0 new, 1 the oldest)
- strong_three: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 2.6 ms, 0.0 of them to find who is named (stages); given to 832 mob(s) as they spawned, 35.8 microseconds each; looked up for 471 more, 1.38 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; vanilla's mobs as in a world of age 1 (0 new, 1 the oldest)
- locked: 79 kind(s) of mob named by the design, 78 of them changed now, worked out in 0.6 ms, 0.0 of them to find who is named (stages); given to 1083 mob(s) as they spawned, 30.3 microseconds each; looked up for 480 more, 1.51 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 2000 wanted, 1024 allowed; vanilla's local difficulty as vanilla has it
- reordered: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 1.2 ms, 0.0 of them to find who is named (stages); given to 1166 mob(s) as they spawned, 29.2 microseconds each; looked up for 481 more, 1.51 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest)
- reloaded: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 12.2 ms, 10.3 of them to find who is named (datapack reload); given to 1249 mob(s) as they spawned, 28.0 microseconds each; looked up for 482 more, 1.51 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest)
