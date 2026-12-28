> **ARCHIVED 2026-12-05. Not current.** Replaced by `docs/systems/worldgen.md`. Kept for the comparison with existing mods and the dated notes of what was built. Its talk of History Stages and AStages as the stage core is obsolete (D-015).

# Proposal: `divine_worldgen`, progressive generation and overworld copies

> Status: **prototype approved and built** (2026-11-29); the full mod is still D-022, proposed. Researched 2026-11-29.
> The current state is on the status page `docs/systems/worldgen.md`.

The owner's two ideas, which match two roadmap items in `vision.md` ("structure/mod generation progression mod", "alternate dimension mod"):
1. **Progressive generation:** structures, ores and mobs from a mod (or specific ones) appear only after a stage unlocks, configurable by mod or by id.
2. **Overworld copies:** several plain vanilla overworlds, each with a whitelist of the mods allowed to generate there (for example "Ice and Fire + vanilla"); the main overworld gets a blacklist. Reached through portals (design open).

Owner's answers (2026-11-29): unlocks are world-wide (friends on one server share them). Structures and ores appear only in land generated after the unlock, and the player should be able to tell which kind of chunk they're in (F3 or another hint). Copies are vanilla overworlds; terrain mods apply only where whitelisted. The number of copies and each whitelist live in config.

## How generation works, and why this is feasible
- **The seed decides where; first exploration decides when.** Structure positions and ore positions are computed from the seed, but blocks are placed the first time a chunk generates. A gate at that moment skips locked content in that chunk for good; land generated after the unlock gets it.
- **Most mods use Minecraft's shared systems,** so a few hooks cover them all:

  | Hook | What passes through it |
  |---|---|
  | `ChunkGenerator.tryGenerateStructure` | every structure start (jigsaw, template and code-built structures alike) |
  | `StructureStart.placeInChunk` | every structure piece |
  | `ConfiguredFeature.place` | every feature: ores, trees, plants and mod decorations such as Ice and Fire's dragon roosts |
  | the natural-spawn checks | live mob spawning, which works instantly anywhere |

  Two existing mods prove the hooks: History Stages uses the first (with stages), and Dimension Separator uses all of them (with dimensions).
