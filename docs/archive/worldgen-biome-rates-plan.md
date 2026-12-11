# Plan: biome rates (D-058, D-059)

> **Archive, not current.** Built 2026-12-11, parts M and B1 to B4 (the owner: "you can start building! do not wait for my input"); part C (single biomes under a map laid out by climate) is not built. How things are today: `docs/systems/worldgen.md`, section 18; what was built, what differs from this plan and what was found on the way: `docs/archive/2026-12-11-biome-rates.md`. The owner's answers to its questions (section 6): a biome mod added to a live world "probably won't happen"; the order, "go with whatever you find best"; the mods with their own map, "leave it" for their own dimensions, look into it only if they had overworld biomes (they have none).
>
> **Status (as it was when written):** a plan, waiting for the owner's go-ahead · **Written:** 2026-12-11 · nothing is built
> **Scope:** everything to build so that how common biomes are, and how large their patches, is set from the design file, per dimension, for any mod, fixed when a world is made and kept by that world.
> **Read when:** before building any part of it. The study it rests on: `docs/systems/worldgen.md`, section 18 (how each way of adding biomes gives them land; what was run and what was only read).
> **Decisions:** D-058 (fixed when a world is made, never by stage, kept by the world), D-059 (what is wanted and the order), D-041 (the design file), D-050 (code for other mods), D-031, D-032, D-033.
> **Once built:** each part is folded into `docs/systems/worldgen.md` as it is finished, and this plan moves to `docs/archive/`.

## 1. What you get
One part of the design file, at its top (never under a stage: the generator refuses it there), per dimension:

```yaml
biomes:
  minecraft:overworld:                 # a dimension; an overworld copy by its id
    patch_size: 2                      # every kind of patch twice as wide (1 = as the pack has it; 0.5 = half)
    mods:                              # a whole mod's share: a factor on its weight in the draw
      biomeswevegone: 0.5
      atmospheric: 2
    biome:                             # single biomes (part C, later)
      terralith:volcanic_peaks: 0.25   #   a quarter of its land
      biomeswevegone:pumpkin_valley: 0 #   removed
      minecraft:cherry_grove: { from: minecraft:meadow, share: 0.3 }   # commoner: takes 30% of meadow's land
  minecraft:the_nether:
    mods: { betternether: 0.5 }
    biome: { betternether:nether_jungle: 2 }   # in the Nether and the End a single biome can also go up (part B3)
```

- A factor is against what the pack has (1 changes nothing), like every other rate of ours.
- `patch_size` is one number for the dimension; it can also be given per kind (`{regions: 2, slices: 1, climate: 2}`) when you want one kind only.
- The generator checks the names, writes the values into `divine_worldgen.json`, and says in `map.md` what each value comes to (the frameworks take sizes only in steps of twice as wide: 1.5 becomes 2, and the map says so).
- A new world reads the values once, **stores them in the world**, and uses the world's from then on. A later version of the pack with other values changes new worlds only.

## 2. The parts, in order
Each part is finished (tested on vanilla, then on the old instance, documented) before the next starts. Sizes are rough, in working sessions.

| Part | What | Size |
|---|---|---|
| **M** | The measure: read a dimension's biome map over a wide area without generating land; a test tool around it | half a session |
| **B1** | The world's own record of its biome values; the `biomes:` part of the design file and the generator | half a session |
| **B2** | A whole mod's share and the cell sizes, for every TerraBlender mod and every Blueprint mod, per dimension, copies included | 1 session |
| **B3** | The Nether and the End of BetterNether and BetterEnd (BCLib): a mod's share, single biomes up or down, cell size | 1 session, the fragile one |
| **B4** | The size of climate zones for vanilla's kind of map (vanilla, Terralith, the dimensions with a fixed list), any dimension | half a session |
| **C** | Our own rate for single biomes under vanilla's kind of map (rarer, removed, or taking land from a named biome) | 2 to 3 sessions; "not a priority": scheduled when the owner says |

