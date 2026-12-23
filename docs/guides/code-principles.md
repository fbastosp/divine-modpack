# Code principles: how we write our mods, and how we judge a mod's code

> **Status:** current · **Updated:** 2026-12-18
> **Scope:** the principles the code of our mods follows (Minecraft 1.20.1, Forge 47.4.28, Java 17), each with the rule, why it matters (with its source), a short good and bad example, and how to check it in a review; the sources they come from; where they meet the rules we already have. Used three ways: writing our mods; deciding whether built code needs refactoring (the audit: `docs/systems/code-audit-plan.md`); judging a mod's code before it joins the pack (`mod-intake.md`, "Judging a mod's code").
> **Read when:** before writing or reviewing code in `mods-src/`, and when reading a mod's code at intake.
> **Decisions:** D-051 (this guide binds our code), D-052 (MixinExtras in our mods), D-053 (every hook proves it is in place), D-054 (unit tests for pure logic); D-040, D-046, D-050 (who owns what, fixes, code for other mods).
> **Related:** `workflow.md` part 2 (the checklist and the E-, T-, R- rules; this guide adds how the code itself is written and doesn't replace any of them), `vision.md` ("Everything optimized", "General mechanisms"), `systems/README.md` (our mods, D-050).

## 1. In short
In everyday words, what the principles below say:

1. **Minecraft is two programs that talk:** a server, which runs the world's rules, and a client, which draws the world and reads the player's keys. In single player both run inside one program on your PC. Our code keeps them apart: drawing code stays in the client's own corner, and the client never rewrites what the server keeps (the audit found two places where it did, in single player only; a test shows it and both are fixed).
2. **Many workers at once.** The game builds new land on several worker threads while the world keeps running. Code of ours that runs there only reads information prepared beforehand that never changes under its feet.
3. **Think once, look up many times.** The expensive work happens when the world loads or a stage opens; during play our code only looks things up (E-02, E-03). The places that run millions of times (every block, every chunk, every spawn, every loot roll) get the most care.
4. **Measure, don't guess**, and measure on the large pack (T-02, R-01).
5. **Hooks into other code are surgical.** A hook (a "mixin") changes the least it can, at the sturdiest spot, never replaces a whole method, and is written so that other mods hooking the same spot keep working. Every hook proves it is in place, so a mod update can't switch a lock off without anyone noticing.
6. **Other mods:** code written for one mod lives in that mod's folder and only runs when the mod is installed; our general code never names a mod (D-050).
7. **When something fails,** the game keeps running with a safe fallback, and the log says what failed and what the fallback is. A lock that can't be put in place is caught by our boot test, before a player could ever meet it.
8. **Settings are checked when read.** A broken file keeps the last good settings and the log says why.
9. **Messages between server and client carry a version,** so a game with a different build of our mods can't misread them.
10. **Code is written to be read:** every class says what it is for and which decision it carries out; comments say why.
11. **Tests prove it:** our test player, client tests and boot tests, plus small fast tests for pure logic.
12. **Judging other mods** uses the same principles, as a checklist at intake.

## 2. How to use this guide
- **Must** is taken into consideration and followed (D-051, D-086): new code that can't follow one says so in the report, with the reason, and built code that breaks one is listed in the audit with what fixing it costs. **Should** is the default: departing from it is fine when the code says why.
- Each principle has a stable number (`C-01`...) so the audit, reviews and intake reports can name it. Numbers are never reused.
- Every principle has four parts: **Rule** (one line), **Why** (with its source), **Example** (good and bad, in our own words; nothing is copied from the mods read), **Check** (how a review finds it).
- When a practice found outside conflicts with a rule we already have, the rule we have stands until the owner decides otherwise: section 15 lists where they meet, section 16 what he decided.
- At intake, the same principles become the checklist in `mod-intake.md`.
- **To have another agent (or a later session) review code:** give it the files and this guide, and ask for findings as the audit gives them (`docs/systems/code-audit-plan.md`, section 4): principle number, severity, `file:line`, and whether the finding was seen running or only read. It works through section 17 and, when a finding needs proof, reads the source the principle cites (section 3, "Where to look things up").

### 2.1 The review card: every code change (D-067)
Applied on every change to `mods-src/`, during development and not only at the end (the owner, 2026-12-18): **before writing**, find the rows below that match what the change will do and read those principles; **while writing**, keep them; **before each commit**, run each matching row's checks on the diff; **in the commit message**, a line naming each principle the change touches and how it holds; **in the report**, the checklist (`workflow.md`, part 2) and the same principles. The principles are kept in mind through development, not enforced (the owner, D-068): two hooks only remind, and nothing is blocked. The first edit of `mods-src/` in a Claude session brings up this card (`tools/hooks/principles-reminder.sh`, set in `.claude/settings.json`); a commit that changes `mods-src/` without the line gets a reminder and goes ahead (`tools/git-hooks/commit-msg`, turned on by `tools\setup.ps1`).

```
Principles: C-08 (cleared when the server stops), C-12 (a bad value is off and said), C-34 (a test seen failing first)
```

| If the change... | Must | Check on the diff |
|---|---|---|
| runs on the client or touches client classes | C-01, C-02, C-13 | client-only classes reached only from the client's door; nothing on the client writes what the server keeps; a setting both sides need comes from the server |
| runs on more than one thread (generation, events from several threads, a library's callback) | C-03, C-04, C-06 | each method says its thread; what other threads read is a finished snapshot swapped in one write; whatever a thread enters is undone on every way out (`try`/`finally`) |
| adds a static field, a cache or a map, or holds a server, a level or a world | C-08, C-26 | cleared when the server stops (or weak keys); every cache has an owner, an end and a limit |
| adds an event handler or a step at load or start | C-07 | the right moment and the right bus; `setCanceled` only on cancelable events |
| adds content, tags or recipes | C-09, C-11 | the game's data systems before lists in code; registered the way Forge registers |
| reads settings | C-12, C-13 | checked when read; a bad file keeps the last good settings and says why; never breaks the game |
| adds or changes a message between server and client | C-14, C-15 | a versioned channel that refuses another version; one way, bounded, handled on the game's thread |
| adds or changes a hook (mixin) | C-16, C-17, C-18, C-19, C-21, C-22 | the last tool, changing the least; never overwrites, chains with others' hooks; at a sturdy spot; proves it applied (`require`/`expect`, the hook check); what it adds is unique and marked as ours; the mixin settings complete |
| concerns another mod | C-20, C-27, C-28, C-30 | in that mod's folder, optional, tied to its version; our general code names no mod (`tools\names-check.ps1`); reaching into its internals has a fallback that is logged; dependencies declared as they really are |
| runs per block, chunk, spawn, loot roll or tick | C-23, C-24 | a lookup, the work done earlier; measured, on the large pack |
| can fail (files, reflection, another mod, a library) | C-31, C-32, C-33 | one part failing never takes the others down and the log says the fallback; no exception swallowed without a word; crash or carry on, chosen on purpose |
| any change | C-34, C-37, C-40 | a test that can fail (seen failing first); built with `tools\build-mod.ps1`; every class and every new method says what it is for and why |

The **Should** principles (C-05, C-10, C-25, C-29, C-35, C-36, C-38, C-39) are followed where they apply, or the code says why not.

## 3. Sources
Read 2026-12-09. Repositories cloned read-only into `.cache\src\repos\` (never committed: D-010); nothing copied.

**Official documentation**
| Source | Version read | Used for |
|---|---|---|
| [Forge documentation 1.20.1](https://docs.minecraftforge.net/en/1.20.1/) (repo `MinecraftForge/Documentation`, branch `1.20.1`) | 2026-06-18 | sides, lifecycle, events, registries, mod structure, configuration, networking, saved data, codecs, conditional data, game tests, debug profiler, versioning, `mods.toml`, access transformers |
| [ForgeGradle 6 documentation](https://docs.minecraftforge.net/en/fg-6.x/) (branch `FG/6.x`) | 2026-10-23 | mappings, dependencies (`fg.deobf`, jar-in-jar), run configurations |
| [Mixin wiki](https://github.com/SpongePowered/Mixin/wiki) and the annotations' own documentation (`SpongePowered/Mixin`) | wiki 2023-05-31; Forge 47.4.28 ships Mixin 0.8.5 | "Mixins on Minecraft Forge", "Overwriting Methods", "Callback Injectors" (require, expect), "Injection Point Reference", "PSA: forward compatibility" (`minVersion`), system properties (debugging), `@Pseudo`, priority |
| [MixinExtras wiki](https://github.com/LlamaLad7/MixinExtras/wiki) | 2025-07-29 | the injectors that chain when several mods hook the same spot (`@WrapOperation`, `@ModifyExpressionValue`, `@ModifyReturnValue`, `@WrapWithCondition`, `@WrapMethod`), `@Local`. Not shipped with Forge 47.4.28; 30 of the old instance's 180 mods bundle it (versions 0.2 to 0.5; Forge loads the newest) |
| Java 17: the JDK's own documentation (`ConcurrentHashMap`, `HashMap`, `ThreadLocal`, `Collections`), Oracle's [G1 garbage collector guide for Java 17](https://docs.oracle.com/en/java/javase/17/gctuning/garbage-first-g1-garbage-collector1.html) (G1 is the default collector) | JDK 17.0.18 | threads and shared data, caches, allocation |
| *Effective Java*, 3rd edition (Bloch), cited by item; *Java Concurrency in Practice* (Goetz et al.) | books | immutability, safe publication, locks, exceptions, measuring before optimizing |
| Minecraft 1.20.1 and Forge 47.4.28 themselves, decompiled with official names (`.cache\src\decompiled\`) | 47.4.28 | which thread runs which step of world generation; Forge's network helpers |

**What the game itself does with threads** (read in its code, 2026-12-09): the server hands every dimension the same pool of worker threads (`Worker-Main-N`). A new chunk's biomes and terrain are filled in parallel on that pool; its structure starts, surface, caves, features (ores, plants, mods' decorations) and the animals placed with new land run as tasks on worker threads too, while the server thread runs the world's tick. Searches for structures (`/locate`, treasure maps, eyes of ender) run on the server thread. Packets arrive on the network thread. Mod setup events run in parallel across mods. So the same code of ours can run on several threads at once.

**Mods read** (each in the owner's old instance, so what they teach applies to our pack):
| Mod | Kind | Why this one | What it taught |
|---|---|---|---|
| [ModernFix](https://github.com/embeddedt/ModernFix) 5.25.1 (tag `5.25.1+1.20.1`, LGPL-3.0) | performance | Forge 1.20.1, known for disciplined hooks; its switch per patch is the model for `divine_patches` (D-046); it has a faster structure search (our open performance problem) | every patch is a switch, and a patch switched off is never applied at all; a list of mods each patch steps aside for; hooks into other mods marked optional and applied only when the mod is present; a prefix on everything a hook adds to another class; world generation loops written without allocating; caches that don't pay removed |
| [Twilight Forest](https://github.com/TeamTwilight/twilightforest) 4.3 (branch `1.20.1`, LGPL-2.1) | big adventure content mod | our genre; 1,261 files; its own world generator, biome source and structures, close to what `divine_worldgen` touches | packages by job, with a written rule for what goes where; content as data (datapack registries read with codecs); settings with comments, ranges and "needs a restart" marks; setup work that touches vanilla wrapped for the main thread; a versioned network channel; integrations in a folder per mod; caches tied to the life of what they describe. Also what not to copy: other mods' names checked all over its general code (our D-050 is stricter), and client calls inside a class both sides load |
| [JEI](https://github.com/mezz/JustEnoughItems) 15 (branch `1.20.1`, MIT) | library | the most used library on Forge 1.20.1; `divine_unlocks` reaches into it (E-08) | an API kept apart from the internals; every plugin call isolated, timed and logged, except the core one, which crashes at once rather than hide the real problem; "not null" as the default; unit tests and game tests, one of them checking a performance property |

**Where to look things up.** When a principle needs checking against its source, or a question goes beyond it, these are the places, all plain text that a search (Grep) reads in seconds. The local copies live in `.cache\src\repos\` (never in git, D-010) at the versions above; if `.cache` is gone, clone them again at those versions (the Mixin wiki has a page whose name Windows refuses: extract its pages with `git show` under safe names, as the worklog `docs/archive/2026-12-09-code-principles.md` describes).

| Question | Read | Local copy |
|---|---|---|
| sides, lifecycle, events, registries | Forge docs, `concepts/` | `.cache\src\repos\forge-docs-1.20.1\docs\concepts\` |
| settings, networking, saved data, codecs, game tests, profiler, `mods.toml` | Forge docs, `misc/`, `networking/`, `datastorage/`, `gettingstarted/` | `.cache\src\repos\forge-docs-1.20.1\docs\` |
| build, mappings, jar-in-jar | ForgeGradle 6 docs | `.cache\src\repos\forge-docs-fg6\docs\` |
| hook kinds, `require` and `expect`, injection points, Mixin settings, debugging | Mixin wiki; the annotations' own documentation | `.cache\src\repos\mixin-wiki\`, `.cache\src\repos\mixin-src\src\main\java\org\spongepowered\asm\mixin\` |
| hooks that chain, `@WrapMethod`, `@Local` | MixinExtras wiki | `.cache\src\repos\mixinextras-wiki\` |
| a switch per patch, stepping aside for other mods, hooks into other mods, allocation-free hot paths | ModernFix: `core/ModernFixMixinPlugin.java`, `core/config/ModernFixEarlyConfig.java`, `mixin/perf/worldgen_allocation/`, `forge/mixin/bugfix/` | `.cache\src\repos\modernfix\` |
| a big mod's layout, settings, network, folders per mod, world generation | Twilight Forest: `TwilightForestMod.java`, `TFConfig.java`, `network/`, `compat/`, `world/` | `.cache\src\repos\twilightforest\src\main\java\twilightforest\` |
| an API kept apart, plugins isolated and timed, tests | JEI: `Library/.../load/PluginCaller.java`, `CommonApi/`, `Common/src/test/` | `.cache\src\repos\jei\` |
| what Minecraft and Forge themselves do (threads, events, network helpers) | the game's code, decompiled with official names | `.cache\src\decompiled\mc-forge-1.20.1-47.4.28\` (`tools\decompile.ps1` makes it) |
| Java's own rules (concurrent maps, `ThreadLocal`, collections) | the JDK's documentation | the JDK's `lib\src.zip` |
| which mods hook the same game methods as ours | the overlap scan | `docs/systems/code-audit-plan.md`, section 2 |

---

## 4. Sides and threads

### C-01 · Must · Client-only code stays behind a client-only door
**Rule.** Code that names the client's classes (`net.minecraft.client`, `Minecraft.getInstance()`, screens, rendering) lives in a `client` package (or a folder for a client-only mod, like `compat/jei`), and is reached only through a door a dedicated server never opens.

**Why.** A class that names a client class crashes a dedicated server the moment it loads, even if the line never runs (Forge, *Sides*: "a very common mistake in beginners"). The doors Forge offers: an event subscriber marked `value = Dist.CLIENT`, `DistExecutor.unsafeRunWhenOn(Dist.CLIENT, ...)` calling a method of another class, or a check of `FMLEnvironment.dist`. Twilight Forest calls the client from a small class nested in a packet both sides register, which works only because of when Java happens to load classes; Forge's documentation asks for a separate client class instead, and so do we.

**Example.**
```java
// Bad: a class both sides load calls the client; a dedicated server crashes when this class loads
final class EraHint { static void show(String era) { Minecraft.getInstance().gui.setOverlayMessage(...); } }

// Good: the client part sits in client/ and only a client-only door reaches it
@Mod.EventBusSubscriber(modid = MOD_ID, value = Dist.CLIENT)   // never loaded on a dedicated server
public final class EraClient { ... }
DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> divine.worldgen.client.EraScreen.show(era));
```

**Check.** Search for `net.minecraft.client` and `Minecraft.getInstance` outside `client/` and client-only folders; every hit is reached only through one of the doors. The boot test runs a dedicated server, so a mistake here fails it.

### C-02 · Must · The client never rewrites what the server keeps
**Rule.** Code that runs for the client (a packet handler, a client event, the recipe viewer's start) writes only client-side state. It never writes static state or game lists the server also uses, unless it knows it is on a separate machine.

**Why.** In single player the server and the client share one Java program, so every `static` field and every game list kept in one (potion recipes, villager trades, a registry's maps) is the same object for both. Forge, *Sides*, "Reaching across logical sides": both threads writing and reading static fields "will cause all sorts of race conditions". On a dedicated server each side has its own copy, so this bug only shows in single player, which is what the owner plays.

**Example.**
```java
// Bad: in single player this client handler rewrites the built-in server's own state
void handle(StagesMessage m) { Content.setOpen(m.open()); Brewing.apply(); }

// Good: the client keeps its own copy; on the built-in server's connection the server already did the work
void handle(StagesMessage m, NetworkEvent.Context ctx) {
    clientOpen = Set.copyOf(m.open());                         // client-side state only
    if (ctx.getNetworkManager().isMemoryConnection()) return;  // single player: shared with the server, already applied
    ...
}
```

**Check.** For every client-side handler: which static fields and game lists does it write, and does the server read them too? Keep client state in fields of its own (`Stages.client`, `LeftOut`'s client set are the model).

### C-03 · Must · Know which thread runs the code, and say it
**Rule.** Each hook and each method that others call states in its documentation which threads can run it; code that can run on worker threads is written for several threads at once.

**Why.** World generation runs on worker threads alongside the server thread (section 3); setup events run in parallel across mods ("Mods *must* take care to be thread-safe", Forge, *Lifecycle*); packets are handled on the network thread (Forge, *SimpleImpl*). *Effective Java* item 82: document thread safety.

**Example.**
```java
/** Whether this structure may start here. World generation threads, and the server thread (searches): reads only snapshots. */
public static boolean mayStart(...) { ... }
```

**Check.** A hook on a world generation method (`ChunkGenerator`, `PlacedFeature`, `ConfiguredFeature`, `BiomeSource`, `WorldGenRegion`, `NaturalSpawner.spawnMobsForChunkGeneration`) touches only thread-safe state (C-04); a packet handler does its work inside `enqueueWork`.

### C-04 · Must · What other threads read is a finished snapshot, swapped in one write
**Rule.** Data that world generation threads (or any other thread) read is immutable, built in full on one thread and published with a single write to a `volatile` field or a concurrent map; a change builds a new one. Nothing is changed in place while others may read it.

**Why.** *Java Concurrency in Practice*: immutable objects published safely need no locks; a collection changed while another thread iterates it gives wrong answers or `ConcurrentModificationException`. *Effective Java* item 17 (minimize mutability), item 78 (synchronize access to shared mutable data). Our `Stages`, `Content` and `Rates` already work this way, and it is why a stage opening costs nothing during play.

**Example.**
```java
// Good: readers on any thread get a consistent set with one read; the writer builds a new set and swaps it in
private static volatile Set<String> open = Set.of();
static void opened(String stage) { Set<String> next = new HashSet<>(open); next.add(stage); open = Set.copyOf(next); } // server thread
static boolean isOpen(String stage) { return open.contains(stage); }                                                // any thread

// Bad: one shared HashSet changed in place while world generation threads read it
private static final Set<String> OPEN = new HashSet<>();
```

**Check.** Every field read from a hook is `final` and immutable, or a `volatile` snapshot, or a concurrent collection; search for `.clear()`/`.add(` on collections the game or other threads read.

### C-05 · Should · No locks on the hottest paths, and never run other code while holding one
**Rule.** A per-block or per-chunk path takes no lock. Where a cache must be filled, the work is done outside any lock and the first answer is kept (`putIfAbsent`); `computeIfAbsent` is used only for short work that calls no other mod's code.

**Why.** The JDK's documentation of `ConcurrentHashMap.computeIfAbsent`: other threads' updates "may be blocked while computation is in progress, so the computation should be short and simple", and it must not change the map (a nested call to the same map fails). *Effective Java* item 79: never call foreign code while holding a lock. `SpawnFilter` does it right ("outside the map's lock: it may run other mods' code").

**Example.**
```java
// Bad: another mod's code runs inside the map's lock; if it asks the same map, it fails
Result r = CACHE.computeIfAbsent(list, l -> rebuildWithOtherModsRules(l));

// Good: work outside the lock, keep whichever answer arrived first
Result r = CACHE.get(list);
if (r == null) { Result built = rebuildWithOtherModsRules(list); Result first = CACHE.putIfAbsent(list, built); r = first != null ? first : built; }
```

**Check.** Search hot paths for `synchronized` and `computeIfAbsent`; look at what the function passed in can call.

### C-06 · Must · What a thread is "inside of" is always undone
**Rule.** Per-thread state that says "this thread is now doing X" (a `ThreadLocal`, a stack of frames) is undone in a `finally`, or reset at a boundary we control, never only by a second hook at the method's end.

**Why.** The JDK's documentation of `ThreadLocal`: each thread keeps its copy "as long as the thread is alive", and the game's worker threads live for the whole session, so a value left behind stays forever. A pair of hooks at a method's start and end breaks when the method throws (the end hook never runs), and breaks when another mod's hook, applied after ours, cancels the method at its start: Mixin finds every mod's hook spots before it writes any hook in, so our end hook sits only on the method's own returns, and the other mod's cancel runs after our start. Which mod's hooks are applied first follows from the set of mods installed. It happened to us: seven of YUNG's mods cancel `ChunkGenerator.tryGenerateStructure` at its start (`@Inject(at = HEAD, cancellable = true)`), where `divine_worldgen` opened a scope at the start and closed it at the end; with YUNG's mods alone, two of them came after ours and 63 ends were skipped in 1,156 chunks, while the old instance's order was the safe one by luck (`systems/worldgen.md`, section 17). Every such pair is a wrapper now. MixinExtras' `@WrapMethod` exists for this ("running code at the start and end of a method even if someone else cancels it").

**Example.**
```java
// Bad: start and end in two hooks; if another mod cancels the method in between, exit() never runs
@Inject(method = "tryGenerateStructure", at = @At("HEAD")) ... WorkingFor.enter(dim, PLACING);
@Inject(method = "tryGenerateStructure", at = @At("RETURN")) ... WorkingFor.exit();

// Good: one wrapper around the whole call (MixinExtras), so the end always runs
@WrapMethod(method = "tryGenerateStructure")
private boolean divine$inDimension(/* the method's arguments */, Operation<Boolean> original) {
    WorkingFor.enter(dim, PLACING);
    try { return original.call(/* the same arguments */); } finally { WorkingFor.exit(); }
}
// Without MixinExtras: also reset the state at a boundary we own (each chunk step, each server tick)
```

**Check.** For every `enter`/`set` there is a `finally`, or a reset at a boundary, on every thread that can run it; search for `@At("HEAD")` and `@At("RETURN")` hooks on the same method. `tools\pairs-test.ps1` proves it for `divine_worldgen`: every such place counts its starts and ends, and after generating land nothing may be left open on any thread.

## 5. Lifecycle and events

### C-07 · Must · Each thing at its moment, on its bus
**Rule.** Listeners are registered in the mod's constructor or with `@Mod.EventBusSubscriber`, on the right bus (the mod bus for loading events, Forge's bus for the game's); work during parallel setup events that touches vanilla or another mod goes through `enqueueWork`; an event is cancelled only if it is cancelable, and a result is set as that event's documentation says.

**Why.** Forge, *Lifecycle* and *Events*: setup events run in parallel across mods, and cancelling a non-cancelable event throws and crashes the game. Twilight Forest wraps every change to vanilla's tables (strippable logs, flammable blocks, flower pots) in `enqueueWork`.

**Example.**
```java
// Bad: common setup runs in parallel with other mods; changing a vanilla table here races with them
void setup(FMLCommonSetupEvent e) { FireBlock fire = (FireBlock) Blocks.FIRE; fire.setFlammable(MY_LOG.get(), 5, 5); }
// Good
void setup(FMLCommonSetupEvent e) { e.enqueueWork(() -> ((FireBlock) Blocks.FIRE).setFlammable(MY_LOG.get(), 5, 5)); }
```

**Check.** Which bus each listener is on; what parallel setup handlers touch; `setCanceled` only on `@Cancelable` events. Choose one way to register and use it throughout (Forge, *Structuring*: "choose one method from many").

### C-08 · Must · Nothing of one world survives into the next
**Rule.** State that belongs to a world (stages, rules, caches, records of what a net caught) is cleared when the server stops, and a cache keyed by a game object either dies with it (weak keys) or is emptied when that object is replaced (a datapack reload makes new recipe and loot managers).

**Why.** In single player one game opens many worlds; `static` state outlives each of them. Left behind, it leaks memory and, worse, carries one world's answers into the next. *Effective Java* item 7 (eliminate obsolete references). Twilight Forest keys a cache by the chunk generator with weak keys and empties it on reload; our `Stages.forget()`, `Loot.forget()` and `Recipes`' weak map do the same.

**Example.**
```java
@SubscribeEvent void onServerStopped(ServerStoppedEvent e) { Loot.forget(); Trades.forget(); Nets.reset(); } // the next world starts clean
private static final Map<RecipeManager, List<Recipe<?>>> FULL = new WeakHashMap<>(); // dies with each reload's manager
```

**Check.** For each `static` collection: who empties it, and when? A test opens two worlds in one game.

## 6. Data before code

### C-09 · Must · Least code first, and the game's own data systems before lists in code
**Rule.** A behaviour is reached through a mod's config, then data (datapacks, tags, advancements, loot tables), then KubeJS, and only then our code (CLAUDE.md rule 8). In our code, what can be data is data: rules by tag rather than item lists, triggers as hidden advancements rather than checks every tick.

**Why.** Data is checked by the game, reloadable, and lets the owner tune without a build. Forge, *Registries* and *Codecs*: whole kinds of content (world generation features, biomes, structures) can **only** be added as data. `divine_stage`'s hidden advancements are the model: the game already tracks kills and places entered at no cost to us.

**Example.**
```java
// Bad: look at every player every tick for "has killed the guardian"
// Good: a hidden advancement with the game's own "player_killed_entity" criterion fires the stage (divine_stage)
```

**Check.** For each list or check in code: could a tag, a datapack file or a game trigger hold it?

### C-10 · Should · New data formats are read with codecs, and errors say where
**Rule.** A new settings or data format is read with a `Codec` (or checked to the same standard): every field typed, defaults explicit, and an error names the field and the file.

**Why.** Forge, *Codecs*: decoding returns a result that carries the error message and a partial result. Hand-written JSON reading tends to fail with "Not a JSON Object" and no place. Our files are written by the generator, which checks them first (D-041), so this is a second line of defence.

**Example.**
```java
record Rate(String target, double factor) {
    static final Codec<Rate> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("target").forGetter(Rate::target),
            Codec.DOUBLE.optionalFieldOf("factor", 1.0).forGetter(Rate::factor)).apply(i, Rate::new));
}
Rate.CODEC.parse(JsonOps.INSTANCE, json).resultOrPartial(err -> LOG.error("divine_worldgen.json, rates: {}", err));
```

**Check.** A broken value in a test file gives a log line naming the field.

### C-11 · Must (when we add content) · Registered the way Forge registers
**Rule.** Blocks, items, entities, attributes and other registered things are registered with `DeferredRegister` (or `RegisterEvent`) and referred to through their `RegistryObject`; world generation content only through data.

**Why.** Forge, *Registries*: registered objects "should not be stored in fields when they are created"; dynamic registries "can **only** be registered through data files". None of our mods registers content today; `divine_scaling` may need attributes.

**Check.** No `new Item(...)` kept in a static field outside a `DeferredRegister`.

## 7. Settings

### C-12 · Must · Settings are checked when read, and a bad file never breaks the game
**Rule.** Each mod reads its one file (D-041) at a documented moment, checks every value, writes its defaults when the file is missing, keeps the last good settings when the file is broken, and logs a one-line summary of what it read (and why it refused anything).

**Why.** Forge's own settings system validates every value (ranges, lists, enums) and marks what needs a restart (Forge, *Configuration*); Twilight Forest gives every option a comment saying what it does and why. We write our files with the generator instead (D-041), so the mod must keep the same promises itself. `StageConfig` and `divine_patches` already do.

**Example.**
```java
try { Settings next = parse(file); current = next; return "3 stages, 12 rules"; }
catch (Exception ex) { LOG.error("could not read {}; keeping the previous settings", file, ex); return "error: " + ex.getMessage(); }
```

**Check.** Break the file in a test: the game starts, the log names the problem, the previous settings stay.

### C-13 · Must · A setting both sides need comes from the server
**Rule.** A setting the client must agree with (what is locked, what a dimension leaves out) is sent by the server; where the game needs it before any connection (something registered at start-up, like the copies' portals), both sides ship the same file and the server tells the client its value at joining, so a difference is logged.

**Why.** Forge's "server" settings are sent to every client for this reason (Forge, *Configuration*). Two copies of a setting drift, and in multiplayer the client then draws or allows something the server refuses.

**Check.** For each value a client reads: where does it come from? `docs/systems/worldgen.md` names one today (the portals' settings, read on both sides).

## 8. Networking

### C-14 · Must · Every channel has a version, and a different version is refused
**Rule.** Each network channel declares a protocol version, accepts only the same version or the mod missing on the other side (`NetworkRegistry.acceptMissingOr(VERSION)`), and the version goes up whenever a message's format changes.

**Why.** Forge, *SimpleImpl*: the version checks decide who may connect; returning true for everything lets a game with another build of the mod join and misread every message. Twilight Forest's channel carries a note to raise its number at every breaking change. All three of our channels do it: `divine_worldgen`'s `EraNetwork` (version "2", with a comment on what changed), and since 2026-12-10 `divine_stage`'s and `divine_unlocks`', which accepted any version before.

**Example.**
```java
// Bad: accepts any version
NetworkRegistry.newSimpleChannel(id, () -> VERSION, v -> true, v -> true);
// Good: the same version, or the mod missing on the other side (our mods stay optional for a client)
NetworkRegistry.newSimpleChannel(id, () -> VERSION, NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));
```

**Check.** Every `newSimpleChannel`; every change to an `encode`/`decode` bumps `VERSION` in the same commit.

### C-15 · Must · Messages go one way, are bounded, and are handled on the game's thread
**Rule.** A message is registered with its direction; decoding caps every count and size read from the network; the handler does its work inside `enqueueWork`; the server never trusts what a client sends (a position is used only if its chunk is loaded). Send what the other side needs when it changes, never every tick; big payloads in pieces.

**Why.** Forge, *SimpleImpl*: handlers run on the network thread and "can not interact with most game objects directly"; "be defensive when handling packets on the server"; trusting a position from a client lets anyone make a server generate chunks without end.

**Example.**
```java
channel.registerMessage(0, StagesMessage.class, ..., Optional.of(NetworkDirection.PLAY_TO_CLIENT)); // one way only
int n = Math.min(buf.readVarInt(), 4096);                                                       // a count is capped
ctx.get().enqueueWork(() -> apply(msg)); ctx.get().setPacketHandled(true);                       // on the game's thread
```

**Check.** Every `registerMessage` has a direction; every `readVarInt` used as a count and every `readByteArray` has a cap; no handler touches the world outside `enqueueWork`.

## 9. Hooks into other code (mixins)

### C-16 · Must · A mixin is the last tool, and changes the least it can
**Rule.** Before a mixin: an event, data, a config, the other mod's API. When a mixin is needed, it changes the smallest thing at the sturdiest spot, and our general code calls it, never the reverse (the hook asks our code what to do).

**Why.** Mixin's own documentation calls overwrites "the least subtle" capability and asks for "extreme reluctance"; CLAUDE.md rule 8; E-08 for other mods' internals. A hook that holds logic is hard to test and to move when the target changes.

**Check.** The handler is a few lines that call a method of ours; the logic it calls can be tested without the hook.

### C-17 · Must · Never overwrite; pick the injector that does exactly the job, and prefer ones that chain
**Rule.** No `@Overwrite`. Use the narrowest injector, and where several mods may hook the same spot, one that chains:

| To | Use | Not |
|---|---|---|
| run code at a method's start or end | `@Inject` at `HEAD` / `RETURN` / `TAIL` | `@Overwrite` |
| change the value a method returns | `@ModifyReturnValue` (MixinExtras) | `@Inject` + `setReturnValue(f(getReturnValue()))`: doesn't chain |
| change what a call or a field read gives | `@ModifyExpressionValue` (MixinExtras) | `@Redirect`, `@ModifyConstant` |
| wrap a call (before, after, or skip it) | `@WrapOperation`, `@WrapWithCondition` (MixinExtras) | `@Redirect` |
| wrap a whole method with `try`/`finally` | `@WrapMethod` (MixinExtras) | a `HEAD` + `RETURN` pair (C-06) |
| change one argument | `@ModifyArg`, `@ModifyVariable(argsOnly = true)` | `@Redirect` |
| read a private field, call a private method | `@Accessor`, `@Invoker` | reflection |

**Why.** Mixin, *Overwriting Methods*: an overwrite erases every other mod's change to that method and goes "out of date" with it. A `@Redirect` owns its call: a second mod redirecting the same call fails to apply. The MixinExtras injectors "chain when used by multiple people": each mod's change applies on top of the others'. MixinExtras is not part of Forge 47.4.28: we bundle it in our jars (D-052). Even ModernFix uses redirects and overwrites where it deliberately replaces vanilla code, but every one is behind a switch, and the mods it clashes with are listed.

**Example.**
```java
// Bad: takes the call site for ourselves; a second mod redirecting the same call fails
@Redirect(method = "expand", at = @At(value = "INVOKE", target = ".../LootPoolSingletonContainer;canRun(...)Z"))
private boolean divine$canRun(LootPoolSingletonContainer self, LootContext context) { return !divine$locked && self.canRun(context); }