- **Exceptions:** dimension mods with their own chunk generators (Twilight Forest, the Aether, Blue Skies) are gated by gating their dimension. Things placed by mod code at runtime are rare and get checked case by case.
- **Not possible:** adding structures to land that has already generated (they'd cut into terrain and builds). Ores could be retro-generated, but the owner chose new land only.
- **Performance:** the check runs for every feature placement (thousands per chunk), so it must be a cached lookup, and it will be measured. Pre-generating the world (a common optimization) defeats progressive generation, so the performance phase must account for that.

## What already exists
| | Structures at generation | Ores and features at generation | Natural mob spawns | Per dimension | "Everything from mod X" | Stages |
|---|---|---|---|---|---|---|
| **History Stages** 6.2.0 | ✅ by id or tag, with caps; hidden from `/locate` | ❌ ores only *disguised* (they generate, look and drop like stone) | ✅ rich conditions (dimension, biome, light, weather...) | spawns only | ❌ (ids and tags) | ✅ world-wide, player or team |
| **AStages** | ❌ (a collision wall around already generated structures) | ❌ disguise only | ✅ | ? | ? | ✅ |
| **Dimension Separator** 0.9.2 (MIT, 538 lines, 250 downloads) | ✅ | ✅ every feature | ✅ (also loot, items, `/summon`) | ✅ whitelist or blacklist per dimension | ✅ by namespace, plus ids | ❌ |
| Per-dimension seed | none for Forge 1.20.1 (Just Enough Dimensions has no 1.20.1 Forge build; Seeded Dimensions and PandaPerWorldSeed are Fabric) | | | | | |
| KubeJS | can only add or remove features per biome at load time; can't gate at generation, and hot-path scripts cost performance | | | | | |

Verified in code: History Stages (decompiled, `StructureGenerationMixin`, `StructureGenerationGate`, `SpawnControlGate`), AStages (public repo, no generation mixins), Dimension Separator (intake: `docs/archive/mods/dimension-separator.md`, boot test passed).

## Proposal: one small mod, `divine_worldgen`
Config and KubeJS can't gate generation, so a custom mod is justified (CLAUDE.md rule 8). Both ideas are the same question asked at the same hooks: *may this thing generate or spawn here (dimension) and now (stage)?* So they belong in one engine:
- **Rules** by mod namespace, exact id or tag, for structures, features and natural spawns, with two conditions: dimension (whitelist or blacklist) and stage (unlocked or not). Written to a config, generated from `progression.yaml` (D-014).
- **Stages are read, not owned:** the mod asks the chosen core (History Stages has `StageStates.isUnlockedGlobal`). One stage system stays the rule.
- **Chunk eras:** each chunk records the stages that were open when it generated. That drives the player hint: an F3 line by default (needs a small client part); options are an action-bar note on crossing into newer land, or an item. To choose with the owner.
- **Overworld copies,** listed in config:
  1. Each copy is a dimension built from vanilla's *original* overworld settings, frozen in our namespace. Terralith and Tectonic rewrite the overworld's own settings, so a copy can't simply point at them.
  2. Each copy gets its own seed, so it doesn't repeat the main overworld's terrain. That's our code, a known technique.
  3. Each copy gets its whitelist or blacklist through the same rules.
  4. Whitelisting a *biome* mod into a copy is the hardest part: TerraBlender-based mods inject into the main overworld. It's deferred to a later step.
- **Written fresh, not forked.** Dimension Separator's hooks are a proven reference (MIT, credited), but we need stage awareness, chunk eras and cached lookups.

## Effect on D-015 (History Stages vs AStages)
- **Generation moves to `divine_worldgen` either way.** That removes History Stages' main advantage (structure generation gating) from the comparison, and neither core gates ores at generation.
- **What the core still owns:** stages and their triggers, items, recipes, dimension entry, loot, trades, quests and JEI. Both cover these.
- **The new criterion is a clean API for our mod.** History Stages already has one (checked). AStages' API is still to be checked in the bake-off.
- **One owner per job:** if History Stages is picked, its structure and spawn rules stay unused, so generation isn't gated in two places.
- **Recommendation:** keep History Stages as the current pick. Narrow the bake-off to dimensions, items, mobs and API integration with a `divine_worldgen` prototype.

## Prototype results (step 1, 2026-11-29)
`mods-src/divine_worldgen` with two mixins (structure starts, feature placement during generation only) and the Forge spawn-placement event. Spawns were redesigned after this test (next section). Rules come from `config/divine_worldgen.json`; `/divineworldgen stage` stands in for the core.

The test (`tools\worldgen-test.ps1`, summary in `analysis/worldgen/wgtest.md`) ran on the old instance's 150 server mods, 625 fresh chunks per survey. Eight mods were locked, and three surveys compared them:

| Survey | What happened |
|---|---|
| **A, locked** | None of the 8 mods generated anything: **0 structures, 0 blocks, 0 mobs.** Refused: 14 structure kinds, 21 feature kinds, 2 mob kinds |
| **B, after the unlock, in new land** | The mods are back: Ice and Fire 14,829 blocks, Born in Chaos 37,391, Galosphere 32,768, Caverns & Chasms 901,823, and 25 Alex's Mobs animals. Nothing refused |
| **C, no rules** | Matches B, so unlocked means "as if the mod weren't there" |

What the refusals confirm:
- **MCreator mods are covered.** Born in Chaos' structures (graves, Firewell, observation tower) go through the structure hook, and its ores through the feature hook.
- **Ice and Fire's dragon caves and siren islands are features,** as predicted, and are caught.
- **Some mods spawn mobs from features.** Ice and Fire does this for sea serpents and hippocampi, so locking a mod's features also locks those mobs. That's consistent, but worth knowing when writing rules.
- **Speed:** the checks took 93 to 186 ms per survey, **about 0.05% of generation time**. Generation itself costs 270 to 470 ms per chunk with these mods on this PC; that's the mods, not the gate.
- **Not shown by this test:** a locked mod's *structure* appearing after its unlock (B's land held none of them). Shown on 2026-11-29 by a targeted test, below.

