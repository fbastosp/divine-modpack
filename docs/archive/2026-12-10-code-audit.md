# Worklog: the code audit's eleven steps, built in one unattended run (2026-12-10 and 11)

> **Archive, not current.** How things are today: each mod's document (`docs/systems/stage.md`, `unlocks.md`, `worldgen.md`, `patches.md`), `docs/guides/test-tools.md` (the new tests and the hook check), `docs/guides/code-principles.md`, `docs/decisions.md` (D-055). Every step's changes, tests and numbers: `docs/systems/code-audit-plan.md`, sections 5.1 to 5.3.
> **System:** all four shipping mods, `divine_tools`, the test tools · **Decisions:** D-055 (picked by Claude on the owner's delegation); D-051 to D-054 carried out · **Rules taught:** T-21 to T-24 and five build traps (`docs/workflow.md`).

## What the owner asked for
To run the whole code audit planned on 2026-12-09, all eleven steps, "on your own from start to finish", in the order 1, 2, 4, 5, 3, 6, 7, 10, 8, 9, 11, with his go for every step and his permission to carry on when something failed; step 6's pick left to Claude by a rule ("(a) if JEI reads the brewing lists in one place, otherwise (b)"); anything sizeable outside the plan to be written up as a finding, not built; every step committed and pushed, the plan updated after each step so that a restarted session could resume from the repository.

## What was done, in order
| Step | Result | Kept |
|---|---|---|
| Read first | `CLAUDE.md`, `docs/README.md`, `workflow.md`, the backlog, the code principles, the audit plan, D-051 to D-054, the worklog of 2026-12-09; then the code each step touches | yes |
| 1. Tests first | counters for the three findings made by reading, a single-player client test (`tests/client/sides.json`), a paired-hooks test (`tools\pairs-test.ps1`) with its own negative control. All three findings confirmed by running | yes |
| The paired hooks on the old instance | the test passed there before any fix: the order in which Mixin applies the mods' hooks happens to be the safe one in that pack. With YUNG's ten mods alone on vanilla it fails (63 ends skipped in 1,156 chunks). The exported class (`-Dmixin.debug.export=true`) showed why | yes (the explanation is in `worldgen.md`, section 17) |
| 2. The client stops writing server state | the stages message from this game's own server no longer writes `Content`; the client no longer rebuilds the potion lists there | yes |
| 4. Hooks prove they apply | `divine_unlocks`' vanilla hooks must apply; `expect = 1` on optional hooks; the test tools start the game with Mixin's injection count | yes |
| The count on the whole old instance | the boot stopped on a hook of ModernFix's own: the count is global and expects every mod's hooks to apply. First written into the guide as "none of the old instance's mods fails it" before it was run; corrected | the tools now fall back, saying so, on a hook that isn't ours; finding X-5 for the owner |
| 5. Channels refuse a different build | both channels use Forge's `acceptMissingOr` | yes |
| 3. Every "enter" is undone | MixinExtras 0.4.1 bundled; 17 start-and-end pairs became wrappers; the guard for a skipped end removed | yes |
| 3, tried: the gate inside the structure wrapper | considered and not done: the structure gate would then run before the other mods' hooks at the method's start and count structures YUNG's mods cancel; it stays a hook at the start, in its old order | dropped |
| 6. Potion recipes while the viewer builds | JEI 15.20 reads vanilla's recipes through two functions asked for every item, so pick (b): a net at the end of every brew, on Forge's own event. The test kit's watch now finishes a brew every tick | yes (D-055) |
| 7. Chaining hooks | the 21 `@Redirect`s became `@ModifyExpressionValue`, `@WrapOperation` or `@ModifyArg`; MixinExtras in `divine_unlocks` and `divine_patches` too | yes |
| 10. Unit tests | JUnit 5 in three builds, 30 tests, each mod's seen to fail on a deliberate break | yes |
| 10, a test of its own that was wrong | "another seed moves the pattern" failed: a shift by an even number of cells leaves a quarter pattern as it was. The claim was too strong, not the code; the test now asks eight worlds with an uneven share | yes (the corrected test) |
| 8. Build and versions | Mixin settings 0.8.5, plugins pinned, versions raised, the server tells a joining client its portal settings | yes |
| 9. Tidying | no lock on item lookups, imports, two silent fallbacks now logged once, thread notes | yes |
| 9, tried: test-only code into a package of its own | `Survey` and `RatesDump` moved and compiled: 29 internal members of the mod would have to become public | dropped; both classes say why they stay |
| 11. The overlap scan as a tool | `tools\hook-scan.ps1` and `tools/HookScan.java` (annotations and refmaps read with ASM); 22 methods of ours hooked by the old instance's mods too, none of a clashing kind | yes |
| How the long tests were run | a second checkout at a commit (`.cache\wt`, a git worktree with links to the shared folders) runs the chain of old-instance tests while work goes on in the main one (T-21) | yes |
| A chain on step 7's commit, stopped after 13 minutes | all eleven steps were built by then; it was restarted once on the final code so that every long test is about what ships | the final chain |

## Where it ended
- **All eleven steps built, tested and pushed.** Per step: `docs/systems/code-audit-plan.md`, section 5.1 (one line each) and 5.2 (what changed, the tests, the numbers, what wasn't tested); what became of each of the audit's findings: its section 4.6.
- **The three findings made by reading were real:** the client wrote the server's stage state in single player (4 times in a one-minute session, once leaving it wrong); a locked potion was brewable while JEI rebuilt (16 of 65 server ticks with JEI alone, 70 of 108 with the old instance's mods); ends of paired hooks were skipped with YUNG's mods alone (63 in 1,156 chunks), though not in the old instance.
- **The code now:** the client writes none of the server's stage state; every note a hook keeps on a thread is opened and closed by one wrapper; no hook owns a call (21 redirects became injectors that chain); `divine_unlocks`' vanilla hooks must apply; the three channels refuse another version; a net stands at the end of every brew; 30 unit tests run with every build; versions are raised and the build pinned; MixinExtras 0.4.1 rides in three of our jars.
- **The tests now:** `tools\pairs-test.ps1`, `tests/client/sides.json`, the hook check in both test tools (with its fallback when another mod's hook fails it), the unit tests, `tools\hook-scan.ps1`; and `tools\client-test.ps1 -NewWorld`, `tools\server.ps1 -JvmArgs`.
- **The final chain, on the code that ships** (one large test at a time, about six and a half hours from a second checkout): the large single-player test, the heavy stage opening, the mods we hook under the hook check, paired hooks, loot and rates on vanilla; paired hooks, loot, rates, overworld copies, terrain mods per dimension, twelve mods locked and unlocked, and the 1-to-1 comparison on the old instance: all pass. Two "failures" on the way were the tests' own: the rates checker judged a structure on a yardstick of three (corrected, T-18), and the locks test never said its exit code (corrected). The absence test on the old instance passes too (65 mods behind one stage: nothing locked in 66,904 loot rolls; a roll costs 6.06 µs against 6.03 before the audit).
- **Decided by Claude on the owner's delegation:** D-055 (the net at the brewing stand).
- **Written up for the owner instead of built:** finding X-5 (the hook check is every mod's; what was built is the fallback, the options are in the plan's section 5.3).

## Found on the way
- **Mixin finds every mod's hook spots before it writes any hook in.** A hook at a method's end never covers the return another mod's cancel adds, and hooks at a method's start run in the order the mods' hooks were applied, which follows from the set of mods installed. Seen in the exported class and in Mixin's source (its passes run over all mixins of a class: prepare, then inject).
- **Mixin's injection count (`-Dmixin.debug.countInjections=true`) is global and expects every hook of every mod to apply once** (`expect` defaults to 1). ModernFix 5.25.1 has a hook that doesn't apply on Forge 47.4.28 (`perf.fast_registry_validation.ForgeRegistryMixin`, `skipMultipleRemap`).
- A hook on a `@Pseudo` target whose mod isn't installed is never applied, so nothing counts it: `expect` can't fail for it.
- MixinExtras on Forge 1.20.1 with ForgeGradle needs no start-up code of ours: the `mixinextras-forge` artifact starts itself ("Initializing MixinExtras via ... version=0.4.1" in the log). Its wrappers and `@WrapOperation` are written into a class after every mod's ordinary hooks, which is why a wrapper sits around another mod's cancel.
- JEI 15.20.0.118 reads potion recipes in three places: Forge's list once, vanilla's through `PotionBrewing.isIngredient` and `PotionBrewing.mix`.
- With JEI alone, JEI's rebuild after `/reload` holds the client for 0.4 to 0.5 s; with the old instance's mods for 3.9 s. A brew takes 20 s.
- The client's own rebuild of the potion lists on a stage message (the audit's U-2a) never rewrote anything in the runs: the server had done it before it sent the message. Removed all the same.
- `ImmutableMap.values()` (Forge's loot modifier manager) hands out the same collection at every call, which lets the loot modifier hook keep its list worked out beforehand while still wrapping the call.
- The overlap scan read from annotations finds more than the scan by hand of 2026-12-09 did (which searched for names among strings).

## Left open
`docs/backlog.md`: "Waiting on the owner" (the two points of this run: finding X-5 and the alternative to D-055), and "Our code against the code principles" (what the run did not cover).
