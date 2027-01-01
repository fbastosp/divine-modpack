---
name: test
description: Find out whether something of ours works - choose the right test, run it on this PC, and judge whether its result can be believed. Use when the owner asks if something works, still works or was tested, after changing one of our mods, the pack, the progression design or a test tool, when something has to be measured (speed, memory, frames, land), when a run failed or was stopped, and before saying that something works.
argument-hint: "[what changed, or what to measure]"
---

# Test: which one, how to run it, when to believe it

How much is enough: the table "How much to test" in `CLAUDE.md` (D-086). It wins over anything here that asks for more. Reading comes first: work out from the code how the thing behaves, then run the few tests that settle what reading can't (S-02).

## You changed this, so run that
Times are for a small set of mods, then with the old instance's 175. "?" means nobody wrote it down: add it after your run. What each tool does and its options: `docs/guides/tools.md`; what each check means: `docs/guides/test-tools.md`.

| Changed | Run | Small | Old instance |
|---|---|---|---|
| any of our mods | `tools\build-mod.ps1 <mod>` (unit tests too), `tools\names-check.ps1` | seconds | |
| a hook of ours | `tools\hook-scan.ps1`; into another mod, also `tools\hooked-boot.ps1` | 4 s; 2 min | 4 s |
| nothing of ours: a new content mod is judged | `tools\content-tests.ps1` (the `intake` skill, step 6b) | about 20 min a mod | |
| does it still start? | `tools\server.ps1`, our jars in `-ExtraMods` | 1 min | 4 min |
| what a person sees: the recipe viewer, screens, frames | `tools\client-test.ps1` with a script of `tests\client\` | 1 to 2 min | 4 to 8 min |
| the copies' portals: the swirl, where they lead, their sizes | `tools\client-test.ps1` with `tests\client\copy-portals-*.json` (what each asks: `docs/guides/test-tools.md`, "The copies' portals"); many trips at once: `testkit trips` | 2 min each | 14 min for trips on a server with all its mods; 6 min in the window with 43 of them (`long-runs.md`, Memory) |
| what a copy has of the overworld beyond its land: phantoms, patrols, cats, sieges, the trader, sleep, nether portals | `tools\copy-life-test.ps1`; on the screen: `tools\client-test.ps1` with `tests\client\copy-life.json` | 3 min; 2 min | 8 min |
| copies of the Nether: each of the Nether's behaviours, the overworld copies and the normal Nether unchanged (`-Before <an older jar>`) | `tools\nether-copies-test.ps1` | 2 min | |
| a mod stays out of the Nethers that leave it out, and gets into the copy that allows it | `tools\nether-copies-keepout.ps1` | 1.5 min | |
| what a mod adds to vanilla's Nether biomes in code waits for its stage | `tools\nether-copies-lock.ps1` | 1.5 min | |
| a copy that can't be made leaves the rest standing | `tools\nether-copies-broken.ps1` | 1 min | |
| is saved land as vanilla makes it: floating blocks, in any world | `java tools\Floating.java count <region folder> <another>` | seconds | seconds |
| the normal Nether, the overworld and the copies named are block for block as without the mods they leave out; each copy holds its own mods | `tools\nether-copies-playtest.ps1` (`-Seed` for other land) | 3 min | |
| stages, amounts and mob strength in a copy of the Nether | `tools\nether-copies-stages.ps1` | 1 min | |
| the way into a copy of the Nether, both ways | `tools\client-test.ps1` with `tests\client\nether-copies-portal.json`; with the old instance's mods `nether-copies-big.json` | 2.5 min | 10 min |
| a mod's lock reaches all it brings, whatever the name, and its commands (a datapack offered as a mod) | `tools\datapack-mod-test.ps1` | 1 min | |
| what can be made, found, dropped, traded, enchanted | `tools\absence-test.ps1` (`-Lock <mod>` for one mod) | 8 min | 40 min |
| what shows in the advancements | `tools\advancements-test.ps1` (`-Lock <mod>` for one mod); on the screen: `tools\client-test.ps1` with `tests\client\advancements.json` | 2 min; 1.5 min | 3 min |
| loot by stage | `tools\loot-test.ps1` | 2 min | 4 min |
| how strong mobs, items and the player are, by stage | `tools\strength-test.ps1` (`-ItemsOnly`: without the creatures; `-PowersOnly`: what they do beside their stats, `-Items` and `-Mobs` for some of them again after a fix); on the screen: `tools\client-test.ps1` with `tests\client\strength.json`, or `big-strength.json` with the old instance's mods | 6 min (2 min; 3.5 min); 1.5 min | 25 min (7 min; 33 min, 12 for a quarter of it); about 6 min |
| how often things spawn, generate, appear, by stage | `tools\rates-test.ps1` | 45 min | 1.5 to 2.5 h |
| what is locked in new land; overworld copies; a structure hidden | `tools\worldgen-test.ps1` (`-Copies`, `-Terrain`, `-Structures`, `-Compare`) | ? | ? |
| a copy that should equal a mod's own world, block for block (of the Nether: `-Of minecraft:the_nether`) | `tools\worldgen-1to1.ps1` | 5 min | |
| a hook that notes "this thread is doing X" | `tools\pairs-test.ps1` | 3 min | ? |
| a world-generation mod we have no code for | `tools\worldgen-compat.ps1 -Mods <id>` | | 7 min a mod, 4 more when its worlds without mods are gone |
| a search answers right, fast, without junk files | `tools\search-test.ps1` | 3 min | |
| map searches in the background, stopping the server mid-search | `tools\background-search-test.ps1` | 17 min | 25 min or more |
| the compasses, maps, what they list, how far they reach | `tools\finders-test.ps1` | 13 min | 1 h 20 |
| what a search or new land costs | `tools\finders-measure.ps1` | ? | 30 min or more |
| the design file | `tools\progression.ps1`, then the tool of what it changed | seconds | |
| how strong mobs, items and bosses are | `tools\balance.ps1` | 3 min | ? |
| biome values (parked, D-066) | `tools\biome-test.ps1`, `tools\biome-client.ps1` | 20 to 40 min | 1.5 h |

Nothing covers it? A few commands to the test player (`/testkit`) on `tools\server.ps1` often do. A new check: `writing-a-test.md`, beside this file.

## Before a run
- **One test server or game at a time,** counting those of agents you start: 16 GB, one set of ports, and two at once spoil both results. The tools refuse a second server and warn about the owner's open game, low memory and a full disk (T-09, T-19, T-39).
- **Tell the owner** what will run and for about how long. A client test opens a game window on his screen.
- **He isn't asked to run what a tool can check** (T-01).
- **A run we usually do is never dropped quietly.** Try it before saying that it can't be done. If it still isn't run, that is said first, as what it is: "I didn't run it, because...". On 2026-12-29 the old modpack's window test was skipped on a guess about memory and reported as if his PC couldn't do it: "we have ran the old instance so many times and all of a sudden you put a stop on it and i had to call your attention, please do not to that again, if so be transparent".
- Longer than about ten minutes: `long-runs.md`, beside this file.

## While it runs
- **Failed or stopped** (memory, a sleeping PC)? Change what stopped it, start it again, say so afterwards. No need to ask: "restart as you want since you have my permission!" (T-09, T-35).
- **Send nothing by hand** to a server a tool is driving, not even a question: the answers get mixed and the run dies. Its log says what it is doing (T-46).

## Can the result be believed?
- **A pass counts if the check can fail.** See it fail once on purpose: a false claim, the fix switched off, the older build. A measuring tool is shown a fault it must see (T-15, T-44).
- **Compare with the same moment without us,** before blaming or clearing our code: the pack does odd things by itself (T-07, T-25).
- **Look at what came out,** not only how much (T-13); at where it went, not only how much moved (T-38); at the land or the screen, not only the plan (T-31).
- **What couldn't be judged is listed as "not judged", with why** (T-18). In the report, untested is said as plainly as tested (R-02).
- **When our counters and the land disagree,** suspect the comparison first (T-16).
- **It contradicts what was said before?** That goes first in the report (R-04).
- **Small sets mislead** about cost and scale: they were wrong three times. Numbers and "finished" come from the old instance's mods (T-02, R-03).
- **An estimate is called one,** and measured before anything relies on it (R-01).

## What each kind of test needs
- **A stage opening:** in the order a player does things: inventory closed, opened right after, already open, just after joining, after `/reload`; once with a stage that brings every content mod (`tests\client\big-all*.json`). Each with a limit on the longest frame (T-03, T-04, T-05).
- **Something taken away** (a biome, a structure): `/locate` it and what depends on it. The game may search to its limit for what can't be there (T-28).
- **A cost:** time before, time after, the difference, where it is paid. Two worlds hold different land, and land has its own cost: add a run where the mechanism is on but changes next to nothing (T-29).
- **An instance's mods:** the tools leave out the mods that spread structures out (T-20). The "hook check" word in the first lines says whether our optional hooks were counted in that run (T-23).
- **A kept game folder** (`-Keep`) keeps its world and the stages opened in it: add `-NewWorld` unless the old world is the point (T-22).
