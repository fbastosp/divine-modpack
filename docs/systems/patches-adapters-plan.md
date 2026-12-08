# Plan: `divine_patches` holds everything written for one mod; its first adapter, Chaos Persists' generator

> **Status:** plan, waiting on the owner; nothing built. The rule (section 1) is D-050, proposed: the owner approved its wording on 2026-12-08 ("perfect!") and asked for the pieces written for one mod that live elsewhere today to move gradually ("include this 6 gradual changes on the plan"): what moves and what stays for each is section 3, the order section 6. Six were listed first; a search of all our mods' code, asked by the owner the same day, found a seventh (the copies' portals, 3.7) and nothing for Terralith (3.8). The first adapter (section 2) is D-049: the owner chose one knob per kind, in `divine_patches`.
> **Replaces:** the plan of the same day for a hook in `divine_worldgen` (its "version 1", the whole generator as one knob, was not chosen).
> **Once built:** folded into `docs/systems/patches.md`, `worldgen.md`, `unlocks.md` and `systems/README.md`; this plan moves to `docs/archive/`.

## 1. The rule (D-050, proposed)
> **Everything written for one particular mod lives in `divine_patches`; our other mods never name a mod.**
> `divine_patches` holds two kinds of code, each with its own switch in `config/divine_patches.json`:
> 1. **Fixes** to another mod's own bugs, as now (D-046).
> 2. **Adapters:** where a mod does something its own way that our general mechanisms can't see (its own generator, spawning or viewer), an adapter splits it into named things the design file can name like any other (Chaos Persists' generator as `chaospersists:generator/ores`, `.../crops`, and so on).
>
> **An adapter decides nothing about stages.** It reports where the mod does what, and asks our stage mods what to do there (keep it, skip it, run it again); the values come from the design file, exactly as for any other mod.
> **Switched off, the mod behaves as it does without us** (rules naming its things then name nothing, and the generator says so).
> Our stage mods offer general entry points for adapters to plug into, never one per mod.

