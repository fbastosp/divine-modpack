# Worklog: biome rates questioned, and the trial of one general mechanism (2026-12-12)

> **Archive, not current.** The trial as it stands and its numbers: `docs/systems/worldgen.md`, section 18.10. What is built for biome rates: sections 18.1 to 18.7.

## The day, in order
1. **The owner's answers to the three open questions:** BCLib's map changing between starts is its own bug: left open and documented; no continent scaling for now; step 5 set aside.
2. **"You are most likely wrong": other mods' biomes in the Nether and the End.** Tested with Biomes O' Plenty, Regions Unexplored, The Outer End and Endergetic beside BetterNether and BetterEnd (`biomes-mix`, 44 of 44). The Nether is one draw (BCLib's) as said; the End is two (Blueprint's slices over BCLib's map), which Claude had not said. Values reach the other mods' biomes in both.
3. **The owner's principle** (now in `vision.md`): the old pack is test material only; no mod list yet; our mods must work with mods we haven't met; one system, not three. Asked whether the rules reach Terralith: they don't (it adds biomes with no library).
4. **Foolish** (the owner's pick): an MCreator mod that swaps the game's climate list at server start; reached by none of the three library pieces; squeezed from 5.6% to 2.0% of the overworld by TerraBlender's regions. Needs GeckoLib though it says optional.
5. **The trial**, on his go: `BiomeShare`, four versions in a day.

## The trial's versions, and what each taught
1. **Neighbours only** (the map asked again in rings around a refused place). Share right at once (Terralith 23.6% to 7.5%). The measure 17 times as slow; rivers 1.7% to 5.8%.
2. **The same place in a moved climate first** (a copy of the climate reading, temperature or humidity shifted; other mods' fields carried over, T-26). 78% of Terralith's refused places filled that way, then 95% with more moves; still 5 to 8 times as slow, because the rest fell to the rings.
3. **A column's answer remembered per thread, a thin-strip check, fewer rings, a benchmark of what a chunk asks.** The real cost appeared: +4% to +43% a chunk. Rivers still doubled with Biomes O' Plenty (5.4% to 10.2%): moving the "weird" reading made rivers (dropped), then a tally of the fillers showed the rings themselves put river and ocean on dry land inside a library's region, where every climate answers that library's biomes.
4. **The game's own climate list** for every map that is the game's climate map: the next best fit among the biomes the cell allows. No rivers on land, one extra question a refused column, +0% to +14% a chunk. The rings stay for maps of another kind only.

## Mistakes and fixes
- The first Foolish run stopped at once (GeckoLib missing), and the first Terralith run too (Tectonic needs Lithostitched): a set of a few jars needs their libraries named.
- A `Remove-Item` on a relative path with a variable was refused by the safety check; the folders were given new names.
- The measure's cost a point (one or two heights a column) overstates the cost: a chunk asks each column at 96 heights and the search runs once. The benchmark of a chunk's questions is the number to read.
- Claude had told the owner that every Nether and End biome goes through one lottery; in the End that was wrong (item 2).

## Runs
One server at a time, stopped after, a watch on each (T-27): `biomes-mix` twice; Foolish three sets; the trial's three small sets five times over as the versions changed; two short boots generating land around spawn (shares at 0 against none); the old pack twice (without and with shares). Overlap scan on 173 jars and names check after the last code change.
