# `divine_worldgen`: progressive generation and overworld copies

> **Status:** current, the one document for this system · **Updated:** 2026-12-06
> **Scope:** what `divine_worldgen` is, how it works as built, what is measured, its limits, what is open.
> **Read when:** working on what generates or spawns, per stage or per dimension; overworld copies; worldgen mods.
> **Code:** `mods-src/divine_worldgen` (needs `divine_stage`: build that first) · **Decisions:** D-022 to D-030, D-035, D-040 · **Principles:** `docs/vision.md` · **Our mods and who owns what:** `docs/systems/README.md`
> **Not here:** the original proposal with its comparison of existing mods and dated prototype notes (`docs/archive/worldgen-proposal-2026-11-29.md`), the compatibility test plan (`docs/archive/worldgen-compat-test-plan.md`), open work (`docs/backlog.md`).
> **Test reports:** `analysis/worldgen/` (regenerable with `tools\worldgen-test.ps1`, `tools\worldgen-1to1.ps1`, `tools\worldgen-compat.ps1`).

## 1. What it is
The owner's two mod ideas (D-022), in one engine, because both ask the same question at the same places: *may this thing generate or spawn here (dimension) and now (stage)?*
1. **Progressive generation:** a mod's structures, ores, features and mobs (or single ones) appear only after its stage opens.
2. **Overworld copies:** extra vanilla overworlds, each allowing a chosen set of mods to generate there; the main overworld gets a blacklist. Reached through portals.

The owner's answers (2026-11-29): unlocks are world-wide; structures and ores appear only in land generated after the unlock, mobs everywhere; the player can tell which kind of chunk they're in (F3); copies are vanilla overworlds, terrain mods apply only where allowed; the number of copies and each list live in config.

The stages, and what belongs to each, are `divine_stage`'s (D-040): this mod asks it, the same answer `divine_unlocks` gets, and keeps no list of its own (`docs/systems/stage.md`). Chunk eras stay here: they are a stamp this mod puts on land as it makes it (D-040).

## 2. State
| Piece | State |
|---|---|
| Rule engine and hooks; what is locked by mod, id, pattern or tag | built 2026-11-29; since 2026-12-06 what belongs to each stage comes from `divine_stage` (D-040) |
| Spawns: lists rebuilt as if the mod weren't installed, before the pick | built; equal to an uninstalled world in the biomes tested |
| Rules in place before a new world's spawn area generates | built |
| Structures: hidden from searches while locked, generated in new land after the unlock | built |
| Overworld copies: own terrain data, own seed, allow list | built |
| Chunk eras, shown on F3 (D-024) | built; the owner hasn't looked at the F3 line yet |
| Portals to the copies (D-023) | built, tested on the server; the owner hasn't walked through one yet |
| Worldgen mods per dimension (D-025) | built, by mechanism |
| Mods that generate in code (D-027, D-028), libraries and new land (D-029), removals (D-030) | built |
| Stages read from `divine_stage` (`divine_core` until D-040) | built 2026-12-02 |
| Compatibility run of the old instance's worldgen mods and its five fixes | done 2026-12-02 (`analysis/worldgen/compat-summary.md`) |
| Rates by stage: spawn weights, structure spacing, ore amounts | to do: step 6, next (ours, D-043; built and tested the way loot by stage was: `docs/systems/unlocks.md`, section 3.2) |

## 3. How generation works, and the hooks
- **The seed decides where; first exploration decides when.** Positions come from the seed, but blocks are placed the first time a chunk generates. A gate at that moment keeps locked content out of that chunk for good; land generated after the unlock gets it.
- **Not possible:** adding structures to land already generated. Ores could be, but the owner chose new land only.
- **Pre-generating the world defeats progressive generation;** the performance phase must account for that.
- **Most mods use Minecraft's shared systems,** so a few places cover them all:

| Where | What passes through it |
|---|---|
| structure starts (`ChunkGenerator`) | every structure, however it is built |
| structure pieces and piece pools | every piece; pieces a mod adds to another structure's pool |
| feature placement (`ConfiguredFeature`) | ores, trees, plants, mod decorations (Ice and Fire's dragon caves are features) |
| spawn lists (`ChunkGenerator.getMobsAt`, `NaturalSpawner`) | natural spawning and animals placed with new land |
| entities a new chunk brings in (`ServerLevel.addWorldGenChunkEntities`) | mobs placed by structures |
| blocks and creatures placed in new land (`WorldGenRegion`) | whatever a kept-out mod's code places |

Dimension mods with their own generators (Twilight Forest, the Aether, Blue Skies) are gated by gating their dimension.

## 4. The rules and the config
What stays out until a stage opens is `divine_stage`'s: the design's `opens:` rules, a mod, an id, a pattern or a tag (`docs/systems/stage.md`, section 5). For structures, features and mobs, a rule on a tag means a tag of that kind. This mod's own settings are `config/divine_worldgen.json`, reloadable with `/divineworldgen reload`; copies change at restart. The generator will write it from the design file (D-041: the copies and their portals, the dimensions, later rates by stage); until then the test tools write it, or it keeps its defaults. (Until 2026-12-06 the file also had its own `locks`; an old file's are ignored, with a warning.)

```json
{
  "dimensions": {"minecraft:overworld": {"mode": "blacklist", "match": ["terralith", "tectonic"]}},
  "copies": [{"id": "dragon_lands", "allow": ["iceandfire"], "seed": 123,
              "portal": {"frame": "minecraft:dirt", "igniter": "minecraft:flint_and_steel", "color": "#C4A484"}}]
}
```

- **`dimensions`:** a whitelist or blacklist per dimension.
- **`copies`:** each is the dimension `divine_worldgen:<id>`, with the mods allowed there. **Allowing a mod allows what it requires** (its libraries; an add-on's base mod) (D-029).

## 5. Spawns: fill the gap, don't refuse
The game picks a mob from the biome's weighted list first; refusing a locked mob after the pick wastes the pick, and vanilla mobs share that list, so the world would feel empty (the owner's catch; this became D-033).

