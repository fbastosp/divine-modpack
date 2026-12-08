# `divine_worldgen`: progressive generation and overworld copies

> **Status:** current, the one document for this system · **Updated:** 2026-12-08
> **Scope:** what `divine_worldgen` is, how it works as built, what is measured, its limits, what is open.
> **Read when:** working on what generates or spawns, per stage or per dimension; overworld copies; worldgen mods.
> **Code:** `mods-src/divine_worldgen` (needs `divine_stage`: build that first) · **Decisions:** D-022 to D-030, D-035, D-040, D-043, D-044, D-045 (proposed), D-047, D-049, D-050 · **Principles:** `docs/vision.md` · **Our mods and who owns what:** `docs/systems/README.md`
> **Not here:** the original proposal with its comparison of existing mods and dated prototype notes (`docs/archive/worldgen-proposal-2026-11-29.md`), the compatibility test plan (`docs/archive/worldgen-compat-test-plan.md`), the round that built rates by stage (`docs/archive/2026-12-06-rates-by-stage.md`), the mods read for it (`docs/mods/sparsestructures.md`, `featurify.md`; Structurify, not used: `docs/archive/mods/structurify.md`), open work (`docs/backlog.md`).
> **Test reports:** `analysis/worldgen/` (regenerable with `tools\worldgen-test.ps1`, `tools\worldgen-1to1.ps1`, `tools\worldgen-compat.ps1`, `tools\rates-test.ps1`).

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
| Rates by stage (step 6, D-043): spawn weights, the share of their spots structures take, ore and feature amounts, from the start and from each stage on | built 2026-12-06, tested with a test design on vanilla and on the old instance (section 15) |
| The kinds of a mod's own generator following rates by stage (D-049): Chaos Persists' ores, egg ores, crops, plants, hills and rocks, in its folder (`compat/chaospersists`, D-050) | built 2026-12-08, tested on vanilla and on the old instance with Chaos Persists (section 15) |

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
| Adds biomes through TerraBlender | BWG, Quark, Ancient Aether | its regions are left out (TerraBlender's folder, `compat/terrablender`) |
| Adds biomes through Blueprint's slices | Atmospheric, Environmental | its slices are left out; a copy lays slices out from its own seed and the overworld's name (D-030; Blueprint's folder, `compat/blueprint`) |
| Adds biomes to vanilla's layout in code | Galosphere | the layout is written out without them |
| Switches vanilla structures off in code | YUNG's Better Strongholds, Mineshafts, Ocean Monuments, Temples, Witch Huts, Fortresses | the vanilla structure is placed and searched for as vanilla does |
| Generators run through a library | Quark through Zeta | each Zeta generator follows the rules of the mod whose jar holds it (D-029; its folder `compat/zeta`) |
| Removes vanilla features | Caverns & Chasms | every dimension's decorations are rebuilt as Forge would have built them without the mods kept out there, redone at each unlock (D-030) |

**Mods that generate in code** (D-027): two general mechanisms.
- *Keeping a mod out by what is placed:* a left-out or locked mod's own blocks and creatures can't appear, however its code places them, in the live world and in new land.
- *A copy answers "the overworld"* to a mod it allows and to that mod's libraries, only to their code and only while one of its features, structures or spawn rules runs.

**The recorded exceptions aimed at one mod** (each approved by the owner):
- Tectonic lowers ocean monuments 30 blocks and raises the snow line 128 blocks in code, everywhere: both are undone where Tectonic isn't allowed (the snow line also on the client).
- Chaos Persists has a whole generator of its own that only knows the overworld by name (D-028): skipped where the rules keep it out, and run in a copy that allows it (the chunk's dimension read as it really is, also for a chunk its structures have decorated from inside another's). Its structures are built by that generator, not as the game's structures (each is registered only as a marker that places nothing, so `/locate` finds it); they follow our structure rules through the general answer to other code asking for spots (section 15, D-047), with nothing aimed at it: a structure a stage locks isn't built, and one with a rate keeps the same spots as its marker and `/locate`. Since 2026-12-08 its generator also follows rates by stage, by kinds (section 15, D-049). Everything for it is in its folder, `compat/chaospersists` (D-050). (Its relight freezing a stopping world is a bug of its own, fixed in `divine_patches`: `docs/systems/patches.md`, D-046.)

**Out of scope** (D-026): mods' events and behaviours per dimension. Those go in a separate patches mod, per behaviour.

Also fixed on the way: Blueprint's slice order changed at every restart (now sorted, a bug of Blueprint's own: fixed in `divine_patches` since 2026-12-08, `docs/systems/patches.md`, D-050); a crash building Minecraft's biome definitions with Galosphere but without TerraBlender.

## 10. Portals and chunk eras
- **Portals (D-023):** one nether-style portal per copy, built from that copy's frame block and lit with its item, tinted its colour; lightable in any dimension, and inside its own copy it leads back to the overworld. Built on Custom Portal API Reforged (`docs/mods/custom-portal-api-reforged.md`), optional: its calls are in its folder (`compat/customportalapi`, D-050), which sets itself as the portals' library when it is installed; the portals' settings and the igniter's click are general (`Portals`). Without it, copies are reached with `/divineworldgen tp`. The config must be the same on server and clients.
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
| `rates`, `rates dump NAME` | the rates by stage in force (section 15); everything the rates test reads |
| `ores <radius>` | ore blocks per chunk around you, at every height, with the land's era: land made before a stage against land made after |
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

## 15. Rates by stage (step 6, D-043)
Built 2026-12-06 as a tool and proved with a test design (the owner: "just want to make sure we have the system first"). How often things spawn and how much of them generates changes as stages open, as the design file says at its top (from the world's start) and under each stage (`spawns:`, `structures:`, `features:`; the format and examples: `docs/progression/README.md`). The generator writes them into this mod's settings, `divine_worldgen.json` (`rates`, D-041); `/divine reload` (or `/divineworldgen reload`) reads them again.

| Kind | What a factor changes | Where it acts, and when |
|---|---|---|
| `spawns` | a mob's weight in every spawn list the game picks from: each biome's list, and a structure's own list (a fortress's, a witch hut's) with the rules that name no biomes. 2 = twice its weight against the others there; 0 takes it out of the list | before the pick (D-033), in the lists the spawn filter already rebuilds without locked mobs (section 5); everywhere at once. A list a factor changes counts its weights in hundredths, so a weight of 1 at 0.5 still has half the others' share |
| `structures` | the share of the spots its set gives it that a structure takes: 0.5 half, 0 none, never above 1 (the pack's own) | where the game tries a structure at a spot (the same place locked ones are kept out, section 7). **Evenly:** where the set spreads its spots over a grid (vanilla's random spread, and mods' kinds built on it: YUNG's, Cataclysm's), the spots kept follow a fixed even pattern over the grid's cells (an ordered dither of 64 by 64 cells, shifted for each set and world): at 0.5 every other cell like a checkerboard, so two are never side by side; at 0.25 one cell in four, never two in neighbouring cells; at 1/16 one in 16, 4 cells apart; any share to the nearest 1/4096, and never less than one cell in 4096 above 0, so a rare structure never drops to none (the owner asked whether rarity had a floor, 2026-12-06: the first pattern, 8 by 8, rounded to 1/64 and dropped below 1/128 to none). The pattern is nested (a spot kept at 0.25 stays kept at 0.5), and each structure still sits where the game puts it inside its cell, so no grid shows. A placement without a grid (Structure Gel's) keeps a fixed random draw. A spot a structure gives up goes to the rest of its set, as when its biome isn't there. New land only |
| `features` | how many times a feature of a biome's decorations is placed in a chunk: ores, plants, mods' decorations, and **the buildings some mods place as features** | its own placement (count, rarity, height, biome: how the game picks where it goes) runs as many times as the factor's whole part above it, through the game's own method, and each place a run picks is kept with the rest of the chance: 0.5 keeps half the places (an ore keeps its spread, with half the veins), 2 runs it twice (a building gets two tries a chunk). Nested features follow their parent. New land only |

**How factors combine** (D-044, the owner's rule): a factor is against the game's own value, and **stages override each other: the stage opened last wins**. A thing gets the factor of the last section in force that names it, the start's first and then each open stage's in the order the stages opened (`divine_stage` keeps it, saved with the world); what no section in force names keeps the game's own value. A later stage's rule overrides an earlier one however each names the thing (a later `minecraft: 1` brings back sheep an earlier `minecraft:sheep: 0` took out); a rule limited to biomes or dimensions overrides only there, and elsewhere an earlier rule still applies. Within one section the rule naming a thing most precisely applies (an id, then a pattern, then a `#tag`, then a whole mod; then one limited to biomes or dimensions; then the one written later). A thing a stage still keeps out (`opens`) stays out whatever its factor. The generator's map shows the value in force once each stage is open, and notes two stages that can open in either order and set the same thing.

**Why the spots of structures don't move** (proposed, D-045). Structurify and Sparse Structures make structures rarer by spreading their set's spots (spacing). Changing spacing at a stage would move every spot in new land, and explorer maps and `/locate` look where the grid says, so they would stop finding what old land holds; spacing also exists only for some kinds of placement (Structurify patches each mod's own kind). A share of the spots works for every kind of placement, mods' own included, per dimension, and searches stay right: a search only reports a spot once a structure has really started there (land already made answers from what it saved; land not yet made decides the spot first, with the same pattern, and keeps that decision), and a spot given up in land not yet made is answered "not here" at once (`StructureCheckMixin`). The land at a spot given up is ordinary land, as at vanilla's own unused spots (pillager outposts use 1 spot in 5, buried treasure 1 in 100). The spots kept are chosen by an even pattern, not at random (the owner, 2026-12-06: "even spread matters to me, because random still leaves some cases where it gets the impression that is common"), so what remains is as evenly spread as with a wider spacing. The price: a structure is never more common than the pack places it. To make it commoner later, start it rarer (the top of the design); to make a set denser for the whole pack, fixed tuning (Sparse Structures, `docs/mods/sparsestructures.md`; Structurify won't be used, D-048).

**Structures mods place as features.** Read for this step: in the old instance, Stalwart Dungeons places its three dungeons from features whose chance is written in their code (one in 167 chunks), and Unearthed Journey places its ruined portals from one generic feature with a rarity in its data; neither has a structure or a set, so Structurify can't reach them (what the owner saw with MCreator mods). Born in Chaos, also made with MCreator, has 32 real structures. Such buildings are written under `features:` (`/divineworldgen decorations <biome>` lists a biome's features); a factor of 2 gives them two tries a chunk, each with their own chance.

**Kinds of a mod's own generator** (D-049, built 2026-12-08). Some mods decorate chunks from a generator of their own, after a chunk is made, outside the biomes' feature lists, and ask the game nothing (Chaos Persists, made the old OreSpawn way: it queues every finished chunk and decorates it later from its own server-tick handler). No general door reaches such a generator, so a folder for that mod (`compat/<mod>`, D-050) splits it into **kinds** a design names under `features:`, by name (`chaospersists:generator/crops`), by the mod (`chaospersists: 0.01` covers every kind at once; a rule for one kind wins over it within a section) or by a pattern, from the start or under a stage, limited to biomes or dimensions, like any feature. The general code answers one question for any folder (`Rates.runs`, "how many runs"): for a kind, in a dimension and a chunk, how many times its part runs: the factor's whole part, and one more in a share of the chunks (the rest) chosen by the same even pattern as structures, here over chunks (an ordered dither of 64 by 64, shifted for each kind and world): at 0.5 every other chunk like a checkerboard, at 0.01 about one chunk in a hundred, evenly, and never fewer than one in 4096 above 0; 2 runs it twice in every chunk. Worked out with the other rates when the rules or stages change (E-03); per part and chunk a lookup. A rule limited to biomes is decided by the chunk's biome at its middle on the land's surface. The folder holds no stage logic: it says where the mod's parts are and asks.

Chaos Persists' kinds (its folder `compat/chaospersists`, checked against 0.9.2):

| Name in the design file | What it covers | Where, and how the hook reaches it |
|---|---|---|
| `chaospersists:generator/ores` | its five ores (uranium, titanium, amethyst, salt, ruby, with their deepslate versions), its ant and termite ores ("troll" ores) and the extra vanilla ores it adds, as its own setting groups them; in the Nether its lava foam and ruby | the overworld's are sections of one method (`generateOres`), each behind one of its own setting checks (`ChaosPackConfig.allowOverworldDriedOre`): answered "no" for a pass this kind has no run in, and the method called again for each extra run; the Nether's are veins inside `generateNether`, through its ore placer (`ChunkOreGenerator.generateBlockOre`): left out, or the method called again with only its ores |
| `chaospersists:generator/egg_ores` | the ores that hold its creatures' eggs | the overworld's `generateOres`, behind `allowOverworldDriedEggs`, the same way |
| `chaospersists:generator/crops` | strawberries, corn, tomatoes, vegetables (radishes, lettuce, and the vanilla carrots, potatoes and melon stems it plants) | `addStrawberries`, `addCorn`, `addTomatoes`, `addVeggies` |
| `chaospersists:generator/plants` | the plants that release butterflies, moths, fireflies and mosquitos | `addButterfliesAndMoths`, `addMosquitos`, the Nether's `addNetherMosquitos` |
| `chaospersists:generator/hills` | the ant and termite hills (the End's are an empty method in 0.9.2: nothing to place) | `addAnts`, the Nether's `addNetherAnts` |
| `chaospersists:generator/rocks` | its rocks: creatures it places in rivers, windswept hills and deserts | `addRocks` |

A part that is a method of its own is skipped at its start, or run again at once at its end with the same random source (a new roll). What its plants and hills release afterwards follows them (fewer plants and hills, fewer of those creatures; more, more); its own dimensions' decoration is left out of this version (the knobs apply in every other dimension: the overworld, its copies, the Nether, the End); its buildings follow the structure rules with nothing of their own (D-047). Chaos Persists draws a chunk's surface parts from one random stream, so a part skipped or run again moves where the parts after it in that chunk land, as another seed would. Its structures can have the chunks they cover decorated first, from inside another chunk's decoration: each chunk's decisions are kept in a stack, and the chunk's dimension is read as it really is (in a copy, Chaos Persists' code is told "the overworld"). Its own settings stay its own: a setting that switches a kind off keeps it off whatever the rate. Its surface parts are rare in vanilla land by its own make: each looks down from y 100 and stops at the first block, which in grassland is mostly a grass plant rather than the grass block it needs.

**How it works** (`Rates`, `FeatureRuns`, `RatesDump`): the rules are read with the rest of the settings. When they are read, when the stages change and after a datapack reload, every loaded dimension's table of the structures and features whose rate isn't 1 is worked out again (a dimension loading later works its own out on first use), and the spawn lists are dropped to be worked out again as each is next used. While land generates and mobs spawn, only those tables and lists are read (E-03).

**Other code asking for spots** (D-047, the owner's choice of a general version over a fix aimed at one mod). The game decides structure spots by asking each set "is this chunk a spot?" (`StructurePlacement.isStructureChunk`). Its own structure step applies our rules itself, one structure at a time (above). Other code can ask that same question: a mod that builds its structures from its own code at the game's spots (Chaos Persists builds every one of its structures that way, and registers only an empty marker per structure, so `/locate` finds it), a search (ModernFix's faster `/locate`), a mod keeping its building away from another structure. To any of them the answer comes with our rules: "no" where every structure of the set is locked by a stage or has given the spot up, by the same draw as the game's step and `/locate`. So the buildings stand where `/locate` points, and nowhere else. No mod is named. The game's own step is marked while it runs, and the question steps aside for it; our check runs only where the set's grid already says "a spot".

| Hook | Does |
|---|---|
| `SpawnFilter` (the spawn lists, as in section 5) | each mob's weight times its factor, after locked mobs leave the list |
| `ChunkGeneratorMixin` (`tryGenerateStructure`) | a structure takes its share of its spots: the even pattern over its set's grid (or the random draw where there is no grid) |
| `StructureCheckMixin` (`checkStart`) | searches: a spot given up, in land not yet decided, is "not here" without generating it |
| `StructurePlacementMixin` (`isStructureChunk`), `StructureSpots`; `ChunkGeneratorMixin` (`createStructures`, the game's own step marked) | other code asking the game for a set's spots: "no" where every structure of the set is locked or gave the spot up (D-047); its counts and cost (`StructurePlacementInvoker`: the grid alone, for the measurement) |
| `PlacedFeatureMixin` (`placeWithBiomeCheck`, the places a run picked), `PlacedFeatureInvoker` | features: the runs, and the places kept |
| `Rates.runs` (general), and the folder of the mod whose generator it is (`compat/chaospersists`: `ChaosWorldMixin` on each part, `ChaosPackConfigMixin` and `ChunkOreGeneratorMixin` for the parts inside one method; `Generator`) | kinds of a mod's own generator: how many runs in a chunk, and each part skipped, run, or run again; every hook counts what it did, by dimension (`HookCounts`, E-08) |

**Commands:** `/divineworldgen rates` (the rules, the open stages, the last change and its cost; here, the structures, features and kinds whose rate isn't 1, and in how many chunks each kind ran since the world loaded; and how many of the structure spots other code asked the game about were kept); `/divineworldgen rates dump NAME` (everything the test reads, `divine_worldgen/rates-NAME.json`); `/divineworldgen spawns <category>` shows each mob's factor beside its weight; `/divineworldgen survey NAME X Z R starts` (only as far as structure starts: a large square cheaply); `/divineworldgen survey NAME X Z R settle S` (the land counted S seconds after it is made, once a mod's own generator has decorated it); `/divineworldgen cost` also lists what every hook into another mod's code did.

**Tested** with `tools\rates-test.ps1` (`docs/guides/test-tools.md`; design `docs/progression/test-design-rates.yaml`; reports `analysis/worldgen/rates-test.md`, `rates-old-instance.md`), 2026-12-07, with stages overriding each other (D-044). Every rule checked against what the checker works out from the design by itself, in nine phases, each in fresh land: no rates; every stage open with no rates; the rates with no stage (the start's alone); each of three stages, opened in order; every stage locked again; all three opened again in the reverse order; after `/reload`. **On vanilla with our mods only: all 611 checks passing** (again on 2026-12-08 with the general answer to other code asking for spots, D-047: the game's own structures exactly as before).
- **The order:** in every phase the game's order of the open stages is the order the test opened them in. Across a restart (checked once on a test server): three stages opened, the server stopped and started, the same order; a stage locked and opened again moves to the end.
- **Spawn lists, exactly** (245 lists with mobs, 761 entries, 3 dimensions, every phase), each stage overriding: creepers at the start's 0.25, then 0.5 under the first stage's "every vanilla mob 0.5" (multiplying would give 0.125), then 1 under the second's "every vanilla mob 1"; skeletons at 1 by their own rule in the first stage (the most precise rule of a stage); sheep out of all 24 lists, then back in the second stage (a multiplied 0 could never come back); cows at 4, then 0.5; zombies at 3 in forests and 0.5 elsewhere, then 2 everywhere, then 0 in forests and 2 elsewhere; witches out of 54 lists until their stage opens, then at 0.5; ghasts at 3 in the Nether only. Locked again, the start's values. Opened again in the reverse order, the first stage, now opened last, wins: cows at 4, sheep out, witches at its 4.
- **Ores**, against what each phase's land would hold with no rates (the yardstick's density per block of rock, part by part; a rate other than 0 is judged only where the two lands share their biomes, compared biome by biome and height by height; by height alone the ratio is reported, T-16): coal 1.01 at 1 once the third stage overrides the start's 0.5 (0.48 to 0.50 at 0.5, by height); diamonds 1.97 at 2 (2.01 by height), and 0.49 to 0.52 at 0.5, also when the first stage wins again; lapis 0 blocks where 6,600 to 7,100 were due; the Nether's gold 0 where 4,400 to 5,900 were due, while the overworld's stayed at 0.90 to 0.96 (by height); quartz gone from the nether wastes (31 to 141 blocks where 11,000 to 17,000 were due: veins reaching in across a biome's edge) and 0.97 to 1.13 elsewhere. The feature counters: 48.4% to 50.7% of the places picked kept at 0.5, two runs a chunk at 2.
- **Structures**, in 66,049 chunks a phase (as far as structure starts), each compared with as much land of the biomes it can start in (the first run compared whole lands and failed once: one phase's land had warm oceans and few cold ones, 8 cold ocean ruins against 37): mineshafts took 124 of 543 spots at the start's 0.25 (22.8%), and 265 of 505 at 0.5 (52.5%); at 1, when the first stage overrides the start, 255, 267 and 237 where as much land with no rates had 253, 264 and 263. Ruined portals took 15 of 59 spots at 0.25 and 21 of 46 at 0.5; shipwrecks none at 0 (14 to 52 in as much ocean with no rates); cold ocean ruins, with no rate, 32 to 63 against 36 to 68; the plains village, asked for 8, kept at 1 and logged.
- **Even spread** (ruined portals, 40-chunk cells): with no rates, 41 portals with 68 pairs in cells side by side; at 0.5 (19 and 20 portals) none side by side; at 0.25 (9 to 11) none in neighbouring cells, corners included.
- **The checks can fail:** the same run checked against a design claiming what multiplying would have given (`test-design-rates-wrong.yaml`) fails 204 of 737 checks, in every kind: spawn lists, the rates the mod reports, structure shares, the spread, ore amounts.

**On the old instance's mods and settings (152 server jars, 15 dimensions): all 3,561 checks passing** (2026-12-08, with the general answer to other code asking for spots, D-047), in all nine phases, `/reload` included (the run of 2026-12-07 was stopped as `reloaded` began, the PC low on memory; its 2,890 checks before that passed too). Spawn lists exactly, 3,465 lists and 31,830 entries in every phase, the stages overriding as on vanilla (creepers at 0.25, then 0.5, then 1; sheep out, then back; cows at 4, then 0.5; witches at 0.5 from their stage; opened again in the reverse order, the first stage's values again: cows at 4, sheep out, witches at 4) and Alex's Mobs at twice their weight; lapis 0 blocks where 4,100 to 5,100 were due and the Nether's gold 0 where 1,100 to 7,200 were due (2 blocks once, where 3,000 were due: a vein reaching in across a biome's edge); where the lands shared their biomes, coal 1.06 at 1 once the third stage overrides the start's 0.5, diamonds 1.77 at 2 and the overworld's gold 0.88 at 1. Stalwart Dungeons, an MCreator mod placing its dungeons as features: at 3, run three times in each Nether chunk (83 chunks, 61 when the first stage wins again, and both dungeons after `/reload`); at 0, none of 139 places kept. The first run there (2026-12-06) found a bug, fixed then: BetterNether keeps vanilla's Nether mobs in its biomes' lists at a weight of 0 (never picked), and a factor turned that 0 into 1; a weight of 0 now stays 0. Structures there are four times rarer than vanilla's (Structurify doubles every set's spacing and switches vanilla's mineshafts off): too few in 6,561 chunks a phase to judge a share (the shipwrecks' 0 held), so their rates were checked as the mod reports them, in all 15 dimensions.

**Chaos Persists alone with our mods** (2026-12-07, design `docs/progression/test-design-chaos.yaml`: from the start its structures at 0.1 and its mobs at 4, one stage putting both back; the owner's playtest). Its 54 structures at 0.1; every one of its mobs at 4 in every list (in a taiga its four animals at 20 instead of 5, its bee at 24 instead of 6), at their own weights again once the stage opens. Its structures are built by its own generator at the spots of their markers: the markers took 16 of 256 spots; the generator was refused at the 3 spots it asked about that the draw gave up, and allowed at each of 3 spots that a search (as `/locate`) found kept, a nest, a haunted house and a frog pond, so the buildings stand where `/locate` points and nowhere else; with the stage open, 1 of 1 kept. It asks only at 1 or 2 spots in 1,089 chunks: its overworld structures need exact vanilla biomes (the plain `ocean`, plains, desert, snowy plains). Every start logged 0 errors. Stopping, Chaos Persists can freeze the server (its own bug, fixed in `divine_patches`: `docs/systems/patches.md`). Checked again with the general answer to other code (D-047), nothing aimed at Chaos Persists: its generator refused at all 3 spots it asked about in fresh land (a haunted house, 2 nests), kept at the 3 spots a search found kept, 1 of 1 kept with the stage open; 0 errors. **The design of 2026-12-08** (the owner: its structures, mobs and features extremely rare, then a stage making its mobs very common): everything of it at 0.01 from the start, its mobs at 10 with the stage `chaos_swarm`. Checked on a test server (vanilla, Chaos Persists, our mods): all 1,343 spawn entries as designed in both phases (583 of Chaos Persists in 103 lists of 9 dimensions; the other 154 lists untouched); in the plains its share of the monsters picked 2.83% with no rates, 0.03% at the start and 22.6% with the stage, of the animals 50%, 0.99% and 90.9%; its 54 structures at 0.01 in every dimension, the stage leaving them so; their markers took 15 of 1,379 spots (1.09%) and 18 of 1,408 (1.28%) in 16,641 chunks of structure starts, 2 buildings each time where 81 and 85 would have stood; 0 errors, stopped and saved. What its own generator places follows neither (limits, below).

**The kinds of Chaos Persists' generator** (2026-12-08, `tools\rates-test.ps1 -Design docs\progression\test-design-chaos-knobs.yaml -ExtraMods <Chaos Persists 0.9.2> -Settle 30 -LandRadius 16 -NetherRadius 8`, report `analysis/worldgen/rates-chaos-knobs.md`; every way a kind's rate can be written: the mod-wide rule, a more precise rule winning in a section, 0, a share, 1, 2, a dimension, biomes, a stage bringing a kind back, a later mod-wide rule overriding every earlier one). **On vanilla with Chaos Persists: all 3,705 checks passing**, in eight phases of 1,089 chunks of land and 289 of the Nether each, counted 30 s after the land was made (the generator decorated every chunk of every land first: 1,089 to 1,094 a land). Every kind's rate as the mod reports it in all ten dimensions; the general answer's counters exact (egg ores at 0.25: 273 of 1,092 chunks, 25.0%; ores at 0.5: 546 of 1,092; crops at 2: every chunk twice; plants at 0: none; rocks at 0.5: 32 of 56 chunks); all 13 hooks applied and counted as their kind's factor says (`addStrawberries` at 2: called 1,092, run again 1,092; `addButterfliesAndMoths` at 0: every call skipped; `generateOres` for egg ores at 0.25: 819 of 1,092 skipped; the Nether's hills at 0 by a dimension rule: all 289 skipped while the overworld's ran). **On the same land** (a fresh world on the same seed with no rates, the start's phase's land surveyed again, the same 12 biomes chunk for chunk): ores 0.50 times at 0.5 (32,243 blocks against 64,110), egg ores 0.25 at 0.25 (1,191 against 4,835), crops 1.63 at 2 (319 against 196; a second run finds some of its spots taken), plants none at 0 (19 with no rates), hills 1.05 at 1, the Nether's ores 0.45 at 0.5. Across different lands, by height for its ores (its code places them by rock and height alone): 0.50 at 0.5, 1.98 at 2, 0.23 at 0.25, and the Nether's 0.45 and 1.81; what it grows on the surface is judged there only at 0 (its plants and crops follow the biome under each chunk's corner and the first block from y 100 down, which a survey doesn't see; one land with as much forest as another held 4 plants where it held 45). Its buildings, at half their spots, asked the game's spot question at 33 spots in five of the lands and were refused at 20 (D-047; a few spots a land, too few to judge a share). Cost: a stage opening 0 to 4 ms with 46 kinds not at 1 over 9 dimensions; the rates' own time 0.5 to 3.0 ms in all for 1,089 chunks of land, which took 64 to 67 ms a chunk to make. The same run checked against a design claiming otherwise (`test-design-chaos-knobs-wrong.yaml`: crops once, plants at half, the Nether's hills, egg ores at half, the stage's ores once, no rule for forests) fails 157 of 3,721 checks, in every kind: reported rates, counters, hooks, the land and the same land. **On the old instance's mods with Chaos Persists added** (T-02, `-Instance`, 169 chunks of land and 81 of the Nether a phase, counted 60 s after; report `analysis/worldgen/rates-chaos-knobs-old.md`): the run was stopped by Claude Code during its third phase's structure-starts square, the PC critically low on memory (a 6 GB server with 150 mods and Chaos Persists; the squares ran 17 to 28 s behind); the phases it surveyed (no rates, the start's rates, the first stage's land and Nether) were checked: **all 2,971 checks passing**: every kind's rate as reported in all 21 dimensions; the counters exact (egg ores at 0.25: 42 of 169 chunks; ores at 0.5: 84 of 169; crops twice everywhere; plants none; the Nether's hills none, its ores 40 of 81, then twice in all 81); all 13 hooks applied as their kind says; every chunk decorated before it was counted; its ores in the land by height 0.45 at 0.5 and 1.83 at 2. Its egg ores were too few there to judge (its setting puts them in stone between y 50 and 128, and those lands were mostly ocean, deeper with Tectonic). Cost there: a stage opening 2 to 3 ms with 106 kinds not at 1 over 21 dimensions; the rates' own time 0.5 to 2.3 ms for 169 chunks of land, which took 1.16 to 1.17 s a chunk to make with Chaos Persists decorating. The later phases (the second stage, locked, reopened in reverse, reloaded) weren't run there; the same mechanism passed them on vanilla. The two hooks moved in from D-028 pass their old tests again: a copy allowing Chaos Persists the same world as its own overworld (`tools\worldgen-1to1.ps1 -Mods chaospersists`: the same biomes in every column, 0.076% of blocks different where the world differs from itself by 0.038%); left out of the overworld, none of its blocks in 169 chunks (its generator kept out 682 times); locked by a stage, none in the Nether (121 of 121 kept out), and after the stage opens its blocks there (542; 121 of 121 ran).

**Cost** (2026-12-07; the old instance's full run on 2026-12-08). A stage opening: 0 to 9 ms on vanilla; on the old instance 13 to 27 ms with 330 to 360 structure and 170 to 215 feature rates over 15 dimensions, 0 to 1 ms with no stage open (169 ms before only what some rule names was looked at, worked out once per set of rules); a `/reload` works them out again once (a rule on a tag may name other things now): 2 ms on vanilla, 221 ms on the old instance. Spawn lists are worked out again as each is next used: every list of every dimension (the dump forces them all) took 0.4 to 3.9 ms on vanilla (549 lists) and 15 to 176 ms on the old instance (10,320 lists); in play, only the lists of biomes where mobs spawn, spread over time; a spawn itself costs nothing more. New land: 65 to 73 ms a chunk on vanilla with rates against 69 with none, 306 to 604 ms on the old instance against 362 to 370 (each phase is other land; no difference shows). The rates' own time: on vanilla 0.2 to 0.9 ms in all for 289 chunks of land and 0.1 to 1.3 ms for 66,049 chunks of structure starts; on the old instance 0.1 to 0.7 ms for 169 chunks of land and at most 0.2 ms for 6,561 chunks of structure starts. (Measured before 2026-12-07, it included a check only the test makes, asking the game where each structure given up would have been: up to 0.84 ms a chunk on the old instance.) **The game's spot question** (D-047, measured warmed up in every rates test phase): on vanilla 16 asks a chunk, one answer 70 to 72 ns against 53 to 56 ns for the set's grid alone, so our part is at most 0.28 microseconds a chunk, where placing structure starts takes 0.6 to 0.7 ms a chunk; no other code asked. With Chaos Persists (38 sets), 109 asks a chunk, 82 ns against 61: at most 2.3 microseconds a chunk. On the old instance (2026-12-08), 150 asks a chunk, one answer 912 to 945 ns against 876 to 949 for the grid alone: our part is lost in the measurement's noise (in two phases the grid alone measured the slower; at most 6.9 microseconds a chunk), where placing structure starts takes 14 to 28 ms a chunk there; no other code asked. The grid alone is 16 times as slow there as on vanilla, and not through us: Structurify, the only mod there hooking the answer, looks the set up in its settings by name each time the game reads its spacing, separation, salt or frequency, 0.12 to 0.13 ms a chunk in all (read from its code, not measured without it: `docs/archive/mods/structurify.md`, "Cost"). Structurify won't be used (D-048), and tests on an instance leave it out (T-20).

**Limits:**
- A structure is never more common than the pack places it (D-045): a product above 1 stays at 1, and the game logs it.
- In a set whose structures share biomes (Dungeons Arise's 31 in one set), a spot one of them gives up goes to the others: the set keeps its count and the others gain. Exact for a structure alone in its set (199 of the old instance's 246 sets) or in a set split by biome (villages).
- The even pattern needs a grid: Structure Gel's own placement (20 sets in the old instance: Blue Skies, Dungeons Plus, Rediscovered...) has none we read, so there a structure's spots are kept by a fixed random draw. A set whose grid is one chunk wide with a frequency (vanilla's mineshafts, buried treasure) picks its spots at random already, so the pattern can't make them more even.
- Spawn entries a mod adds at the last moment (Forge's potential-spawns event) get no factor; in the old instance only a library and two performance mods listen to that event, and none adds entries.
- Features a mod places outside the biomes' lists follow feature amounts only where a folder for that mod splits its generator into kinds (Chaos Persists, above): Quark's generators through Zeta don't (only a lock reaches them, D-029). Such generators ask the game nothing, so there is no general place to step in; only that mod's own code. The creatures that Chaos Persists' plants and hills release by themselves (butterflies, moths, fireflies, mosquitos, ants) don't follow spawn factors: they follow the plants and hills, as many as their kinds' rates leave. Its own dimensions' decoration isn't split into kinds yet (a design about them can ask for it). Structures other code builds at the game's spots do follow structure rules (D-047, above), Chaos Persists' among them; not code that picks its own spots without asking the game, nor a placement kind that replaces the game's spot question with its own. In a set of several structures, other code is told "no" only where every one of them gave the spot up.
- A rule with biomes is decided at each place a feature's placement picks; a vein placed near a biome's edge can reach into the next biome.
- A structure's spot decided before a stage keeps its decision even where its land is decorated after the stage (the edge of explored land, about 8 chunks, as in section 7).
- Rates apply in the default spawn mode (lists filtered before the pick), not in the old "check" mode kept for comparisons.
- How many mobs there are at once (the mob caps per category) is not a value by stage: not asked; a different knob from weights.
- Existing worlds: land already generated keeps what it has; spawn weights follow at once.

## 16. Where the code is
| File (`mods-src/divine_worldgen/src/main/java/divine/worldgen/`) | What |
|---|---|
| `DivineWorldgen` | set-up and commands |
| `Rules`, `Dimensions` | the settings, per-dimension lists, and asking `divine_stage` what belongs to a stage |
| `SpawnFilter`, `BiomeRebuild` | spawn lists and biome decorations rebuilt without the mods kept out |
| `Copies`, `DataStacks`, `Shadows`, `Layouts`, `CopyTags`, `VanillaStructures` | overworld copies; the short list of folders that add to the copies' datapack (`Copies.addDataHelper`) |
| `VanillaLayout` | vanilla's biome layout as Minecraft's code builds it, without the biomes mods add to it in code: for Minecraft's own definitions, and while a biome library lays a copy out (a folder can name its library's placeholder biome as always kept) |
| `ModScope` | mods that generate in code; whose code is running |
| `TectonicCompat` | the Tectonic exception |
| `Portals`, `Eras`, `EraNetwork`, `EraClient` | portals (their settings and the igniter's click; the library they are built on sets itself with `Portals.setLibrary`) and chunk eras |
| `Rates`, `FeatureRuns`, `RatesDump` | rates by stage (section 15): the rules, the tables, the feature runs, the kinds of mods' own generators ("how many runs"), the dump the test reads |
| `HookCounts` | what every hook into another mod's code did, by dimension (E-08) |
| `Survey` | what the test tools read |
| `mixin/` | the hooks on the game's code |
| `compat/<mod>/` | everything for one other mod (D-050; the index: `docs/systems/README.md`, section 6), with its hooks in `mixin/` and their settings in `resources/divine/worldgen/compat/<mod>/mixins.json`: `chaospersists` (its generator kept out by locks, run in a copy, its kinds by rates: `ChaosPersistsCompat`, `Generator`), `zeta` (its generators by the rules of the mod whose jar holds them: `ZetaCompat`), `terrablender` (a copy's region layout and its tag in the copies' datapack: `TerraBlenderCompat`), `blueprint` (a copy's slice files and slice layout: `BlueprintCompat`), `customportalapi` (the library the copies' portals are built on: `CustomPortalApiCompat`). Each hook logs the first time it applies in a dimension (`divine_worldgen: hook NAME applies in DIM`) |
