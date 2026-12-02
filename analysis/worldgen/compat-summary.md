# Worldgen compatibility run: summary (2026-12-02)

Plan: `docs/proposals/worldgen-compat-test-plan.md`. Per-mod table: `compat-matrix.md`. Full instance: `wgfull.md`, `wgfull-terrain.md`, `wgfull-copies.md`. Baselines: `onetoone-environmental.md`, `onetoone-prehistoricfauna.md`, `onetoone-caverns_and_chasms.md`.

No fixes were written during the run. 54 mods were run, each alone with what it needs; 51 gave a result. Then the whole instance (150 jars) together.

## Confirmed problems in `divine_worldgen`

| # | Mod | What happens | Where seen | Cause |
|---|---|---|---|---|
| 1 | Quark | Left out or locked, its blocks still generate (113,392 alone; 38,318 while locked in the full instance). Allowed in a copy, they don't generate. | alone and full instance | Not confirmed in code. Quark generates through its library Zeta, which decides by the dimension's name; our rules look for Quark's own code and features. |
| 2 | Galosphere | Server crash generating chunks in a copy that allows it: "Unreferenced key: galosphere:lichen_caves" in `BiomeRebuild.pristineOrNull`. | alone only (twice); the full instance passes | Not investigated. Probably its code-added biomes without the rest of the instance (no TerraBlender). |
| 3 | Caverns & Chasms | 11.1% of blocks differ between a copy and its own world (own world against itself: 0.08%); 9.2% between the overworld leaving it out and a world without mods. None of its blocks leak; lock and unlock work. What moves is vanilla stone (tuff, andesite, granite, diorite), same amounts, other places. | alone | Hypothesis: its ores sit in the middle of vanilla's feature list and shift the random numbers vanilla's patches get. |
| 4 | Environmental | A copy has its biomes in other places than its own world (21,775 of 75,264 columns). Its own world is stable between runs. | alone; passed the earlier terrain test in the full instance | Not investigated (Blueprint biome slices). |
| 5 | Waystones | 4 of its blocks in a copy that doesn't allow it. | full instance | It adds a waystone to vanilla villages in code; the rules see the village as vanilla. |

## Open, not yet explained

- **Dungeons Plus:** one tower in its own world, missing at the same place in the copy.
- **Biomes We've Gone, alone:** 159,456 of its blocks while locked. In the full instance: 0. May be its biomes' ground, which a lock doesn't remove.
- **Spawn lists differing at one place:** Terralith and Quark (copy against own world), Naturalist, Enderman Overhaul and Environmental (left out, against a world without mods).
- **Biome Makeover:** one of 21 mobs answers its spawn rule differently in a copy.

## Cleared

- **Prehistoric Fauna:** the 1.5% difference is the mod's own variation (its own world differs from itself by 1.6%).
- **Born in Chaos, Cataclysm, Unearthed Journey, Unusual Fish:** did not boot alone for missing libraries (GeckoLib, Curios), not because of our mod. Born in Chaos then passed everything: locked 0, unlocked 12,012, own world 12,012.

## Works

- Full checks with content seen: Alex's Mobs, Ice and Fire, Born in Chaos, Species, Brutal Bosses' towers, Prehistoric Fauna, Terralith (blocks and biomes).
- Full instance: 11 of 12 locked mods absent while locked and present after (all but Quark); terrain copies PASS; rules cost 0.02% of generation time.
- 35 mods pass every check but little or none of their content generated at the five places tested, so their copy and unlock checks prove little. They need a second pass at places found with `/locate`.

## Could not be tested

- **Ancient Aether, Deep Aether:** the instance lacks AeroBlender, which they require.
- **Tectonic:** not in the instance (tested 1:1 separately).

## Proposed next steps (the owner decides)

1. Fix the Galosphere crash (a crash; general biome-rebuild code).
2. Quark / Zeta: treat a library's work as done for the mod that asked (general).
3. Caverns & Chasms and Environmental: investigate, then decide; both concern how exactly a copy reproduces the mod's own world.
4. Waystones in villages: general handling of pieces mods add to vanilla structures, or accept.
5. Second pass for the 35 mods, at places where their content is.

## After the fixes (2026-12-02, D-029 and D-030)

| # | Mod | Before | After |
|---|---|---|---|
| 1 | Quark | left out 113,392 blocks; locked 381; nothing in a copy | left out 0; locked 0, unlocked 72, own 72; limestone in the copy; spawn lists match |
| 2 | Galosphere | crash in a copy, alone | no crash; locked 0, unlocked 9,653, own 9,653 |
| 3 | Caverns & Chasms | copy 11.1% different (own world twice: 0.08%) | copy 0.118% (own world twice: 0.064%); locked 0, unlocked 207,716, own 207,365 |
| 4 | Environmental | 21,775 of 75,264 columns with another biome | 0 columns; copy 0.107% (own world twice: 0.138%) |
| 5 | Waystones | 4 blocks in a copy not allowing it | fix built; shows only in the full-instance run, not re-run yet |

Not re-run yet: the full instance (locks, terrain copies, group copy) and a regression pass over mods that passed before.
