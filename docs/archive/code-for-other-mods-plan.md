# Plan: code for other mods, organized by D-050; the Chaos Persists knobs (D-049)

> **Archive, not current.** Built 2026-12-08, all six changes and a seventh the search found (YUNG's seven mods); what was built and how each change was tested: worklog `docs/archive/2026-12-08-code-for-other-mods.md`. How things are today: `docs/systems/README.md` (section 1, the rule and how it is organized; section 6, the index of every piece), `docs/systems/worldgen.md` (section 15, the Chaos Persists knobs; section 16, the code), `docs/systems/unlocks.md` and `docs/systems/patches.md` (their folders). Kept as the owner approved it.
>
> **Status (as it was when built):** the rule is decided (D-050, 2026-12-08, the owner: "yes! thats an excellent criteria!"), and its record is written: the rule and the index of every piece of code we have for another mod (`docs/systems/README.md`, section 1 and section 6) and the checklist's first point (`docs/workflow.md`, part 2). The owner gave the go for every change of section 5 (2026-12-08), to be built one at a time in a new session; he is asked only for an important decision that goes beyond or against this plan. **Being built since 2026-12-08**, one change at a time (worklog `docs/archive/2026-12-08-code-for-other-mods.md`): all six changes done, and a seventh found by the search for other mods' names (YUNG's mods); to be folded into the system docs and archived.
> **Replaces:** the plan of the same day that moved every piece of code written for one mod into `divine_patches` (D-050's first proposal), and before it the plan for one hook on Chaos Persists' generator.
> **Once done:** the Chaos Persists knobs are folded into `docs/systems/worldgen.md` (section 15) and each mod's document says where its folders are; this plan moves to `docs/archive/`.

## 1. The rule (D-050, decided)
One question decides where code for another mod goes: **would we want it even if our progression didn't exist?**
- **Yes:** it fixes or tweaks that mod for its own sake (its bug, its performance, two mods clashing, starting items its config can't remove, its behaviour in one dimension). It goes in `divine_patches`, with a switch (D-046).
- **No:** it exists so one of our features works with that mod (copies with a biome library, locks and rates reaching a mod's own generator, the recipe viewer). It goes in the mod that owns that feature, in a folder named after the other mod. A library a feature is built on (the copies' portals on Custom Portal API, the viewer on JEI) is part of that feature, and goes the same way.
- **Either way:** our general code never names a mod; code for another mod holds no stage logic (it reports what the mod does and asks our general code what to do); every hook shows that it applied (a log line or a counter) and a test covers it; and it has a row in the index, with the version it was checked against.

## 2. The organization
- **One folder per other mod, in the mod whose job it serves:** `divine_worldgen/compat/chaospersists`, `.../zeta`, `.../terrablender`, `.../blueprint`, `.../tectonic`, `.../customportalapi`; `divine_unlocks/compat/jei`; and in `divine_patches`, its fixes the same way (`fixes/chaospersists`, `fixes/blueprint`). A folder holds everything that knows that mod: its hooks into the mod's code, the hooks on vanilla code that exist only because of it, the reading of its files and settings, and its commands.
- **The general code doesn't call a folder by name.** Where the general code needs a mod's help (writing the copies' data, building vanilla's biome layout without any mod's additions), each folder adds itself to a short list when its mod is installed, and the general code goes through the list. Where a folder needs the general code (the rules, the copies, the rates, which dimension the thread works for), it calls it directly: inside one mod, with no connection points between our mods.
- **A search proves it:** another mod's name found in code outside its folders (comments and help texts that use it as an example aside) is a mistake. Run when a mod's code changes; the checker (step 7) can take it over.
- **The index** (`docs/systems/README.md`, section 6): one row per piece: the mod, what we have for it, its kind, where it is, the version it was checked against, its test. When a mod updates, its rows are the checklist (the listed tests again); when a mod leaves the pack, its folders go and its rows move to the archive.
- **Switches:** the fixes in `divine_patches` have one each (D-046). Code for one of our features has none of its own: it is that feature, for that mod, and the design file says what the feature does (for the Chaos Persists knobs, a rate of 1 leaves the generator as the mod makes it).
- **The test kit** (`divine_tools`) never ships and stays outside the rule: testing a mod means looking inside it (its client driver reads JEI's contents).

## 3. Today's code, and what changes
From the search of all our mods' code on 2026-12-08 (the index has every row):

| Piece | Kind | Today | What changes |
|---|---|---|---|
| Chaos Persists: a stopping world's freeze (D-046) | fix | `divine_patches` | into `fixes/chaospersists` |
| Chaos Persists: its generator kept out by locks, "the overworld" in a copy, its relight's real name (D-028) | compatibility | `divine_worldgen`, two hooks among the general ones | into `compat/chaospersists` |
| Chaos Persists: its generator's kinds by stage (D-049) | compatibility | planned | built in `compat/chaospersists` (section 4) |
| Zeta: Quark's generators kept out, "the overworld" in a copy (D-029) | compatibility | `divine_worldgen`, one hook | into `compat/zeta` |
| TerraBlender: a copy gets only its allowed mods' biomes (D-025) | compatibility | `divine_worldgen`: three hooks, a helper, part of the copies' setup | into `compat/terrablender`, the copies' setup reaching it through the list |
| Blueprint: its slices in a fixed order, the same layout after a restart | fix | `divine_worldgen` | **moves to `divine_patches`** (`fixes/blueprint`), with a switch |
| Blueprint: a copy's slices laid out like the overworld's (D-030) | compatibility | `divine_worldgen`: the same hook, a helper | into `compat/blueprint`, split from the fix |
| Tectonic: its monument depth and snow line undone where it isn't allowed (D-025) | compatibility | `divine_worldgen`: a helper, three hooks on vanilla code, calls inside the general generation hooks, a message to the player's game, a command | into `compat/tectonic`; the general hooks stop calling it and record which dimension the thread works for, which the folder reads; the message to the player's game names the mods its dimension leaves out, for any mod |
| JEI: nothing locked shown, no rebuild at a stage opening (D-034) | library (the viewer) | `divine_unlocks`: its plugin in `compat/`, one hook into JEI's inner code, one line of the general `Subjects` | into `compat/jei` with its hook; `Subjects` told by the folder which classes are the viewer's own |
| Custom Portal API: the copies' portals (D-023) | library | `divine_worldgen` (`Portals`) | its calls to the library into `compat/customportalapi`; the portals' settings stay general |

Chaos Persists' buildings follow the structure rules with no code of its own (D-047), and Terralith has none: the general mechanisms of D-025 handle it.

## 4. The Chaos Persists knobs (D-049), in `divine_worldgen`

### 4.1 Why it needs code of its own
Chaos Persists (a remake of OreSpawn, made the old way) generates most of its things from its own code, not through the game's generation: it queues every finished chunk and decorates it later from its own server-tick handler, a few chunks per tick within a time budget (in its own dimensions it puts off chunks far from players until one comes near), through `ChaosWorld.onServerTick` → `runChunkWorldGen` → `generate`, and remembers which chunks it has done. Read in its code (0.9.2):

| Where | What `generate` places |
|---|---|
| overworld, surface | crops (strawberries, corn, tomatoes, vegetables); plants that release butterflies, moths, fireflies and mosquitos; ant and termite hills, which release ants and termites; rocks in rivers, windswept hills and deserts; its 13 overworld buildings at their spots |
| overworld, underground | its ores (uranium, titanium, amethyst, salt, ruby), extra vanilla ores, ores that hold its creatures' eggs |
| Nether | mosquito plants, ant hills, ores |
| End | ant hills; its four buildings at their spots |
| its own dimensions | their whole decoration (trees, ores, lakes, buildings) |

The plants and hills release their creatures themselves, on block ticks, straight into the world: not through the spawn lists. Its buildings already follow our structure rules (D-047). No general way reaches the rest: it puts nothing in the biomes' feature lists (its 74 biome changes only add mobs), it asks the game nothing before placing, and refusing its blocks wherever they land (what a lock does, D-027) can't make it rare: the mod is open, players place its blocks too, and a rate must keep or drop whole things only while its generator runs, which only its own code knows. Its settings (`chaospersists.cfg`) only switch things on or off for the whole world, or set whole numbers of ore veins: no rarity, no stages.

### 4.2 The kinds and their names
| Name in the design file | What it covers |
|---|---|
| `chaospersists:generator/ores` | its five ores and the extra vanilla ores it adds, in the overworld and the Nether |
| `chaospersists:generator/egg_ores` | the ores that hold its creatures' eggs |
| `chaospersists:generator/crops` | strawberries, corn, tomatoes, vegetables |
| `chaospersists:generator/plants` | the plants that release butterflies, moths, fireflies and mosquitos |
| `chaospersists:generator/hills` | the ant and termite hills |
| `chaospersists:generator/rocks` | its rocks |

Written under `features:` like any feature, from the start or under a stage, limited to biomes or dimensions. The mod-wide rule (`chaospersists: 0.01`, as the playtest design already says) covers every kind at once, and a more precise rule wins within a stage (`chaospersists:generator/crops: 1` keeps its crops while the rest stays rare). Its buildings stay under `structures:`. Its own dimensions' decoration is left out of this first version (a design about them can ask for it).

### 4.3 How it works
- **In the general code of `divine_worldgen`, one new answer:** "how many runs". For a named kind, in a dimension and a chunk, how many times to run it: 0 or 1 for a share (chosen by the same even pattern as structures, over chunks, shifted for each name and world), the whole part and the rest of the chance above 1 (2 runs it twice), by the same stage rules as every rate (D-044: the stage opened last wins). Worked out with the other rates when the rules or stages change (E-03); per call, a lookup. It names no mod: any folder can ask it for its kinds.
- **In `compat/chaospersists`:** a hook on each part of its generator (the sections of `generateOres` and the Nether's ores, the crop, plant, hill and rock methods, and their Nether and End versions). Before a part runs, the hook asks the answer: skip it, run it once, or run it again with a new random roll. The two hooks of D-028 move in beside them, so everything we have for Chaos Persists' generator is in one folder.
- **What stays the mod's own:** what its plants and hills release afterwards (fewer plants and hills, fewer creatures; more, more), its own dimensions' decoration, and its buildings (ours already, through D-047).

### 4.4 Plants and hills: their own knobs
Decided by the owner (2026-12-08: "lets go with your pick"): `.../plants` and `.../hills` are knobs of their own, each doing one thing, and the design says what it wants. They don't follow the spawn factor of the creature they release (with that, a stage making its mobs ten times as common would also place ten times the plants in new land, without a line of its own).

### 4.5 Size, cost, tests
- **Size:** the "how many runs" answer (small), about ten hooks into private methods of Chaos Persists 0.9.2, the two moved hooks, tests. About a day.
- **Cost:** per hooked part, a lookup (nanoseconds); every part skipped saves its generator's own work, which runs on the server thread.
- **Tests:** full land surveyed with no rates and with the rates, each kind counted by its blocks per chunk, part by part (T-16), about the rate; above 1, about twice; its buildings still at every kept spot, markers, buildings and `/locate` agreeing; a stage bringing a kind back in new land; the same run checked against a design claiming otherwise must fail (T-15); a counter per hook shows each one applied (E-08); the moved hooks pass their old tests again (its index rows); vanilla with Chaos Persists, then the old instance's mods with Chaos Persists added (T-02).

### 4.6 The checklist (`docs/workflow.md`, part 2)
1. **Who owns it:** by D-050's question, no (it exists for our rates): `divine_worldgen`, `compat/chaospersists`.
2. **Turned up by the owner's playtest:** options reported, the owner chose this (E-14); built only on his go.
3. **Least code first:** its settings can't give rarity or stages.
4. **General before specific:** no general way reaches it (4.1); the new answer is general, the hooks are the approved exception (D-049).
5. **Decided early:** values worked out when the rules or stages change; per call a lookup.
6. **The player notices nothing; vanilla stays vanilla:** only Chaos Persists' own generation changes.
7. **Cost:** as above; measured with the survey, on vanilla and on the large pack.
8. **Another mod's code:** hooks into its private methods, tied to 0.9.2; each optional, so a test shows each applied.
9. **Tests:** as above.
10. **Docs:** `worldgen.md`, the index, D-049, backlog, worklog.

## 5. The gradual changes
The owner gave the go for all six (2026-12-08), in this order, in a new session. One at a time, each passing the tests in its index rows before the next starts; nothing changes for the player but the knobs (change 2) and the Blueprint fix's switch (change 1).
- **Done (2026-12-08):** the rule (D-050), the index, the checklist's first point.
1. **Blueprint's restart fix to `divine_patches`** (`fixes/blueprint`, with its switch), and `divine_patches`' own fix into `fixes/chaospersists`. Small, any time. **Done 2026-12-08** (`docs/systems/patches.md`; worklog `docs/archive/2026-12-08-code-for-other-mods.md`).
2. **Chaos Persists:** its folder in `divine_worldgen` with the D-028 hooks moved in, and the knobs (section 4). **Done 2026-12-08** (`docs/systems/worldgen.md`, section 15).
3. **Zeta's folder.** **Done 2026-12-08.**
4. **The copies' libraries:** **Done 2026-12-08.** TerraBlender, Blueprint's copies part and Custom Portal API into their folders, with the list the copies' setup goes through.
5. **JEI's folder** **Done 2026-12-08.** in `divine_unlocks`, with its hook and `Subjects` told the viewer's classes. Any time: it doesn't wait on the EMI-or-JEI decision (the owner leans to JEI, 2026-12-08); were EMI ever chosen, its folder would sit beside JEI's and `divine_unlocks` wouldn't change.
6. **Tectonic:** **Done 2026-12-08.** its folder, and its calls taken out of our general generation code. Last, the most tangled.

## 6. For the owner
Nothing left to decide: the go is given for every change, and plants and hills have their own knobs (4.4). The owner is asked only for an important decision that goes beyond or against this plan; a run that goes wrong (low memory, a crash, a hang) is restarted or worked around without asking (his permission, 2026-12-08). At the end, his playtest of the knobs in the dev client.
