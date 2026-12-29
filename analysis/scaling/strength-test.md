# How strong mobs are, tested: test

> Written by `tools\strength-test.ps1` (`tools\StrengthTest.java`); not edited by hand. What it checks: `docs/guides/test-tools.md`.

Server: vanilla 1.20.1 with `divine_stage`, `divine_scaling` and `divine_tools` only. Design: `docs/progression/test-design-strength.yaml`. 80 kinds of living creature read in each dimension of each phase.

**Every check held** (45365).

| Check | Asked | Failed |
|---|---:|---:|
| vanilla's local difficulty by the world's age | 9 | 0 |
| zombies' gear by the world's age | 18 | 0 |
| notices a player from its distance and no farther | 3 | 0 |
| nothing of ours where the design says nothing | 13615 | 0 |
| each stat is what the design says | 13797 | 0 |
| half a second later it still has it | 14202 | 0 |
| full as without rules, or the same share | 880 | 0 |
| one given sight hunts from that far | 239 | 0 |
| every phase read the creatures | 11 | 0 |
| the Wither is full when it is done charging | 4 | 0 |
| a raid counts what its raiders have | 1 | 0 |
| without our number, the stat is as with no rules | 2508 | 0 |
| creatures that stay keep their strength | 61 | 0 |
| the log | 1 | 0 |
| a line that names nobody names a mod that isn't there | 9 | 0 |
| no error of ours in the log | 1 | 0 |
| the log says what the game's limit cut | 6 | 0 |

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
| restarted | - | 0 |
| reordered | strong_three, strong_two, strong_one | 1 |
| reloaded | strong_three, strong_two, strong_one | 1 |

## Single cases
- Vanilla's gear, norules (world age as vanilla: day 104): local difficulty 2.5001, should be 2.5001; 77 of 2000 zombies wear armour, about 75.0091 should; 26 of 2000 zombies lead, about 25.003 should
- norules: minecraft:husk, a player 55 blocks away, should see 35 far: not noticed
- Vanilla's gear, norules2 (world age as vanilla: day 104): local difficulty 2.5002, should be 2.5002; 86 of 2000 zombies wear armour, about 75.0258 should; 21 of 2000 zombies lead, about 25.0086 should
- The Wither from blocks, base: born with 400 of 600, done charging with 600 of 600
- A raid, base: counted 144, its 3 raiders have 144
- Vanilla's gear, base (world age as vanilla: day 104): local difficulty 2.5002, should be 2.5002; 76 of 2000 zombies wear armour, about 75.037 should; 34 of 2000 zombies lead, about 25.0123 should
- base: minecraft:husk, a player 55 blocks away, should see 70 far: noticed after 5 ticks
- Vanilla's gear, strong_one (world age 0): local difficulty 1.5, should be 1.5; 0 of 2000 zombies wear armour, about 0 should; 0 of 2000 zombies lead, about 0 should
- Vanilla's gear, strong_two (world age 1): local difficulty 4, should be 4; 292 of 2000 zombies wear armour, about 300 should; 110 of 2000 zombies lead, about 100 should
- The Wither from blocks, strong_three: born with 700 of 900, done charging with 900 of 900
- Vanilla's gear, strong_three (world age 1): local difficulty 4, should be 4; 293 of 2000 zombies wear armour, about 300 should; 98 of 2000 zombies lead, about 100 should
- strong_three: minecraft:husk, a player 55 blocks away, should see 52.5 far: not noticed
- Vanilla's gear, locked (world age as vanilla: day 104): local difficulty 2.5007, should be 2.5007; 71 of 2000 zombies wear armour, about 75.1078 should; 25 of 2000 zombies lead, about 25.0359 should
- Vanilla's gear, reordered (world age 0): local difficulty 1.5, should be 1.5; 0 of 2000 zombies wear armour, about 0 should; 0 of 2000 zombies lead, about 0 should
- Vanilla's gear, reloaded (world age 0): local difficulty 1.5, should be 1.5; 0 of 2000 zombies wear armour, about 0 should; 0 of 2000 zombies lead, about 0 should

## Cut by the game's limits
- minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed
- minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed
- minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; 2000 wanted, 1024 allowed

## What it cost
- norules: 0 kind(s) of mob named by the design, 0 of them changed now, worked out in 0.6 ms, 0.6 of them to find who is named (stages); given to 0 mob(s) as they spawned; looked up for 377 more, 2.05 microseconds each; cut by the game's limits: nothing; vanilla's local difficulty as vanilla has it
- norules2: 0 kind(s) of mob named by the design, 0 of them changed now, worked out in 0.6 ms, 0.6 of them to find who is named (stages); given to 0 mob(s) as they spawned; looked up for 463 more, 1.8 microseconds each; cut by the game's limits: nothing; vanilla's local difficulty as vanilla has it
- base: 79 kind(s) of mob named by the design, 78 of them changed now, worked out in 10.8 ms, 5.6 of them to find who is named (/divine reload); given to 235 mob(s) as they spawned, 12.2 microseconds each; looked up for 469 more, 1.81 microseconds each; cut by the game's limits: minecraft:warden, minecraft:generic.max_health: 2000 wanted, 1024 allowed; vanilla's local difficulty as vanilla has it
- strong_one: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 2.1 ms, 0.0 of them to find who is named (stages); given to 333 mob(s) as they spawned, 11.8 microseconds each; looked up for 471 more, 1.81 microseconds each; cut by the game's limits: minecraft:warden, minecraft:generic.max_health: 2000 wanted, 1024 allowed; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest)
- strong_two: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 2.3 ms, 0.0 of them to find who is named (stages); given to 415 mob(s) as they spawned, 36.3 microseconds each; looked up for 472 more, 1.81 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; vanilla's mobs as in a world of age 1 (0 new, 1 the oldest)
- strong_three: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 2.0 ms, 0.0 of them to find who is named (stages); given to 659 mob(s) as they spawned, 29.2 microseconds each; looked up for 475 more, 1.8 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; vanilla's mobs as in a world of age 1 (0 new, 1 the oldest)
- locked: 79 kind(s) of mob named by the design, 78 of them changed now, worked out in 0.6 ms, 0.0 of them to find who is named (stages); given to 746 mob(s) as they spawned, 26.7 microseconds each; looked up for 486 more, 1.98 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 2000 wanted, 1024 allowed; vanilla's local difficulty as vanilla has it
- reordered: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 3.9 ms, 0.0 of them to find who is named (stages); given to 84 mob(s) as they spawned, 55.2 microseconds each; looked up for 100 more, 13.67 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest)
- reloaded: 79 kind(s) of mob named by the design, 79 of them changed now, worked out in 4.7 ms, 3.0 of them to find who is named (datapack reload); given to 168 mob(s) as they spawned, 43.2 microseconds each; looked up for 101 more, 13.55 microseconds each; cut by the game's limits: minecraft:iron_golem, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.knockback_resistance: 1.1 wanted, 1 allowed; minecraft:warden, minecraft:generic.max_health: 1500 wanted, 1024 allowed; vanilla's mobs as in a world of age 0 (0 new, 1 the oldest)