What it changes against today:
- **The split of our mods (D-040):** the line between `divine_patches` and the others moves from "has to do with stages or not" to "written for one mod or general". `divine_patches` keeps what it holds today (bugs, performance, memory leaks, compatibility, starting items where a mod's config can't, a mod's behaviour in one dimension: D-026, D-046).
- **`docs/systems/README.md`**, which today says the opposite ("code aimed at one mod stays with the mod it serves", naming five of the pieces of section 3), and `patches.md`, the checklist's fourth point, `CLAUDE.md`'s layout line.
- **Unchanged:** a piece of code that names a mod is still an exception the owner approves (E-05); D-049 is one.
- **How the design file sees an adapter's things:** under its usual sections, by name, like any mod's things. The generator writes them into `divine_worldgen.json` as now; `divine_patches` never reads the design file.
- **Dependencies:** `divine_patches` builds against `divine_stage`, `divine_worldgen` and `divine_unlocks` (today it stands alone). Each adapter applies only when the mod it serves is installed; its fixes keep working on their own.

## 2. The first adapter: Chaos Persists' generator, one knob per kind (D-049)

### 2.1 Why it needs one
Chaos Persists (a remake of OreSpawn, made the old way) generates most of its things from its own code, not through the game's generation: it queues every finished chunk and decorates it later from its own server-tick handler, a few chunks per tick within a time budget (in its own dimensions it puts off chunks far from players until one comes near), through `ChaosWorld.onServerTick` → `runChunkWorldGen` → `generate`, and remembers which chunks it has done. Read in its code (0.9.2):

| Where | What `generate` places |
|---|---|
| overworld, surface | crops (strawberries, corn, tomatoes, vegetables); plants that release butterflies, moths, fireflies and mosquitos; ant and termite hills, which release ants and termites; rocks in rivers, windswept hills and deserts; its 13 overworld buildings at their spots |
| overworld, underground | its ores (uranium, titanium, amethyst, salt, ruby), extra vanilla ores, ores that hold its creatures' eggs |
| Nether | mosquito plants, ant hills, ores |
| End | ant hills; its four buildings at their spots |
| its own dimensions | their whole decoration (trees, ores, lakes, buildings) |

The plants and hills release their creatures themselves, on block ticks, straight into the world: not through the spawn lists. Its buildings already follow our structure rules, because its generator asks the game whether a chunk is a spot before building (D-047).

No general door reaches the rest: it puts nothing in the biomes' feature lists (its 74 biome changes only add mobs), it asks the game nothing before placing, and refusing its blocks wherever they land (what a lock does, D-027) can't make it rare: the mod is open, players place its blocks too, and a rate must keep or drop whole things only while its generator runs, which only its own code knows. Its settings (`chaospersists.cfg`) only switch things on or off for the whole world, or set whole numbers of ore veins: no rarity, no stages.

### 2.2 The kinds and their names
| Name in the design file | What it covers |
|---|---|
| `chaospersists:generator/ores` | its five ores and the extra vanilla ores it adds, in the overworld and the Nether |
| `chaospersists:generator/egg_ores` | the ores that hold its creatures' eggs |
| `chaospersists:generator/crops` | strawberries, corn, tomatoes, vegetables |
| `chaospersists:generator/plants` | the plants that release butterflies, moths, fireflies and mosquitos |
| `chaospersists:generator/hills` | the ant and termite hills |
| `chaospersists:generator/rocks` | its rocks |

Written under `features:` like any feature, from the start or under a stage, limited to biomes or dimensions; the mod-wide rule (`chaospersists: 0.01`, as the playtest design already says) covers every kind at once, and a more precise rule wins within a stage (`chaospersists:generator/crops: 1` keeps its crops while the rest stays rare). Its buildings stay under `structures:`. Its own dimensions' decoration is left out of this first adapter (a design about them can ask for it).

### 2.3 How it works
- **One general door in `divine_worldgen`:** "how many runs". For a named kind, in a dimension and a chunk, it answers how many times to run it: 0 or 1 for a share (chosen by the same even pattern as structures, over chunks, shifted for each name and world), the whole part and the rest of the chance above 1 (2 runs it twice), all by the same stage rules as every rate (D-044, the stage opened last wins). The values are worked out with the other rates when the rules or stages change (E-03); per call, a lookup.
- **The adapter in `divine_patches`** hooks each part of Chaos Persists' generator: the sections of `generateOres` and the Nether's ores, the crop, plant, hill and rock methods (and their Nether and End versions). Before each part runs, it asks the door: skip it, run it once, or run it again with a new random roll.
- **Everything of Chaos Persists in one place:** the adapter also takes over the two hooks `divine_worldgen` has on it today (section 3.1), so `divine_worldgen` no longer names it.
- **Switches:** two, so turning off the new part can't undo a lock: `chaospersists_generator_locks` (what D-028 does today, on) and `chaospersists_generator_kinds` (the knobs, on), beside today's `chaospersists_saving_world_freeze`.
- **What stays the mod's own:** what its plants and hills release afterwards (fewer plants and hills, fewer creatures; more, more); its own dimensions' decoration; its buildings (already ours through D-047).

### 2.4 One choice for the owner: plants and hills
Their own knobs (`.../plants`, `.../hills`, as above: each knob does one thing, and the design says what it wants), or the spawn factor of the creature they release (a stage making its mobs ten times as common would also place ten times the plants in new land, without a line of its own). Claude's pick: their own knobs.

### 2.5 Size, cost, tests
- **Size:** the door in `divine_worldgen` (small), the adapter in `divine_patches` (about ten hooks into private methods of Chaos Persists 0.9.2, plus the two moved), tests. About a day and a half.
- **Cost:** per hooked part a lookup (nanoseconds); every part skipped saves its generator's own work, which runs on the server thread.
- **Tests:** full land surveyed with no rates and with the rates, each kind counted by its blocks per chunk, part by part (T-16), about the rate; above 1, about twice; its buildings still at every kept spot, markers, buildings and `/locate` agreeing; a stage bringing a kind back in new land; the same run checked against a design claiming otherwise must fail (T-15); a counter per hook shows each one applied (E-08); the moved hooks pass their old tests again (section 3.1); vanilla with Chaos Persists, then the old instance's mods with Chaos Persists added (T-02).

### 2.6 The checklist (`docs/workflow.md`, part 2)
1. **Who owns it:** `divine_patches` (the adapter, by D-050) and `divine_worldgen` (the general door).
2. **Turned up by the owner's playtest:** options reported, the owner chose this (E-14); built only on his go.
3. **Least code first:** its settings can't give rarity or stages.
4. **General before specific:** no general door reaches it (2.1); the door we add is general, the adapter is the approved exception (D-049).
5. **Decided early:** values worked out when the rules or stages change; per call a lookup.
6. **The player notices nothing; vanilla stays vanilla:** only Chaos Persists' own generation changes.
7. **Cost:** as above; measured with the survey, on vanilla and on the large pack.
8. **Another mod's code:** hooks into its private methods, tied to 0.9.2; each optional, so a test shows each applied.
9. **Tests:** as above.
10. **Docs:** `patches.md`, `worldgen.md`, `systems/README.md`, D-049, D-050, backlog, worklog.

## 3. The seven pieces: what moves to `divine_patches`, what stays
The line is the same in each. **What knows the other mod moves:** its classes and methods, the format of its files, its settings, and the hooks on vanilla code that exist only because of it. **The general logic stays** where it is and becomes an entry point (section 4) that the adapter calls. Nothing changes for the player.

**How they were found** (2026-12-08): every line of code in the mods that ship (`divine_stage`, `divine_unlocks`, `divine_worldgen`, `divine_patches`), comments aside, searched for other mods' ids, their class names, checks of whether a mod is installed, and the names of the mods our work has met (Terralith, Tectonic, Galosphere, Environmental, Waystones, Caverns & Chasms, YUNG's, BetterNether, BetterEnd, ModernFix, Quark and others). Seven pieces name another mod; everything else names them only in comments, as examples of what a general mechanism handles (3.8).

