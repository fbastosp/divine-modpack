# Mod intake: judging a mod's code, and the report

> **Status:** current · **Updated:** 2026-12-24
> **Scope:** the checklist for judging a mod's code (step 3 of the intake) and the report's template (step 8). The steps themselves, 0 to 8, are the `intake` skill: `.claude/skills/intake/SKILL.md` (or type `/intake <link>`).
> **Read when:** reading a mod's code, or writing its report. Reports go in `docs/mods/`; a rejected mod's report moves to `docs/archive/mods/`.
> **Related:** `code-principles.md` (the principles the checklist applies, `C-##`), `modpack-principles.md` (a professional pack builder's lessons on choosing mods and what they cost, `MP-##`, taken into account at every intake: D-071; Connector and little-known mods judged one by one: D-074), D-032 (what a mod changes in vanilla).

Where another document says "mod intake, step 5b" and the like, the step is in the skill.

## Judging a mod's code (checklist)
The intake's step 3 goes through these nine parts, on the mod's source or its decompiled code (`tools\decompile.ps1`). Each points to the principle in `guides/code-principles.md` that says why it matters. A red flag is not a verdict: the report says what it would cost us. The boot test (step 5) catches crashes; this catches what a boot test can't.

**1. Upkeep and source** (C-34, C-40)
- Look at: is the source public and under what licence; last release for 1.20.1 Forge; open crash and compatibility issues; whether its author answers them; whether it has tests; whether it is made with MCreator (its code then comes from a generator: look harder at parts 4 and 5). **Who made this file** (D-076, `guides/modpack-principles.md`): the author's own release, or someone else's port to our version (a port is reviewed as a different mod: MP-19); **whose add-on it is**, if it adds to a bigger mod, and how well that one is kept (community add-ons of big mods are a frequent source of crashes, and a base that stops being updated takes its add-ons with it: MP-17); **the libraries packed inside its jar** (`META-INF/jarjar/`) with their versions, since a removed mod can live on inside another and an old packed copy can override a newer one (MP-43).
- Red flags: no source and an obfuscated jar; abandoned with open crashes; a licence that forbids patching (our fixes then can't touch it, D-046); an unofficial port where the original exists for our version; an old copy of a library the pack carries newer elsewhere.

**2. Client and server** (C-01, C-02)
- Look at: calls to `Minecraft.getInstance()` or `net.minecraft.client` classes outside its client package; `@OnlyIn` used on its own classes (Forge says there is "NO reason" to); static fields both its server and client code write; packet handlers that touch the world without `enqueueWork`.
- Red flags: any of these. The first crashes a dedicated server (the boot test shows it); the others break single player in ways a boot test doesn't show.

**3. Hooks into other code (mixins)** (C-16 to C-22)
- Look at: the mixin settings files its jar lists (the `MixinConfigs` line of its manifest, `META-INF/MANIFEST.MF`, where Forge 1.20.1 looks for them; a rare mod adds more from its own code); for each hook, its target and its kind. Count `@Overwrite` and `@Redirect` (they don't chain: a second mod hooking the same spot breaks), `@Inject(... cancellable = true)` at the start of game methods (they can skip other mods' hooks), and hooks into other mods' internals. Prefer what chains (`@WrapOperation`, `@ModifyExpressionValue`, `@ModifyReturnValue`).
- **Against our own hooks:** run `tools\hook-scan.ps1 -Mods <its jars>` (the overlap scan): it reads our mods' hooks and the mod's from the jars and lists every game method both hook, with each hook's kind, where it sits, whether it can cancel, and what the pair means; it exits 1 when a pair clashes. A mod that replaces a whole method we hook (`@Overwrite`) or owns the same call as one of our hooks (`@Redirect`, `@ModifyConstant`) makes one of the two fail (ours stops the boot test, since it must apply). A hook that cancels a method at its start skips whatever comes later in it; the notes our hooks keep on a thread are wrapped around the whole method for that reason (C-06: seven of YUNG's mods cancel `tryGenerateStructure` that way), but a gate of ours later in the same method would not run for those calls: say so in the report. Then boot the mod with ours under the hook check (step 5 does: `docs/guides/test-tools.md`, "The hook check").
- Red flags: overwrites of busy vanilla methods (ticking, world generation, loot, spawning, rendering); `@Redirect`s on calls other mods commonly wrap; hooks on other mods' internals without a version check.

**4. Performance** (C-23 to C-26)
- Look at: handlers that run every tick (`TickEvent`, `LivingTickEvent`, block entity `tick` methods) and what they do each time; work done per block, per chunk or per spawn (searches, `level.getEntities` over large boxes, streams, new lists); structure searches it triggers (maps in loot, `/locate`-like code: the pack's open performance problem); caches without an end (C-26); logging inside loops. When in doubt, a spark profile on the large pack in the performance phase (T-02).
- **A mod that finds things** (a compass, a map of its own, a hint or a quest that points somewhere; D-083): how it searches (through the game's own search, or with a loop of its own), on which thread, with what limit, and whether it shows what a stage still keeps out. One that goes through the game's search off the server thread already gets everything we built for finders: the search fixes, what can't exist answered at once, the design's reach. One with a loop of its own needs a folder of its own in our mods, as the two compasses have (`docs/systems/README.md`, section 6); one that searches on the server thread freezes the game for as long as it searches. Measure it with `tools\finders-measure.ps1`, on the large pack.
- Red flags: a search or a scan every tick; world generation from its own queue after chunks load (the OreSpawn way: Chaos Persists); per-tick work for every entity of its kind with no distance limit.

**5. Threads and world generation** (C-03 to C-06)
- Look at: features and structure pieces that reach the live world (`ServerLevel`, `level.getChunk`) instead of the `WorldGenLevel` they are given (a classic cause of deadlocks and "far chunk" warnings); static maps filled from world generation without thread-safe collections; `ThreadLocal`s or "currently doing" flags set in one hook and cleared in another.
- Red flags: any of these: they show up as rare freezes, corrupted chunks or a stopping world that never finishes saving (Chaos Persists' relight, `docs/systems/patches.md`).

**6. Compatibility** (C-27 to C-30)
- Look at: how it handles optional mods (its own folder per mod, or checks spread through its code); hard dependencies and their versions; Fabric mods through Sinytra Connector (more indirection, more risk; judged one by one, and given a choice of similar value the Forge-native mod is preferred: D-074); how it adds world generation (data, TerraBlender, Blueprint, code: D-025); reflection into other mods' fields; clashes reported with mods already in the pack.
- Red flags: hard dependencies on libraries we don't otherwise need; reflection into other mods without a fallback; world generation that names `minecraft:overworld` in code (D-027).

**7. What it changes in vanilla** (D-032)
- Look at: its mixins and event handlers that change vanilla mechanics; data files it overrides under the `minecraft` namespace (recipes, loot tables, tags, worldgen files); vanilla loot tables it adds pools to in code; game rules or defaults it changes.
- Report: every change, one line each, for the owner to judge.

**8. Data and settings** (C-09, C-12)
- Look at: what can be tuned without code: its config (spawn rates, structures, starting items, features), whether its content is data (tags, loot tables, worldgen as datapack files) that a datapack or our design file can adjust, and whether its config is read at the right moment and survives a bad value.
- Red flags: content and rates hard-coded in Java; starting items or guide books given with no switch (then a fix in `divine_patches`, per the owner's rule of 2026-12-06).

**9. Ways around our stages** (every mod, whatever its kind: D-031, D-088; the owner's prompt 19 in `docs/roadmap.md`)
- What already holds, for any mod: a locked thing is out of recipes, loot, drops, trades, enchanting, natural spawns and structures, with nets behind them (`docs/systems/unlocks.md`, section 3).
- Look at everything else that could hand a player something early. **Travel:** waystones, teleport items or commands, portals of its own, into a dimension or an overworld copy past its portal. **Turning one thing into another:** uncrafting, recycling, transmuting, copying; an open item may give back a locked ingredient. **Giving:** gifts, quests, kits, machines, tools that make random items. **Calling:** items or blocks that summon creatures. **Showing:** item lists, maps, finders, bestiaries and recipe screens of its own that name what isn't open yet.
- Report: each way found, read or tried, whether something locked comes through, and what closes it: its own setting, a recipe or an item left out, or a fix, brought to the owner as options (E-14). "None found" is an answer too, with what was looked at.

## Report template: `docs/mods/<slug>.md`
- **Verdict:** recommend / maybe / reject, in one line
- **Facts:** version, license, last update, downloads, dependencies, side (client / server / both); the safety check (step 0); the author's own release or a port; whose add-on it is; the libraries its jar carries
- **What it costs** (D-076; MP-02, MP-03), against the budget of D-073 and D-077 (single player on the owner's PC, given about 8 GB, at 60 frames a second on average): **memory and loading** (the blocks, items, models and recipes it registers; the seconds and the megabytes of models it adds to the start), **server time** (its share of the server's tick, playing and generating land), **frame time** (what it takes off the frame rate); each with its number and how it was measured. Until the measuring kit, the standard measurement and the atlas's counting of what each jar registers exist (`docs/backlog.md`, P2), what the atlas shows and what reading the code says, marked as such
- **What it adds:** every system it adds, explained for the owner (S-04), and its bosses, mobs, dimensions, structures and gear (from the atlas)
- **How a player learns it** (every mod with something to use or to meet; D-069, D-090): what it explains itself with (the report's line, plus the tooltips, screens and recipe-viewer pages its code draws), what a player would still need a wiki for, what it tells too early (D-031) or would tell wrongly after our changes, and the cheapest way to fill the gap. Nothing to learn is an answer too
- **Quality:** boot test result, errors, open issues, maintenance, what players say (step 4), and the checklist "Judging a mod's code": each of its nine parts answered in a line or two, with the red flags found and what each would cost us (nothing, a setting, a fix in `divine_patches`, a folder in one of our mods, or a reason to reject)
- **Worldgen, per dimension** (worldgen mods only): how it adds or changes generation, and what `divine_worldgen` can keep out of dimensions that don't allow it (D-025)
- **Overlaps and conflicts** with mods already in the pack: a second mod doing the same job (MP-20); a material or a gear line another mod already adds, judged case by case, since materials of the same name can belong to different tiers and rarities (D-075)
- **Bosses and encounters** (content mods; D-090): every one, a row each, with what the progression could need from it and whether it is mandatory (`.claude/skills/intake/content-mods.md`, section 2)
- **In the progression** (content mods): the three tests' results and the eleven questions of the same page, section 4
- **Where it could go** (content mods): two or three places with their trade-offs, for the owner to choose from; the real progression isn't written yet (`docs/progression/README.md`)
- **Against the principles:** adventure only, no bloat, integration, rarity, smooth difficulty, minimal convenience
