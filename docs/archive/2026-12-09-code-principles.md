# Worklog: the code principles, the audit of our mods, and four decisions (2026-12-09)

> **Archive, not current.** How things are today: `docs/guides/code-principles.md` (the principles, their sources and where to look things up), `docs/systems/code-audit-plan.md` (the audit and the refactors), `docs/guides/mod-intake.md` ("Judging a mod's code"), `docs/decisions.md` (D-051 to D-054).
> **System:** all four shipping mods (read, not changed), intake · **Decisions:** D-051, D-052, D-053, D-054 · **Rules taught:** none new in `workflow.md`; its checklist gained point 11 (the code principles, D-051).

## What the owner asked for
To research the best practices for Java and Forge 1.20.1 mods (official sources first, then how a few large, well-maintained open-source mods are built) and turn them into one guide for three uses: writing our mods, deciding whether built code needs refactoring, and judging mods before they join the pack. With it, a checklist added to `mod-intake.md`, and an audit of `divine_stage`, `divine_unlocks`, `divine_worldgen` and `divine_patches` against the guide, with a proposed order of refactors and their cost: "Report only: change no code without my go (E-14)." "Take your time; depth matters more than speed." The guide had to agree with our rules, and say so where a practice found outside conflicts with one.

After the report he asked for each proposal to be explained in detail, then: "yes i say yes to all of them!", and whether we need "a bigger doc or a search method to consult all of this with another agent".

