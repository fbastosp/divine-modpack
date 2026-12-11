# Our four mods against the code principles: the audit, and the refactors proposed

> **Status:** built: all eleven refactors, 2026-12-10 and 11, on the owner's go for the whole run (section 5.1: one line per step; 5.2: each step as built, with its tests; 4.6: what became of each finding). Two points wait on the owner (section 5.3 and D-055); once he has read them this plan moves to `archive/` · **Updated:** 2026-12-11
> **Scope:** `divine_stage`, `divine_unlocks`, `divine_worldgen` and `divine_patches` read against `docs/guides/code-principles.md`: what already follows it, what doesn't, how much each gap matters, and the refactors proposed, in order, with their cost. Also the scan of the old instance's mods for hooks on the same game methods as ours, which intake reuses.
> **Read when:** deciding which refactors to do and when; before refactoring any of the four mods; at intake, for the list of game methods our mods hook (section 2).
> **Code:** `mods-src/` at commit `1b88e42` · **Principles:** `docs/guides/code-principles.md` (`C-##`) · **Decisions:** D-051 to D-054 (the principles, MixinExtras, hooks that prove they apply, unit tests); D-040, D-046, D-050.
> Once refactors are built, what they change goes into each mod's document (`systems/<name>.md`) and this plan moves to `archive/` (`docs/README.md`).

## 1. In short
**Outcome (2026-12-11).** All eleven refactors of section 5 are built, each tested and committed (section 5.1 has one line per step, 5.2 the details). The three findings this audit made by reading were all confirmed by running, each by a test written first: the client did write the server's stage state in single player (S-1), a locked potion was brewable while JEI rebuilt (U-2), and ends of paired hooks were skipped, though with YUNG's mods alone and not in the old instance, where the order of the mods' hooks happens to be the safe one (W-1). What became of every finding: section 4.6. Two things wait on the owner: a limit of the hook check found on the way (X-5, section 5.3) and whether he wants more than the net chosen for the potion recipes (D-055). The rest of this section and sections 2 to 4.5 are the audit as written on 2026-12-09, before any change.

**The code is in good shape.** It is careful about cost where the game spends its time (a check on every block placed costs 14.5 ns; loot rolls read a mark worked out in advance), the data other threads read is published as finished snapshots, every class says what it is for and which decision it carries out, failures are kept to the part that failed and the log says what applies instead, no hook replaces a whole method, and our general code names no other mod (D-050). Most of the guide's principles are already followed; the gaps are few, and each has a known fix.

**What needs work, most important first:**
1. **In single player, the client side rewrites two things the built-in server uses** (C-02): the list of open stages, and the potion recipes. Possible effects: for a moment after a stage opens the server can see it as closed; and while the recipe viewer builds (about 9 s when joining with the large pack's mods, again after `/reload`), the server holds every potion recipe, so a brewing stand working then could brew a locked mod's potion. Found by reading the code, not seen in play.
2. **Some of `divine_worldgen`'s hooks open a "this thread is now doing X" note at a method's start and close it at its end** (C-06). Seven of YUNG's mods cancel one of those methods at its start, which skips our close. One of the notes already has a guard for exactly this; the others don't. Possible effects, in long sessions with YUNG's mods: an overworld copy may stop answering "the overworld" to its allowed mods on some threads, and every "which dimension is this?" in the game gets slower. Found by reading; a test comes first.
3. **Hooks that can stop working without anyone noticing** (C-18, C-19): `divine_unlocks`' hooks on vanilla are allowed to not apply (the other mods' hooks must), and the Chaos Persists fix hooks a name its compiler made up, which changes with any rebuild of Chaos Persists. A new mod or an update could switch a lock or a fix off silently.
4. **Two of our three network channels accept a different build of our mods** (C-14); the third shows how to fix them.
5. **Small things:** the Mixin settings name an older Mixin than we build with, versions are never raised and build plugins aren't pinned, some test-only code ships inside `divine_worldgen`, and some readability.

**The plan** (section 5): first make the three "found by reading" problems measurable and test them (about half a session), then fix what the tests confirm, make silent failures loud, and tighten the channels; the rest is tidying. The owner decided the principles behind it on 2026-12-09 (MixinExtras, D-052; hooks that prove they are in place, D-053; unit tests, D-054); one choice is still his: the potion recipes during the viewer's build (step 6).

## 2. How the audit was made
- **Read:** all 120 Java files of the four mods (13,485 lines), their 10 Mixin settings files, `build.gradle`, `gradle.properties` and `mods.toml`, at commit `1b88e42` (2026-12-09). Nothing was run in game: every finding is from reading our code and other mods' jars, and the ones marked **not reproduced** need a test before a fix (T-08, R-02).
- **Hooks counted** (C-17):

| Mod | `@Inject` | `@Redirect` | `@Overwrite` | `@ModifyVariable` / `@ModifyArg` | accessors, invokers | `@Pseudo` | `require = 0` | default `require` in its settings |
|---|---:|---:|---:|---:|---:|---:|---:|---|
| `divine_stage` | 0 | 0 | 0 | 0 | 0 | 0 | 0 | (no hooks) |
| `divine_unlocks` | 9 | 9 | 0 | 0 | 1 | 1 | 3 | **0** (general), 0 (`compat/jei`) |
| `divine_worldgen` | 73 | 11 | 0 | 6 / 1 | 6 | 8 | 39 | 1 (general and every folder) |
| `divine_patches` | 1 | 1 | 0 | 0 | 0 | 2 | 2 | 1 (each folder) |

- **The overlap scan** (C-17, C-19; reused at intake): which mods of the old instance (180 jars) hook the same game methods as ours. Each jar's mixin classes were searched for the names of the methods our hooks target; a hit was then read with `javap -v` to see the kind of hook. **22 overlaps in 15 mods:**

