# Engineering rules: how we build and test

> The working rules learned while building, each with where it came from. `principles.md` says what the pack must
> be; this page says how the work is done so that it gets there without the owner finding the problems himself.
> Claude adds a rule here whenever a mistake or a playtest teaches one; a rule is never silently dropped.

## Definition of done (also in `CLAUDE.md`)
- The change lives in `pack/` or `mods-src/`, never only in an instance.
- Server boot test passes: reaches "Done", with no new ERROR lines attributable to the change.
- Client-affecting changes are verified by the automated client test (`tools\client-test.ps1`, `guides/test-tools.md`) for what has a yes or no answer, and by the owner in the dev instance for how it looks and feels.
- What a player does on the server (kills, pickups, travel, advancements) is verified with the test player (`/testkit`).
- Docs are updated (see "Keeping the docs" in `docs/README.md`).
- The report says what changed, how it was verified, and what the owner should playtest.

## Design rules
| # | Rule | Learned from |
|---|---|---|
| E-01 | **Start from the source.** Find the list the game picks from and take locked entries out of it. Don't check each result afterwards. | Step 3: "check and hide" came first and had to be replaced (D-033). |
| E-02 | **Do the work when the world loads or a stage changes, never during play.** Killing a mob, opening a chest or opening a screen costs nothing extra. | The JEI page check and the stage-opening pause (D-034). |
| E-03 | **Work things out once and remember them** until the rules or the tags change; opening a stage should be a lookup. Check that the memory really survives: receiving the same rules again must not clear it. | The recipe fix did nothing on the large pack until the memory stopped being thrown away (2026-12-05). |
| E-04 | **Use the direct answer where there is one; keep the slow general method for the odd cases.** | 19,000 of 23,000 JEI pages had a direct answer; the check went from 4.5 s to 0.57 s. |
| E-05 | **Rules stay general:** by what a thing is or names, never by mod. A fix that names a mod is an exception the owner approves. | Potions, tipped arrows, breeding pages; D-027, D-028. |
| E-06 | **Treating a symptom is not a fix.** Find the cause in the other mod's code before changing ours. | Splitting JEI's list update into groups made the owner's freeze worse; the cause was one refresh per entry. |
| E-07 | **When handing a collection to another mod's code, mind how it will be searched.** A list asked "do you hold this?" thousands of times is slow; hand over a set, by identity where equality is expensive. | 3.9 s spent in JEI's `removeAll` for 34,000 pages. |
| E-08 | **Reaching into another mod's internals is a last resort,** always with a fallback to the slow correct way, and recorded as tied to that mod's version. | The quiet viewer's patch and JEI's hidden record (JEI 15.20). |

## Testing rules
| # | Rule | Learned from |
|---|---|---|
| T-01 | **Use the test tools before asking the owner for a run.** He playtests for look and feel, not to find what a script could have found. | Owner, 2026-12-04: "why do I have to make a run?" |
| T-02 | **Measure on the large pack** (the old instance, about 175 mods) before saying something works or what it costs. Small-set numbers misled three times. | Page check estimated at 2 s, measured 4.2 s; recipe fix invisible on the small set. |
| T-03 | **Test the heavy case too:** one stage that brings every content mod at once (`tests/client/big-all*.json`). What doesn't scale shows there. | The owner's trial of 2026-12-05. |
| T-04 | **Test what a player does, in the order a player does it.** Around a stage opening: inventory closed, opened right after, already open; right after joining; after `/reload`. Every client change is measured in all of them. | The owner hit two freezes by opening the inventory right after the kill; the tests had waited 20 s first. |
| T-05 | **Every such test carries a limit on the longest frame,** so a regression fails the test instead of reaching the owner. | Same. |
| T-06 | **Keep the test's own work out of what it measures.** Put a mark before the test inspects anything. | A 1.0 s frame that was the test's own JEI inspection. |
| T-07 | **Have a baseline:** the same moment without our mods (`tests/client/big-join-baseline.json`), to tell what is ours from what is the pack's. | The first inventory opening after joining: 0.41 s is the pack's own. |
| T-08 | **Write the test first** for a new step: what the test player does and what counts as a failure. | Step 3's leaks were found by the owner playing. |
| T-09 | **One game client or large test at a time** (16 GB PC; the large client test needs `-Memory 6G`). A run stopped for low memory is restarted only when the owner says so. | Two runs stopped for low memory. |
| T-10 | **A test client "without our mods" still needs the test driver** (`-NoOwnMods -ExtraMods` the testkit jar), or it sits at the main menu. | 2026-12-05. |

## Reporting rules
| # | Rule | Learned from |
|---|---|---|
| R-01 | **An estimate is called an estimate, and replaced by a measurement before it is relied on.** | Estimates off by a factor of two, twice. |
| R-02 | **Say what was not tested** as plainly as what was. | BetterNether and BetterEnd worldgen: locked, booted, never surveyed. |
| R-03 | **Don't hand the owner a build until every case passes on the large pack, with numbers.** | 2026-12-05. |
| R-04 | **When a result contradicts what was said earlier, say so first.** | The page check becoming "report-only"; the 2 s estimate. |

## Build traps
- Mixin's name table is emptied by a partial recompile: our mods' `build.gradle` set `options.incremental = false`.
- Java single-file tools run on Java 17, which reads source as Windows-1252: keep them pure ASCII.
- PowerShell 5.1: `Get-Content -Raw` then writing back damages non-ASCII characters (arrows in the backlog, 2026-12-05); edit docs with the file tools or Git Bash. It also mangles double quotes inside `git commit -m`: write the message to `.cache\commit-msg.txt` and use `git commit -F`.
- Perl one-off edits: use `s#...#...#` delimiters; with `|` as the delimiter a `\|` becomes alternation and the text lands at the top of the file.
- `PlayerList.reloadResources()` re-reads players' advancements from disk and loses what they earned since the last save: send tags, recipes and the recipe book directly.
- Forge refuses advancements for a `FakePlayer`: the test player is a real `ServerPlayer` on an embedded connection.
- JEI can't lay pages out inside `onRuntimeAvailable` ("Jei Client Configs have not been created yet"): do it after its start.
