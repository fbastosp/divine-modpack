# Featurify

> **Reference study, 2026-12-06,** for step 6 (rates by stage in `divine_worldgen`, D-043): not an intake (no boot test, no verdict). Whether it joins the pack, for fixed pack-wide tuning, is the owner's decision.
> **Read:** the public repo (`Faboslav/featurify`, master at 2.0.17, which also builds for 1.20.1), cloned in `.cache\src\repos\featurify`. Reference only: nothing copied. Not in the old instance.

## What it does
A config screen (YACL) over every placed feature and biome: switch all features off, switch one off, add or remove the biomes a feature goes in, switch a biome off or replace it by another. "Early development"; on and off only, no amounts. Pack-wide and fixed.

## Where it hooks
| What | Where (1.20.1) |
|---|---|
| A feature switched off | `PlacedFeature.placeWithContext`, wrapped: returns false before the feature's placement runs, so nested features can be switched off too; feature ids written onto the objects when the registries load |
| A feature's biomes | a Forge biome modifier of its own, applied with every other mod's at server start |
| Biomes switched off or replaced | the biome layout (`MultiNoiseBiomeSource`, the noise settings), with patches for TerraBlender, Lithostitched, Biolith and Blueprint |

## What it can't reach, and why
- **Amounts:** a feature is on or off; an ore can't have half its veins.
- **By dimension, by stage:** one setting for the whole pack.
- **Features placed outside the biomes' lists** (Quark's generators through Zeta, Chaos Persists' own generator): they aren't placed features.
- **Buildings placed as features** it can switch off (they are placed features), but not make rarer: their chance is in their own code (Stalwart Dungeons) or data.

## Would it clash with ours
No. A feature it switches off stays off: our feature amounts run the feature's placement through the game's own `placeWithContext`, which Featurify wraps, so its check runs in each of our runs; our own change sits inside that method (the places a run picked, kept with their chance). Its biome lists come through Forge's biome modifiers, which our rebuild of biomes without a locked mod replays like any mod's (D-030). Its biome switching changes the layout of every dimension, our overworld copies too (not tried).

## What ours takes from it, and where it differs
- **Taken:** the hook (a placed feature's own placement); naming a feature by its placed id.
- **Different, on purpose:** amounts, not only on and off: a factor runs the feature's placement more times or keeps fewer of the places it picks, so an ore keeps its spread with fewer veins, and a building a mod places as a feature gets more or fewer tries; by stage, dimension and biome; only the top level of a chunk's decoration (a nested feature follows its parent, so a tree inside a "random selector" is never picked and then dropped); a feature can also be named by what it places (its configured feature's id). Switching biomes is not ours: biomes stay out of stages for now (D-035).