| Game method we hook | Mods that hook it too | What it means for us |
|---|---|---|
| `ChunkGenerator.tryGenerateStructure` | YUNG's Better Desert Temples, Jungle Temples, Mineshafts, Nether Fortresses, Ocean Monuments, Strongholds, Witch Huts; Structurify (not used, D-048) | YUNG's cancel it at its start to switch vanilla structures off (`@Inject(at = HEAD, cancellable = true)`, read in Better Strongholds 4.0.3): our close at its end can be skipped (finding W-1) |
| `EnchantmentHelper.getAvailableEnchantmentResults` | Quark (`@ModifyReturnValue`, MixinExtras), MoreJS and Soulbound (`@Inject` at its end, cancellable) | no clash with our `@Redirect` inside it (the absence tests pass with them); a locked mod adding an enchantment at the end would bypass our filter: watch for it when such mods are in the pack |
| `Villager.updateTrades` | Blue Skies, Majrusz's library, MoreJS | ours runs at its end: no clash seen |
| `ChunkGenerator.applyBiomeDecoration` | BCLib, Redirected | ours opens and closes a note there (W-1 applies if either cancels it) |
| `StructureCheck.checkStart` | ModernFix | its faster structure search; our rates test passes on the old instance with it |
| `ChunkGenerator.getMobsAt` | Citadel | no clash seen |
| `Biome.getTemperature` (and ModernFix's removal of its cache) | Thermoo (Frostiful's library); ModernFix overwrites it | our Tectonic snow-line hook works with both: the `-Terrain` test passes on the old instance |
| `StructurePlacement.isStructureChunk`, `ChunkGenerator.findNearestMapStructure` | Structurify, Structure Gel | no clash seen (D-047's tests pass) |

  The game methods our mods hook, for the next scan: `tryGenerateStructure`, `createStructures`, `createState`, `applyBiomeDecoration`, `getMobsAt`, `findNearestMapStructure` (`ChunkGenerator`); `isStructureChunk` (`StructurePlacement`); `checkStart` (`StructureCheck`); `placeWithBiomeCheck`, `placeWithContext` (`PlacedFeature`); `place` (`ConfiguredFeature`); `spawnMobsForChunkGeneration` (`NaturalSpawner`); `setBlock`, `addFreshEntity` (`WorldGenRegion`); `setBlockState` (`LevelChunk`); `dimension` (`Level`); `tick` (`ServerLevel`); `getTemperature`, `getHeightAdjustedTemperature` (`Biome`); `expand`, `expandTag`, `getRandomItems`, `getRandomItemsRaw`, `fill` (loot entries and tables); `modifyLoot` (`ForgeHooks`); `getAvailableEnchantmentResults` (`EnchantmentHelper`); `updateTrades` (`Villager`); `setTradingPlayer` (`AbstractVillager`); `sendMerchantOffers` (`ServerPlayer`). How a jar was scanned (Git Bash; the scan is a candidate tool, R-11):
  ```bash
  # every class under a "mixin" path of the jar, joined, split into words; then look for each method name
  unzip -Z1 "$JAR" | grep -iE 'mixin.*\.class$' | tr '\n' '\0' | xargs -0 unzip -p "$JAR" | tr -c '[:alnum:]_' '\n' | sort -u | grep -xE 'tryGenerateStructure|applyBiomeDecoration|getAvailableEnchantmentResults'
  ```

## 3. Scorecard
"Follows" means no gap found; an id points to section 4.

| Principle | `divine_stage` | `divine_unlocks` | `divine_worldgen` | `divine_patches` |
|---|---|---|---|---|
| C-01 client code behind a client door | follows | follows | follows (`EraClient` outside `client/`: W-4) | n/a |
| C-02 the client writes no server state | **S-1** | **U-2** | follows (`LeftOut` keeps client state apart) | n/a |
| C-03 threads stated | partly | partly | partly (the generation hooks say it; most others don't) | partly |
| C-04 snapshots for shared data | follows | follows | follows | follows |
| C-05 no locks on hot paths | S-3 (minor) | follows | follows (`SpawnFilter` is the model) | n/a |
| C-06 "enter" always undone | n/a | follows | **W-1** | n/a |
| C-07, C-08 events, cleared at server stop | follows | follows | follows | follows |
| C-09 data before code | follows (hidden advancements) | follows | follows | n/a |
| C-12 settings checked, last good kept | follows | follows | follows | follows |
| C-13 shared settings from the server | follows (rules sent) | follows | W-6 (portals) | n/a |
| C-14 channel version checked | **S-2** | **U-3** | follows (`EraNetwork`) | n/a |
| C-15 messages one way, bounded | follows | follows | follows (one list count uncapped, server to client: W-4) | n/a |
| C-17 no overwrite; redirects justified | follows / 0 | 9 redirects (U-1) | 11 redirects (W-2) | 1 redirect (P-2) |
| C-18 sturdy targets | follows | follows | follows (an anonymous vanilla class, fixed in 1.20.1) | **P-1** (a lambda) |
| C-19 hooks prove they apply | n/a | **U-1** | follows (must-apply on vanilla; folders log "applies" and count) | **P-1** |
| C-20 other mods' hooks optional, versioned | n/a | follows | follows | follows |
| C-21 `divine$` prefix | n/a | follows | follows | follows |
| C-22 Mixin settings complete | n/a | X-1 | X-1 | X-1 |
| C-23 to C-26 hot paths, measured, allocation, caches | follows | follows | follows (exemplary; nits in W-4) | follows |
| C-27, C-28 no mod named; fallbacks | follows | follows | follows | follows |
| C-31 to C-33 failures isolated, nothing swallowed | follows | follows | follows | follows |
| C-34, C-35 tests; unit tests | follows; none | follows; none | follows; none | follows; none |
| C-38 versions pinned and real | X-2 | X-2 | X-2 | X-2 |
| C-39 packages, size, names | follows | U-5 (one large class) | W-3 (test code ships), W-4 | follows |
| C-40 javadoc on every class and hook | follows | follows | follows | follows |

## 4. Findings, mod by mod
Severity: **high** (a player could meet it, or a lock could fail), **medium** (correctness in rare cases, or a silent failure our tests wouldn't catch), **low** (robustness, upkeep), **nit** (readability).

### 4.1 `divine_stage` (9 files, 1,234 lines)
**Follows the guide:** the open stages and the rules are immutable snapshots swapped in one write, readable from any thread (C-04); every follower is called inside its own `try` and a failure is logged (C-31); the state is forgotten when the server stops (C-08); the settings are checked (names, duplicates, unknown requirements) and a broken file keeps the previous stages (C-12); a stage's trigger is a hidden advancement written as a datapack, so the game tracks it at no cost (C-09); the message to clients goes one way and caps every count it reads (C-15); the client-only class is reached only through `DistExecutor` (C-01); every class has a javadoc with its decisions (C-40).

| Id | Finding | Severity | Where |
|---|---|---|---|
| **S-1** | **In single player the client thread writes the server's rules and open stages.** The handler of the stages message calls `Content.setRules` and `Content.setOpen`; in single player `Content` is one static object shared by the built-in server and the client. When stages open in a chain (a stage that was waiting opens right after the one it required, in the same call), the client handles the first message after the server has already set both, and sets back the first set until the second message is handled: for that moment the server, and world generation threads, see the second stage as closed. Every message the client handles also raises `Content.version()`, so the server's caches keyed by it are worked out again. **Not reproduced.** | medium | `StageNetwork.java:91-92` |
| **S-2** | The channel accepts any version on both sides (`v -> true`), and the mods say `displayTest = "IGNORE_ALL_VERSION"`: a game with another build of `divine_stage` joins and may misread the message (the followers' parts are raw bytes). | low | `StageNetwork.java:104` |
| S-3 | `Content.locked(Item)` takes a lock on every call (cheap when nobody else holds it); the set of items never changes after start-up, so the answer for every item could be worked out once per change of rules or tags and read without a lock. | nit | `Content.java:122-137` |
| S-4 | Readability: full class names written inline (`java.util.concurrent.ConcurrentHashMap`, `net.minecraft.nbt.*`), several statements on one line (`Content.setRules`), a stray javadoc above `State`. | nit | `Content.java` |
| S-5 | The settings are read by hand with Gson; a codec would name the bad field (C-10). The generator checks the file first (D-041), so this is a second line of defence. | nit | `StageConfig.java` |

### 4.2 `divine_unlocks` (32 files, 4,053 lines)
**Follows the guide:** loot rolls read a mark set on each entry when the stages change, so a roll costs no more than with no rules (C-23); every reach into Forge's or JEI's internals has a fallback that is logged (`ForgeHooks.lootContext`, `ForgeInternalHandler`, JEI's hidden record: C-28, E-08); each part of step 4 fails on its own and the log says the fallback ("the net after the roll stays": C-31); the server-stop handler forgets everything (C-08); caches are keyed by the objects they describe with weak keys (`Recipes`) or cleared at each change (C-26); client code sits in `client/` and the JEI folder, reached through `DistExecutor` (C-01); every hook has a javadoc saying what it does and when; the JEI hook logs the first time each part applies (C-19).

| Id | Finding | Severity | Where |
|---|---|---|---|
| **U-1** | **Its hooks on vanilla are allowed to fail silently** (`"defaultRequire": 0`), unlike `divine_worldgen`'s. Most are `@Redirect`s at busy spots (a loot entry's "can I run", tag entries, the five `getRandomItems` calls, Forge's loot modifiers, the enchanting table's choice, enchanted loot, the librarian's book). If a mod added later overwrites or redirects one of them, our hook doesn't apply, a locked thing comes out, and nothing says so until an absence test is run again. Today the overlap scan finds no such clash, and the absence tests pass on the old instance. | medium | `divine_unlocks.mixins.json:25`; `mixin/` |
| **U-2** | **In single player the client rewrites the server's potion recipes.** The game keeps them in two static lists, shared in single player. (a) When the stage message arrives, the client calls `Brewing.apply()`, which empties and refills those lists in place while the server may be reading them in a brewing stand's tick (an error in that tick, or a brew reset). (b) While the recipe viewer builds (quiet viewer), `viewerBuilding(true)` puts every potion recipe, locked ones included, into those same lists until JEI finishes: about 9 s at joining with the large pack's mods, again after `/reload`. During that time the built-in server can brew a locked mod's potion. **Not reproduced.** | medium (b), low (a) | `UnlocksNetwork.java:88`, `client/ViewerRecipes.java:129`, `Brewing.java:76-89` |
| **U-3** | The channel accepts any version (as S-2). | low | `UnlocksNetwork.java:49` |
| U-4 | Two exceptions ignored without a log (the code that records whose code built a loot entry, and a loot modifier's serializer name): right as fallbacks, but a one-time log would show it happened (C-32). | nit | `Loot.java:127-128`, `Loot.java:350` |
| U-5 | `Loot` does five jobs in 479 lines (marks, tags, modifiers, stand-in tables, recording); its sections keep it readable; splitting out the stand-in tables is optional (C-39). | nit | `Loot.java` |

### 4.3 `divine_worldgen` (74 files, 7,984 lines)
**Follows the guide, often as the model for it:** the check on every block placed in the live world remembers its answer per dimension, times one call in 1024 because the clock costs as much as the check, and counts with `LongAdder` (C-23 to C-25); "which dimension is this?" reads one flag before anything else; the per-thread notes are reused arrays, so a call allocates nothing; the rates' tables are built under one lock, published whole and only read afterwards (C-04); `SpawnFilter` builds a list outside its map's lock "because it may run other mods' code" (C-05); `EraNetwork` checks its version and raised it with a note when the format changed (C-14); the client keeps its own copy of what its dimension leaves out (C-02); each folder for another mod registers itself, logs the first time each hook applies in a dimension and counts what it did (C-19, C-27); a broken settings file keeps the previous rules (C-12); hooks on vanilla must apply (`"defaultRequire": 1`).

| Id | Finding | Severity | Where |
|---|---|---|---|
| **W-1** | **"Enter" and "exit" made of two hooks, at a method's start and its end.** At `tryGenerateStructure` the start hook records the dimension being worked for (`WorkingFor`), the dimension whose pools are read (`ModScope` layout) and a scope frame (`ModScope.enterScope`); `applyBiomeDecoration`, `createState`, `createStructures`, `ConfiguredFeature.place` and `ServerLevel.tick` have pairs too. When another mod cancels the method at its start after ours ran, or the method throws, the end never runs. **In the old instance seven of YUNG's mods cancel `tryGenerateStructure` at its start** (section 2). `WorkingFor` already guards against it for structure placement ("another mod cancelled it after it began"), and the server thread's scope frames are cleared at each server tick; the worker threads' frames and the layout note are never cleared. Each skipped end leaves a frame; past the 16 frames a thread keeps, new scopes aren't recorded (an overworld copy may stop answering "the overworld" to an allowed mod's code on that thread), and the count of open scopes may stay above zero (then every `Level.dimension()` call in the game takes the slower path). Whether our start hook runs before or after YUNG's, and whether our end hook also covers the early return their cancel adds, depend on the order Mixin applies the hooks, which nothing guarantees; that `WorkingFor` needed its guard says an end was skipped at least once. **Not reproduced.** | high if confirmed | `mixin/ChunkGeneratorMixin.java:89-101, 113-118`; `mixin/ConfiguredFeatureMixin.java:46, 51`; `ModScope.java:172, 220`; `WorkingFor.java:54` |
| W-2 | 11 `@Redirect`s on vanilla calls (a feature run's `forEach`, the spawn pick's list, `Level.dimension`'s field, a structure's biomes, ...). With `"defaultRequire": 1` a clash stops the boot test, so nothing fails silently; with MixinExtras most can chain instead of clash (D-052). | low | `mixin/` |
| W-3 | Test-only code ships in the mod: `Survey` (383 lines), `RatesDump` (185), the survey, snapshot and compare commands, and test flags read in hot paths (a `volatile` read each). It costs nothing measurable; keeping it in a package of its own would make the mod's real code easier to find (C-39). | low | `Survey.java`, `RatesDump.java`, `DivineWorldgen.java` |
| W-4 | Readability and small things: full class names inside hooks (`divine.worldgen.Rates.xxx`), a misindented block (`ConfiguredFeatureMixin`), `Direction.values()` and similar copied per call on slow paths, `EraClient` outside a `client` package, one list count read from the network without a cap (`EraNetwork`, server to client). | nit | various |
| W-6 | The copies' portal settings are read from the settings file on the server and on each client, which must match (`systems/worldgen.md`, section 10). They are registered at start-up, before any connection, so they can't simply come from the server; the server could tell the client its settings at joining and a difference be logged (C-13). | low | `Portals.java` |
| W-5 | (no gap) ModernFix replaces `Biome.getTemperature` to drop vanilla's cache; our Tectonic hook acts at that method's start. They work together today (the `-Terrain` test passes on the old instance with ModernFix); worth a line in the index row for Tectonic. | info | `compat/tectonic/mixin/BiomeMixin.java` |

### 4.4 `divine_patches` (5 files, 214 lines)
**Follows the guide:** the general class names no mod, and each folder declares its fix from an annotation Forge finds by itself (C-27); the switches file is written when missing, gains new switches, warns on unknown ones and leaves every fix on if broken (C-12); hooks into other mods are `@Pseudo`, `remap = false`, `require = 0`, `divine$`-prefixed, with a javadoc saying what goes wrong, how it was found, the switch and the version (C-20, C-21, C-40); the Blueprint fix logs when it runs.

| Id | Finding | Severity | Where |
|---|---|---|---|
| **P-1** | **The Chaos Persists fix hooks a compiler-made name** (`lambda$relightLoadedChunk$804`). Any rebuild of Chaos Persists renumbers it; with `require = 0` the fix then silently stops applying, and since it logs only when it acts (a stopping server), a normal start can't show it is in place (C-18, C-19, D-050). | medium | `fixes/chaospersists/mixin/ChaosPersistsSavingWorldMixin.java:23` |
| P-2 | That hook is a `@Redirect` of `MinecraftServer.execute` inside Chaos Persists: a clash only if another mod redirects the same call (unlikely); `@WrapOperation` would chain. | low | same |
| P-3 | (no gap; design note) A switch turns a fix's effect off but its hook stays applied (`systems/patches.md`, section 4), where ModernFix removes the hook. With optional hooks this is safe, and both fixes check their switch before doing anything that could fail. | info | `DivinePatches.java` |

### 4.5 Across all four
| Id | Finding | Severity |
|---|---|---|
| X-1 | Every Mixin settings file says `"minVersion": "0.8"`; we build against Mixin 0.8.5, and Mixin's own advice is to name that version (C-22). `divine_unlocks`' general file says `"defaultRequire": 0` (U-1). | low |
| X-2 | Build and versions: the Mixin build plugin is `0.7.+` and ForgeGradle `[6.0,6.2)` (a build tomorrow can differ from today's); every mod is still `1.0.0`, and `divine_unlocks` and `divine_worldgen` depend on `divine_stage` `[1.0.0,)` (C-38). | low |
| X-3 | No unit tests anywhere: everything is tested through the game (our tools). Pure logic (rule matching, which stage wins, the even pattern of D-045, the rates' runs) would be checked in seconds by small tests (C-35, D-054). | low |
| X-4 | Thread notes (C-03): the world generation hooks say which threads run them; most other public methods don't. Adding a line when a class is next touched is enough. | nit |

### 4.6 What became of each finding (2026-12-11)
| Id | Outcome | Step |
|---|---|---|
| S-1 | **confirmed by a test, fixed**: the client keeps only its own copy of the open stages when the server is this game's own | 1, 2 |
| S-2, U-3 | fixed: both channels refuse another version and accept a side without the mod. A refusal between two real builds wasn't tested | 5 |
| S-3, S-4 | done: no lock on item lookups; `Content` tidied | 9 |
| S-5 | left: the settings are still read by hand (the generator checks the file first) | |
| U-1 | fixed: `divine_unlocks`' vanilla hooks must apply, and no hook of ours owns a call any more | 4, 7 |
| U-2a | not seen as an effect (the client's rebuild never found anything to change); the call is removed in single player all the same | 1, 2 |
| U-2b | **confirmed by a test**; a net at the end of every brew keeps locked potions from coming out (D-055, picked by Claude on the owner's delegation). The client still rewrites the lists while the viewer builds: known, in D-055 | 1, 6 |
| U-4 | done: both fallbacks log once | 9 |
| U-5 | left as it is | |
| W-1 | **confirmed by a test** with YUNG's mods on vanilla (not in the old instance, by the luck of its hook order); fixed: one wrapper per note | 1, 3 |
| W-2, P-2 | done: no `@Redirect` left | 7 |
| W-3 | not done, on purpose (29 internal members would become public); said in the two classes | 9 |
| W-4 | done | 3, 8, 9 |
| W-5 | no gap; the overlap scan now says it in its report (a method replaced by ModernFix and Radium that we hook only at its start) | 11 |
| W-6 | done: the server tells a joining client its portal settings and a difference is logged. Between two real files only its wording is tested | 8 |
| P-1 | stays (no sturdier spot exists); said in the code, the index and `patches.md`, and the hook is proved under the hook check with Chaos Persists 0.9.2 | 4 |
| P-3 | unchanged (a design note) | |
| X-1, X-2 | done | 4, 8 |
| X-3 | done: 30 unit tests in three mods | 10 |
| X-4 | done for the classes several threads share and every hook rewritten; the others when next touched | 9 |
| **X-5** (new) | Mixin's injection count is global and the old instance's ModernFix fails it: the tools fall back and say so; options for the owner in section 5.3 | 4 |

## 5. Proposed refactors, in order, with cost
Costs are estimates (R-01): XS under an hour, S about half a session, M about a session, L more. Each step is tested with our tools on vanilla and on the old instance (T-02), and starts on the owner's go (E-14); the principles behind steps 3, 4, 7 and 10 are decided (D-052 to D-054).

| Order | Refactor | Findings | Cost | Risk | Needs |
|---|---|---|---|---|---|
| 1 | **Test first.** Make the three findings marked "not reproduced" measurable, change nothing else: a counter of each thread's deepest and leftover frames in `/divineworldgen cost`; a world generation run with YUNG's mods and an overworld copy reading it; a client test in single player opening two chained stages and asking the server for its open stages right after, and checking the potion recipes while the viewer builds. Each test is first shown to fail on what it claims (T-15). | S-1, U-2, W-1 | S | none (measurement only) | the go |
| 2 | **The client stops writing server state in single player:** on the built-in server's connection, the stages message no longer sets `Content`, and the client no longer calls `Brewing.apply()` (the server already did both). | S-1, U-2a | S | low | 1's result |
| 3 | **Every "enter" is undone:** wrap the paired hooks so their end always runs (MixinExtras' `@WrapMethod`, D-052); where a wrapper can't reach, reset the notes at boundaries we own on worker threads (the start of each chunk step), with `WorkingFor`'s guard made general. | W-1 | M | medium (world generation): the full rates, worldgen and 1-to-1 tests | 1's result, the go |
| 4 | **Hooks prove they apply** (D-053): `divine_unlocks`' vanilla hooks become must-apply (a boot of the old instance first shows they all apply today); `expect = 1` on hooks into other mods; `tools\server.ps1` and `tools\client-test.ps1` start the game with `-Dmixin.debug.countInjections=true`; the Chaos Persists fix's javadoc and index row say its target is a compiler-made name, re-tested with each version. | U-1, P-1, X-1 | S | low: a clash would stop a boot test, which is the point | the go |
| 5 | **Channels refuse a different build:** `NetworkRegistry.acceptMissingOr(VERSION)` in `StageNetwork` and `UnlocksNetwork`, as `EraNetwork` does. | S-2, U-3 | XS | none | the go |
| 6 | **Potion recipes while the viewer builds** (single player): (a) let JEI read the full lists without changing the game's (a hook in `compat/jei` where JEI reads brewing recipes; tied to JEI 15.20, E-08); (b) a server-side net that stops a locked potion from being brewed while the viewer builds; (c) accept it (single player only, a few seconds, a brewing stand must be working then). Claude's pick: (a) if JEI reads the lists in one place, else (b). | U-2b | M | medium (another JEI hook) | the owner's pick |
| 7 | **Chaining hooks** (D-052): MixinExtras in our build; the `@Redirect`s that only adjust or wrap become `@ModifyExpressionValue` or `@WrapOperation`, one mod at a time, each with its full tests (absence, loot, rates). | U-1, W-2, P-2 | M | medium: every hook touched | the go |
| 8 | **Build and versions:** `"minVersion": "0.8.5"`; plugins pinned; each mod's version raised with each shipped change and the dependency ranges following; the server tells a joining client its portal settings and a difference is logged. | X-1, X-2, W-6 | S | low | the go |
| 9 | **Tidying, as files are next touched:** imports instead of full names, one statement per line, `EraClient` into `client/`, test-only code into a `test` package, `Content.locked(Item)` without a lock, thread notes. | S-3, S-4, U-4, U-5, W-3, W-4, X-4 | S | low | none (no behaviour change) |
| 10 | **Unit tests for pure logic** (D-054): rule matching and weights in `Content`, which stage wins (D-044), the even pattern and the runs of `Rates` (D-045, D-049), reading `loot_by_stage`. | X-3 | M | none | the go |
| 11 | (optional) **The overlap scan as a tool** for intake: the list of game methods our mods hook, read from our own hooks, against a mod's jar. | section 2 | S | none | the go |

### 5.1 Where the work stands
The run that began 2026-12-10 (the owner: "Run the whole code audit ... all eleven steps, on your own from start to finish", with his go for every step and the order 1, 2, 4, 5, 3, 6, 7, 10, 8, 9, 11). One row per step, updated when the step ends, so that a session picking this up reads here what is done and what is next. Numbers are measured unless called estimates (R-01); "old instance" is the owner's old pack (T-02). Each step's details: section 5.2.

| Step | Status | Result in one line |
|---|---|---|
| 1. Tests first | **done** 2026-12-10 (`505905e`) | all three findings made by reading are **confirmed by running**: S-1 (the client wrote the server's stage state 4 times in one short session, once leaving it wrong), U-2b (a locked potion brewable in 16 of 65 server ticks while JEI rebuilt), W-1 (63 ends skipped in 1,156 chunks with YUNG's mods on vanilla; none in the old instance, where the mods' hooks happen to be applied in the safe order) |

| 2. The client stops writing server state | **done** 2026-12-10 | S-1 fixed: 0 writes from outside the server thread, on vanilla with JEI and with the old instance's 173 mods (4 before); the client's own rebuild of the potion lists removed in single player (U-2a). U-2b is step 6's |
| 4. Hooks prove they apply | **done** 2026-12-10 | `divine_unlocks`' 15 hooks on vanilla must apply now, and do (vanilla and the old instance); every optional hook carries `expect = 1`; the test tools start the game with Mixin's injection count on, shown to stop a boot on a broken hook of ours. **New finding X-5:** that count is global, and the old instance's ModernFix fails it, so with the whole pack the tools fall back and say so (section 5.3) |
| 5. Channels refuse a different build | **done** 2026-12-10 | `divine_stage`'s and `divine_unlocks`' channels accept the same version or the mod missing on the other side, as `divine_worldgen`'s did; single player still joins. Not tested: a refusal between two real builds |
| 3. Every "enter" is undone | **done** 2026-12-10 (`af438e5`) | W-1 fixed: every note a thread carries is opened and closed by one wrapper around the whole method (MixinExtras 0.4.1 bundled, D-052). With YUNG's mods on vanilla: 0 ends skipped (63 before). Every world-generation test passes on the old instance with the final code |
| 6. Potion recipes while the viewer builds | **done** 2026-12-11 (`3e0a6ba`) | pick **(b)**, made by Claude on the owner's delegation (D-055): JEI 15.20 reads vanilla's potion recipes through two of vanilla's own functions, not in one place. A net at the end of every brew (`Nets.brewing`, Forge's own event): with the old instance's mods it caught all 74 finished brews of a locked potion while JEI rebuilt, and none came out. The client still rewrites the lists for those seconds (known, in D-055) |
| 7. Chaining hooks | **done** 2026-12-11 (`efc2bbb`) | no `@Redirect` is left in our mods (21 before): each became the injector that adjusts or wraps (`@ModifyExpressionValue`, `@WrapOperation`, `@ModifyArg`), so another mod hooking the same spot chains with ours; MixinExtras bundled in `divine_unlocks` and `divine_patches` too. Loot, rates, paired-hooks and client tests pass on vanilla and on the old instance; the absence test on the old instance was still running when this was committed |
| 10. Unit tests for pure logic | **done** 2026-12-11 (built while step 3's long runs went on) | 28 tests in three mods, run by every build in under a second each: what belongs to a stage, the even pattern and the runs of rates, which stage wins, reading the rates and the loot rules. Each mod's tests were seen to fail on a deliberate break |
| 8. Build and versions | **done** 2026-12-11 (`f912bee`, `d8fcac6`, `d2c2d99`) | every Mixin settings file names 0.8.5; ForgeGradle 6.0.54 and MixinGradle 0.7.38 pinned; versions raised (stage, unlocks, worldgen, tools 1.1.0; patches 1.0.1) with the dependency on `divine_stage` following; the server tells a joining client its portal settings and a difference is logged. Tested with the whole final chain |
| 9. Tidying | **done** 2026-12-11 (`d8fcac6`) | item lookups in `Content` take no lock; imports for full names; the two silent fallbacks in `Loot` say once what happened; a line on threads in the shared classes. One item not done on purpose (test-only code stays in `divine_worldgen`'s package: moving it would make 29 internal members public) |
| 11. The overlap scan as a tool | **done** 2026-12-11 (built while step 3's long runs went on; its report for the old instance is made again after step 7) | `tools\hook-scan.ps1`: our hooks and a mod's read from the jars, every game method both hook, what each pair means. The old instance: 22 methods of ours hooked by 173 jars' 3,502 hooks, none of a kind that clashes |

### 5.2 Each step as built
**Step 1. Tests first** (2026-12-10, commit `505905e`). Measurement only; every test was written before any fix and seen to fail on what it claims (T-08, T-15).

What was added (it stays, as the regression tests of steps 2, 3 and 6):
- **S-1:** `Content` (`divine_stage`) counts every write that comes from outside the server thread while this game's own server runs, and those that left the open stages different from the server's own; `/divine stage sides` shows both.
- **U-2:** `Brewing` (`divine_unlocks`) counts every rewrite of the game's potion lists from outside the server thread, and those that put every recipe in place for the viewer; `/divine brewing`. The test kit's `/testkit brewwatch` asks the game every server tick what a brewing stand asks ("does this bottle brew with this ingredient?").
- **W-1:** `Pairs` (`divine_worldgen`) counts the starts and the ends of every paired hook (12 general pairs, and those of the folders for Zeta, TerraBlender and Chaos Persists); `ModScope` and `WorkingFor` report every thread's stack: what is left open, the deepest it has been, and the two guards' catches (a placement found left behind, a layout note set over one left behind); `/divineworldgen pairs`. `tools\pairs-test.ps1` generates land with a folder's or an instance's mods and two overworld copies, reads the report once nothing generates, and plants an unended note on purpose (`/testkit plant unended`) as its negative control.
- The single-player test `tests/client/sides.json` with the design `docs/progression/test-design-sides.yaml` (two chained stages; the potion of swiftness locked by its id until the first). `tools\server.ps1 -JvmArgs` (Mixin's debugging switches).

Results, before any fix:

| Finding | Test | Mods | Result |
|---|---|---|---|
| **S-1** | `sides.json` (57 s) | vanilla, JEI 15.20, ours | **confirmed.** What belongs to each stage was written from the client's thread 4 times (joining, `/reload`, and the two messages of the chained opening); once the write left "locked" judged by a set of stages different from the server's (the first of the two messages, handled after the server had already opened both) |
| **U-2b** | same | same | **confirmed.** While JEI rebuilt itself after `/reload` (one frame of 0.42 s, 7 s in all), the locked potion could be brewed in **16 of 65** server ticks watched; the potion lists were rewritten from the client's thread 4 times (two viewer builds, each putting everything in and taking it out again) |
| **U-2a** | same | same | **not seen as an effect.** The client's own rebuild of the potion lists on a stage message found nothing to change in every case: the server had rebuilt them before it sent the message, so the client rewrote nothing. The call is removed all the same in step 2 (C-02: right by construction, not by timing) |
| **W-1** | `tools\pairs-test.ps1 -Mods` (3 min) | vanilla, YUNG's ten jars, ours; 1,156 chunks | **confirmed.** `tryGenerateStructure` started 63 times more than it ended; 63 scope frames left on worker threads, one thread's stack at 14 of the 16 it keeps; a layout note and a placement note left behind 61 times each (the guard in `WorkingFor` caught those); the control was seen |
| **W-1** | `tools\pairs-test.ps1 -Instance` (9 min) | the old instance's 153 server-side jars, ours; 484 chunks | **does not happen there today:** 4,655 starts and 4,655 ends of `tryGenerateStructure`, every pair balanced (1.1 million features, 25,300 Zeta generators), nothing left on any thread, deepest stack 4 of 16; the control was seen |

**How the end is skipped** (read in the class as the hooks left it, `-Dmixin.debug.export=true`, and in Mixin's source): Mixin finds every mod's hook spots in a method before it writes any hook in. So a hook "at the end" sits only on the method's own returns, never on the return another mod's hook adds when it cancels; and hooks "at the start" run in the order the mods' hooks were applied. With YUNG's ten mods alone the order at the start of `tryGenerateStructure` came out as Better Strongholds, Witch Huts, Desert Temples, Ocean Monuments, Nether Fortresses, **ours**, Better Mineshafts, Jungle Temples: every vanilla mineshaft or jungle temple the game tried (those two mods cancel them) had passed our start and left by a return our end isn't on. In the old instance nothing is left, so all seven must come before ours there (their cancels then happen before our start); that is read from the balanced counts, the class was not exported there. This settles what section 6 left open: the order is the order Mixin applies the hooks, it follows from the set of installed mods, and it is not ours to choose. The old instance is safe by luck, and one more mod could change it.

**What a skipped end costs** (measured on the YUNG's run): each one leaves an empty frame on a worker thread for the rest of the session. A thread keeps 16; past that, new scopes on it aren't recorded, and an overworld copy stops answering "the overworld" to its allowed mods' code on that thread. One thread reached 14 after 1,156 chunks. The other effect the audit feared (every `Level.dimension()` taking the slower path) needs a frame of a copy's allowed mod to be left behind; none was (copy scopes open: 0), because the structures cancelled are vanilla's.

Not tested (R-02): S-1 and U-2 with the old instance's mods before the fix (the large single-player run was first made after step 2: see step 2); how the order comes out with other mod sets.


**Step 2. The client stops writing server state in single player** (2026-12-10). Fixes S-1 and U-2a; C-02, and the handler now says its threads (C-03).
- `divine_stage`, `StageNetwork`: the handler of the stages message asks whether the message came from this game's own server (`Connection.isMemoryConnection()`: single player, or the host of a game opened to others). Then it only keeps the client's own copy of the open stages (`Stages.clientOpen()`); the rules and open stages in `Content` are written only when the server is elsewhere. Each follower's part is told (`Part.read(data, ownServer)`).
- `divine_unlocks`, `UnlocksNetwork`: with its own server, the client no longer rebuilds the game's potion lists (the server has).
- The build checklist: owned by `divine_stage` and `divine_unlocks` (their own message handling; no other mod's code, nothing named); a bug in our code, so no config or data could fix it; general (by the kind of connection); nothing added during play (one flag per stages message); nothing a player sees, nothing of vanilla changed.

| Test | Mods | Result |
|---|---|---|
| `tests/client/sides.json` | vanilla, JEI 15.20, ours (56 s) | S-1's check passes: written from outside the server thread **0 times** (4 before), the chained stages both open. Its three other checks still fail, all U-2b (brewable in 13 of 66 ticks; the lists rewritten 4 times by two viewer builds): step 6 |
| `tests/client/sides.json` | the old instance's 173 jars, ours (376 s) | the same: **0** writes to the stage state from outside the server thread; U-2b there: the locked potion brewable in **70 of 108** ticks while JEI rebuilt after `/reload` (one frame of 3.9 s), the lists rewritten 4 times |
| `tests/client/jei-stage-quiet.json`, `jei-reload-quiet.json` | JEI, Alex's Mobs, Citadel, JER, JEP, JEED, ours | both pass as before (nothing of the locked mod in JEI before the stage, everything after; the longest frame at the opening 57 ms and 106 ms) |
| `tests/client/big-all.json` | the old instance's 173 jars, 65 mods behind one stage | passes as before (245 s): nothing of the 65 mods in JEI before the stage, all of them after one zombie kill, JEI started once; the longest frame at the opening 230 ms |

Not tested (R-02): a player's game on a dedicated server (the branch that still writes `Content`, unchanged code; the client test plays single player only); S-1 on the old instance before the fix (the count there would have been the same four messages).

**Step 4. Hooks prove they apply** (2026-12-10; D-053). C-19, C-18, C-22 in part (the `minVersion` is step 8's).
- `divine_unlocks.mixins.json`: `"defaultRequire": 1`. Its hooks on Minecraft and Forge must apply; the two that hook several methods at once say how many (`LootTableMixin`'s net after the roll: 5, one call in each of the five roll methods; `TagEntryMixin`'s tag items: 2), counted in the game's code with `javap`.
- Every hook into another mod's code (44, in `compat/` and `fixes/`) says `require = 0, expect = 1`: never a crash for a player, an error under Mixin's injection count.
- `tools\server.ps1` and `tools\client-test.ps1` start the game with `-Dmixin.debug.countInjections=true` (`-NoHookCheck` leaves it off; `-JvmArgs` passes other switches). Every test tool boots through one of the two.
- The Chaos Persists fix (`P-1`): its javadoc, the index (`systems/README.md`, section 6) and `patches.md` say that its target is a name Chaos Persists' compiler made up and that it is re-tested at every version. No sturdier spot exists (the call sits inside that callback).
- The build checklist: owned by each mod for its own hooks and by the tools; no new mechanism (Mixin's own); cost none (settings and a start-up switch in tests only); a player notices nothing: the one change for a player's game is that a clash on one of `divine_unlocks`' vanilla hooks now stops the start (which our boot test meets first) instead of letting a locked thing through.

| Test | Result |
|---|---|
| The owner's question: does `expect` fail for a hook whose mod isn't installed? | **No.** Vanilla with our mods only, under the count: boots to "Done", 0 errors. A `@Pseudo` hook whose target class is absent is never applied, so nothing counts it (read in Mixin's `InjectionInfo.postInject`, seen in the boot) |
| The negative control (T-15): one optional hook of ours pointed at a method that doesn't exist (`TerraBlenderLevelUtilsMixin` on `initializeBiomesGone`), TerraBlender installed | under the count the boot **stops**: "Injection validation failed: @Inject annotation on divine$enter could not find any targets matching 'initializeBiomesGone'"; with `-NoHookCheck` the same jars boot to "Done" with no word about it (the silent failure D-053 is for) |
| `divine_unlocks`' vanilla hooks, must-apply | vanilla: `tools\loot-test.ps1`, 107 of 107 checks as before. The old instance: `tools\loot-test.ps1 -Instance`, 107 of 107 checks, the server booted with every one of them applied (151 jars; the count off there, see X-5) |
| The count with the old instance's whole mod set | **the boot stops on a hook that isn't ours:** ModernFix 5.25.1's `perf.fast_registry_validation.ForgeRegistryMixin` (`skipMultipleRemap`: "expected 1 invocation(s) but 0 succeeded"). Finding X-5, below |
| Our hooks into other mods, under the count | a boot of vanilla with the 18 jars our folders hook (TerraBlender, Blueprint, Zeta and Quark, YUNG's ten, Tectonic and Lithostitched, Custom Portal API Reforged, Chaos Persists 0.9.2) and our mods, **count on: boots to "Done", 0 errors**; the hooks whose classes the boot loaded applied and said so (Chaos Persists' generator and relight, TerraBlender's biome set-up in 9 dimensions, Zeta's generators, Blueprint's slice order, and the Chaos Persists fix on its compiler-made name, which stepped in at the stop). With TerraBlender alone: the same. Not covered by that boot (R-02): hooks on classes it never loaded (Chaos Persists' Nether ores, the JEI hook, which is the client's: the client tests of this run start under the count too) |

**Step 5. Channels refuse a different build** (2026-12-10). C-14. `StageNetwork` and `UnlocksNetwork` register with `NetworkRegistry.acceptMissingOr(VERSION)` on both sides, as `EraNetwork` does: the same version, or the mod missing on the other side (a game without our mods still joins a server with them, and the other way round). Each `VERSION` now carries what its format holds and the rule to raise it in the same change as any change to the format; `divine_unlocks`' covers its part of `divine_stage`'s message too. Both stay "1": the formats didn't change (step 2 changed only how the client handles them).
Tested: every client test of this run joins its own built-in server through both channels (same version on both sides). Not tested (R-02): a client with another build being refused, and a client without our mods joining: both need a dedicated server and a second build, which the client test (single player) doesn't do; what decides it is Forge's own `acceptMissingOr`, the same call `divine_worldgen` has used since its channel was made.

**Step 3. Every "enter" is undone** (2026-12-10; D-052, C-06; `systems/worldgen.md`, section 17).
- **MixinExtras 0.4.1 bundled** in `divine_worldgen` (jar-in-jar, range `[0.4.1,)`), as its own instructions for Forge with ForgeGradle say and as the first build confirmed: `jarJar.enable()`, `compileOnly(annotationProcessor("io.github.llamalad7:mixinextras-common:0.4.1"))`, `implementation(jarJar("io.github.llamalad7:mixinextras-forge:0.4.1")) { jarJar.ranged(it, "[0.4.1,)") }`; the jar that ships is the `jarJar` task's (renamed to runtime names by `reobfJarJar`), the plain one is kept as `-slim`. No start-up code of ours is needed: the Forge artifact starts itself. It adds 183 KB to the jar (310 KB of ours, 494 KB with it). Row in `docs/modlist.md` (Libraries). ModernFix's build was read as a working example (it uses another build plugin; nothing copied).
- **Every note a thread carries is opened and closed by one wrapper** (`@WrapMethod`, `try`/`finally`): 12 game methods and 5 methods of other mods (the list: `systems/worldgen.md`, section 17). `ConfiguredFeature.place` has its gate in the same wrapper. The structure gate stays a hook at the start of `tryGenerateStructure`, in the order it had among the other mods' hooks, so what it refuses and counts is as before. Animals placed with new land need no note: the hook reads the dimension and the biome from the method's own arguments (`@WrapOperation` with `@Local`).
- `WorkingFor`'s guard for "a placement left behind" is gone (entries stack properly; a vanilla structure restored in a copy is placed inside the game's own try). The server thread's scope frames are still cleared at each tick, as a second net.
- The build checklist: owned by `divine_worldgen` and its folders; general (a wrapper names no mod); nothing a player sees; vanilla untouched. Cost: a wrapper hands the method on as an object with its arguments, two small allocations per call where the pair allocated none (a departure from C-25 said in the code, for `ConfiguredFeature.place`); measured below.

| Test | Mods | Result |
|---|---|---|
| `tools\pairs-test.ps1 -Mods` | vanilla, YUNG's ten jars; 1,156 chunks | **PASS**: every pair balanced (63 skipped ends before), nothing left on any thread (63 frames before), deepest stack 4 of 16 (14 before); the planted control seen. Land generated in 21 to 25 s per square, as before |
| `tools\rates-test.ps1` (50 min) | vanilla | **PASS**, 611 of 611 checks, right after the step and again on the final code; its negative control fails 204 of 737 false claims. A phase's surveys took 384 s against 366 s before the audit (5% more, with every other change in it) |
| `tools\pairs-test.ps1 -Instance` (11 min) | the old instance, 153 server-side jars; 484 chunks | **PASS** on the final code: 1.13 million features, every pair balanced, deepest stack 4; the planted control seen. The four squares took 153, 11, 11 and 91 s against 150, 11, 11 and 87 s before the fix |
| `tools\rates-test.ps1 -Instance` (2 h 39 min; the first run there without Structurify, T-20) | the old instance | **PASS**, 3,563 of 3,563, after a correction to the checker: it first failed 2 of 3,565 on a structure no rate touches (`terralith:rubble_forest`: 7 and 8 found against "25 expected"), because the land with no rates held 3 of it and the checker stretched that to 25 by biome area. Its counts in the eight lands are 3, 0, 0, 7, 8, 0, 3, 1 whatever the rates say. The checker now compares two lands only when the one with no rates really held 20 or more (T-18). Negative control: 1,305 of 4,311 false claims fail |
| `tools\worldgen-test.ps1 -Copies -Fresh` (22 min) | the old instance, three copies | **PASS**: the copies hold only vanilla and their allowed mods, the biome copy has its biome mod's biomes, the copies differ from each other |
| `tools\worldgen-test.ps1 -Terrain -Fresh` (17 min) | the old instance | **PASS**: each worldgen mod shapes only its own copy; the main overworld and the vanilla copy show none of them |
| `tools\worldgen-test.ps1 -Lock` twelve mods, radius 10 (18 min) | the old instance | **PASS**: nothing of the twelve locked mods in the land made before the stage (0 structures, blocks and mobs each), theirs back after it; the checks took 0.01 to 0.02% of generation. (The tool ended with exit code 1 though its verdict was "yes": its last line never said `exit 0` and a copy command's code was left; fixed) |
| `tools\worldgen-1to1.ps1 -Mods terralith` (6 min) | Terralith and ours | **PASS**: the copy has the same biomes in every column and differs from Terralith's own world in 0.132% of 28.9 million blocks, where that world differs from itself by 0.079% between two runs (0.132% and 0.084% on 2026-12-01) |

These old-instance runs were made once, on the final code (steps 3, 6, 7, 8 and 9 together), not after step 3 alone (R-02): run step by step they would have taken a day of machine time. Step 3 alone was tested on vanilla (the rows for YUNG's mods and for the vanilla rates test).

**Step 6. Potion recipes while the viewer builds** (2026-12-11; D-055). The pick was the owner's to make and he delegated it: (a) if JEI reads the brewing lists in one place, otherwise (b). **JEI 15.20.0.118 reads them in three:** Forge's list once (`BrewingRecipeRegistry.getRecipes()`), and vanilla's through `PotionBrewing.isIngredient` for every item and `PotionBrewing.mix` for every potion with every reagent (read in its jar with `javap`). So **(b)**: `divine_unlocks`' `Nets.brewing`, on Forge's own event before a brew (`PotionBrewEvent.Pre`; no hook, C-16). A bottle that would come out as something that doesn't exist yet is left as it is, the stand's other bottles are brewed as the game would brew them, the ingredient is used up only if one was, and the catch is recorded (`/divine nets`). Cost: three lookups when a brew ends, nothing while it brews, nothing at all when nothing is locked.
What (b) leaves (in D-055, for the owner): the client still rewrites the potion lists while the viewer builds, the one place where C-02 isn't met (`/divine brewing` counts it: twice per build), and a stand holding exactly a locked recipe's bottle and ingredient at that moment can show its arrow starting for those seconds. Nothing can finish inside the window (a brew takes 20 s; the window measured 0.4 to 3.9 s), and the net covers a longer one.
The test (`tests/client/sides.json`; the test kit's watch now also does, every tick, what a stand does when its brewing time ends: Forge's event, the brew, the event after):

| Run | Result |
|---|---|
| without the net (T-15), JEI alone | fails as it should: while JEI rebuilt, a finished brew gave the locked potion in 13 of 13 ticks; nets: nothing caught |
| with the net, JEI alone (63 s) | **PASS**: an unlocked potion (healing) brews with the locks on and nothing is caught; while JEI rebuilt, a stand could have started in 21 ticks and a finished brew gave nothing in any; the net caught all 21; with the stage open the potion brews |
| with the net, the old instance's 173 jars | **PASS** (369 s, the final code): the unlocked potion brews (6 of 6 ticks); while JEI rebuilt (one frame of 3.96 s), a stand could have started in 74 of 113 ticks and a finished brew gave nothing in any; the net caught all 74; with the stage open it brews (23 of 23). The stage state was written by the server only (0 outside writes) |

Not tested (R-02): a brewing stand block in the world (the watch makes the same three calls a stand makes, without the block); an ingredient that leaves something behind when a stack of several is in the stand (the net keeps what it leaves only when it was the last; vanilla drops it into the world).

**Step 7. Chaining hooks** (2026-12-11; D-052, C-17). MixinExtras 0.4.1 bundled in `divine_unlocks` and `divine_patches` as in `divine_worldgen`. Every `@Redirect` of ours (21: 9 in `divine_unlocks`, 11 in `divine_worldgen`, 1 in `divine_patches`) is now an injector that adjusts or wraps, so a second mod hooking the same spot applies on top of ours instead of one of the two failing:

| Hook | Was | Now |
|---|---|---|
| `divine_unlocks`: a loot entry's and a tag entry's "can this run?" | `@Redirect` of `canRun` | `@ModifyExpressionValue`: the game's answer, and no when the entry is marked |
| a tag entry's items (2 methods) | `@Redirect` of `getTagOrEmpty` | `@ModifyExpressionValue`: what the game read, without what doesn't exist yet |
| the net after a roll (5 methods) | `@Redirect` of `getRandomItems` | `@ModifyExpressionValue`: the roll's result, looked at |
| Forge's loot modifiers for a roll | `@Redirect` of `getAllLootMods` | `@WrapOperation`: the game's call runs; while it gives the manager's own collection, the list worked out beforehand answers (a lookup, as before); another mod's collection is filtered as it comes |
| the enchantments a table, a loot function or a librarian picks from (4) | `@Redirect` of the registry's `iterator()` / `stream()`, of a function's own list | `@ModifyExpressionValue`: what the game read, without the locked ones (untouched when nothing is locked; one lookup per enchantment otherwise, where a list worked out beforehand was handed over before) |
| `divine_worldgen`: a structure's biomes as a copy sees them (4 places) | `@Redirect` of `Structure.biomes()` | `@WrapOperation` around the read |
| a structure's rarity in a search | `@Redirect` of the remembered prediction | `@WrapOperation`, the method's own arguments read with `@Local` |
| "which dimension is this?" | `@Redirect` of the field read | `@ModifyExpressionValue` |
| a copy's seed in the level's constructor | `@Redirect` of `WorldOptions.seed()` | `@ModifyExpressionValue` |
| a structure pool's pieces (2) | `@Redirect` of the field read | `@ModifyExpressionValue`: the pool's own list judged once per dimension and remembered, another mod's as it comes |
| the places a feature run keeps | `@Redirect` of the loop (`forEach`) | `@ModifyArg`: only what each place is handed to changes |
| `divine_patches`: Chaos Persists' last relight step | `@Redirect` of `MinecraftServer.execute` | `@WrapOperation` |

| Test | Mods | Result |
|---|---|---|
| `tools\loot-test.ps1` | vanilla | **PASS**, 107 of 107, after the step and on the final code; negative control: 29 of 61 false claims fail |
| `tools\pairs-test.ps1 -Mods` | vanilla, YUNG's ten jars | **PASS** |
| boot under the hook check | vanilla, the 18 jars our folders hook | **PASS**, 0 errors, every rewritten hook applied (MixinExtras 0.4.1, ours); "which dimension is this?" 1.6 to 1.7 ns (1.5 with the redirect), a block placed 10.5 to 12.8 ns |
| `tests/client/sides.json`, `jei-stage-quiet.json`, `jei-reload-quiet.json` | JEI alone; JEI with Alex's Mobs and four more | all three **PASS** under the hook check; the longest frame at a stage opening 62 and 64 ms |
| `tests/client/big-all.json` | the old instance's 173 jars, 65 mods behind one stage | **PASS** twice (step 7's code, then the final code): nothing of the 65 mods before the stage, all after; the longest frame at the opening 226 ms. The game loads MixinExtras 0.5.0 there (another mod's newer copy) and our hooks work with it |
| `tools\loot-test.ps1 -Instance` | the old instance | **PASS**, 107 of 107, on the final code |
| `tools\rates-test.ps1`, vanilla and `-Instance` | | **PASS** on the final code (step 3's table) |
| `tools\absence-test.ps1 -Instance -Design test-design-everything.yaml -Reload` | the old instance, 65 mods behind one stage | still running when this was committed (the last test of the final chain); its result is in the next commit |

**Step 8. Build and versions** (2026-12-11; C-22, C-38, C-13, C-14, C-15).
- All 10 Mixin settings files say `"minVersion": "0.8.5"`, the Mixin Forge 47.4.28 ships and we build against (X-1).
- Build plugins pinned to what the open ranges resolved to: ForgeGradle `6.0.54` (was `[6.0,6.2)`), MixinGradle `0.7.38` (was `0.7.+`); MixinExtras and JUnit were pinned when added (X-2).
- Versions raised for what shipped in this run: `divine_stage` 1.1.0 (its `Part.read` gained a parameter), `divine_unlocks` 1.1.0, `divine_worldgen` 1.1.0, `divine_tools` 1.1.0, `divine_patches` 1.0.1 (its one hook chains; nothing else changed). `divine_unlocks` and `divine_worldgen` need `divine_stage` `[1.1.0,)`; each names that version once (`divine_stage_version` in its `gradle.properties`, used for the jar it compiles against and for `mods.toml`). The jars are now `divine_<name>-1.1.0.jar` (`divine_patches-1.0.1.jar`); `tools\server.ps1` removes a jar of the same mod with another version before it adds a test jar (two versions of one mod stop a boot).
- **Portal settings told at joining (W-6):** the copies' portals are registered at start-up, before any connection, so the server and each client read their own copy of `divine_worldgen.json`. The server now sends a joining player its portal lines (`EraNetwork`, a third message; the channel's version is 3), and the client logs a warning that names what each side has alone when they differ (`Portals.difference`). No list read from the network is longer than 256 entries now (the uncapped one was W-4's).
- Tests: every mod builds from an emptied output folder with the pinned plugins; the unit test `PortalsTest` (the same settings say nothing; a difference names what each side has alone). In game, on the final code: vanilla and the old instance boot with the new versions and the new dependency range (every test of the final chain: sections above); the client tests join through the channel at version 3 and no warning about portal settings is logged in single player (one file). Not tested (R-02): the warning between two real files (a dedicated server and a client with another file).

**Step 9. Tidying** (2026-12-11; no behaviour change intended).
- S-3: `Content.locked(Item)` and `stagesOf` read a map safe for several threads instead of taking a lock on every call.
- S-4: `Content` uses imports and one statement per line; the stray javadoc above its state is folded in.
- U-4: the two fallbacks in `Loot` that swallowed an exception without a word (whose code built a loot entry; a loot modifier's kind) log once, with the exception (C-32).
- W-4: the hooks of `divine_worldgen` use imports instead of full class names; `ModScope` copies the six directions once; `EraClient` lives in `client/`; the list count read from the network is capped (both done with step 8). The misindented block went with step 3's rewrite of `ConfiguredFeatureMixin`.
- X-4: a line on threads in the javadoc of the classes several threads share (`Content`, `StageNetwork`, `Loot`, `LootByStage`, `Nets`, `Enchants`, `ModScope`, `StructureSpots`, `FeatureRuns`, `CopyTags`), and on every hook rewritten in steps 3 and 7. Other classes get theirs when next touched.
- **W-3, not done, on purpose:** `Survey` and `RatesDump` stay in `divine_worldgen`'s package. Moved to a package of their own they would need 29 counters, lists and dumps of the classes around them made public (tried and counted); both now say in their javadoc that they are test tooling and why they sit there (a departure from the Should C-39, explained in the code).
- U-5 (`Loot` does five jobs in one class): left as it is; its sections keep it readable and nothing in this run needed it split.
- A slip in the commits: the command that staged step 8's files failed on one path, so `f912bee` holds only `EraClient`'s move and step 8's other changes went into `d8fcac6` with step 9's; `d2c2d99` says so.
- Tests: builds, the 30 unit tests and `tools\names-check.ps1` (0 lines of code name another mod) right after the step; in game, the whole final chain ran on this code (steps 3 and 7's tables): every test that passed before the tidying passes after it.

**Step 10. Unit tests for pure logic** (2026-12-11; D-054, C-35). JUnit 5 in the builds of `divine_stage`, `divine_unlocks` and `divine_worldgen` (`src/test/java`; `tools\build-mod.ps1` runs them as part of every build, and a failing test fails the build; the versions are pinned in each `gradle.properties`). `divine_patches` has no logic of its own to test.

| Mod | Tests | What they hold |
|---|---:|---|
| `divine_stage`, `ContentTest` | 7 | a rule read by its shape (mod, #tag, pattern, id) and what it names (only `*` is a wildcard); the most specific rule wins and "always" beats everything; locked until its stage opens, again when it is locked; the same rules set again forget nothing (E-03); a stage's name |
| `divine_worldgen`, `RatesTest` | 17 | the pattern holds every number once; 1 or more takes every spot and 0 none; a half is a checkerboard; a quarter never puts two in neighbouring cells; any share to the nearest cell and never fewer than one in 4096; a higher share keeps what a lower one kept; one answer per grid cell; fixed by the world and shifting with it; without a grid a fixed draw close to the share; whole factors and their rest as runs, counted; a rule that can't be read is left out and said; structures take no biomes; the stage opened last wins (D-044); within a section the most precise rule wins |
| `divine_unlocks`, `LootByStageTest` | 4 | every kind of change read (`add`, `add_pool`, `remove`, `weight`, `replace`); what can't be read is left out and said, one problem each; the stage opened last has the last word |

What the code gave up for it: four members of `Rates` and one of `LootByStage` are visible to their package instead of private, and `LootByStage` asks "is this an item" through a question the test can answer itself (the game's registries don't exist in a unit test). Nothing else changed.
Seen to fail (T-15): with a pattern's weight broken in `Content`, two of its tests fail; with "a later section overrides" broken in `Rates`, `theStageOpenedLastWins` fails; with "the last open stage" broken in `LootByStage`, its test fails. Each was restored and the build passed again.
Not covered (R-02): anything that needs the game's registries or a world (an item's tags, loot tables, spawn lists): our in-game tests keep proving those.

**Step 11. The overlap scan as a tool** (2026-12-11). `tools\hook-scan.ps1 -Mods <a folder or jars> [-Out <file>]`, the work done by `tools/HookScan.java` with the ASM library of the test server's own install. It reads every mixin class of our four shipping jars and of the jars given: the classes each targets, its priority, and for every handler the kind of hook (Mixin's and MixinExtras'), the methods it names, where in them and whether it can cancel. A method named in a hook is looked up in its jar's refmap, so a readable name and a runtime name (`m_223104_`) meet. The report (`analysis\hook-overlaps.md`) lists each game method both sides hook with what the pair means, and every game method our mods hook (which replaces the hand-kept list of section 2). Exit 1 when a pair is of a kind that clashes: two hooks that each own the same call, or a mod replacing a whole method that we hook inside.
- The old instance (173 jars, 125 with hooks of their own, 3,502 hooks read; our mods: 118 hooks on 80 methods at the time): **22 methods of ours hooked by others too, 0 of a clashing kind.** It finds what the scan by hand found (the seven YUNG's mods on `tryGenerateStructure`, Structurify's wrapper there, ModernFix and Radium replacing `Biome.getTemperature`, where our hook at the method's start still lands) and more: the hand scan looked for method names among strings and gave "22 overlaps in 15 mods" counted another way; this one reads the annotations.
- Seen to fail (T-15): two of our own jars copied under other names and scanned as if they were another mod's: 24 hooks "own the same call as ours", exit 1. An empty folder: nothing, exit 0.
- Limits (R-02): a Fabric mod run through Sinytra Connector names methods in Fabric's own naming, which the scan doesn't translate (such a hook is compared by the name as written, and would be missed); hooks a mod adds from code rather than from a mixin class in its jar aren't seen; a jar inside a jar is scanned only when it is also a jar of its own.

### 5.3 Findings made on the way, waiting on the owner (E-14)
Nothing here was built beyond what its step needed; each has its options and Claude's pick.

**X-5. Mixin's injection count is global, and the old instance's ModernFix fails it** (found by step 4's first boot of the old instance, 2026-12-10). D-053 has our test tools start the game with `-Dmixin.debug.countInjections=true`, under which a hook that expected to apply and didn't is an error. Two facts the decision didn't have: Mixin expects *every* hook of *every* mod to apply once unless the hook says otherwise (`expect` defaults to 1), and the switch can't be limited to our mods. ModernFix 5.25.1 has a hook of its own that doesn't apply on Forge 47.4.28 (in a player's game it is skipped without a word, which is its author's business), so the whole old instance can't boot under the count; any pack may hold such a mod.
What was built, inside step 4: the count is on by default; when a start stops on a hook that isn't ours, the tool says so, remembers it for that set of jars and starts again without the count (one lost start of about 40 s per set of jars); a hook of ours never falls back. So the count proves our hooks on vanilla, on small sets, and on a set made of just the mods our folders hook; with the whole old instance it is off, and there our hooks are proved as before step 4: hooks on vanilla must apply (the game would not start), every hook of `divine_worldgen`'s folders logs and counts when it applies, the JEI hook logs each part, and the tests exercise them.
Options for more: (a) **our own check in the test kit:** a small Mixin extension in `divine_tools` (dev-only) that looks at every class once all hooks are written into it and fails the test when one of our handlers is called nowhere in its target; works with any pack and any other mod, costs about a session, reaches into Mixin's internals (as MixinExtras does) and must be re-checked when Forge changes its Mixin; (b) **a boot of the hooked mods only, under the count, as a named step of intake** (vanilla, our mods and the mods our folders hook): run by hand today (`tools\server.ps1 -ModsFrom <a folder with those jars> -ExtraMods <ours>`; it passes), to be written into `mod-intake.md` if he picks it; (c) leave it as built. **Claude's pick: (b) now, and (a) only if a hook of ours ever slips through** (the count already covers the case D-053 was written for, a mod update breaking one of our hooks, as long as that mod is booted once in the small set).

Not proposed: switches in `divine_patches` that remove the hook instead of its effect (P-3 above): not needed while every fix is optional and checks its switch first.

## 6. What the audit was not sure about, and what the run settled
- **S-1, U-2 and W-1 were found by reading:** all three were confirmed by tests (section 5.2, step 1). W-1 depends on the order Mixin applies the mods' hooks, as feared, and the run found the rule: Mixin finds every mod's hook spots before it writes any hook in, so the order at a method's start is the order the mods' hooks were applied, and an end hook never covers another mod's cancel. That order follows from the set of mods installed: safe in the old instance, not with YUNG's mods alone.
- **MixinExtras on Forge 1.20.1:** bundled with jar-in-jar as its instructions say; no start-up code of ours is needed with ForgeGradle (the first build and the first boot confirmed it). The old instance brings 0.5.0 and the game loads that one; vanilla with our mods loads our 0.4.1; both were tested.
- **Must-apply hooks in `divine_unlocks`:** every one applies, on vanilla and in the old instance.
- **Still not checked:** whether MoreJS or Soulbound could bring back a locked enchantment at the end of the enchanting table's choice (neither is in the pack; the overlap scan lists both on that method); a dedicated server with a second game (the channels' refusal, the portal settings' warning, a remote client's `Content`); what the hook order is in packs other than the two tested.
