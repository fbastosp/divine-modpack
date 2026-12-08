> **ARCHIVED 2026-12-08. Not current.** The owner: "we wont be using it" (D-048), once its cost was measured ("Cost", below). Kept for why rates by stage don't move structure spots (`docs/systems/worldgen.md`, section 15). Tests on an instance leave it out (T-20).

# Structurify

> **Reference study, 2026-12-06,** for step 6 (rates by stage in `divine_worldgen`, D-043): not an intake (no boot test, no verdict). Whether it joins the pack, for fixed pack-wide tuning, is the owner's decision.
> **Read:** the public repo (`Faboslav/structurify`, master at 2.0.43, cloned in `.cache\src\repos\structurify`) and the old instance's own build, `structurify-forge-1.0.21+mc1.20.1` (decompiled in `.cache\src\decompiled\`). Reference only: nothing copied.
> **In the old instance:** yes, 1.0.21, with every structure set's spacing and separation doubled (`global_spacing_and_separation_modifier: 2.0`) and two sets switched off (`minecraft:buried_treasures` and `minecraft:mineshafts`, frequency 0).

## What it does
A config screen (YACL) over every structure and structure set the game has: switch a structure or a set off, change a set's spacing, separation, salt and frequency, a structure's biomes, its distance from the world's centre, jigsaw size; one modifier for every set's spacing at once. Pack-wide and fixed: one value per set for every dimension, for the world's whole life.

## Where it hooks
| What | Where (1.20.1) |
|---|---|
| A set's spacing and separation | `RandomSpreadStructurePlacement.spacing()` and `separation()` (their return value), and the two fields where `getPotentialStructureChunk` reads them: the grid of spots moves |
| A set's frequency and salt | `StructurePlacement.frequency()`, `salt()`, and the frequency read in `isStructureChunk` |
| A structure switched off, the distance from the centre | `ChunkGenerator.tryGenerateStructure`, wrapped: returns false before the game tries it |
| Searches (`/locate`, maps) | `ChunkGenerator.findNearestMapStructure`: no search when every structure asked for is off |
| Which set each placement belongs to | set ids written onto the placement objects when the registries load |
| Other mods' own kinds of placement | one patch per mod: Repurposed Structures, YUNG's API, Lithostitched, Cataclysm (2.0.x), Structure Gel's API (1.0.21) |

## What it can't reach, and why
- **Buildings a mod places as features.** Structurify knows structures and structure sets; a building placed from a feature (a decoration step, like an ore) has neither, so it has no spacing to change. That is what the owner saw with MCreator mods, and it is the cause: in the old instance **Stalwart Dungeons** places its three dungeons from features (`KeepingCastleFeature`: a one-in-167 chance per chunk written in its code, an empty placement list in its data), and **Unearthed Journey** places most of its buildings (its ruined portals) from one generic structure feature with a `rarity_filter` in its data (two real structures only). Not every MCreator mod does this: **Born in Chaos** has 32 real jigsaw structures in their own sets, which Structurify reaches. It depends on the MCreator version the mod was made with.
- **Placements of a kind it has no patch for:** only `minecraft:random_spread` (and the mods above) has a spacing it knows. In the old instance's 246 sets: 197 random spread, 20 Structure Gel grids, 16 Twilight Forest landmarks, 6 Cataclysm spreads, 2 YUNG's spreads, YUNG's own stronghold, desert and jungle temple placements, vanilla's rings.
- **By dimension, by stage:** one value per set for every dimension, fixed while the world lives.
- **One structure of a shared set:** spacing belongs to the set (in the old instance 47 of 246 sets hold several structures: Dungeons Arise's 31 in one, Towns and Towers' 27 villages in one); per structure it can only switch one off or set its weight.

## Would it clash with ours
No, at the hooks: it changes where a set's spots are (or switches a structure off before the game tries it); ours (`Rates`, at the same `tryGenerateStructure`, which Structurify wraps around) decides afterwards whether a structure takes a spot, and never moves a spot. Our factors are relative to the spots the pack has, Structurify's tuning included, so the two multiply: Structurify's 2x spacing makes a set four times rarer, and our 0.5 halves what is left. Our searches stay right with its spacing, since the grid is whatever the game reads. It was in the old instance during every worldgen test, and in this step's run there (`analysis/worldgen/rates-old-instance.md`).

## Cost
Measured on the old instance (2026-12-08, the rates test's spot question, D-047; `analysis/worldgen/rates-old-instance.md`, "Cost"): the game's answer to "is this chunk a spot for this set?" takes 876 to 949 ns there for the set's grid alone, against 53 to 56 ns on vanilla, about 16 times as long. At 150 asks a chunk, that is 0.12 to 0.13 ms a chunk while structure starts are placed (14 to 28 ms a chunk there). Why, read from its code (not measured without it): each time the game reads a set's spacing, separation, salt or frequency, several times per answer, Structurify looks the set up in its settings by name, writing the name out as text (`ResourceLocation.toString()`) and looking it up twice (`containsKey`, then `get`). It is the only mod there hooking the answer: every jar's mixins were read for it, and ModernFix's one mention is in the search's structure check. Small next to a chunk's generation; if Structurify ships, remembering the looked-up settings on each placement would be a `divine_patches` candidate for the performance phase (the owner's call, E-14).

## What ours takes from it, and where it differs
- **Taken:** the hook point for a structure (`tryGenerateStructure`, where both of us decide before the game builds anything); keeping searches honest (it stops a search for switched-off structures; ours answers a search "not here" for a spot the structure gives up in land not yet made, `StructureCheckMixin`).
- **Different, on purpose:**
  - **Rarity without moving the spots.** Changing spacing at a stage would move the grid for new land only, so maps and `/locate` would stop finding what old land holds (they look where the grid says). Ours keeps every set's spots and decides which of them a structure takes, by a fixed even pattern over the set's grid (at 0.5 every other cell like a checkerboard, at 0.25 one cell in four), so what remains is as evenly spread as with a wider spacing (the owner's ask, 2026-12-06); a placement without a grid gets a fixed random draw. It then works for every kind of placement, mods' own included, with no patch per mod (E-05).
  - **Never more common than the pack places it** (a factor above 1 is kept at 1): more spots would need a finer grid, which is Structurify's (or Sparse Structures') kind of fixed tuning. To make a structure more common later, the design starts it rarer.
  - **A spot a structure gives up goes to the rest of its set**, as the game does when its biome isn't there (D-033's "the rest share the pick"): exact for a structure alone in its set or in a set split by biome (villages); in a set whose structures share biomes (Dungeons Arise's), the others take more of the spots.
  - **Buildings placed as features** are reached through our feature amounts (`features:` in the design), the way the game places them: their own placement run more or fewer times.
- **Not redone:** its many per-mod patches, jigsaw size, biome lists, distance from the centre: fixed tuning, not values by stage.
