# Plan: `divine_patches` holds everything written for one mod; its first adapter, Chaos Persists' generator

> **Status:** plan, waiting on the owner; nothing built. The rule (section 1) is D-050, proposed: the owner approved its wording on 2026-12-08 ("perfect!") and decides where the six pieces in section 3 go, and so the final role of `divine_patches`, after reading this. The first adapter (section 2) is D-049: the owner chose one knob per kind, in `divine_patches` (2026-12-08).
> **Replaces:** the plan of the same day for a hook in `divine_worldgen` (its "version 1", the whole generator as one knob, was not chosen).
> **Once built:** folded into `docs/systems/patches.md`, `worldgen.md` and `systems/README.md`; this plan moves to `docs/archive/`.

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
- **`docs/systems/README.md`**, which today says the opposite ("code aimed at one mod stays with the mod it serves", naming the six pieces of section 3), and `patches.md`, the checklist's fourth point, `CLAUDE.md`'s layout line.
- **Unchanged:** a piece of code that names a mod is still an exception the owner approves (E-05); D-049 is one.
- **How the design file sees an adapter's things:** under its usual sections, by name, like any mod's things. The generator writes them into `divine_worldgen.json` as now; `divine_patches` never reads the design file.
- **Dependencies:** `divine_patches` builds against `divine_stage` and `divine_worldgen` (today it stands alone). Each adapter applies only when the mod it serves is installed; its fixes keep working on their own.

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
- **One general door in `divine_worldgen`:** "generation an adapter reports". For a named kind, in a dimension and a chunk, it answers how many times to run it: 0 or 1 for a share (chosen by the same even pattern as structures, over chunks, shifted for each name and world), the whole part and the rest of the chance above 1 (2 runs it twice), all by the same stage rules as every rate (D-044, the stage opened last wins). The values are worked out with the other rates when the rules or stages change (E-03); per call, a lookup.
- **The adapter in `divine_patches`** hooks each part of Chaos Persists' generator: the sections of `generateOres` and the Nether's ores, the crop, plant, hill and rock methods (and their Nether and End versions). Before each part runs, it asks the door: skip it, run it once, or run it again with a new random roll.
- **Everything of Chaos Persists in one place:** the adapter also takes over the two hooks `divine_worldgen` has on it today (D-028: its generator skipped where a lock keeps the mod out, its code told "the overworld" in a copy that allows it, its relight queue given the copy's real name; section 3, piece 1), so `divine_worldgen` no longer names it.
- **Switches:** two, so turning off the new part can't undo a lock: `chaospersists_generator_locks` (what D-028 does today, on) and `chaospersists_generator_kinds` (the knobs, on), beside today's `chaospersists_saving_world_freeze`.
- **What stays the mod's own:** what its plants and hills release afterwards (fewer plants and hills, fewer creatures; more, more); its own dimensions' decoration; its buildings (already ours through D-047).

### 2.4 One choice for the owner: plants and hills
Their own knobs (`.../plants`, `.../hills`, as above: each knob does one thing, and the design says what it wants), or the spawn factor of the creature they release (a stage making its mobs ten times as common would also place ten times the plants in new land, without a line of its own). Claude's pick: their own knobs.

### 2.5 Size, cost, tests
- **Size:** the door in `divine_worldgen` (small), the adapter in `divine_patches` (about ten hooks into private methods of Chaos Persists 0.9.2, plus the two moved), tests. About a day and a half.
- **Cost:** per hooked part a lookup (nanoseconds); every part skipped saves its generator's own work, which runs on the server thread.
- **Tests:** full land surveyed with no rates and with the rates, each kind counted by its blocks per chunk, part by part (T-16), about the rate; above 1, about twice; its buildings still at every kept spot, markers, buildings and `/locate` agreeing; a stage bringing a kind back in new land; the same run checked against a design claiming otherwise must fail (T-15); a counter per hook shows each one applied (E-08); the moved hooks pass their old tests again (Chaos Persists left out of the overworld: none of its blocks; a copy allowing it: as in its own world); vanilla with Chaos Persists, then the old instance's mods with Chaos Persists added (T-02).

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

## 3. The six pieces written for one mod that live elsewhere today
For the owner to place under the rule. Each: what the mod does, what our piece does, what it serves, how tangled it is, what moving it takes.

**1. Chaos Persists' generator** (`divine_worldgen`, D-028; two small hooks, about 70 lines)
- **The mod:** decorates chunks from its own code after they are made (2.1), and that code knows only the overworld, by name.
- **Our piece:** (a) skips its generator where the rules keep Chaos Persists out (a stage lock, or a dimension that leaves it out), so none of its blocks appear, not even the vanilla ores it adds; (b) in an overworld copy that allows it, tells its code "you are in the overworld" while it runs, so it generates there as in the overworld; (c) gives its relight queue the copy's real name, or the relight would go to the overworld.
- **Serves:** locks and overworld copies. **Tangled:** little (it uses `divine_worldgen`'s rules and its "which dimension is this" scope).
- **Moving it:** easy; the adapter of section 2 takes it over. **Claude's view:** move it with section 2.

**2. Quark's generators, through its library Zeta** (`divine_worldgen`, D-029; one hook, about 60 lines)
- **The mod:** Quark and the other mods built on Zeta generate through one nameless feature of Zeta's that runs each mod's "generators" (for example Quark's stone clusters).
- **Our piece:** finds which mod each generator belongs to (by the jar its code is in), skips it where that mod is kept out, and in a copy that allows the mod answers "the overworld", so Zeta's "overworld only" setting lets it through.
- **Serves:** locks and copies; later, if a design wants Quark's generators rarer by stage, the same place would give them knobs (an open end in the backlog). **Tangled:** little.
- **Moving it:** easy, like piece 1. **Claude's view:** move it when it is next touched.

**3. TerraBlender** (`divine_worldgen`, D-025; two small hooks, a helper of about 80 lines, and code in the copies' setup)
- **The mod:** the library most biome mods use to add their biomes to the overworld (BWG, for one). It adds every biome mod's "regions" to a dimension it sets up.
- **Our piece:** for an overworld copy, keeps only the regions of the mods that copy allows (and vanilla's own), so "allow BWG" doesn't also bring another mod's biomes; the copies' setup writes TerraBlender's list of which dimensions get its biomes, and reads vanilla's own biomes through it.
- **Serves:** overworld copies (D-023, D-025). **Tangled:** medium: part of how copies are written.
- **Moving it:** a general door in `divine_worldgen` for "a biome library's share of a dimension", then the copies tests again (`tools\worldgen-test.ps1 -Copies`, `-Terrain`). **Claude's view:** move with piece 4's second half, when copies are next worked on.

**4. Blueprint** (`divine_worldgen`, D-030; one hook of about 60 lines and a helper of about 85)
- **The mod:** the library behind the Abnormals biome mods (Environmental, Atmospheric), which lays their biomes out in "slices".
- **Our piece, two things:** (a) **a bug of Blueprint's own:** it walks its slices in an order that changes every time the game starts, so the same world got a different layout after each restart and new land met old land at a seam; we put them in a fixed order. (b) **For copies:** a copy's slices are laid out from the copy's seed and the overworld's name, so a mod's biomes fall where they would in its own overworld.
- **Serves:** (a) nothing of ours: a fix to Blueprint's own bug, which by D-046 belongs in `divine_patches` already, with a switch; (b) copies. **Tangled:** (a) none; (b) medium, as piece 3.
- **Moving it:** (a) easy; (b) with piece 3. **Claude's view:** move (a) soon (it breaks today's rule as well), (b) with piece 3.

**5. Tectonic** (`divine_worldgen`, D-025; a helper of about 140 lines, called from our general generation hooks, a vanilla temperature hook, a message to the client and a command)
- **The mod:** taller mountains and deeper oceans; to fit them it changes two things in code in every dimension: ocean monuments sit 30 blocks lower, and the snow line starts 128 blocks higher (its defaults).
- **Our piece:** where Tectonic isn't allowed (the main overworld, when a copy has Tectonic), it undoes both, the snow line also on the client (where rain or snow is drawn), which the server tells which dimensions leave Tectonic out.
- **Serves:** worldgen mods per dimension and copies. **Tangled:** a lot: its calls sit inside our general chunk-generation hooks, and it has a client side.
- **Moving it:** general doors in `divine_worldgen` for "a mod's shift of a structure's height or of the climate, undone per dimension", and the client message; the `-Terrain` test again. The most work of the six. **Claude's view:** move it last, or keep it with a note in the rule; the owner's call.

**6. JEI, the "quiet viewer"** (`divine_unlocks`, D-034; a JEI plugin of about 520 lines through JEI's public interface, one hook into JEI's inner code of about 40 lines tied to JEI 15.20, and the client logic of the quiet update)
- **The mod:** JEI, the recipe viewer; it rebuilds everything whenever the recipe list changes, which froze the game for 4.2 seconds at every stage opening in the old instance.
- **Our piece:** JEI follows the stages (step 3): nothing locked is listed or shown in any page, add-ons' pages included; and opening a stage doesn't rebuild JEI: it is shown every recipe once at join, and our code hides and shows quietly. A helper that finds what an add-on's page is about (`Subjects`) names no add-on: it is general already.
- **Serves:** `divine_unlocks` (what a player can look up). **Tangled:** a lot: the deciding (what is hidden, when) and the JEI part sit together.
- **Moving it:** split it: `divine_unlocks` keeps the deciding and the general helper; the JEI plugin and the hook into JEI's inner code move to `divine_patches` as "the JEI adapter". Choosing EMI later would then mean an EMI adapter, with `divine_unlocks` unchanged. The client tests again (`tests/client/`). **Claude's view:** decide it together with EMI or JEI, which is waiting on the owner.

## 4. The role of `divine_patches`, under the rule
| | Today | Under the rule |
|---|---|---|
| **Holds** | fixes and tweaks to other mods unrelated to stages: bugs, performance, memory leaks, compatibility, starting items where a mod's config can't, a mod's behaviour in one dimension | everything written for one particular mod: the same fixes and tweaks, and **adapters** that let our stage mods reach what a mod does its own way |
| **Never holds** | progression rules | stage logic: what belongs to a stage, values by stage (those come from the design file through our stage mods, which an adapter asks) |
| **Switches** | one per fix | one per fix and per adapter part; off, the mod behaves as without us |
| **Our other mods** | general, with six exceptions (section 3) | general, never naming a mod; they offer the doors adapters use |

## 5. Order of work, once the owner says go
1. D-050 recorded as decided, with where each piece of section 3 goes; `systems/README.md`, `patches.md`, the checklist and `CLAUDE.md` updated.
2. The general door in `divine_worldgen`, tested on vanilla.
3. The Chaos Persists adapter in `divine_patches` (piece 1 moved into it), tested on vanilla with Chaos Persists, then on the old instance's mods with Chaos Persists added.
4. The other pieces in the order the owner chooses. Claude's suggestion: Blueprint's bug fix first (it already belongs there), then Zeta, then TerraBlender with Blueprint's copies part, JEI with the EMI-or-JEI decision, Tectonic last.

## 6. For the owner
- Where each of the six pieces goes (section 3), and so the final role of `divine_patches` (section 4).
- Plants and hills: their own knobs or the spawn factor of what they release (2.4).
- Two switches for the Chaos Persists adapter, or one (2.3).
- When to build it.