## Spawn design: fill the gap, don't refuse (fixed 2026-11-29)
The owner spotted the flaw in the first version. The game picks a mob from the biome's weighted list *first*, so refusing a locked mob after the pick wastes the pick. Vanilla mobs share that list with the modded ones, so a world with locked mods would feel empty. Measured on identical forest land (same seed, the same 625 chunks, `analysis/worldgen/wgforest-spawn-compare.md`), with Alex's Mobs, Naturalist and Critters & Companions locked:

| World | Mobs placed with the land | Vanilla among them |
|---|---:|---:|
| no locks | 212 | 9 |
| old way: refuse after the pick | 70 (644 picks wasted) | 8 |
| new way: filter before the pick | 172 (0 wasted) | 65 |
| the 3 mods uninstalled (the yardstick) | 170 | 62 |

The exact proof is the spawn lists themselves, which involve no luck: in all 10 biomes of the area, the list the filter world picked from equals the uninstalled world's, entry for entry. The species counts agree almost mob for mob (sheep 26 and 26, cows 16 and 16, pigs 4 and 4).

How it works now (`SpawnFilter`):
1. **While a whole mod is locked, each biome's spawn lists are rebuilt the way Forge built them at startup, skipping that mod's biome rules.** The mod's additions and its removals disappear together, whatever kind of rule it used. This matters because mods also edit vanilla mobs: Naturalist removes pigs from forests and farm animals from savannas and swamps, and adds foxes and rabbits to forests with a rule written in its own code. Meanwhile Environmental, still installed, keeps pigs and chickens out of most biomes with its own rule type, so they must stay out. A first attempt that patched the lists afterwards got both of those wrong; replaying Forge's own steps gets them right by construction.
2. **Locked mobs then leave the list before the pick** (whole mods, single ids, globs or tags), so the remaining mobs share all the weight. Two hooks: `ChunkGenerator.getMobsAt` for ordinary spawning (the list the game picks from, and later checks the picked mob against), and `NaturalSpawner.spawnMobsForChunkGeneration` for animals placed with new land, which has no Forge event.
3. **A safety net** still refuses a locked mob that reaches the spawn check some other way, such as another mod's spawn event or a mod's own spawner. In the test it refused nothing.
4. **Cost:** each list is worked out once per rule or stage change and then reused, so the spawn loop pays two map lookups. The first version re-checked every entry of every list on every spawn attempt. The rebuild replays the 444 biome modifiers of the test's mod set once per biome: 17 biomes took 23.5 ms in all, about 1.4 ms each, once per rule or stage change.
5. **`/divineworldgen spawns <category>`** shows what can spawn where you stand (`creature`, `monster`, ...), marking the mobs given back.

Why not edit the biome lists themselves: a biome's list is shared by every dimension that uses the biome, and it's fixed when the server starts. Edited lists couldn't differ between the main overworld and a copy, or change when a stage unlocks without a restart. Filtering at the pick does both.

## Fixed: rules in place before a new world's spawn area (2026-11-29)
Minecraft generates the land around the world spawn while the server starts. The prototype loaded its rules only once the server had started: in a test log the spawn area took 69 seconds to generate, and the rules loaded 0.07 seconds after it finished. So the land players start in ignored every lock. The rules now load at "server about to start", right after Forge applies the biome modifiers, and the saved stages load when the overworld loads, which is still before the spawn search.

Test (`tools\worldgen-test.ps1 -SpawnArea`, `analysis/worldgen/wgtest-spawn-area.md`): two brand-new worlds with the same seed. With eight mods locked from the first boot, the 289 chunks around the spawn hold nothing of them. Without rules, the same land holds 372,871 of their blocks and 11 of their animals.