### M. The measure
- **A command,** `/divineworldgen biomes NAME X Z HALF STEP`: asks the dimension's map for the biome at a point every STEP blocks over a square, at the surface and at one cave height (the Nether and the End: three heights), on a worker thread, loading and generating nothing. It writes `divine_worldgen/biomes-NAME.json`: each biome's and each mod's share of the points, how wide their patches are (the average run along the rows), and, where a framework folder can tell, which mod's cell each point was in (so the draw itself can be checked, not only the land).
- **A tool,** `tools\biome-test.ps1 [-Design <yaml>] [-Instance <dir>] [-Mods <jars>] [-Name <id>] [-CheckOnly]`, with `tools/BiomeTest.java`: boots a small server, reads the map of every dimension the design names, and checks every line of the design against it; report `analysis\worldgen\biomes-<Name>.md`. With no design it just reports where a pack stands.
- **Checks that can fail** (T-15): a design of false claims (`test-design-biomes-wrong.yaml`) must fail on every kind of line.
- **Its first job:** the old instance as it is, every dimension. That replaces the study's small sample with real numbers, and measures what a reading costs there (the study's "a few minutes" is an estimate).

### B1. The world's record, and the design file
- When a world is made, the values in force are written into a small file of ours in the world's folder: not only our factors but **what they came to** for every region, slice and biome (its final weight), and every size. It is read before any dimension's map is set up (before the spawn area generates, section 6 of `worldgen.md`).
- At every later start the world's file is used and the pack's values are ignored for that world. A world made before this existed gets its file at its first start, from the pack as it is then (its map doesn't change).
- **A region, slice or biome the file doesn't know** (a biome mod added to the pack later) gets weight 0 in that world: its biomes stay out, the map stays whole. **One the file knows but the pack no longer has** (a mod removed) keeps its place in the draw and gives its cells to the base map, so only the land that was its biomes changes. (Question 1 below.)
- The log says at each start which record a world uses and what differs from the pack's (for us; nothing a player sees, D-031).
- A dev command to inspect it (`/divineworldgen biomes values`), and one in `divine_tools` to rewrite it on purpose (for tests, and for a world you decide to redraw).

### B2. TerraBlender and Blueprint
In the two folders we already have (`compat/terrablender`, `compat/blueprint`, D-050); the general code asks each "what are your cells' owners and weights" and hands back the answers from the world's record. No mod is named: a region or a slice belongs to the mod whose jar or data it comes from.
- **TerraBlender:** each region's weight (times its mod's factor) and the region size, answered where TerraBlender draws its cells. Per dimension: the main overworld and each copy get their own draw (today every overworld-type dimension shares one). The same hook covers the Aether's regions (Ancient Aether through Aeroblender), to be confirmed in the test.
- **Blueprint:** each slice's weight and the slice size, answered where it builds a dimension's map. The copies' slice files we already write carry them too.
- "Everything else" (vanilla, Terralith, Galosphere: the base map) has no factor of its own here: it is what the others are weighed against. `mods: { minecraft: ... }` is refused by the generator with that explanation until part C exists.

### B3. BCLib (the Nether and the End)
A new folder, `compat/bclib`: each biome's chance in its draw times its mod's factor and its own factor, and the cell size. Here a single biome can go up as well as down, because this map really is a weighted draw. It is our first hook into a Fabric library run through Sinytra Connector (its code uses other names than Forge mods'): the hooked-mods boot (D-057) and a test with BetterNether and BetterEnd prove it applies. If it can't be made reliable, the fallback is BCLib's own lists (a biome in or out), written from the design file, and the plan says so in its report. Whether BetterEnd's ground follows the biome under it is read first (the study left it).

### B4. Climate zones (vanilla's kind of map)
Where a dimension's map goes by climate, temperature and humidity are read through a scale of ours: 2 makes every climate zone twice as wide. The ground's shape (continents, mountains, rivers) is left alone, so oceans and mountain ranges keep their size; only the biomes laid over them change scale. A hook on vanilla's own code, off unless a design sets it (D-032: with no value, vanilla is untouched). To check while building: that Terralith's and Tectonic's ground doesn't read those two maps (if it does, the scale is applied to the biome lookup only). Any scale, not only steps of two.

### C. Single biomes (later)
Outline only; it gets its own plan when it is scheduled.
- A layer of ours over every climate map: a biome with a rate under 1 is kept in a share of large cells with natural edges (drawn from the seed, as the frameworks draw theirs), and elsewhere the spot gets the next closest biome for its climate. Rate 0 removes it. `from:` gives a biome a share of another's land.
- The same layer makes `mods:` work for the base map (Terralith, Galosphere, vanilla itself).
- It sits on every biome lookup: built as one lookup for biomes with no rate, and **measured on the old instance with M's tool and the rates test before it is relied on** (R-01). The structure search (the pack's open performance problem) is looked at first or alongside, since rarer biomes make it longer.
- The checker (step 7) flags what only a removed biome holds.