// Good: adjusts the value the call gave; other mods doing the same all apply
@ModifyExpressionValue(method = "expand", at = @At(value = "INVOKE", target = ".../LootPoolSingletonContainer;canRun(...)Z"))
private boolean divine$canRun(boolean original) { return original && !divine$locked; }
```

**Check.** Count `@Overwrite` (must be 0) and `@Redirect` (each says why it must own the call); run the overlap scan of the audit (`docs/systems/code-audit-plan.md`, section 2) against the pack's mods when the mod list changes.

### C-18 · Must · Hook sturdy spots
**Rule.** Target a method's start or end, a call to a named method, or a field by name. Avoid `ordinal` counts, local variables by position, constants, compiler-generated names (a lambda `lambda$name$804`, an anonymous class `$2`); when one is unavoidable, the javadoc says so and why, and the hook is re-tested at every version of its target.

**Why.** Mixin, *Callback Injectors*: injection points "may return no results", and all but `HEAD` "should be checked when the target codebase changes". A lambda's number changes with any rebuild of the mod that contains it, so a hook on it can silently stop applying (our Chaos Persists fix targets `lambda$relightLoadedChunk$804`).

**Example.**
```java
// Fragile: "the third return": moves whenever the method is edited
@Inject(method = "tick", at = @At(value = "RETURN", ordinal = 2))
// Sturdier: "right after the weather is advanced": survives edits that don't touch that call
@Inject(method = "tick", at = @At(value = "INVOKE", target = "...;advanceWeatherCycle()V", shift = At.Shift.AFTER))
```

**Check.** Search for `ordinal =`, `lambda$`, `$1`/`$2` targets, `LocalCapture`; each has a comment and a test.

### C-19 · Must · A hook that can't apply is noticed by us, never by a player
**Rule** (D-053). A hook on Minecraft or Forge (whose code is fixed for the versions we pin, D-001) must apply: its mixin settings say `"defaultRequire": 1`, so a clash stops the boot test. A hook on another mod's code may not apply (the mod is absent, or another version) and must never crash a player's game (`require = 0`), so it is proved in tests instead: `expect = 1` on the injector, and our test servers and clients run with `-Dmixin.debug.countInjections=true`, where a failed `expect` is an error; or the hook logs or counts when it applies (D-050).

**Why.** Mixin, *Callback Injectors*, section 7.2: `require` makes a failed injection an error; `expect` does the same only when `mixin.debug.countInjections` is on: "This allows you to check your injectors are working at dev time", without failing players. A hook that silently doesn't apply means a lock silently doesn't hold, which a player would meet (D-031). The checklist already asks for it (`workflow.md`, point 8: "a test must show that it applied").

**Example.**
```json
{ "required": true, "minVersion": "0.8.5", "compatibilityLevel": "JAVA_17", "refmap": "divine_unlocks.refmap.json",
  "mixins": [ ... ], "injectors": { "defaultRequire": 1 } }