## Structures: hidden from searches while locked, found after the unlock (2026-11-29)
To answer `/locate`, explorer maps, eyes of ender and dolphins, Minecraft generates the structure starts of every candidate spot it checks. With a structure locked, each spot checked would be decided "no structure" for good, so one search would erase that structure's future spots in a wide area, and point nowhere. Locked structures are now left out of those searches (`ChunkGenerator.findNearestMapStructure`, as History Stages does).

Test (`tools\worldgen-test.ps1 -Structures`, `analysis/worldgen/wgtest-structures.md`): two fresh worlds with the same seed; one without rules shows where each structure is. In the other, with them locked from the first boot:

| Structure | While locked: `/locate` | Its spot, generated while locked | After the unlock: `/locate` | The new spot |
|---|---|---|---|---|
| Galosphere pink salt shrine | nothing | absent, refused | 4,016 blocks further | present |
| Born in Chaos firewell (MCreator) | nothing | absent, refused | 2,462 blocks further | present |
| Ice and Fire gorgon temple | nothing | absent, refused | 1,524 blocks further | present |

Why "further": land within about 8 chunks of anything generated while locked already has its structures decided, so unlocked structures start beyond it, and they are never cut in half at that edge.

## Overworld copies (prototype, 2026-11-29)
Config, in `config/divine_worldgen.json`: `"copies": [{"id": "dragon_lands", "allow": ["iceandfire"]}]`, with an optional `"seed"`. Each copy is the dimension `divine_worldgen:<id>`. Copies are added or removed at restart; their allow lists reload with the rules. Until the portals exist, `/divineworldgen tp <copy>` goes there and `tp overworld` comes back.

What a copy must be protected from, measured on the test mod set, and how:
- **Terrain mods overwrite vanilla's own files.** Terralith replaces 26 of vanilla's terrain functions, 16 noises, 35 vanilla biomes and 18 vanilla features. So at startup the mod writes a small datapack holding vanilla's overworld dimension type and terrain (noise settings, 19 density functions, 42 noises) in our namespace, copied from the pristine vanilla data in the game jar (generated, not shipped: they're Mojang's files), plus one dimension per copy.
- **Biome mods inject biomes into the overworld.** TerraBlender (used by BWG, and by Quark for one underground biome) only touches dimension types in its `overworld_regions` tag. Each copy has its own dimension type, noise settings and biome layout, so by default it gets vanilla's built-in layout. **A copy that allows a TerraBlender biome mod** is added to that tag, and while TerraBlender sets the copy up, its region list is narrowed to the allowed mods (a soft hook into TerraBlender: if TerraBlender changes, the copy simply gets every region). Tested: a copy allowing BWG has BWG's biomes (51 of 289 chunks surveyed; `/locate biome` finds one), the vanilla copy has none, and Quark's biome stays out of the BWG copy.
- **Terrain mods that rewrite vanilla's files (Terralith, Tectonic)** can be allowed one by one, per copy, and kept out of the main overworld: see "Worldgen mods per dimension" below.
- **Mods also rewrite vanilla's biomes and features** (Caverns & Chasms rewrites vanilla's azalea tree with its own blocks; Terralith rewrites 35 vanilla biomes). A copy's generator therefore takes each biome's features, carvers and spawns from Minecraft's own definitions, built from its code where no file edit reaches, plus the biome rules of its allowed mods only. Biome ids stay vanilla, so allowed mods find their biomes through the usual tags. The first test, before this step, found 50 Caverns & Chasms blocks in a copy; with it, none.
- **Own seed:** derived from the world seed and the copy's id, or set in config, and fixed for the server's run. Terrain, structure placement and `/locate`'s prediction all read it.
- **The rules apply as everywhere:** the allow list is a dimension whitelist for structures, features and mobs, and stage locks apply in copies too.