How it works (`SpawnFilter`):
1. **While a whole mod is locked, each biome's spawn lists are rebuilt the way Forge built them at startup, skipping that mod's biome rules.** Its additions and its removals disappear together. (Naturalist removes pigs from forests; Environmental, still installed, keeps them out of most biomes with its own rule: replaying Forge's own steps gets both right.)
2. **Locked mobs then leave the list before the pick,** so the remaining mobs share the weight.
3. **A safety net** refuses a locked mob that reaches the spawn check some other way. In the tests it refused nothing.
4. **Cost:** each list is worked out once per rule or stage change; the spawn loop pays two map lookups. The rebuild: 17 biomes in 23.5 ms.

Measured on identical forest land, three mods locked (`analysis/worldgen/wgforest-spawn-compare.md`):

| World | Mobs placed with the land | Vanilla among them |
|---|---:|---:|
| no locks | 212 | 9 |
| refuse after the pick (dropped) | 70 (644 picks wasted) | 8 |
| filter before the pick (built) | 172 (0 wasted) | 65 |
| the mods uninstalled (the yardstick) | 170 | 62 |

The spawn lists equal the uninstalled world's entry for entry, in all 10 biomes.

Why not edit the biome lists themselves: a biome's list is shared by every dimension and fixed at server start; it couldn't differ per dimension or change at an unlock.

## 6. A new world's spawn area
Minecraft generates the land around the world spawn while the server starts. The rules load at "server about to start" and the saved stages when the overworld loads, both before that. Tested: with eight mods locked from the first boot, the 289 chunks around spawn hold nothing of them; without rules, 372,871 of their blocks (`analysis/worldgen/wgtest-spawn-area.md`).

## 7. Structures
- A locked structure never starts. **It is also left out of searches** (`/locate`, explorer maps, eyes of ender, dolphins): a search generates the starts of every spot it checks, and would decide "no structure" there for good.
- After the unlock it generates in new land, beyond about 8 chunks of anything generated while locked, so it is never cut in half at that edge.
- Tested with a Galosphere shrine, a Born in Chaos firewell and an Ice and Fire gorgon temple: nothing while locked, found and present after (`analysis/worldgen/wgtest-structures.md`).
- **Pieces a mod adds to another structure's pool** are left out before the game picks, where the mod is kept out (D-029).
- **Mobs placed by structures:** every entity a new chunk brings in passes the rules (Illager Invasion's 20 illagers in a copy's mansion were kept out; the vanilla mobs stayed).

## 8. Overworld copies
What a copy must be protected from, and how:
- **Terrain mods overwrite vanilla's own files** (Terralith replaces 26 terrain functions, 16 noises, 35 biomes, 18 features). At startup the mod writes a datapack of its own holding, for each copy, the overworld's type and terrain read from **that copy's data stack**: vanilla's data plus its allowed mods' packs, in the game's order (`DataStacks`). Every terrain file is copied under the copy's own name; renamed noises are seeded by their original names, so a copy's terrain is exactly what its mods make from the copy's seed.
- **A copy's own decorations** (`Shadows`): the game keeps one definition of each biome, feature and carver for all dimensions. Each copy loads those once more from its own data stack into registries only it uses. Biome names stay the same; what is planted, the caves and the spawn lists are its own mods' versions.
- **Own seed:** from the world seed and the copy's id, or set in config.
- **Vanilla structures' biomes:** mods empty or rewrite vanilla's structure tags (Biome Makeover, Towns and Towers, Structurify). In a copy a vanilla structure takes its biomes from vanilla's own definition plus what the copy's allowed mods add.
- **The rules apply as everywhere:** the allow list is a whitelist for structures, features and mobs, and stage locks apply in copies too.

Is a copy the same world as the mod's own? Block for block on the same seed (`tools\worldgen-1to1.ps1`): Terralith's copy differs from Terralith's own overworld in 0.132% of blocks, while that world differs from itself by 0.084% between two runs; biomes match in all 75,264 columns. Reports: `analysis/worldgen/onetoone-*.md`.

## 9. Worldgen mods per dimension (D-025)
The owner's goal: a copy shaped by Tectonic, another by Terralith, the main overworld by neither, "with most worldgen mods". Worldgen mods hook in a handful of ways; each way is handled by mechanism, not per mod:

| How the mod changes worldgen | Examples | In a dimension that leaves it out |
|---|---|---|
| Rewrites vanilla's data files | Terralith, Tectonic | a copy's data comes from vanilla plus its allowed mods only; in the main overworld the files it rewrote go back to the other mods' and vanilla's versions |
| Adds biomes through TerraBlender | BWG, Quark, Ancient Aether | its regions are left out |
| Adds biomes through Blueprint's slices | Atmospheric, Environmental | its slices are left out; a copy lays slices out from its own seed and the overworld's name (D-030) |
| Adds biomes to vanilla's layout in code | Galosphere | the layout is written out without them |
| Switches vanilla structures off in code | YUNG's Better Strongholds, Mineshafts, Ocean Monuments, Temples, Witch Huts, Fortresses | the vanilla structure is placed and searched for as vanilla does |
| Generators run through a library | Quark through Zeta | each Zeta generator follows the rules of the mod whose jar holds it (D-029) |
| Removes vanilla features | Caverns & Chasms | every dimension's decorations are rebuilt as Forge would have built them without the mods kept out there, redone at each unlock (D-030) |

**Mods that generate in code** (D-027): two general mechanisms.
- *Keeping a mod out by what is placed:* a left-out or locked mod's own blocks and creatures can't appear, however its code places them, in the live world and in new land.
- *A copy answers "the overworld"* to a mod it allows and to that mod's libraries, only to their code and only while one of its features, structures or spawn rules runs.

**The recorded exceptions aimed at one mod** (each approved by the owner):
- Tectonic lowers ocean monuments 30 blocks and raises the snow line 128 blocks in code, everywhere: both are undone where Tectonic isn't allowed (the snow line also on the client).
- Chaos Persists has a whole generator of its own that only knows the overworld by name (D-028): skipped where the rules keep it out, and run in a copy that allows it.

**Out of scope** (D-026): mods' events and behaviours per dimension. Those go in a separate patches mod, per behaviour.

Also fixed on the way: Blueprint's slice order changed at every restart (now sorted); a crash building Minecraft's biome definitions with Galosphere but without TerraBlender.

## 10. Portals and chunk eras
- **Portals (D-023):** one nether-style portal per copy, built from that copy's frame block and lit with its item, tinted its colour; lightable in any dimension, and inside its own copy it leads back to the overworld. Built on Custom Portal API Reforged (`docs/mods/custom-portal-api-reforged.md`), optional. The config must be the same on server and clients.
- **Chunk eras (D-024):** each chunk records the stages open when its land was decorated. The client shows `Divine era: ...` on F3. A client without the mod still joins, without the line.

## 11. Commands (admins only, `/divineworldgen ...`)
| Command | Does |
|---|---|
| `status`, `list`, `reload` | the rules loaded; read the config again |
| `tp <copy>` / `tp overworld` | go to a copy and back |
| `spawns <category>` | what can spawn where you stand, marking mobs given back |
| `spawncheck <mod>` | ask a mod's mobs whether they may spawn here |
| `structure <id>` | why a structure does or doesn't appear in this dimension |
| `find <structure>`, `starts <x> <z>` | the nearest structure without mods' `/locate` redirects; what starts in a chunk |
| `terrain`, `decorations <biome>` | which mods a dimension's terrain mentions and which biomes it can have; a biome's feature list here |
| `era`, `snowline`, `cost` | the chunk's era; where snow starts; what the checks cost, measured on the spot |
| `survey`, `snapshot`, `compare`, `blocks`, `testportal` | used by the test tools |

## 12. Measured
| What | Number |
|---|---|
| The checks during generation | 93 to 186 ms per 625-chunk survey, about 0.05% of generation time |
| Per block placed in the live world; per "which dimension is this" | 14.5 ns; under 4 ns |
| Generation per chunk with the old instance's mods (the mods, not the gate) | 270 to 490 ms; 61 to 65 ms in a vanilla copy; 122 to 132 ms in a main overworld without Terralith and Tectonic against 610 with |
| A new world's spawn area with the old instance's mods | 69 s |
| Locked: eight mods in 625 chunks | 0 structures, 0 blocks, 0 mobs |
| Locked: BetterNether in 625 Nether chunks; BetterEnd in 625 End chunks | features, structures and mobs held back; its biomes and their ground not (231,158 and 115,232 blocks) |
| Quark left out, in new land | 0 blocks (was 113,392) |
| Chaos Persists left out of the overworld | 69,468 placements refused, none of its blocks there |
| Caverns & Chasms copy against its own world | 0.118% of blocks differ (its own world twice: 0.064%) |

## 13. Limits
- **A stage lock does not remove a mod's biomes** (found 2026-12-05; `analysis/worldgen/wgnether.md`, `wgend.md`). It holds back what is placed in a biome (structures, features, mobs), not the biome or the ground it is made of. With BetterNether locked, 9 of the 12 biomes in fresh Nether land were its own, with 231,158 of its blocks and nothing growing in them (93,791 feature placements and 3 structure kinds refused); with BetterEnd locked, 4 of 5 biomes in the End, 115,232 blocks. The same was seen earlier with Biomes We've Gone alone (159,456 blocks while locked). Keeping a biome mod out of a *dimension* works; keeping it out by *stage* is not built. **The rule for now (D-035, provisional):** a mod that adds biomes is not locked by stage; it is present from the start or kept to a dimension. The owner is still brainstorming this.
- **BetterNether and BetterEnd (Fabric, through Sinytra Connector)** lay biomes out through their library, BCLib, which replaces the whole biome source of the Nether and of the End with its own (a map drawn from a set of biomes, `BCLBiomeSource`). None of our biome mechanisms (vanilla's layout, TerraBlender, Blueprint) reaches it. Their structures, features and mobs do follow the rules like any mod's.
- Vanilla blocks placed by a left-out mod's own code (a pond, a stone dungeon) aren't caught.
- A biome's colours and weather are shared by all dimensions, as are structure pieces a mod rewrote (village houses).
- Pack-wide settings stay pack-wide: Structurify's settings, structure tags a mod rewrote, mods' `/locate` redirects.
- Lithostitched's additions by name (Tectonic's river lichen and optional settings) probably don't reach Tectonic's copy. Unchecked.
- Explorer maps and `/locate` in copies follow the shared structure tags. Unchecked.
- A mod that generates only in `minecraft:overworld` by name won't appear in a copy unless one of the mechanisms above reaches it.
- Existing worlds are untested: a change to what a dimension allows applies to land generated after it.
- Postponed by the owner (2026-12-02): the full-instance regression after the five fixes, a regression pass over mods that passed, the second pass for 35 mods whose content wasn't at the test places, the Dungeons Plus tower and single spawn-list differences (`analysis/worldgen/compat-summary.md`).

## 14. Biomes and stages: why a biome can't simply be locked (postponed by the owner, 2026-12-05)
The rule for now is D-035: a mod's biomes are not locked by stage. This section keeps the reasoning for when the owner returns to it.

When a chunk generates, the game (1) decides the biome of each spot from a map laid out over the whole dimension, (2) shapes the ground for that biome, (3) places things in it: ores, plants, structures, then animals. **A lock works at step 3**, where each thing is picked from a list, so a locked thing is taken out of the list and nothing is missing. Step 1 is different:

- **A biome isn't added to the land; it is the land.** Every spot must have one. "Taking a biome out" means deciding what goes there instead, which changes the map.
- **The map is drawn as a whole.** Each mod's biomes are part of one pattern; remove some and the others shift. The world before the stage and the world after are two different maps.
- **Two maps meet at a line.** Land generated before the stage follows the old map, land after it the new one. Where they meet, a biome can stop dead along a chunk edge; with mods that also change the terrain's shape it could be a wall or a cliff. Old land can't be redrawn, so no code removes this.
- **Every mod adds biomes its own way,** and each way needs its own hook:

| How the biomes are added | Mods | Left out per dimension | Left out by stage |
|---|---|---|---|
| Through TerraBlender | Biomes We've Gone, Quark | built | not built |
| Through Blueprint | Atmospheric, Environmental | built | not built |
| In the mod's own code | Galosphere | built | not built |
| By replacing the dimension's whole biome map | BetterNether, BetterEnd (through BCLib's `BCLBiomeSource`, a map drawn from a set of biomes) | no hook yet | no hook yet |

