# Plan: Chaos Persists' own generator follows rates by stage

> **Status:** plan, waiting on the owner; not to be built yet (the owner, 2026-12-08: "our option would be a fix aimed at it, lets not implement it yet but plan it"). Decision D-049, proposed. Once built, its content is folded into `docs/systems/worldgen.md` (section 15) and this plan moves to `docs/archive/`.
> **System:** `divine_worldgen`, where the hook on this generator for locks already lives (D-028).
> **Read when:** deciding whether, when and how to build it.

## 1. What the playtest turned up
The owner's playtest design (`docs/progression/test-design-chaos.yaml`, 2026-12-08) makes Chaos Persists' structures, mobs and features extremely rare from the start. Its structures and its mobs' spawns follow (checked on a test server: `docs/systems/worldgen.md`, section 15). Most of what it generates doesn't, because it doesn't use the game's generation for it:

- **Its own generator, on its own schedule.** Chaos Persists (a remake of OreSpawn, the old way) queues every finished chunk and decorates it later from its own server-tick handler, a few chunks per tick within a time budget (in its own dimensions it puts off chunks far from players until one comes near), through `ChaosWorld.onServerTick` → `runChunkWorldGen` → `generate`, and remembers which chunks it has done.
- **What it places, block by block** (read in its code, 0.9.2):

| Where | What `generate` places |
|---|---|
| overworld, surface | crops (strawberries, corn, tomatoes, vegetables); plants that release butterflies, moths, fireflies and mosquitos; ant and termite hills, which release ants; rocks in rivers, windswept hills and deserts; its 13 overworld buildings at their spots |
| overworld, underground | its ores (uranium, titanium, amethyst, salt, ruby), extra vanilla ores, ores that hold its creatures' eggs |
| Nether | mosquito plants, ant hills, ores |
| End | ant hills; its four buildings at their spots |
| its own dimensions | their whole decoration (trees, ores, lakes, buildings) |

- **The creatures come later from blocks.** Its plants and hills release their creatures themselves, on block ticks, straight into the world, not through the spawn lists; so fewer plants and hills means fewer of those creatures, but a spawn factor can't reach the ones they release.
- **Its buildings already follow** the structure rules: its generator asks the game whether a chunk is a spot before building, and that question answers with our rules (D-047).

## 2. Why there is no general version
Our rules reach other mods' generation through three general doors; none fits this generator:

1. **The biomes' feature lists** (`features:`): what the game places when it makes a chunk. Chaos Persists puts nothing there; its 74 biome changes only add mobs.
2. **The game's spot question** (`structures:`, D-047): code that asks before building. Its buildings ask, and follow; its ores, plants and hills ask nothing.
3. **What is placed** (locks, D-027): a locked mod's blocks and creatures are refused wherever they land. That works for a lock because nobody may have that mod's things yet. A rate is different: the mod is open, players and machines place its blocks too, and a rate must keep or drop whole things (a vein, a hill, a building), only while its generator runs. Only its own code knows when its generator is running (on its own schedule, from its own queue, some time after the chunk is made) and where one thing ends and the next begins.

Its own settings (`chaospersists.cfg`) only switch things on or off for the whole world, or set whole numbers of ore veins: no rarity, no stages.

So the fix has to be aimed at Chaos Persists: an exception the owner approves (E-05), as D-028 was, in the same place.