Test (`tools\worldgen-test.ps1 -Copies`, `analysis/worldgen/wgtest-copies.md`): one fresh world with a copy allowing nothing and a copy allowing Ice and Fire; the same 289 chunks surveyed in each and in the overworld.

| On the same land | Overworld | Copy, no mods | Copy, Ice and Fire |
|---|---|---|---|
| Biomes | vanilla and Terralith | vanilla only | vanilla only |
| Modded blocks | 10 mods, about 776,000 blocks | none | Ice and Fire only, 5,952 |
| Animals placed with the land | 4 mods | vanilla only | vanilla only |
| Generation | 490 ms per chunk | 61 ms | 65 ms |

The two copies' biome maps differ (own seeds). Building the pristine vanilla definitions took 170 ms, once per run.

- **Where vanilla structures may go, as mods leave it:** Biome Makeover empties vanilla's mansion biome tag (BWG and Terralith then add their own forests), Towns and Towers rewrites the villages' tags, and Structurify replaces every structure's biome tag with a fixed list at startup. A copy would get no mansions at all. So in a copy, a vanilla structure takes its biomes from vanilla's own definition of it (mansion: dark forest; plains village: plains and meadow), each vanilla tag meaning vanilla's own list plus what the copy's allowed mods add in their own files. This applies where the world decides which structures it can have, where they may go, where they generate, and in `/locate`'s prediction. An allowed mod's own structures keep their biomes as loaded. Tested: vanilla villages and mansions generate in a copy; Ice and Fire's gorgon temple is hidden in a copy that doesn't allow it and generates in one that does.
- **Mobs placed by structures:** Illager Invasion rewrites 13 of vanilla's mansion rooms, which then placed 20 of its illagers in a copy's mansion. Every entity a freshly generated chunk brings into the world now passes the rules on the way in (`ServerLevel.addWorldGenChunkEntities`): its animals, mobs its structures spawned, and whatever a structure's saved pieces hold. A locked or not-allowed mod's entities stay out, in every dimension, whichever way they were placed. Tested: the copy's mansion keeps its vanilla allays, evokers and vindicators; all 20 illagers were refused.

`/divineworldgen structure <id>` explains, for the dimension it runs in, why a structure does or doesn't appear: its biomes as loaded, the biomes seen there, how many of those the world can have, and its placements.

Known limits:
- Sky, water and grass colours come from the biomes as loaded, so a mod that recolours vanilla biomes recolours them in copies too.
- Blocks in vanilla structure pieces that a mod rewrote (its rooms, houses) still show in copies; Illager Invasion's mansion rooms use vanilla blocks, so the test shows none. Fixing that would mean renaming those pieces per copy; on request.
- An allowed mod that *removes* vanilla features does so only in the main overworld (its rule targets the loaded features).
- A mod that generates only in `minecraft:overworld` by name, in its own code or config, won't appear in a copy even when allowed. Ice and Fire does generate in copies.

## Steps, after approval
1. ~~**Prototype:** the rule engine and the hooks, with a test command standing in for stages.~~ Done 2026-11-29 (above): spawn design fixed, rules in place before the spawn area, structures shown appearing after the unlock and hidden from searches while locked.
2. ~~**Copies:** config → frozen vanilla dimension, per-dimension seed, whitelist. Test with an "Ice and Fire + vanilla" copy.~~ Prototype done 2026-11-29 (above). Left: vanilla structures in copies, a copy whitelisting a TerraBlender biome mod.
3. ~~**Chunk eras** and the player hint.~~ Done 2026-11-29, below; the F3 line is for the owner to see in the dev client.
4. ~~**Wire in the core's stages** after D-015.~~ Done 2026-12-02: the mod reads its stages from `divine_core`.
5. ~~**Portals:** designed with the owner (D-023).~~ Built 2026-11-29 (below); walking through is for the owner to try in the dev client.

## Worldgen mods per dimension (2026-11-29, extended 2026-11-30; D-025)
The owner's goal: copies that behave roughly like other modpack instances, e.g. one copy shaped by Tectonic, another by Terralith, and the main overworld by neither ("the mod should be able to do this with most worldgen mods"). Minecraft loads every mod once and keeps one set of world data for all dimensions, and worldgen mods hook into it in a handful of ways. Each way is handled on its own:

| How the mod changes worldgen | In the old instance | In a copy that doesn't allow it | In the main overworld when its blacklist names it |
|---|---|---|---|
| Rewrites vanilla's data files (terrain, the overworld, vanilla biomes, tags) | Terralith; Tectonic (from a pack built into its jar) | The copy's terrain, type and biome layout come from vanilla plus its allowed mods only, copied under the copy's own name | The vanilla files it rewrote go back to how the other mods and vanilla have them; only files the overworld uses, never the Nether's or the End's |
| Adds biomes through TerraBlender | BWG, Quark, Ancient Aether | Its regions are left out | Its regions are left out |
| Adds biomes through Blueprint's slices | Atmospheric, Environmental | Gets none (a copy that allows it gets its slices) | Its slices leave the overworld |
| Adds biomes to vanilla's layout in code | Galosphere | The layout is written out without them, also where TerraBlender rebuilds vanilla's | Same |
| Switches vanilla structures off in code, for its own versions | YUNG's Better Strongholds, Mineshafts, Ocean Monuments, Desert and Jungle Temples, Witch Huts, Fortresses | The vanilla structures are placed as vanilla places them, and searched for as vanilla does (eyes of ender) | Same |
| Other code-side changes | Tectonic's monument depth and snow line | Per mod: see below | Per mod |

How it works:
- **A copy's data stack** is vanilla's data plus its allowed mods' data packs, with the mods they depend on and the data packs built into their jars, in the order the game stacks them (`DataStacks`). The copy's overworld is read from there, and every terrain file it uses is copied under the copy's own name (`divine_worldgen:COPY/NS/PATH`), so copies never share terrain. A noise's random seed comes from its name, so renamed noises are seeded by their original names: a copy's terrain is exactly what its mods make from the copy's seed, and Tectonic, which seeds its own climate noises like vanilla's, keeps working.
- **The main overworld's undo** writes the other mods' and vanilla's versions into our pack, which sits above all others. Which vanilla files the overworld uses is found by following vanilla's own references from the overworld: its presets, terrain, biomes, their features, the structures that can stand in them, and the jigsaw pools except the Nether's.
- **A copy's own decorations** (2026-12-01, `Shadows`). The game keeps one definition of each biome, feature and carver for every dimension, and Terralith rewrites 35 vanilla biomes, 18 features and some carvers. Each copy loads those four kinds once more from its own data stack, into registries only it uses. Its biomes keep their names; what is planted in them, their caves and their spawn lists are its own mods' versions.
  - The rules find these versions' ids in the copy's own registries, so stage locks and allow lists still apply.
  - If a copy's definitions can't be loaded, it falls back to vanilla's own.
  - Tested: plains has 45 features in the vanilla copy, 49 in Terralith's copy (4 of them Terralith's), and none of Terralith's in the main overworld. `/divineworldgen decorations <biome>` shows a dimension's list.
- **Is a copy the same world as the mod's own?** (`tools\worldgen-1to1.ps1`, `analysis/worldgen/onetoone-terralith.md`, 2026-12-01.) Terralith's own overworld and a Terralith copy on the same seed, every block in 49 chunks at six places: the biomes match in all 75,264 columns, and 0.132% of blocks differ. Terralith's own world differs from itself by 0.084% between two runs; the game doesn't place small decorations (stone patches, some trees) identically twice.
  - The first playtest found one real difference this way: blocks named like vanilla noises (calcite, gravel, ice, packed ice, powder snow) were missing from copies' surfaces. Fixed.
- **Biome frameworks** follow the dimension: TerraBlender's regions are filtered per dimension, and Blueprint's slice files get their dimension lists rewritten.
- **YUNG's mods** cancel vanilla's placement of their structure type in every dimension. Where they're left out, our mod places the vanilla structure first, the way vanilla does, so their switch never runs. Stage locks still apply.
  - Better Strongholds also answers every search for vanilla strongholds with the world's edge. There, vanilla's own search runs first instead, so eyes of ender lead to the copy's strongholds.