The options put to the owner: (A, chosen for now) biome mods aren't locked by stage: present from the start, or kept to a dimension; (B) a locked mod's biomes are left out of the layout and appear in new land after the stage, with the border above, and a hook per framework made to follow stages; (C) leave it as surveyed, rejected because bare modded biomes are noticed (D-031).

The question for the brainstorm: is such a border acceptable in some form (far from where players have been; only in the Nether and the End, where terrain shape doesn't change and it is milder), or do biome mods simply belong to places the player reaches later?

## 15. Where the code is
| File (`mods-src/divine_worldgen/src/main/java/divine/worldgen/`) | What |
|---|---|
| `DivineWorldgen` | set-up and commands |
| `Rules`, `Dimensions` | the settings, per-dimension lists, and asking `divine_stage` what belongs to a stage |
| `SpawnFilter`, `BiomeRebuild` | spawn lists and biome decorations rebuilt without the mods kept out |
| `Copies`, `DataStacks`, `Shadows`, `Layouts`, `CopyTags`, `VanillaStructures` | overworld copies |
| `ModScope` | mods that generate in code; whose code is running |
| `TerraBlenderCompat`, `BlueprintCompat`, `TectonicCompat` | the biome frameworks and the Tectonic exception |
| `Portals`, `Eras`, `EraNetwork`, `EraClient` | portals and chunk eras |
| `Survey` | what the test tools read |
| `mixin/` | the hooks |