## 3. What it will not reach
- A mod's own map (Twilight Forest, Blue Skies, Prehistoric Fauna): out until one of them matters; then that mod's settings, or a folder for it (Question 3).
- The size of oceans, mountains and rivers: that is the ground's shape (Tectonic, Terralith).
- Land already generated, in any world.
- A mod that changes its own biome list in an update: the world's record keeps weights and sizes, not the inside of another mod's regions.
- A factor is a factor on the draw: the land follows, less than proportionally (study: the draw from 71% to 19% moved the land from 29.5% to 9.1%). M's report shows what a value really gives, and that is how values get tuned.

## 4. The tests, written before each part (T-08)
| Test | Shows |
|---|---|
| `tools\biome-test.ps1`, design `test-design-biomes.yaml`, on vanilla with TerraBlender and Biomes We've Gone, then with Blueprint and Environmental | every line of the design in the map: cell shares exactly (within what the sample allows, stated), each mod's land moving the right way, cell and patch widths; two dimensions with different values (the overworld and a copy) |
| the same against `test-design-biomes-wrong.yaml` | the checks can fail (T-15) |
| the world keeps its values | a world made with design A, stopped, the pack changed to design B, started again: the same map point for point as before; a new world gets B |
| restart | the same map after a restart, point for point |
| a mod added, a mod removed | the cases of B1: nothing changes but the removed mod's own land |
| no values | with no `biomes:` part the map is point for point what it is without our mod (D-032) |
| the old instance (T-02) | all of it with the old instance's mods; what a reading costs; what our hooks cost per chunk (expected: nothing measurable for B, since values are read when a map is set up) |
| the tests that exist | `tools\worldgen-1to1.ps1` (a copy is still its mod's own world), `tools\worldgen-test.ps1 -Copies` and `-Terrain`, `tools\pairs-test.ps1`, `tools\rates-test.ps1` once, `tools\hook-scan.ps1`, `tools\hooked-boot.ps1`, `tools\names-check.ps1` |
| unit tests (D-054) | factors to weights, sizes rounded to what a framework takes, reading the record, the unknown and missing entries |

One test server at a time (T-19); the large runs with the PC free (T-09). What a check can't judge for lack of land, it says (T-18).

## 5. The checklist (`docs/workflow.md`, part 2)
1. **Who owns it:** `divine_worldgen` (D-059). Code for TerraBlender, Blueprint and BCLib in their folders, each with a row in the index (`docs/systems/README.md`, section 6).
2. **From a test?** No: asked for by the owner, decided in D-058 and D-059.
3. **Least code first:** the mods' settings can't work per dimension, can't be kept by a world, and each has its own file and format; data files can't either. So our code, where each framework reads a value.
4. **General:** by framework, never by mod; a mod is recognised by whose jar or data a region, slice or biome comes from.
5. **Decided early:** values are read once, when a world's maps are set up. Nothing during play.
6. **The player notices nothing; vanilla:** no messages; with no values nothing changes, vanilla's map included.
7. **Cost:** B adds nothing per chunk (to be shown by the old-instance run); C is the costly part and is measured before it is relied on.
8. **Other mods' code:** three frameworks hooked, optional hooks proved by the hooked-mods boot and counted; each with a fallback (the framework's own settings) and tied to its version.
9. **Tests:** section 4.
10. **Docs:** `worldgen.md` (section 18 becomes "as built"), `systems/README.md` (settings and index), `progression/README.md` (the format), `guides/test-tools.md` and `CLAUDE.md` (the new tool), the backlog, a worklog.
11. **The code:** by `guides/code-principles.md`; hooks that wrap and chain (D-052), prove they applied (D-053), pure logic unit tested (D-054).

## 6. Questions for the owner
1. **A biome mod added to the pack after a world was made:** in that world its biomes stay out (my pick: it follows from "a world keeps its map"; the mod's items, mobs and structures still work where they don't need its biomes), or they come in, with a line where new land meets old?
2. **Order against step 5:** M, B1 to B4, then step 5 (`divine_scaling`), then C when you say? (My pick. B3, the Nether and the End, could also wait until you know whether BetterNether and BetterEnd stay in the pack.)
3. **The mods with their own map** (Twilight Forest, Blue Skies, Prehistoric Fauna): left out until one matters? (My pick.)
4. **Go-ahead** to build M and B1 first.
