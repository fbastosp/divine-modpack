# Worklog: a brewing stand that never starts on a locked potion, and the hooked-mods boot (2026-12-11)

> **Archive, not current.** How things are today: `docs/systems/unlocks.md`, section 4 (brewing while the recipe viewer builds); `docs/guides/test-tools.md` ("The two sides in single player", "The hook check"); `docs/guides/mod-intake.md`, step 5b; `docs/decisions.md` (D-056, D-057).
> **System:** `divine_unlocks`, `divine_tools`, the test tools · **Decisions:** D-056, D-057 (both the owner's, the same day) · **Before it:** the code audit's run, `2026-12-10-code-audit.md`, whose two open points these were.

## What the owner asked for
After the audit's report he asked what the hook check is and why ModernFix fails it, and, about the potions: "shouldnt the ifx here just be that nothing happens or starts like the potion doesnt exist?". On the proposal that followed (one hook on the brewing stand itself, not the three into JEI) he answered: "yes build it, and yes to the hook check boot".

## What was done, in order
| Step | Result | Kept |
|---|---|---|
| A test with a real brewing stand, before any fix (T-08) | the test kit's `brewstand start / report / bench`: a stand block placed beside the player and left to the game's tick. With JEI alone, across `/reload`, a stand holding the locked potion's bottle and ingredient ran its arrow for 20 ticks and used one of its 20 fuel charges: the gap D-055 had described from reading, now measured | yes |
| The hook | `BrewingStandBlockEntityMixin` in `divine_unlocks`, a `@ModifyExpressionValue` on the stand's own "can I brew?" inside its tick, and `Nets.startable`: a stand that isn't brewing starts only if one of its bottles would come out as something that exists. `/divine brewing` counts the ticks a stand was held back | yes |
| The same test after it | JEI alone: arrow 0 ticks, fuel 20 of 20, held back in 19 ticks; after the stage a waiting stand starts by itself (45 ticks running) and a fresh one finishes a whole brew into the potion. The old instance's mods: arrow 0 ticks, fuel 20 of 20, held back in 76 ticks, the whole brew after the stage | yes |
| The overlap scan on the new hook | 23 methods of ours hooked by the old instance's mods too (22 before), none clashing; the new one is the brewing stand's tick, which Radium hooks twice | yes (`analysis/hook-overlaps.md`) |
| A step added for what the scan showed | "a waiting stand starts by itself once the stage opens": passes with JEI alone. Its run with the old instance's mods was stopped by the PC running low on memory and was not started again | **not tested there** (`docs/backlog.md`) |
| The hooked-mods boot as a tool | `tools\hooked-boot.ps1`: the overlap scan now also lists the classes of other mods our hooks go into and the jar holding each (`-Targets`), with whether the hooks are client-only; the tool copies those jars and what they need, boots them with ours under Mixin's count with every changed class exported, and passes only if the count stayed on and every hooked class a server uses was loaded | yes |
| Its runs | the old instance's mods plus Chaos Persists: 6 jars, count on, 8 of 9 hooked classes proved (the ninth is JEI's client hook). Two negative controls (T-15): ModernFix added to the set, FAIL ("nothing is proved"); one of our hooks pointed at a method that doesn't exist, FAIL (the boot stops) | yes (`analysis/hooked-boot.md`) |

## Where it ended
- **A brewing stand doesn't start on a potion that doesn't exist yet** (D-056): no arrow, no fuel used, on vanilla with JEI and with the old instance's mods; the net at the end of a brew (D-055) stays behind it.
- **The hook check has a form that works for a whole pack** (D-057): step 5b of mod intake.
- **Cost of the stand hook:** nothing but a comparison for a stand that is brewing; for a stand that is ready and not brewing (no fuel, or held back) its tick took about 2.4 to 2.6 µs with locks on against 0.8 to 0.9 µs with nothing locked (one run each, vanilla and the old instance).
- **Checklist (workflow part 2):** owner: `divine_unlocks` (it is what a player can make); found by the audit, built on the owner's answer (E-14); no config or datapack can do it; general (by what a potion is, no mod named; the names check finds no mod named in code); before the pick (the stand never starts; the net stays an invisible safety net); nothing shown to the player, and vanilla's stand ticks as before for every potion that exists; hook: adjusts and chains (C-17), must apply (C-19, `defaultRequire` 1), server thread only; tests on vanilla and the old instance, both shown to fail before the fix or by a control.

## Found on the way
- A hook into another mod is only counted when its class loads: "the boot passed" proves nothing for a class that never loaded. Mixin's export (`-Dmixin.debug.export=true`) writes each class it changed when it loads, which is how the tool knows.
- Zeta's generator class loads without Quark, and all four Chaos Persists classes we hook load in a plain boot.
- Radium hooks the brewing stand's tick (the overlap scan). It keeps the stand awake while the game's lists say it could brew, so during the viewer's window our hook is asked every tick, as measured (76 ticks).
- A doubled backslash typed into a shell command arrives halved, and a single one inside an inline Perl replacement is eaten: a Java regular expression went in broken (the tool's first run failed on it) and several tool paths in the documents lost their backslashes ("toolshooked-boot.ps1"), found by a search before the commit and corrected. Text with backslashes goes through the editor (E-13 again).

## Left open
`docs/backlog.md`: the waiting-stand step with the old instance's mods (under "Our code against the code principles"), and the ingredient slot during the viewer's window (D-055's option (a), if the owner wants it once the JEI version is settled).
