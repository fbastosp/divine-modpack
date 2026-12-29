# What a copy has of the overworld beyond its land: vanilla

2026-12-29 14:48, `tools\copy-life-test.ps1`. How many mobs of each kind came by the game's own spawners, their waiting cut (testkit spawners hurry); for sleep, rain and the portal, 1 is yes. `quiet` has it all off.

| World | phantoms | patrols | cats | sieges | wandering_trader | sleep | rain_over | nether_portals |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| `minecraft:overworld` | 213 | 143 | 13 | 18 | 13 | 1 | 1 | 1 |
| `divine_worldgen:copy` | 175 | 84 | 14 | 19 | 10 | 1 | 1 | 1 |
| `divine_worldgen:quiet` | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |

- The trader's clock of `copy`: 22800 ticks at 75% before the restart, 22800 at 75% after.
- testkit: spawners: minecraft:overworld 269 ns a tick (0 players there); minecraft:the_nether 6 ns a tick (0 players there); divine_worldgen:quiet 88 ns a tick (0 players there); divine_worldgen:copy 252 ns a tick (0 players there); minecraft:the_end 3 ns a tick (0 players there).
- Settings changed while the world runs: at first: divine_worldgen: divine_worldgen:copy: sleep, phantoms, patrols, cats, sieges, wandering_trader, nether_portals; its spawners: PhantomSpawner, PatrolSpawner, CatSpawner, VillageSiege, WanderingTraderSpawner; its trader's next try in about -1200 ticks, at 75%; divine_worldgen:quiet: nothing of the overworld's; its spawners: none; without two: divine_worldgen: divine_worldgen:copy: sleep, patrols, cats, sieges, nether_portals; its spawners: PatrolSpawner, CatSpawner, VillageSiege; divine_worldgen:quiet: nothing of the overworld's; its spawners: none; put back: divine_worldgen: divine_worldgen:copy: sleep, phantoms, patrols, cats, sieges, wandering_trader, nether_portals; its spawners: PhantomSpawner, PatrolSpawner, CatSpawner, VillageSiege, WanderingTraderSpawner; its trader's next try in about -1200 ticks, at 75%; divine_worldgen:quiet: nothing of the overworld's; its spawners: none.
- minecraft:overworld, in bed: 'testkit: day 6, time 14000, thunder', then 'testkit: day 7, time 21, clear'
- divine_worldgen:copy, in bed: 'testkit: day 6, time 14000, thunder', then 'testkit: day 7, time 20, clear'
- divine_worldgen:quiet, in bed: 'testkit: day 6, time 14000, thunder', then 'testkit: day 6, time 14121, thunder'

**PASS**
