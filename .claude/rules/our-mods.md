---
paths:
  - "mods-src/**"
---

# Our mods' code (`mods-src/`)

This loads when a file of `mods-src/` is opened. The way from an idea to a tested build, with the 11-point checklist: the `build` skill. Each principle in full, with its reason and an example: `docs/guides/code-principles.md` (C-01 to C-40).

## Which of our mods does what
| Mod | Owns | Never holds |
|---|---|---|
| `divine_stage` | the stages: what opens each, what belongs to each, which are open. The others ask it | a change to the game itself; code for one mod |
| `divine_unlocks` | what a player can make, find, trade and look up: recipes, brewing, the recipe viewer, loot, trades, enchantments, advancements, and the nets behind them; and the commands a mod runs, held until it exists | world generation; a list of what belongs to a stage |
| `divine_worldgen` | what generates and spawns, where and how often: structures, ores, features, mobs; overworld copies and their portals; which mods generate in which dimension; how far the finders look | a list of what belongs to a stage; a mod's behaviour in one dimension |
| `divine_patches` | fixes and tweaks to other mods, and to the game, that we'd want even without our progression; a switch for each | progression; code that makes a feature of ours work with another mod (it stays with the feature) |
| `divine_scaling` | how strong mobs, the player and items are | what exists, and how often it spawns |
| `divine_tools` | our tests; never shipped | anything a player's game needs |

A number the owner tunes (a rate, a loot change, what a stage opens) belongs in the design file, not in code: look there first. Work that fits none of them, or two: ask him (E-11). In full, with every piece of code we have for another mod: `docs/systems/README.md`; there first when what a mod owns changes.

## The review card
Find the rows that match the change. Read those principles before writing, keep them while writing, and run the last column on the diff before the commit. Where one can't be followed, the report says why (D-067, D-086).