```
```java
// another mod's code: never crashes a player's game, but fails our tests if it stops applying
@Inject(method = "start", at = @At("HEAD"), remap = false, require = 0, expect = 1)
```

**Check.** Every mixin settings file's `defaultRequire`; every `require = 0` has an `expect` or a log/counter, and a test that would fail without it.

**When another mod replaces the game method a must-apply hook goes into** (met 2026-12-21: Radium, a port of Lithium, replaces `ServerChunkCache.getChunk` whole and moves one of its calls into a method it adds). The overlap scan lists it ("replaces the whole method"), and the first boot with that mod stops at start-up, as it should. What solved it, in order:
1. **Find where the code went**, in the other mod's jar: the call we hook was unchanged, in a method of its own.
2. **Name both places in the one hook** (`method = {"getChunk(...)", "getChunkOffThread"}`): Mixin asks for a target in all, not one per name (read in Mixin 0.8.5: a name that matches no method is no error), so the hook still must land, in whichever the installed mods leave.
3. **Give that mixin a priority above the other mod's** (`@Mixin(value = ..., priority = 1500)`): Mixin refuses a hook into a method another mixin wrote into the class unless ours has the higher priority ("cannot inject into ... merged by ... with priority 1000").
4. **Test with that mod alone on vanilla**, the fix on and off, and list the pair in `docs/systems/README.md`, section 6.

Two optional hooks, one per place, would not do: neither could be counted, since each is missing in half the sets.

### C-20 · Must · Hooks into another mod: optional, in its folder, tied to its version
**Rule.** A hook into another mod's code lives in that mod's folder (D-050), with the folder's own mixin settings; it is marked `@Pseudo` with the target given as text and `remap = false` (the other mod's names aren't Minecraft's); it does nothing when the mod is absent; its javadoc names the version it was checked against, and the index row in `systems/README.md`, section 6, says the same.

**Why.** Mixin's `@Pseudo`: for targets "not available at compile time and may not be available at runtime". ModernFix marks every such hook optional and applies it only when the mod is present. E-08: tied to a version, with a fallback.

**Example.**
```java
/** Chaos Persists 0.9.2: ... (what goes wrong, how it was found, the switch). */
@Pseudo
@Mixin(targets = "com.example.othermod.world.Generator", remap = false)
public abstract class GeneratorMixin { ... }
```

**Check.** Every mixin outside `mixin/` of vanilla: `@Pseudo`, `remap = false`, version in the javadoc, row in the index.

### C-21 · Must · What a hook adds to another class is unique and marked as ours
**Rule.** Fields and methods a mixin adds are `@Unique` and start with `divine$`; handler methods are `private`; mixin classes are `abstract` and our code reaches them only through an interface (a "duck" interface, also `divine$`-prefixed).

**Why.** Two mods adding a field with the same name to the same class clash; Mixin renames handler methods for us but not added members. ModernFix prefixes every added member with `mfix$`; we already use `divine$`.

**Check.** Search added members without `divine$`.

### C-22 · Must · Mixin settings are complete
**Rule.** Every mixin settings file sets `"required": true`, `"minVersion"` to the Mixin version we build against (`"0.8.5"`), `"compatibilityLevel": "JAVA_17"`, the mod's single refmap, the `defaultRequire` of C-19, and lists client-only hooks under `"client"`.

**Why.** Mixin's *PSA: forward compatibility*: `minVersion` "is the most important piece of forward-compatibility infrastructure available to you": an older Mixin loaded by another mod then fails fast and clearly instead of strangely; *Mixins on Minecraft Forge*: one refmap per source set. Ours said `"minVersion": "0.8"` until 2026-12-11; they name `"0.8.5"` now.

**Check.** Read each `*mixins.json`.

## 10. Performance

### C-23 · Must · Know the hot paths, and keep them to a lookup
**Rule.** Code on a hot path does a lookup in something worked out earlier, and nothing else: no searching, no parsing, no logging, no building of new lists. The work happens when the world loads, when a stage changes, or after a datapack reload (E-02, E-03).

| Hot path (how often) | Measured today | What fits there |
|---|---|---|
| a block set in the live world (millions an hour) | 14.5 ns for our check | a map lookup |
| "which dimension is this?" (constantly) | under 4 ns | one flag |
| a loot roll | 9 to 11 µs for the whole roll, ours included | read a mark on each entry |
| a chunk's generation (each new chunk) | 65 ms vanilla, 300 to 600 ms with the old instance's mods | lookups per feature, structure and spawn |
| a spawn attempt, an entity's tick, a frame on the client | | a lookup; nothing per frame |

**Why.** `vision.md`, "Everything optimized, on an old PC". ModernFix's world generation patches remove even an iterator or a small object per block, because those paths run millions of times. Measurements from `systems/worldgen.md` and `unlocks.md`.

**Example.** `Loot` marks each loot entry when the stages change; a roll reads one boolean per entry. `ModScope` remembers, per dimension, whether each block is kept out.

**Check.** For each hook: what is the hot path, what does one call do, what does it cost, measured where?

### C-24 · Must · Measure, on the large pack, and keep the measurement cheap
**Rule.** A claim about speed comes with a measurement on the old instance (T-02, R-01). Our hooks time themselves and report in a command (`/divineworldgen cost`, `/divine loot`); where reading the clock costs as much as the work, time one call in N.

**Why.** *Effective Java* item 67 (optimize judiciously: measure before and after). Estimates were off by a factor of two, twice (R-01). Tools: our cost commands; spark (sampling profiler); the game's own profiler (F3 + L) and `ProfilerFiller.push`/`pop` around our own sections (Forge, *Debug Profiler*).

**Example.**
```java
long n = ++checks;                                  // one call in 1024 is timed: the clock costs as much as the check
if ((n & 1023) != 0) return check(...);
long t0 = System.nanoTime(); boolean ok = check(...); NANOS.add(System.nanoTime() - t0); TIMED.increment(); return ok;
```

**Check.** Each new hot-path hook adds its timing to a cost command, and the report gives the numbers.

### C-25 · Should · Nothing allocated per call on hot paths
**Rule.** On hot paths: no streams, no lambdas that capture variables, no boxing, no `values()` (it copies the array every call), no new collections. Use index loops over lists, primitive collections (fastutil, shipped with the game) for numeric keys, identity maps for registry objects (a block, an item, a structure is the same object for the whole game).

**Why.** Java 17's default garbage collector (G1) copes well with short-lived objects, but every allocation adds up when it happens millions of times, and the whole pack shares the same memory (16 GB PC). *Effective Java* items 6 (avoid creating unnecessary objects), 45 (use streams judiciously), 61 (prefer primitives to boxed). ModernFix's `worldgen_allocation` patches replace iterators and lambdas in vanilla's per-block code for this reason.

**Example.**
```java
// Bad on a hot path: a stream, a lambda and a new list on every call
return entries.stream().filter(e -> !locked(e)).collect(Collectors.toList());
// Good: worked out when the stages change; the hot path reads the answer
return OPEN_BY_LIST.getOrDefault(entries, entries);
private static final Direction[] DIRECTIONS = Direction.values();   // copied once, not per call
```

**Check.** Search hot-path methods for `stream()`, `->` capturing locals, `values()`, `new ArrayList`, `Integer`/`Long` keys.

### C-26 · Must · Every cache has an owner, an end and a limit
**Rule.** A cache says what it is keyed by, when it is emptied (rules, tags or stages change; a datapack reload; the server stops) and, when its keys come from the world (positions, ids met in play), a size limit. A cache that doesn't save time is removed.

**Why.** A cache without an end is a memory leak or a source of stale answers (C-08). ModernFix removes vanilla caches that don't pay off (the biome temperature cache: "not effective", an idea from Lithium); Twilight Forest's biome layer cache is bounded. `Content` caps its id memory at 200,000.

**Check.** For each map used as a cache: key, end, limit, and a measured hit rate when in doubt.

## 11. Compatibility with other mods

### C-27 · Must · Our general code never names another mod
**Rule.** Code for one mod lives in its folder (`compat/<mod>/`, or `fixes/<mod>/` in `divine_patches`), registers itself with our general code when its mod is installed, and holds no stage logic; the general code works through the list (D-050). A soft dependency is compiled against the other mod's API only (`compileOnly`), and its classes are loaded only when it is installed (a check inside the folder, or the other mod's own discovery, like JEI's `@JeiPlugin`).

**Why.** D-050; E-05 (general mechanisms). Twilight Forest keeps its integrations in folders but checks `ModList.get().isLoaded("curios")` all over its general code; our rule is stricter on purpose. `tools\names-check.ps1` proves it.

**Example.**
```java
// compat/othermod/OtherModCompat.java: the only place that knows the mod
@Mod.EventBusSubscriber(modid = MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class OtherModCompat {
    @SubscribeEvent static void construct(FMLConstructModEvent e) {
        if (ModList.get().isLoaded("othermod")) Rates.addKind(OTHERMOD_ORES);   // joins the general list
    }
}
```

**Check.** `tools\names-check.ps1` exits 0; every folder has a row in `systems/README.md`, section 6.

### C-28 · Must · Reaching into another mod's internals has a fallback, and says so
**Rule.** Reflection or a hook on another mod's (or Forge's) internals catches its own failure, falls back to the slow correct way, and logs what failed and what the fallback is; the version it was written for is recorded (E-08).

**Why.** E-08; JEI reports every plugin's failure and carries on. A mod update renames fields without notice.

**Example.**
```java
try { return (LootModifierManager) GETTER.invoke(null); }
catch (ReflectiveOperationException | RuntimeException ex) {
    LOG.warn("divine_unlocks: could not reach Forge's loot modifiers; they all run (the net after the roll stays)", ex);
    return null;
}
```

**Check.** Every `setAccessible`, `getDeclaredField`, `Class.forName`: a `catch`, a fallback, a log line naming the fallback.

### C-29 · Should · A known clash steps aside, from the folder
**Rule.** When one of our fixes or features clashes with a mod (both change the same thing), the folder for that mod declares it and our code steps aside when that mod is present; the clash is never handled by naming the mod in general code.

**Why.** ModernFix keeps a list of the mods each patch steps aside for ("disable if mod present"); D-050 asks that such knowledge live in the folder.

**Check.** A clash found in a test becomes a folder declaration and a row in the index, with the version.

### C-30 · Must · Dependencies are declared as they really are
**Rule.** `mods.toml` lists every mod we can't run without (`mandatory = true`, a version range, `ordering = "AFTER"` when our setup reads theirs); an optional mod is listed only when a known version breaks us (`mandatory = false` with the working range, so Forge stops with a clear message when that version is installed).

**Why.** Forge, *mods.toml*: Forge checks dependencies before loading and refuses a version outside the range; a wrong `ordering` can make a cycle and crash.

**Check.** Read `mods.toml` against what the code calls.

## 12. Errors and logging

### C-31 · Must · One part failing never takes the others down, and the log says the fallback
**Rule.** Every place where our code hands control to a part (a follower of the stages, a folder, a network part, another mod's code) catches what that part throws (`RuntimeException`, and `LinkageError` when it is another mod's code), logs which part failed and what applies instead, and carries on, except where carrying on would hide the real problem.

**Why.** JEI isolates every plugin, but crashes at once if its own core plugin fails: "Better to just crash immediately, so that it doesn't hide the real problem in the logs." A `LinkageError` is how a mismatch between two mods' versions shows. `Stages` and `DivineUnlocks` do this already ("the net after the roll stays").

**Example.**
```java
for (Part p : parts) {
    try { p.follow(change); }
    catch (RuntimeException | LinkageError ex) { LOG.error("divine_stage: {} failed to follow the change; it keeps its previous state", p.id(), ex); }
}
```

**Check.** Every loop over listeners, folders or parts has the `try`; every log line names the fallback.

### C-32 · Must · No exception is swallowed without a word
**Rule.** A caught exception is logged with its stack trace (as the last argument: `LOG.error("could not read {}", file, ex)`), or, where ignoring it is right, the code says why in a comment. A failure that can repeat on a hot path is logged once per kind and counted, not logged every time.

**Why.** *Effective Java* item 77 (don't ignore exceptions; if you must, say why). SLF4J prints the stack trace when the exception comes last. `Nets` logs each kind of catch once and counts the rest.

**Check.** Search `catch` blocks that are empty or log without the exception.

### C-33 · Must · Crash or carry on, chosen deliberately
**Rule.** At start-up, a must-have hook or a broken build crashes the start, which our boot test catches (C-19). During play, a gate never crashes a player's game: it falls back to the safe side (a net, the previous settings) and records it.

**Why.** A crash at start-up is found by us before the pack ships; a crash in play is found by the player. A silent leak is found by nobody (D-031).

**Check.** For each failure path: when can it happen, and who would notice?

## 13. Testing and debugging

### C-34 · Must · Every change has a test that can fail
**Rule.** Every feature or fix is tested with our tools (`guides/test-tools.md`), the test written first (T-08) and shown to fail against a false claim (T-15), with what it doesn't test said plainly (T-18, R-02).

**Why.** `workflow.md`, part 2. JEI asks for a test with every change to production code.

**Check.** The report names the test and its negative control.

### C-35 · Should · Pure logic gets small fast tests
**Rule** (D-054). Logic that needs no running game (rule matching, which stage wins, the even pattern of structure spots, parsing a design) gets unit tests (JUnit, run by Gradle in seconds) beside our game tests. Small checks inside a world can use Forge's game tests.

**Why.** JEI keeps over a hundred unit test files next to its game tests, one of them checking a performance property (only what is visible gets prepared). Forge, *Game Tests*: in-world tests with a server that exits with the number of failures. Our tools test the whole pack and take minutes to hours; a unit test catches a logic slip in seconds.

**Example.**
```java
@Test void halfTheSpotsIsACheckerboard() { assertEquals(0.5, shareKept(pattern(0.5)), 1e-9); assertFalse(twoNeighboursKept(pattern(0.5))); }
```

**Check.** A pure function changed: its unit test changed with it.

### C-36 · Should · Debug hooks with Mixin's own switches
**Rule.** To see what a hook really did, run a test with `-Dmixin.debug.export=true` (writes every changed class to `.mixin.out`), `-Dmixin.debug.countInjections=true` (C-19) and, when a hook fails strangely, `-Dmixin.dumpTargetOnFailure=true`; check a `@Redirect`'s target with `javap -c` on the mapped jar (Build traps, `workflow.md`).

**Why.** Mixin, *Java system properties*; *Mixins on Minecraft Forge* recommends `debug.verbose` and `debug.export` during development.

**Check.** The test tools can pass these switches.

## 14. Build, layout and documentation

### C-37 · Must · Build the way the project builds
**Rule.** Our mods build with `tools\build-mod.ps1` (D-021): ForgeGradle 6, official mappings, Java 17, the Mixin annotation processor generating the refmap, `options.incremental = false` (Build traps). A bundled library goes inside our jar with jar-in-jar and a version range.

**Why.** ForgeGradle 6 documentation (mappings, `fg.deobf`, jar-in-jar); Mixin, *Mixins on Minecraft Forge* (the refmap carries our hooks across the renaming between development and the real game).

**Check.** The build is reproducible from a clean cache.

### C-38 · Should · Versions are pinned and real
**Rule.** Plugins and libraries are pinned to exact versions (not `0.7.+`, not open ranges), so the build of tomorrow is the build of today; each shipped change raises the mod's version (Forge, *Versioning*: `MCVERSION-MAJORMOD.MAJORAPI.MINOR.PATCH`), and the dependency ranges between our mods follow.

**Why.** An open range downloads whatever is newest the day it builds. Our mods stayed `1.0.0` from their first build until the code audit; since 2026-12-11 each is raised with what it ships (`divine_stage` 1.1.0 and so on), the others name the `divine_stage` they need once (`divine_stage_version` in their `gradle.properties`), and the build plugins are pinned to exact versions.

**Check.** `build.gradle` and `gradle.properties` have no `+` and no open ranges for plugins.

### C-39 · Should · Packages by job, classes with one job, names that say what they are
**Rule.** Each mod has one package (`divine.<mod>`): its general code at the top; `client/` for client-only code; `mixin/` for hooks on vanilla; `compat/<mod>/` (with its own `mixin/`) for each other mod (D-050), `fixes/<mod>/` in `divine_patches`; test-only code in a package of its own (or in `divine_tools`). A class has one job: when its javadoc needs a list of several jobs or it grows past about 500 lines, it is split by job. Classes are named after what they are (`SpawnFilter`, `Rates`); hooks after their target (`ChunkGeneratorMixin`, `...Accessor`, `...Invoker`); imports rather than full names in the code; one statement per line.

**Why.** Forge, *Structuring*: group by job; a `client` package for client code gives "a decent sanity check"; a unique package per mod (two jars with the same package crash the loader). Twilight Forest writes down its rule for what goes where.

**Check.** New files land in the right package; `wc -l` on the largest classes.

### C-40 · Must · Every class says what it is for and why
**Rule.** Every class opens with a javadoc: what it is for, the decision ids it carries out, the document that describes it; every hook says where it hooks, why, and for another mod the version checked. Comments say why, not what. Measured numbers and history go in the docs, with a pointer, not in the code. Java single-file tools stay ASCII (CLAUDE.md).

**Why.** Mixin asks every overwrite to carry who, when and why; Twilight Forest and JEI document every package. The owner and future sessions read the code through its javadoc; our docs (`systems/<name>.md`) say how it works now.

**Example.**
```java
/**
 * Animals placed with new land (D-033): the pick is handed the filtered list. World generation threads; the
 * dimension and biome travel in thread-locals for the call. docs/systems/worldgen.md, section 5.
 */
```

**Check.** Every new class and hook opens with such a javadoc.

## 15. Where the guide meets the rules we have
| Principle | Our rule it carries out or extends |
|---|---|
| C-02 | the Forge rule on sides; new for us (found by the audit) |
| C-04, C-23, C-26 | E-02 (work when the world loads or a stage changes), E-03 (work things out once and remember them) |
| C-09 | CLAUDE.md rule 8 (least code first) |
| C-12, C-13 | D-041 (the design file writes every mod's settings) |
| C-16, C-20, C-28 | E-08 (another mod's internals: last resort, fallback, tied to its version) |
| C-17 to C-22 | the checklist, point 8 ("a test must show that it applied"); D-050 ("every hook shows that it applied") |
| C-24 | T-02 (measure on the large pack), R-01 (estimates are called estimates) |
| C-27, C-29 | D-050, E-05 (rules stay general) |
| C-31 to C-33 | D-031 (the player never notices a lock): a leak must be caught by us |
| C-34 | T-08, T-15, T-18, R-02 |
| C-37 | D-021, the build traps of `workflow.md` |

**Where a practice outside differs from what we do, and what this guide keeps:**
1. **Showing a client our mods are needed.** Forge's `displayTest = "IGNORE_ALL_VERSION"` is meant for mods with no server part; ours have both, and use it so that a game without our mods can still join a server that has them, and the other way round ("a client without the mod still joins", `systems/worldgen.md`, section 10). Kept; the protection against a different build moves to the channels' version checks (C-14).
2. **Settings.** Forge's own settings system (TOML, checked values, server settings sent to clients) is the usual way; ours are JSON files written by the generator (D-041). Kept; C-12 and C-13 carry over what Forge's system would give.
3. **Package names.** Forge recommends a top-level package you own (a web domain); ours is `divine.<mod>`. No two of our jars share a package, so the loader is safe; a clash needs another mod using the same `divine.<name>` packages. Kept unless the mods are published on their own.
4. **A central list of clashes.** ModernFix names the mods each patch steps aside for in one central list; D-050 forbids naming mods in general code, so C-29 puts that knowledge in each folder.
5. **A switch that removes the hook.** In ModernFix a patch switched off is never applied; in `divine_patches` a switch turns the fix's effect off and its hook stays (`systems/patches.md`, section 4, D-046). Kept: with optional hooks a fix that can't apply doesn't crash; revisit if a fix ever fails in its hook itself.

## 16. Decided with the owner (2026-12-09)
The guide's four proposals, approved after each was explained in detail ("yes i say yes to all of them!"). The code follows them since the audit's refactors were built, 2026-12-10 and 11 (`docs/systems/code-audit-plan.md`, section 5); the full wording is in `decisions.md`.
- **D-051. This guide binds our code.** Its **Must** principles bind new code and refactors; a departure from a **Should** is explained in the code; point 11 of the build checklist (`workflow.md`, part 2) and `CLAUDE.md` point here, and a report names the principles its change touches.
- **D-052. MixinExtras is bundled in our mods** (inside our jars, jar-in-jar; Forge loads the newest copy any mod brings): the injectors that chain (C-17) where we only adjust or wrap, and `@WrapMethod` for the start-and-end pairs (C-06). The audit's steps 3 and 7, one mod at a time with its tests; listed in `modlist.md`'s libraries when first bundled.
- **D-053. Every hook proves it is in place** (C-19): hooks on Minecraft and Forge must apply in every mod (`"defaultRequire": 1`, `divine_unlocks`' included); hooks on other mods stay optional with `expect = 1`, and our test tools run with `-Dmixin.debug.countInjections=true`. The audit's step 4.
- **D-054. Pure logic gets unit tests** (C-35), run with every build. The audit's step 10.

## 17. Review checklist
For a review of our code (a new piece, or the audit). Each line names its principle.
- [ ] Client code behind a client door (C-01); the client writes no server state (C-02).
- [ ] Each hook says its threads (C-03); shared data are snapshots (C-04); no lock or foreign call under a lock on hot paths (C-05); every "enter" undone in a `finally` or at a boundary (C-06).
- [ ] Listeners on the right bus, parallel setup work in `enqueueWork` (C-07); world state cleared at server stop (C-08).
- [ ] Data before code (C-09); settings checked, last good kept, summary logged (C-12); shared settings from the server (C-13).
- [ ] Channels versioned and strict (C-14); messages one way, bounded, on the game's thread (C-15).
- [ ] No `@Overwrite`; each `@Redirect` justified; chaining injectors where available (C-17); sturdy targets (C-18); hooks proved to apply (C-19); other mods' hooks `@Pseudo`, `remap = false`, version in javadoc, row in the index (C-20); added members `divine$` (C-21); mixin settings complete (C-22).
- [ ] Hot paths: a lookup only, measured, no allocation (C-23 to C-25); caches with owner, end and limit (C-26).
- [ ] No mod named in general code (C-27, `tools\names-check.ps1`); internals with fallback (C-28); dependencies declared (C-30).
- [ ] Failures isolated and the fallback logged (C-31); nothing swallowed (C-32); crash or carry on chosen (C-33).
- [ ] A test that can fail (C-34); unit tests for pure logic (C-35).
- [ ] Pinned versions (C-38); package, size and names (C-39); a javadoc on every class and hook (C-40).