### 3.1 Chaos Persists' generator (`divine_worldgen` today, D-028)
- **Today:** two hooks, one on its generator (`ChaosWorld.generate`), one on its relight queue (`ChaosPersists.queueChunkRelight`). They skip its generator where the rules keep Chaos Persists out (a stage lock, or a dimension that leaves it out), so none of its blocks appear, not even the vanilla ores it adds; tell its code "you are in the overworld" while it runs in an overworld copy that allows it; and give its relight queue the copy's real name, or the relight would go to the overworld.
- **Moves to `divine_patches`:** both hooks, with all they know of Chaos Persists: its classes and methods, the name its generator is locked under (`chaospersists:world_generator`), when to ask (before the generator runs) and what to do when it is kept out (skip the call), and that its relight queue needs the real name. With D-049, the hooks on each part of its generator and the six kind names (section 2).
- **Stays in `divine_worldgen`:** the rules ("is this kept out here?": stage locks and dimension filters); the mod scope ("while this mod's code runs, a copy answers the overworld", which the relight suspends); with D-049, the new "how many runs" door.
- **Switches:** `chaospersists_generator_locks`, `chaospersists_generator_kinds`, beside today's `chaospersists_saving_world_freeze`.
- **Tests again:** Chaos Persists left out of the overworld (none of its blocks); a copy allowing it, block for block as its own world (`tools\worldgen-1to1.ps1`); its buildings, markers and `/locate` agreeing (D-047); the kinds (2.5).

