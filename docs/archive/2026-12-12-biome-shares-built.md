# Worklog: biome shares built in place of the libraries' factors (2026-12-12 to 13)

> **Archive, not current.** How shares work, what is measured and what is limited: `docs/systems/worldgen.md`, section 18. The decision: D-060. The trial that came before, and the factors as they were: `docs/archive/2026-12-12-biome-share-trial.md`.

## What the owner said
After the trial's report: where the cost falls (making or loading chunks), whether it follows the code principles, how it works with copies, whether biomes can be whitelisted and blacklisted per dimension as structures are, what the config looks like; then "the cost should also be analysed in its absolute value and difference before and after our mod", "the config should follow the normal logic of what we have", "go ahead and build the real version! it should follow our code principles", and for the library pieces "whatever you find best".

## What was built
1. **`BiomeShare` rewritten from the trial, `ShareCells` split off** (the arithmetic alone, unit-tested). A dimension's snapshot is made on the server thread when its level loads and swapped in one write; a chunk remembers its 16 columns (the trial's per-thread memory is gone); settings checked when read.
2. **Shares in the world's record** (`BiomeValues`): decided the first time a dimension is loaded, answered from the record after. The factors on the libraries' weights and chances are retired (D-060); the libraries' weights are still recorded, so a mod added later stays out.
3. **The config in the words we already use:** `mods`, `biome` (an id, a pattern, a `#tag`: the same matcher as the dimensions' lists), `only` (a whitelist; vanilla always stays, as in a whitelisted dimension), `share_cell`, in the `biomes` part that held the factors. The generator refuses a share above 1.
4. **BCLib's pickers read as pools** (`compat/bclib`, through a general list): a refused biome is replaced from the pool it was drawn from. This is what fixed the End, where the trial's neighbour search left a third of the refused places as they were and laid void over land.
5. **Three more places the game asks for a biome** follow the shares: a structure's biome check, the game's searches over a map, a place whose chunk isn't made.
6. **The test** (`tools\biome-test.ps1`, `tools/BiomeTest.java`): the record against the design, each value naming a biome, every refused place filled, the land against the world with no values, `/locate` for what was taken out, a picture per dimension, and the cost in absolute time (the biome step with and without the shares in one server start; whole chunks of new land with `-Land`); `-CopiesFrom` for shares in a copy.

## Found on the way
- **A search for a structure with no biome left held the server for more than ten minutes** (`/locate structure minecraft:desert_pyramid` with deserts at 0). Every map and land check had passed; only the game's own search showed it. Fixed the general way: such a structure is left out of the game's searches in that dimension, where one locked by a stage already is. Rule T-28.
- **A whole Nether chunk took 66 ms with no shares and 89 ms with them** (and 189 against 285 on the old instance). Not the shares: with the shares in force but refusing next to nothing, 67 ms (190 on the old instance), and the biome step itself costs 0.07 ms more. It is the land: vanilla's, Incendium's and Nullscape's biomes built in BetterNether's and BetterEnd's place cost more to build. Rule T-29.
- **A single biome's total can rise under a share** (plains at 0.5 beside Biomes O' Plenty at 0.25: 3.1% to 3.5% of the map, while keeping 52% of the places it had): it takes places other shares free. The checker first judged the total and failed; it now judges the places kept. Said to the owner as a behaviour, and in the limits.

## Mistakes and fixes
- A variable named twice after an edit broke the build of the first run; a scratch runner's `$wrong` clashed with its own `-Wrong` switch (PowerShell names don't tell case apart); the generator's table crashed on the `only` list, and the check of the test designs had only looked for the word "error", so one set was skipped until rerun: exit codes are checked now.
- The checker counted the record's `shares` entry as a biome library and asked for its hooks: one false failure in the first run.
- The first hooked-mods boot was started without the jars it must be given (`-Also`): half the hooked classes never loaded. Run again as the guide says.
- An `awk` edit of a PowerShell script swallowed backslashes twice (`config\divine...`, a line break inside a pattern): caught by reading the lines back and by a parse of the script before the next run.

## Runs
One server at a time, each a background task with a watch (T-27): Terralith + Tectonic with a plain copy (twice: the first before the search check existed); the BCLib set and its negative control; the TerraBlender and Blueprint set and its negative control; the Nether and End mix; climate zones; Biomes O' Plenty + Foolish (rechecked after the single-biome check was corrected); two controls (the BCLib set's Nether; the old instance's Nether and End); the old instance, four starts in 37 minutes; the structure check twice (the first stopped after the search held the server); then the overlap scan on 173 jars, the names check, the hooked-mods boot and rates by stage on vanilla.

## 2026-12-13: the owner's first playtest design, and what it turned up
The owner asked to try shares with copies: the overworld with vanilla and Terralith at 0.3 and next to no Foolish; a copy with Tectonic's terrain, jungles and eleven Biomes We've Gone biomes. Set up as a scratch design (`.cache\playtest-shares\`), measured on a test server before it went to his dev client. A whitelist that leaves a handful of land biomes is a use none of the test designs had, and it showed three faults of the replacement's fit and one more search that held the server:
- **Rivers and shores on dry land** (river 16.8% of the copy, stony shore 10.8%; 2.2% and 2.3% with no values): the game's plain distance takes a river because rivers exist at every temperature and jungles only where it is hot. Now the ground's shape counts first (100 times the distance).
- **Everything underground a cave biome:** with depth counted as shape, and under Terralith's list (which gives its surface biomes no second copy at depth), a refused cave biome had only lush caves and dripstone caves to turn into (38% of the overworld's underground). Depth is counted with the climate, and a surface entry reaches down as vanilla's do (18%).
- **Lush caves on mountain tops** (4.6% of the copy's surface): a cave biome's ranges hold every shape of ground. A cave biome never takes a place above its depths.
- **`/locate biome` for a biome with nowhere left** held the server for more than two minutes in the copy. Answered at once now, as the search for a structure with no biome left is.
- **An hour lost to a stale file:** the scratch check waited for a result file that the run before had left, so the first fix looked as if it changed nothing. Rule T-30.
Each of the three is a unit test of `ShareCells.fit`. The seven sets and the old instance were not run again that day: the owner was playing on the PC (backlog, "Next session first").
