# What a copy has of the overworld beyond its land: old

2026-12-29 14:42, `tools\copy-life-test.ps1`. How many mobs of each kind came by the game's own spawners, their waiting cut (testkit spawners hurry); for sleep, rain and the portal, 1 is yes. `quiet` has it all off.

| World | phantoms | patrols | cats | sieges | wandering_trader | sleep | rain_over | nether_portals |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| `minecraft:overworld` | 182 | 63 | 14 | 18 | 10 | 0 | 1 | 1 |
| `divine_worldgen:copy` | 179 | 40 | 13 | 20 | 12 | 0 | 1 | 1 |
| `divine_worldgen:quiet` | 0 | 0 | 0 | 0 | 0 | 0 | 1 | 0 |

- The trader's clock of `copy`: 22800 ticks at 75% before the restart, 22800 at 75% after.
- testkit: spawners: minecraft:overworld 113 ns a tick (0 players there); minecraft:the_end 6 ns a tick (0 players there); minecraft:the_nether 5 ns a tick (0 players there); blue_skies:everdawn 5 ns a tick (0 players there); prehistoricfauna:jurassic 5 ns a tick (0 players there); unearthed_journey:pleistocene 5 ns a tick (0 players there); blue_skies:everbright 6 ns a tick (0 players there); undergarden:undergarden 5 ns a tick (0 players there); aether:the_aether 6 ns a tick (0 players there); prehistoricfauna:triassic 5 ns a tick (0 players there); rediscovered:skylands 6 ns a tick (0 players there); divine_worldgen:quiet 48 ns a tick (0 players there); divine_worldgen:copy 246 ns a tick (0 players there); twilightforest:twilight_forest 17 ns a tick (0 players there); prehistoricfauna:cretaceous 17 ns a tick (0 players there); unearthed_journey:paleogene 17 ns a tick (0 players there); unearthed_journey:neogene 18 ns a tick (0 players there).
- Settings changed while the world runs: at first: divine_worldgen: divine_worldgen:copy: sleep, phantoms, patrols, cats, sieges, wandering_trader, nether_portals; its spawners: PhantomSpawner, PatrolSpawner, CatSpawner, VillageSiege, WanderingTraderSpawner; its trader's next try in about -1200 ticks, at 75%; divine_worldgen:quiet: nothing of the overworld's; its spawners: none; without two: divine_worldgen: divine_worldgen:copy: sleep, patrols, cats, sieges, nether_portals; its spawners: PatrolSpawner, CatSpawner, VillageSiege; divine_worldgen:quiet: nothing of the overworld's; its spawners: none; put back: divine_worldgen: divine_worldgen:copy: sleep, phantoms, patrols, cats, sieges, wandering_trader, nether_portals; its spawners: PhantomSpawner, PatrolSpawner, CatSpawner, VillageSiege, WanderingTraderSpawner; its trader's next try in about -1200 ticks, at 75%; divine_worldgen:quiet: nothing of the overworld's; its spawners: none.
- minecraft:overworld, in bed: 'testkit: day 6, time 14001, thunder', then 'testkit: day 1, time 18, clear'
- divine_worldgen:copy, in bed: 'testkit: day 6, time 14001, thunder', then 'testkit: day 1, time 21, clear'
- divine_worldgen:quiet, in bed: 'testkit: day 6, time 14001, thunder', then 'testkit: day 0, time 1022, clear'

**FAIL**

- minecraft:overworld: sleep didn't happen
- divine_worldgen:copy: sleep didn't happen
- divine_worldgen:quiet: rain_over happened (1) though it is off

> Read by hand (2026-12-29): what this run calls a failure of sleep and rain is Prehistoric Fauna, which ends every night by itself at day 0, in the overworld as in a copy; the test tells that apart since. All else as in the overworld.