| If the change... | Principles | Look for |
|---|---|---|
| runs on the client or touches client classes | C-01, C-02, C-13 | client-only classes reached only from the client's door; nothing on the client writes what the server keeps (in single player they share memory); a setting both sides need comes from the server |
| runs on more than one thread (land generation, a library's callback) | C-03, C-04, C-06 | each method says its thread; what other threads read is a finished snapshot swapped in one write; what a thread enters is undone on every way out (`try`/`finally`) |
| adds a static field, a cache or a map, or holds a server, a level or a world | C-08, C-26 | cleared when the server stops, or weak keys; every cache has an owner, an end and a limit |
| adds an event handler or a step at load or start | C-07 | the right moment and the right bus; `setCanceled` only on cancelable events |
| adds content, tags or recipes | C-09, C-11 | the game's data systems before lists in code; registered the way Forge registers |
| reads settings | C-12, C-13 | checked when read; a bad file keeps the last good settings and says why |
| adds or changes a message between server and client | C-14, C-15 | a versioned channel that refuses another version; one way, bounded, handled on the game's thread |
| adds or changes a hook (mixin) | C-16 to C-19, C-21, C-22 | the last tool, changing the least; never overwrites; chains with others' hooks; a sturdy spot; proves it applied (`require`/`expect`); what it adds is unique and marked `divine$` |
| concerns another mod | C-20, C-27, C-28, C-30 | in that mod's folder, optional, tied to its version; our general code names no mod; a fallback that is logged |
| runs per block, chunk, spawn, loot roll, tick or frame | C-23, C-24 | a lookup, the work done earlier; measured |
| can fail (files, reflection, another mod, a library) | C-31, C-32, C-33 | one part failing never takes the others down, and the log says the fallback; nothing swallowed; crash or carry on, chosen on purpose |
| any change | C-34, C-37, C-40 | a test that can fail; built with our tool; every class and new method says what it is for and why |

C-05, C-10, C-25, C-29, C-35, C-36, C-38 and C-39 are followed where they apply, or the code says why not.

## How our mods work
- **Filter before the pick.** Find the list the game picks from and take locked entries out of it. A pick refused afterwards is wasted: fewer mobs, emptier chests (E-01, D-033).
- **Work early, once.** The work is done when the world loads or a stage changes, then remembered until the rules or tags change; opening a stage is a lookup. Check that the memory survives: receiving the same rules again must not clear it (E-02, E-03).
- **The direct answer where there is one;** the slow general method for the odd cases (E-04).
- **By what a thing is or names, never by mod.** Code for one mod is an exception the owner approves (E-05, D-050).
- **Find the cause** in the other mod's code before changing ours. Treating a symptom has made it worse (E-06).
- **A list handed to another mod's code** may be asked "do you hold this?" thousands of times: hand over a set, by identity where comparing is expensive (E-07).
- **Another mod's insides are a last resort,** with a fallback to the slow correct way, tied to that version (E-08). Call a method through the class that declares it in that mod's API, never through the object's own class: Java may refuse it (T-37).
- **What a thing holds isn't all it makes.** Where it is safe, also run it with a stand-in and judge both answers (E-09). Whose code it is counts too: a trade or loot entry from a locked mod's jar doesn't exist yet, even when it holds only vanilla things (E-10).
- **Change a part of the game's object in place;** never put a new object where the old one was. Other mods keep their own data on it, and a fresh one comes without (T-26).
- **Where many ways lead to one thing, change the thing,** once, when the world loads or a stage changes: an advancement with nothing to show, a function with nothing in it. A gate on the way asks at every pass, while people play (2026-12-29: a gate on every function was replaced the day it was built).
- **What a world decides when it is made comes out the same at every start.** Don't walk a `Map.of`, `Set.of`, `Map.copyOf` or `Set.copyOf`, or use a `ResourceKey`'s hash, to decide: Java shuffles them at each start. Make the world twice and compare (T-36).
- **Two mods' hooks in one method.** Mixin finds every hook's spot before writing any in. A hook "at the end" sits only on the method's own returns, never on another mod's cancel, and the order "at the start" follows from the mods installed (T-24).

## After a change
1. `tools\build-mod.ps1 <mod>`: seconds, unit tests included. `divine_stage` first when it changed: the others compile against it.
2. `tools\names-check.ps1`, 4 seconds: our general code names no other mod.
3. When a hook changed: `tools\hook-scan.ps1 -Mods <the large set>`, 4 seconds, before its first run there. It says whether another mod replaces the method (T-45; what to do then: C-19). `tools\hooked-boot.ps1`, 2 minutes, when the hook goes into another mod.
4. The test that covers the feature: the `test` skill.
5. The commit says which principles it touches: `Principles: C-08 (cleared when the server stops), C-34 (a test seen failing first)`. And what it departs from: `Departs: nothing`, or which and why, read on the final diff, after the last change. A reminder comes up without them; the commit goes ahead.

## Traps we fell into
- A partial recompile empties Mixin's name table, and the game then doesn't start: the `build.gradle` of every mod with hooks sets `options.incremental = false`. `divine_stage` has no hooks and doesn't set it: add it with its first one.
- Before hooking a call, read the bytecode with `javap -c` on the mapped jar (`.cache\gradle-home\...\forge-1.20.1-47.4.28_mapped_official_1.20.1.jar`): the decompiled source can show another overload than the one really called.
- `PlayerList.reloadResources()` re-reads advancements from disk and loses what players earned since the last save: send tags, recipes and the recipe book directly.
- Forge refuses advancements for a `FakePlayer`; our test player is a real `ServerPlayer`.
- JEI can't lay pages out inside `onRuntimeAvailable`: do it after its start.
- **Among listeners of one priority the first registered is asked first,** and mods are made side by side on several threads: `ordering="AFTER"` in `mods.toml` doesn't say who that is. What must come last registers once all mods are there (`FMLLoadCompleteEvent`), as the test kit's readings do (2026-12-30).
- To see what a hook really did: `-JvmArgs -Dmixin.debug.export=true` on the test tools, then `javap -c -p` on the class in `.mixin.out\`.