### 3.2 Quark's generators, through its library Zeta (`divine_worldgen` today, D-029)
- **Today:** one hook on Zeta's `Generator` (its `canGenerate` and `generate`). Quark and the other mods built on Zeta generate through one nameless feature of Zeta's that runs each mod's "generators" (Quark's stone clusters, for one). The hook finds the mod each generator belongs to, skips it where that mod is kept out, and in a copy that allows the mod answers "the overworld" while the generator is asked and runs, so Zeta's "overworld only" setting lets it through.
- **Moves:** the hook, with all it knows of Zeta: its class and methods, the name each generator is locked under (`<mod>:zeta_generator`), how to skip one (Zeta's own "generated nothing" answer).
- **Stays in `divine_worldgen`:** the rules, the mod scope, and "whose code is this" (which mod's jar holds a class).
- **Switch:** `zeta_generators`. **Tests again:** D-029's (a mod on Zeta kept out: none of its generators' blocks; a copy allowing it: there).
- **Later:** if a design wants Quark's generators rarer by stage, this adapter gives them kinds through the same door as D-049 (an open end in the backlog).

### 3.3 TerraBlender (`divine_worldgen` today, D-025)
- **Today:** TerraBlender is the library most biome mods use to add their biomes to the overworld (BWG, for one); it adds every biome mod's "regions" to a dimension it sets up. Our piece, so that a copy allowing one biome mod gets that mod's biomes and no other's: two hooks on TerraBlender (the dimension it is setting up; its list of regions, narrowed to the mods allowed there and vanilla's own); a hook on vanilla's overworld biome builder, used only while TerraBlender rebuilds vanilla's layout (it drops biomes mods add to that layout in code, such as Galosphere's caves, from a dimension that mustn't have them); a helper (`TerraBlenderCompat`); and code in the copies' setup that reads which mods add biomes through TerraBlender and writes TerraBlender's list of the dimension types that get their biomes.
- **Moves:** all of that knowledge of TerraBlender: the three hooks, reading its regions' names, its placeholder biome ("terrablender" stands for vanilla's biome there), reading which mods add biomes through it, writing its dimension-type list.
- **Stays in `divine_worldgen`:** which mods each dimension allows (a copy's allow list, the main overworld's left-out mods), and two new doors: "add files to the copies' data" (called while the copies' datapack is written, with each copy and its mods) and "vanilla only" (the biome rebuild asks for vanilla's layout as Minecraft alone builds it, and each adapter turns its additions off while that runs).
- **Switch:** `terrablender_copies`. **Tests again:** `tools\worldgen-test.ps1 -Copies` and `-Terrain`.

