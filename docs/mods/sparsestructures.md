# Sparse Structures

> **Reference study, 2026-12-06,** for step 6 (rates by stage in `divine_worldgen`, D-043), and the backlog's "Sparse Structures is worth a look" (the owner, 2026-12-06): not an intake (no boot test, no verdict). Whether it joins the pack, for fixed pack-wide tuning, is the owner's decision.
> **Read:** the public repo (`MaxenceDC/sparsestructures`, MIT), branch `1.20.1` (version 3.0, Forge and Fabric), cloned in `.cache\src\repos\sparsestructures`. Reference only: nothing copied.
> **In the old instance:** a leftover `config\sparsestructures.json5` (spread factor 2, the mansion 2), but no jar: not installed.

## What it does
Makes structures rarer (or commoner) by one "spread factor" for every structure set, with exceptions per set or per structure; a factor of 0 switches a set off. One small config file, read at game start. Pack-wide and fixed.

## Where it hooks
| What | Where (1.20.1) |
|---|---|
| Spacing and separation | `RegistryDataLoader.loadRegistryContents`: each `worldgen/structure_set` file's JSON is edited **as it loads, before the game reads it**: `spacing` and `separation` multiplied by the factor (separation kept below spacing); factor 0 writes `frequency: 0`; optionally a salt made from the set's id (so sets that share a salt don't overlap) |
| Concentric rings (strongholds) | skipped |
| Very rare sets | the codec's limit of 4096 chunks on spacing lifted |
| `/locate`'s distance | vanilla's distance bug (MC-177381) fixed |

A rule naming a structure changes its whole set ("if you put the name of a structure, all structures in its set will be modified").

## What it can't reach, and why
- **Buildings a mod places as features** (Stalwart Dungeons, most of Unearthed Journey's: see `docs/archive/mods/structurify.md`): they have no structure set.
- **Sets not written as data files**, and placements whose data has no `spacing` field (Twilight Forest's landmarks, YUNG's stronghold placement). A mod's own placement that does have `spacing` and `separation` fields gets them multiplied whatever they mean to it: general, but blind.
- **By dimension, by stage:** the data is edited once, for every dimension; a change needs a restart.
- **One structure of a shared set**, as Structurify.

## Would it clash with ours
No: it edits the sets' data before the game reads it, so to every mod, ours included, the pack simply has those spacings. Our rarity decides afterwards whether a structure takes a spot of whatever grid the data gives, and our factors multiply with its spread. With Structurify as well, the two stack (data edited, then Structurify's getters).

## What ours takes from it, and where it differs
- **Taken:** its general idea of a hook every mod's sets go through, with no patch per mod: theirs is the data as it loads; ours is the game's own structure start (`tryGenerateStructure`), which every set, every kind of placement and every dimension goes through.
- **Different, on purpose:** ours doesn't move spots (searches keep finding what old land holds), changes by stage and by dimension, treats one structure of a shared set on its own, and never makes a structure more common than the pack places it. Making every structure rarer once for the whole pack is exactly what Sparse Structures does well, with less code than Structurify; the owner can choose either, or neither, for fixed tuning.