- **Fixed in passing: Blueprint's slices changed order at every restart** (a hash order), so the same world got a different Atmospheric/Environmental layout after each restart, with seams where new land met old. They're now sorted by id.
- **Commands:**
  - `/divineworldgen terrain`: which mods a dimension's terrain mentions, followed through every density function, and the biomes it can have, by mod.
  - `/divineworldgen find <structure>`: the nearest structure and its box, without the `/locate` redirects some mods add.
  - `/divineworldgen starts <x> <z>`: the structures that start in a chunk.

Tested (`tools\worldgen-test.ps1 -Terrain`, `analysis/worldgen/wgtest-terrain.md`, PASS), with the old instance's 150 server mods. Copies `terralith`, `tectonic`, `environmental` and `galosphere` each allow only that mod; a vanilla copy `plain` allows nothing; the main overworld blacklists all four. Results:
- Every dimension can have exactly the biomes it allows. For example, the vanilla copy can have only vanilla's 53, and the main overworld keeps BWG, Atmospheric and Quark.
- Each mod's biomes were found in its own copy.
- Tectonic's terrain reaches only its own copy: the land there is 125-195 high around the test point, against 62-121 in the vanilla copy.
- The vanilla copy has vanilla's strongholds (the nearest 1,403 blocks from the test point), mineshafts, monuments, desert and jungle temples and witch huts.
- Vanilla monuments sit at vanilla's depth (base y 39) outside Tectonic's copy and at y 9 inside it.

The old instance's Structurify settings are emptied for the test. They switch vanilla mineshafts off and move vanilla strongholds in every dimension, which is a pack setting rather than a mod's worldgen.

