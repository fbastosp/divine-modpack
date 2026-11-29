# Proposal: `divine_worldgen`, progressive generation and overworld copies

> Status: **prototype approved and built** (2026-11-29); the full mod is still D-022, proposed. Researched 2026-11-29.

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

Verified in code: History Stages (decompiled, `StructureGenerationMixin`, `StructureGenerationGate`, `SpawnControlGate`), AStages (public repo, no generation mixins), Dimension Separator (intake: `docs/mods/dimension-separator.md`, boot test passed).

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
`mods-src/divine_worldgen` with two mixins (structure starts, feature placement during generation only) and the Forge spawn-placement event. Rules come from `config/divine_worldgen.json`; `/divineworldgen stage` stands in for the core.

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
- **Not yet shown:** a locked mod's *structure* appearing after its unlock. B's land happened to hold no structures from those mods; the gate refused nothing in B. A targeted test (`/locate` after the unlock) will cover it.

## Steps, after approval
1. ~~**Prototype:** the rule engine and the hooks, with a test command standing in for stages.~~ Done 2026-11-29 (above). One gap left: show a structure appearing after the unlock with `/locate`.
2. **Copies:** config → frozen vanilla dimension, per-dimension seed, whitelist. Test with an "Ice and Fire + vanilla" copy.
3. **Chunk eras** and the player hint.
4. **Wire in the core's stages** after D-015.
5. **Portals:** brainstorm with the owner.
