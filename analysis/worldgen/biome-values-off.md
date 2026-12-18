# Biome values off: every biome as without them (2026-12-18, D-066)

Biome values were parked by the owner on 2026-12-18 and are now off unless a design says `biome_values: on`
(`docs/systems/worldgen.md`, 18.5, "The switch"). This is the proof that off means off.

## How
Four worlds on the seed `divine`, each with the same third-party mods: Terralith 2.5.4, Foolish 1.3.0 (patched),
TerraBlender 3.0.1.10 with Oh The Biomes We've Gone 1.7.1 (and Oh The Trees You'll Grow, Corgilib, GeckoLib),
Blueprint 7.1.3 with Atmospheric 6.1.1 and Environmental 4.1.2. In each: the spawn area and three squares of
15 x 15 chunks far from it, made by forceloading, then the server stopped and the saved chunks compared by
`tools/BiomeCompare.java`: every chunk fully made in both worlds, cell by cell (4 x 4 x 4 blocks), by biome name.
1,612 chunks, 2,476,032 cells, in every comparison.

| World | Our mods | Settings |
|---|---|---|
| none | none | none |
| patches | `divine_patches` alone | its two fixes on, as it ships |
| off | `divine_stage`, `divine_unlocks`, `divine_worldgen`, `divine_patches` | values set (`never: minecraft:dark_forest`, `times: { biomeswevegone: 0.5 }`), no switch |
| on | the same four | the same values with `"biome_values": "on"` |

## Results
| Compared | Cells that differ | What it shows |
|---|---|---|
| patches and off | **0** | with the switch off, `divine_stage`, `divine_unlocks` and `divine_worldgen` change no biome |
| none and patches | 18,125 (0.7%), every one an Environmental biome in patches | `divine_patches`' own fix `blueprint_slice_order`: Blueprint's slices in a fixed order instead of one that changes at every start (not biome values) |
| none and off | the same 18,125 cells | the same fix, nothing more |
| off and on | 448,286 (18%) | the negative control: the comparison sees what biome values change |

The tool's own controls, on the worlds of the cost measurement the same day (the owner's example's mods: Biomes We've
Gone, TerraBlender, Tectonic and the rest, no Blueprint): two worlds made without our mods, the same in all 2,479,104
cells; our mods with no values against our mods with the example's values, 416,559 cells differ.

What differs between none and patches (first world, then second): 17,357 cells frosted coniferous forest (Biomes We've
Gone) where patches has Environmental's snowy pine barrens; 527 snowy slopes, 90 diorite caves, 75 deep caves, 66 deep
dark and 10 darkened forest where patches has Environmental's pine slopes.

What biome values change with the switch on (off, then on): 146,864 cells coconino meadow, 87,068 allium shrubland,
57,984 orchard, 19,853 coniferous forest and 16,384 temperate grove (all Biomes We've Gone) become mushroom fields
(the fault in `worldgen.md` 18.7, seen here with only `biomeswevegone: 0.5`); 82,666 cells meadow become Foolish's
aspen forest; 26,950 cells of Foolish's aspen forest and 5,132 of its darkened forest underground become Terralith's
deep caves (the clean-up of D-063).

Starting each new world (to "Done"): none 66.6 s, off 66.1 s, on 65.6 s, patches 74.5 s (a build ran beside it).
The record file of biome values: only in the world made with the switch on.

## BCLib
BCLib's own map changes between starts (`worldgen.md` 18.7), so it can't be compared cell by cell. Its hook returns at
once when the switch is off. A boot with BCLib 3.0.14, BetterNether 9.0.10 and BetterEnd 4.0.11 (through Sinytra
Connector and Forgified Fabric API), our four mods, Nether values in the settings and no switch: "Done", the hook check
on (D-053), no new error (the 11 ERROR lines are BCLib's, BetterNether's and BetterEnd's own, the same as on
2026-12-15, plus BCLib's "no fabric.mod.json" note for `divine_unlocks`, which that set didn't have), the command
answering "biome values are off", no line of biome values for the Nether or the End, no record file, and `/locate`
answering: BetterNether's magma land 480 blocks away in the Nether, BetterEnd's megalake 1,073 in the End.

## The final build
With `BiomeValues.forget()` at the server's stop (C-08, code audit W-7), on the third-party mods above: a new world with
the switch off (no record; "biome values are off"); a new world with it on (the record written; "this world is new";
3 dimensions with their lists recorded, 7 library draws with 17 entries); the same world started again ("this world
keeps the values it was made with", the same 3, 7 and 17). No ERROR line or exception naming our mods, every world
saved at the stop. 67 unit tests pass; the new one for `forget()` failed with the reset taken out (the negative
control).

## In the player's game
`tests/client/biome-values-off.json`, with the owner's example: its third-party jars (Biomes We've Gone with Oh The
Trees You'll Grow, Corgilib and GeckoLib; TerraBlender; Tectonic with Lithostitched; Custom Portal API Reforged) and
its `divine_*` settings (values set, the copy "tropics", no switch), our mods built from the final code. **PASS** in
115 s: the command answers "biome values are off"; the copy is there (a jungle 3,401 blocks away in it); the longest
frame after joining 52 ms (one over 50 ms, none over 100 ms); one error in the log, CorgiLib's own update check (a web
request answered 301). Screenshot: the land at spawn from above, snowy spruce forest, as the pack makes it.