Per mod, code side:
- **Tectonic lowers ocean monuments 30 blocks in code, everywhere.** In vanilla terrain that buries them, so where Tectonic isn't allowed they're raised back as they're placed.
- **Tectonic's snow line starts 128 blocks higher, everywhere.** In vanilla terrain the tops of a few temperate hills would get rain instead of snow, so where Tectonic isn't allowed the line is put back (the owner's pick, 2026-12-01).
  - The snow line is part of vanilla's temperature calculation, which doesn't know its dimension. The dimension comes from what the thread is doing: ticking a level or decorating a chunk.
  - The client draws rain or snow with the same calculation, so the server tells each client whether the dimension it is in leaves Tectonic out. A client without our mod draws Tectonic's line.
  - `/divineworldgen snowline` shows where snow starts in a dimension.
- Other mods that change worldgen in code need a look each; the mod intake should check for it.
- **Mods' events and behaviours are out of scope** (D-026): this mod keeps to world generation. A mod's rule that must not run in some dimension gets its own fix in a separate core mod.
- **Mods that generate in code** (D-027, `ModScope`, 2026-12-01). Some mods place things from their own code after a chunk loads, or ask "is this the overworld?" in their rules. Two general mechanisms:
  - *Keeping a mod out by what is placed.* A left-out or stage-locked mod's own blocks and creatures can't appear, however its code places them. Tested with Chaos Persists excluded from the overworld: 69,468 placements refused, none of its blocks there (before: about 60 kinds of its ores).
  - *A copy answers "the overworld" to a mod it allows*, only to that mod's code and only while one of its features, structures or spawn rules runs. Tested with Born in Chaos: its mobs' own spawn rules agree in a copy as often as in the overworld (81 and 79 of 98 at the same spot).
  - A mod with a whole generator of its own that only knows the overworld needs a fix aimed at it. Chaos Persists has one (D-028): its generator is skipped where the rules keep it out, and runs in a copy that allows it. Against its own world on the same seed: same biomes, 0.234% of blocks differ (its own world against itself: 0.171%).
  - Cost, warmed up: 14.5 ns per block placed in the live world, under 4 ns per "which dimension is this". `/divineworldgen cost` shows the counts and measures it on the spot; `/divineworldgen spawncheck <mod>` asks a mod's mobs whether they may spawn here.
- **Libraries and new land** (D-029, 2026-12-02). Allowing a mod allows what it requires. In new land, a kept-out mod's blocks and creatures are refused whoever places them (`WorldGenRegionMixin`), pieces it adds to other structures' pools are left out (`StructureTemplatePoolMixin`), and Zeta's generators follow the rules of the mod they belong to (`ZetaGeneratorMixin`). Tested: Quark left out 0 blocks (was 113,392), locked 0, in a copy its limestone generates.
- **Removals come back** (D-030, 2026-12-02). Every dimension's generator gets its biomes' decorations rebuilt without the mods kept out now (`Copies.patchGenerator`, `BiomeRebuild`), redone at each unlock. Tested 1:1: Caverns & Chasms copy 0.118% against 0.064% for its own world twice (was 11.1%); Environmental copy has the same biomes in all 75,264 columns (was 21,775 different).

Limits:
- **A biome's colours and weather are shared.** The game keeps one of those per biome and sends it to the client, so they can't differ per dimension. Structure pieces a mod rewrote (village houses) are shared too.
- **Pack-wide settings stay pack-wide.** Structurify's settings, and structure tags a mod rewrote (Better Ocean Monuments points ocean explorer maps at its own monuments), apply in every dimension. Mods' `/locate` redirects do too; `/divineworldgen find` and eyes of ender aren't affected.
- **Lithostitched's additions by name** (Tectonic's river lichen, and its optional settings: no islands, height limits) target vanilla's names, so Tectonic's copy probably lacks them. Not checked yet.
- **A preset caveat.** When the main overworld's blacklist rewrites the overworld (for a terrain mod, or for biomes added in code), the overworld follows the normal world preset, as Terralith itself does.
- **Existing worlds are untested.** A change to what a dimension allows applies to land generated after it.
- **One measurement on this PC, with the old instance's own settings:** the main overworld generated in 122-132 ms per chunk without Terralith and Tectonic, against 610 with them.

## Portals to the copies (2026-11-29)
The owner's design (D-023): one nether-style portal per copy, built from that copy's own frame block and lit by using its item on the frame (the item is the trigger, whatever it is; flint and steel places no fire), tinted its colour (light brown `#C4A484` unless set), lightable in any dimension (changed 2026-12-01; a portal inside its own copy leads back to the overworld). Config, per copy: `"portal": {"frame": "minecraft:dirt", "igniter": "minecraft:flint_and_steel", "color": "#C4A484"}`. Built on Custom Portal API Reforged (`docs/archive/mods/custom-portal-api-reforged.md`), called by reflection so it stays optional; registered at mod setup, so portals change at restart, and the config must be the same on server and clients (it ships with the pack).

Tested on the test server (`/divineworldgen testportal <copy> <pos>` builds the frame and lights it as the item would): a dirt portal and a mud-brick portal (fire charge, purple) light in the overworld; a third copy reusing dirt gets no portal and a clear error. **To settle with the owner:** the library also lets a copy's own portal be relit *inside that copy*, so a player whose return portal broke can rebuild the way home; it refuses everywhere else (Nether, End, other copies). Strictly "overworld only" is a small change if wanted.

## Chunk eras on F3 (2026-11-29)
The owner picked an F3 line (D-024). Each chunk records the stages unlocked when its land was decorated (its ores, plants and structure pieces placed), saved per dimension with the world. The client shows `Divine era: first era (before any unlock)` or `Divine era: after nether` on F3, updated when the player crosses into land of another era. The network channel is optional: a client without the mod still joins, just without the line. `/divineworldgen era` gives the same answer where it's run.

Test (`analysis/worldgen/wgtest-eras.md`): land generated while locked reads "first era" in all 81 chunks surveyed; land generated after the unlock reads "after test" in all 81.