### 3.4 Blueprint (`divine_worldgen` today, D-030)
- **Today:** Blueprint is the library behind the Abnormals biome mods (Environmental, Atmospheric), which lays their biomes out in "slices". One hook on its biome source (`ModdedBiomeSource`, when it is made), a helper that writes Blueprint's slice files for the copies (`BlueprintCompat`), and a lookup in the copies ("the copy whose id has this hash", for Blueprint's seeding). It does two things: **(a) a bug of Blueprint's own:** it walked its slices in an order that changed every time the game started, so the same world got a different layout after each restart and new land met old land at a seam; the hook puts them in a fixed order. **(b) For copies:** a copy's slices are laid out from the copy's seed and the overworld's name, and Blueprint's slice files are rewritten so each copy gets the slices of the mods it allows and the main overworld leaves out those of its left-out mods.
- **Moves:** (a) the sorting, as a fix of its own; (b) the seed recalculation (Blueprint's formula and fields), the slice files (their folder and format), and the hash lookup (the adapter works it out from the list of copies).
- **Stays in `divine_worldgen`:** the copies (each one's id, seed, allowed mods and what they depend on; the main overworld's left-out mods), and the "add files to the copies' data" door shared with TerraBlender.
- **Switches:** `blueprint_slice_order` (the fix), `blueprint_copies` (the adapter). **Tests again:** (a) the same world lays out the same after a restart; (b) `-Copies` and `-Terrain` with Environmental.

### 3.5 Tectonic (`divine_worldgen` today, D-025)
- **Today:** Tectonic makes taller mountains and deeper oceans, and to fit them changes two things in code in every dimension: ocean monuments sit 30 blocks lower, and the snow line starts 128 blocks higher (its defaults). Where Tectonic isn't allowed (the main overworld, when a copy has it), our piece undoes both: a helper (`TectonicCompat`) reads Tectonic's settings (its two offsets, whether it is on) and applies the opposite shift through three hooks on vanilla code that exist only for this (the snow line in vanilla's temperature, frozen oceans' warmer patches, the ocean monument's starting box); calls inside our general hooks tell it which dimension a structure is placed in, a chunk decorated for or a level ticked for; a message to each player's game carries "Tectonic is left out here" (rain or snow is drawn there); a command (`/divineworldgen snowline`) reports how often the snow line was put back.
- **Moves:** reading Tectonic's settings, the opposite shift, the three vanilla hooks, the command (as one of `divine_patches`').
- **Stays in `divine_worldgen`:** the rules ("is Tectonic left out of this dimension?"), and two general services built from what is there: "which dimension is this thread working for" (a structure placed, a chunk decorated, a level ticking, a command; on the player's game, the dimension the player is in), and a message telling each player's game which mods the dimension it is in leaves out, in place of the Tectonic-only flag.
- **Switch:** `tectonic_per_dimension`. **Tests again:** `-Terrain` (monument depth and snow line in each dimension), and the snow drawn on the player's game (an automated client test, or the owner).

### 3.6 JEI, the quiet viewer (`divine_unlocks` today, D-034)
- **Today:** nothing locked is listed or shown in JEI, add-ons' pages included, and opening a stage doesn't rebuild JEI (which froze the old instance for 4.2 s at every stage opening): JEI is shown every recipe once, when it builds, and our code then hides and shows quietly. The JEI plugin (`JeiCompat`, through JEI's public interface), one hook into JEI's inner code (`JeiStarterMixin`, checked against JEI 15.20), the quiet update on the player's game (`ViewerRecipes`), and a helper that finds what an add-on's page is about (`Subjects`, which names no add-on).
- **Moves (the JEI adapter):** the plugin's walk through JEI (each kind of ingredient it lists, each category's pages, JEI's hide and show calls, its record of what it hides, the work spread over ticks and finished at once if a JEI screen opens), and the hook into JEI's inner code (hold its start until the server's word is in, give it the full recipe list exactly while it builds, no rebuild during the quiet update). Also one line of `Subjects` that skips JEI's own classes when it searches a page: the adapter tells the helper which classes are the viewer's own.
- **Stays in `divine_unlocks`:** the deciding, taken out of the plugin into a part that names no viewer ("does this thing exist yet?" for any ingredient: an item with what it carries, a fluid, anything else by its id; "is this page about something locked?": its slots, its own id, its subject); the quiet update (`ViewerRecipes`) as the contract any viewer follows ("a viewer is starting, has started, is stopping"; "the recipes as they are now"; "a stage opened: what to show again"); `Subjects`; the setting `quiet_viewer` in `divine_unlocks.json` (how our mod updates any viewer).
- **Switch:** `jei_viewer` (for finding problems: off, JEI shows everything). **Tests again:** the client tests (`tests/client/`: JEI's contents, the stage opening with the inventory open or closed, frame times).
- **With EMI:** an EMI adapter written against the same entry points; `divine_unlocks` unchanged.

### 3.7 The copies' portals, on Custom Portal API (`divine_worldgen` today, D-023)
- **Today:** each overworld copy has a nether-style portal: a frame of the copy's own block, lit with its item, tinted its colour, usable in any dimension. They are built on the library Custom Portal API Reforged (`cpapireforged`), called by reflection so it stays optional: without it, copies are reached with `/divineworldgen tp`. `Portals.java` registers one portal per copy with the library at mod setup (on the server and on each player's game) and lights a frame when its item is used on it.
- **Moves:** everything that knows the library: its classes and methods (the portal builder, the placer that lights a frame, the source that lights it), its mod id, and the reflection that keeps it optional.
- **Stays in `divine_worldgen`:** the copies' portals as the settings describe them (each copy's frame block, item, colour and destination), offered as an entry point, and `/divineworldgen tp`.
- **Switch:** `custom_portal_api_copies`. **Tests again:** a copy's portal built and lit, a player through it into the copy and back (the test player).

### 3.8 Not pieces
- **Terralith:** there is no code for it in our mods. It shapes the overworld through data files (its biomes, and 35 of vanilla's biomes it rewrites), and the general mechanisms built for D-025 handle it with no mod named: each dimension's terrain is built only from the data of the mods it allows (`DataStacks`), a vanilla file a mod rewrote is put back where that mod isn't allowed (`Shadows`), and a biome source with its own list of biomes, Terralith's for one, is filtered (`Layouts`). Terralith is named only in comments, as the example that led to them. Nothing moves.
- **Named only in comments, nothing to move:** Galosphere, Caverns & Chasms, Environmental (what a general mechanism handles), Waystones and Quark (what is placed in new land, D-029), YUNG's (structure placements read as vanilla's kinds), BetterNether (a weight of 0 stays 0), BetterEnd and Alex's Mobs (examples), ModernFix (a search, as other code asking for spots, D-047), Ice and Fire and Cataclysm (examples in a help text).
- **`divine_tools`, the test kit:** its client driver reads JEI's contents (`JeiProbe`) to check what the viewer shows. It never ships, and a test of JEI has to look inside JEI, so Claude's proposal is that the rule covers the mods that ship and the test kit stays as it is; the owner's call.

## 4. The entry points our mods would offer
| Entry point | In | What it answers | Used by |
|---|---|---|---|
| kept out here? | `divine_worldgen` (exists: the rules) | whether a thing (a mod's generator, a kind) is locked by a stage or left out of this dimension | 3.1, 3.2, 3.5 |
| a mod's scope | `divine_worldgen` (exists) | while a mod's code runs, a copy answers "the overworld"; can be suspended | 3.1, 3.2 |
| whose code | `divine_worldgen` (exists) | which mod's jar holds a class | 3.2 |
| how many runs | `divine_worldgen` (new, D-049) | how many times a named kind runs here, by the stage rules and the even pattern | 3.1; later 3.2 |
| the copies | `divine_worldgen` (exists, made public) | each copy's id, seed, allowed mods and what they depend on; the main overworld's left-out mods | 3.3, 3.4 |
| add files to the copies' data | `divine_worldgen` (new) | called while the copies' datapack is written | 3.3, 3.4 |
| vanilla only | `divine_worldgen` (new) | a piece of work run with no mod's additions to vanilla's layout | 3.3 |
| working for which dimension | `divine_worldgen` (new, from parts that exist) | the dimension this thread works for; on the player's game, the player's | 3.5 |
| left-out mods on the player's game | `divine_worldgen` (new, replaces a Tectonic-only flag) | which mods the player's dimension leaves out | 3.5 |
| exists yet? / page about something locked? | `divine_unlocks` (taken out of the JEI plugin) | for any ingredient or page | 3.6 (later EMI) |
| the viewer contract | `divine_unlocks` (exists, made public) | starting, started, stopping; the recipes now; a stage opened | 3.6 (later EMI) |
| the copies' portals | `divine_worldgen` (exists, made public) | each copy's portal: frame block, item, colour, destination | 3.7 |

## 5. The role of `divine_patches`, under the rule
| | Today | Under the rule |
|---|---|---|
| **Holds** | fixes and tweaks to other mods unrelated to stages: bugs, performance, memory leaks, compatibility, starting items where a mod's config can't, a mod's behaviour in one dimension | everything written for one particular mod: the same fixes and tweaks, and **adapters** that let our stage mods reach what a mod does its own way (section 3) |
| **Never holds** | progression rules | stage logic: what belongs to a stage, values by stage (those come from the design file through our stage mods, which an adapter asks) |
| **Switches** | one per fix | one per fix and per adapter part; off, the mod behaves as without us |
| **Our other mods** | general, with seven exceptions (section 3) | general, never naming a mod; they offer the entry points of section 4 |

## 6. The six gradual changes (order of work, once the owner says go)
**First:** D-050 recorded as decided; `systems/README.md`, `patches.md`, `unlocks.md`, the checklist's fourth point and `CLAUDE.md` updated; `divine_patches` built against our other mods.
Then one change at a time, each passing its tests before the next starts:
1. **Chaos Persists (3.1), with its adapter (section 2):** the "how many runs" door, the adapter with today's two hooks moved in, the six kinds. When the owner says go.
2. **Blueprint's bug fix (3.4 a):** moved as a fix with its own switch. Small, any time (it breaks today's rule too).
3. **Zeta (3.2):** when Quark is decided for the pack, or its generators need rates.
4. **The copies' libraries: TerraBlender, Blueprint's copies part and the portals on Custom Portal API (3.3, 3.4 b, 3.7):** with the copies' entry points. When copies are next worked on.
5. **JEI (3.6):** together with the EMI-or-JEI decision.
6. **Tectonic (3.5):** last, the most tangled.

## 7. For the owner
- Plants and hills: their own knobs or the spawn factor of what they release (2.4).
- Two switches for the Chaos Persists adapter, or one (2.3).
- When to start (change 1), and anything to change in the seven pieces or their order.
- Whether the rule covers only the mods that ship, leaving the test kit as it is (3.8).