## 3. Version 1: one knob for its whole generator (recommended first)
- **Where:** the hook we already have at the start of its generator (`ChaosWorld.generate`, D-028), which today skips it where a lock keeps Chaos Persists out.
- **What:** the generator counts as one feature, `chaospersists:world_generator`, the id its lock already uses. A rate below 1 runs it in that share of chunks, chosen by the same even pattern as structures (over chunks, shifted for this id and world): at 0.01 one chunk in a hundred, spread evenly; at 0.5 every other chunk, like a checkerboard. The design writes it like any feature: `features: chaospersists: 0.01` (the whole mod, as the playtest design already says) or `chaospersists:world_generator: 0.01`, by stage and by dimension like any rate (D-044: the stage opened last wins).
- **Buildings spared:** a chunk where one of its buildings is due (a spot one of its structure sets keeps, asked through the game's spot question, which already answers with our rules) always runs, so its buildings, their markers and `/locate` keep agreeing.
- **Above 1:** kept at 1, never more than the mod makes (running its generator twice in a chunk would build its buildings twice).
- **What it reaches:** everything its generator places in a chunk, together: crops, plants and hills (and so, later, the creatures they release), rocks, its ores and the vanilla ores it adds. In its own dimensions the generator is their whole decoration, so a design limits such a rule to the dimensions it means (the playtest design's mod-wide rule covers all of them).
- **What its own bookkeeping sees:** its queue marks a skipped chunk as done, as with a lock today, so it is never tried again; new land only, like every rate. The counter at the top of `generate` (`recently_placed`) is never read for a decision in 0.9.2, so skipping calls changes nothing there.
- **Cost:** where its generator would run, a lookup and the pattern (nanoseconds); in a chunk it drops, up to one spot question per structure set of it (56 sets, about 10 microseconds). Every chunk dropped saves its generator's own work, which runs on the server thread.
- **Size:** small: the existing hook, one more entry in the rates table, a counter of chunks run and dropped for the tests. About half a day with the tests.
- **Limits:** one knob for all its kinds; the creatures its plants and hills release follow the number of plants and hills, not a spawn factor.

## 4. Version 2: one knob per kind (only if a design needs it)
- A hook at each part of its generator, each part a feature id under its name: its ores with the vanilla ores it adds, the ores holding eggs, crops, rocks, and the plants and hills (`chaospersists:world_generator/ores`, `.../crops`, and so on). The mod-wide rule still covers them all.
- Above 1 runs that part again (two tries a chunk), as feature amounts do.
- The plants and hills could instead follow the spawn factor of the creature they release (butterflies, moths, fireflies, mosquitos, ants, termites), counted when they are placed; what they release afterwards stays the mod's own.
- **Size:** about ten hooks into private methods of Chaos Persists 0.9.2, each tied to that version and each needing its own test. About a day.

## 5. The checklist (`docs/workflow.md`, part 2)
1. **Who owns it:** `divine_worldgen` (rates by stage; D-028's hook on this generator lives there).
2. **Turned up by the owner's playtest:** reported with the options (its settings, as it comes, a hook); the owner chose a hook aimed at it, planned, not built (E-14).
3. **Least code first:** its settings can't give rarity or stages.
4. **General before specific:** no general door exists (section 2); an exception aimed at one mod, for the owner to approve (D-049, proposed).
5. **Before the pick, decided early:** the rate is worked out with the other rates when the rules or the stages change (E-03); per chunk, only a lookup.
6. **The player notices nothing; vanilla stays vanilla:** only Chaos Persists' own decoration changes.
7. **Cost:** as above; measured with the survey (time per chunk, with and without), on vanilla with Chaos Persists, then on the old instance's mods with Chaos Persists added (T-02; it isn't in the old instance).
8. **Another mod's code:** version 1 reuses a hook that exists (tied to 0.9.2, D-028); version 2 adds hooks into its private methods, each optional and silent if it fails to apply, so a test must show each one applied.
9. **Tests** (our tools, with checks that can fail): full land surveyed with no rates and with the rate (its blocks per chunk, kind by kind, part by part, T-16: about the rate); its buildings still at every kept spot, markers, buildings and `/locate` agreeing; a stage bringing it back to 1 in new land; the same run checked against a design claiming 1 must fail (T-15); the counters of chunks run and dropped in the survey (the hook applied); vanilla first, then the old instance's mods.
10. **Docs:** `worldgen.md` section 15 (the limit becomes how it works), D-049, the backlog, the worklog.

## 6. For the owner
- Version 1 first, or straight to version 2?
- When: now, or once Chaos Persists is chosen for the pack (it is a candidate; much is still to decide).