## What was done, in order
| Step | Result | Kept |
|---|---|---|
| Sources cloned read-only into `.cache\src\repos\` | Forge docs (branch `1.20.1`, HEAD `2bd2b1e`) and ForgeGradle 6 docs (`FG/6.x`, `cd35bea`); the Mixin wiki (`b2a73a7`) and Mixin's source (`4053421`); the MixinExtras wiki (`d317d8c`); ModernFix (tag `5.25.1+1.20.1`, `8959c2f`), Twilight Forest (branch `1.20.1`, `1bc3a4c`), JEI (branch `1.20.1`, `ee04bd0`). Also the decompiled Minecraft and Forge 47.4.28 already in `.cache\src\decompiled\`, and the JDK's `lib\src.zip` | yes |
| The Mixin wiki on Windows | its checkout failed: one page is named `Flippin'-Mixins,-how-do-they-work?.md`, and Windows refuses `?` in a file name, so git left every page missing. Fixed by writing each page out with `git show HEAD:<page>` under a name without the `?` | yes (the way to redo it) |
| Reference mods chosen | ModernFix (performance; its switch per patch is the model for `divine_patches`; has a faster structure search), Twilight Forest (big adventure content mod, our genre, its own world generator), JEI (the most used library; `divine_unlocks` reaches into it). All three are in the old instance | yes |
| Reference mods considered and set aside | Create and Mekanism (well built, but tech mods: outside the pack's genre, so their patterns matter less to us); The Aether (in the old instance, but Twilight Forest touches world generation more); Curios (a good library, but JEI is the one our code depends on); Embeddium, FerriteCore, Radium (rendering or memory specialists); Lithium (Fabric only) | dropped |
| Official docs read | Forge: sides, lifecycle, events, registries, structuring, configuration, networking, saved data, codecs, conditional data, game tests, debug profiler, versioning, `mods.toml`, access transformers. ForgeGradle 6: configuration, dependencies, runs. Mixin: Forge setup, overwrites, callback injectors (require, expect), injection points, forward compatibility, system properties, `@Pseudo`, priority. MixinExtras: every injector page | yes |
| Facts checked in code | which thread runs which step of world generation (`ChunkMap`, `ChunkStatus`, `NoiseBasedChunkGenerator`, `Util`); Forge's network version helper; `Connection.isMemoryConnection`, `Minecraft.isLocalServer`; the JDK's documentation of `ConcurrentHashMap.computeIfAbsent`, `HashMap.computeIfAbsent`, `ThreadLocal`, synchronized collections | yes |
| Web | Oracle's G1 guide for Java 17 (G1 is the default collector); MixinExtras' setup on Forge (bundle with jar-in-jar; start it from a mixin plugin; to confirm on the first build) | yes |
| Our code read | all 120 Java files (13,485 lines), the 10 Mixin settings files, the builds and `mods.toml`; hooks counted per kind; longest methods measured (none over 104 lines, test tooling) | yes |
| Overlap scan, first try | look for each game method's name as a whole word among the strings of other mods' mixin classes: found nothing. Wrong: a hook names its target with the descriptor attached (`getAvailableEnchantmentResults(ILnet/...;Z)Ljava/util/List;`), so splitting only at some characters never isolated the name | dropped |
| Overlap scan, second try | each jar's mixin classes read together, split at every character that can't be in a Java name, then each name looked for: **22 overlaps in 15 of the old instance's 180 jars** (`docs/systems/code-audit-plan.md`, section 2). The kinds of the hooks that matter read with `javap -v` | yes |
| The guide written | 40 principles (C-01 to C-40), Must and Should, with sources, examples and checks; a summary in everyday words | yes |
| Quotes checked against the sources | five fixed before the report: Twilight Forest's note on its network version (paraphrased), Mixin's line on `expect` (made exact), Forge's "a decent sanity check", JEI's test count ("over a hundred"), ModernFix's reason for removing a cache ("not effective") | yes |
| C-06 reconsidered | first written as "another mod's cancel skips our end hook"; whether it does depends on the order Mixin applies the two mods' hooks, which nothing guarantees; the guide and the audit now say so | yes |
| Intake checklist | eight parts; first draft said Forge 1.20.1 reads mixin settings "only" from the jar's manifest: softened (a rare mod adds more from code) | yes |
| The audit and its plan | findings by mod (S-, U-, W-, P-, X- ids), a scorecard, 11 refactors in order with costs; three findings marked "not reproduced" | yes |
| Explained to the owner; four decisions | D-051 to D-054 recorded; the guide's section 16 now lists them; checklist point 11 and a line in `CLAUDE.md` | yes |

## Where it ended
- `docs/guides/code-principles.md`: the principles, their sources, where to look each thing up, and how to have another agent review code with it.
- `docs/guides/mod-intake.md`: "Judging a mod's code", eight parts.
- `docs/systems/code-audit-plan.md`: what follows the guide (most of it), the gaps (the most important: the client writing the server's state in single player, S-1 and U-2; start-and-end hook pairs another mod's cancel can unbalance, W-1; hooks that can stop applying without a word, U-1 and P-1), and the refactors, first a step that only adds tests to settle what was found by reading.
- No code changed (E-14).

## The owner's question: a bigger document, or a way for another agent to consult all this?
Claude's answer: the guide stays the one rulebook. A bigger document would repeat the sources (which change on their own schedule), break "one current document per topic" and be read less, by people and agents alike. What another agent needs on top of it was added to the guide: a table of where each topic's primary source lives (online and in `.cache\src\repos\`), and how to ask for a review (findings by principle, severity, `file:line`, seen running or only read). Plain search (Grep) over those local copies is exact and takes seconds; nothing heavier is needed. Two small additions offered, not built: a script that clones the reference library again at the same versions (`.cache` isn't in git and can be lost), and the overlap scan as an intake tool (the audit's step 11).

## Found on the way
- Forge 47.4.28 ships Mixin 0.8.5 and no MixinExtras. 30 of the old instance's 180 jars carry MixinExtras (0.2.0-beta.9 to 0.5.0); its Forge jar is 184 KB at 0.4.1 and 631 KB at 0.5.0.
- In Forge 47.4.28 `DistExecutor` itself isn't deprecated; only its old `callWhenOn` and `runWhenOn` are. `NetworkRegistry.acceptMissingOr(version)` accepts the same version, a missing mod, or a vanilla side.
- World generation: biomes and terrain are filled in parallel on the `Worker-Main` threads; structure starts, surface, caves, features and the animals placed with new land run as tasks on worker threads too, alongside the server thread's tick.
- Seven of YUNG's mods switch vanilla structures off with `@Inject(method = "tryGenerateStructure", at = @At("HEAD"), cancellable = true)` (read in Better Strongholds 4.0.3).
- On the enchanting table's choice: Quark uses MixinExtras' `@ModifyReturnValue`; MoreJS and Soulbound inject at its end, cancellable. None clashes with our `@Redirect` inside it.
- ModernFix overwrites `Biome.getTemperature` to drop vanilla's cache (an idea from Lithium); our Tectonic hook at that method's start works with it (the `-Terrain` test passes on the old instance).
- Twilight Forest keeps its integrations in a folder per mod but checks other mods' names throughout its general code; our D-050 is stricter.
- JEI isolates, times and logs every plugin call, and crashes at once only when its own core plugin fails, "so that it doesn't hide the real problem in the logs".

## Left open
`docs/backlog.md`: "Our code against the code principles" (the audit's steps, each on the owner's go) and, under "Waiting on the owner", the pick for the potion recipes while the viewer builds.
