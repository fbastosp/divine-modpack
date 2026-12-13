# How we work

> **Status:** current · **Updated:** 2026-12-13
> **Scope:** roles, the loop every piece of work follows, milestones, sessions, what Claude can reach, and the
> rules for building, testing and reporting, each with what taught it.
> **Read when:** starting any work. The rules in part 2 are binding; Claude adds one whenever a mistake or a
> playtest teaches it, and none is silently dropped.
> **Related:** `docs/README.md` (where each kind of information lives), `docs/vision.md` (what the pack must be), `CLAUDE.md` (hard rules, tools).

# Part 1: the process

## Roles
- **Francisco (owner, creative director):** vision, progression design, the feel of the game, final say on every decision, playtesting.
- **Claude (lead developer, plus some creative direction):** research (mod code, data, configs), implementation (pack, configs, KubeJS, custom mods), automated testing, documentation. Claude also analyses each proposed mod (what it adds, code quality, bugs) and proposes where and how it fits the progression. The owner decides (D-013).

## The loop (every piece of work)
1. **Brief.** You say what you want, in chat, on Miro, or as a backlog line. Vague is fine.
2. **Research.** I read the relevant mods' code, data and configs and come back with what's possible and the options.
3. **Decide.** You pick. I log it in `decisions.md`.
4. **Build.** I change `pack/` or `mods-src/` in small steps.
5. **Verify.** Automated server boot test, the test player and the automated client test (`docs/guides/test-tools.md`), on the large pack where cost matters (`docs/workflow.md`), plus targeted checks (`/locate`, spawning the boss, data dumps).
6. **Playtest.** I sync the dev client; you open the Minecraft Launcher, pick **Divine (Dev)** and press Play.
7. **Feedback.** Tell me in chat (or on Miro). I turn it into backlog items.
8. **Snapshot.** A git commit with a clear message; milestones get a tag.
9. **Record.** At the end of a step or round: the system's document (`docs/systems/<name>.md`) updated in place, a worklog in `docs/archive/`, new decisions, principles and rules (`docs/README.md`, "Rules for keeping the docs").

## Milestones
- **M0: Workspace and toolchain** (in progress).
- **M1: Foundation.** Performance, fixes, utility, libraries and dev tooling, with no content mods. Stable on server and client, with a measured FPS/RAM baseline. Tagged `v0.1.0-foundation`.
- **M2: Progression framework.** Import the Miro design; build the gating primitives (stages; dimension, structure, spawn and item gates; quest skeleton) and test them with placeholder content.
- **M3: Act I content.** The first content batch, integrated.
- **M4 onward:** Acts II and III, custom mods (structure progression, alternate dimension), ports, balancing, polish, release.

## Rules of thumb
- Foundation first; content only goes on a stable base.
- Add mods in batches of at most 10, boot-test each batch, one batch per commit.
- Least code first: config → datapack → KubeJS → custom mod.
- Every mod justifies itself against `vision.md`, or it goes.
- I propose; you decide. Design questions are never settled silently.

## Sessions
- Start Claude Code **inside this folder** so it loads `CLAUDE.md` automatically:
  `cd "$HOME\Documents\Minecraft Project\Divine"` then `claude`.
- Say "continue" and I pick up from `docs/backlog.md`, or give the goal for the session.
- At the end I report what changed, how it was verified, and what to playtest.

## Access map (what Claude can reach)
| Source | How | Status |
|---|---|---|
| This folder (docs, pack, tools) | direct | ready |
| Mod jars: content, data, code | `tools\scan.ps1`, `tools\decompile.ps1`, public repos | ready |
| Old notes, Notion export, old instance | `docs/reference/`, `../Eyes of Divine (Copy)` (read-only) | ready |
| Mod downloads (Modrinth, CurseForge) | packwiz, via `tools\pw.ps1` | ready (D-003) |
| Headless test server | `tools\server.ps1`, synced from the pack | ready (D-007) |
| Mod evaluation | `tools\intake.ps1` (`docs/guides/mod-intake.md`) | ready |
| Dev client | Minecraft Launcher profile "Divine (Dev)", synced by `tools\sync-client.ps1` | ready (D-017) |
| Miro board | Miro connector, for a one-time import | loads on the next Claude Code start, then retired (D-012) |
| Notion | n/a | retired (D-011) |
| Claude.ai project chats | not reachable from here | paste or export what matters into `docs/reference/` |
| Backup and remote | GitHub CLI, public repo `divine-modpack` | waiting on your one-time sign-in (D-018) |

# Part 2: the rules for building, testing and reporting

`vision.md` says what the pack must be; these rules say how the work is done so that it gets there without the
owner finding the problems himself. Numbers are stable: `E-` design, `T-` testing, `R-` reporting.

## Before building: the checklist
Go through it before writing code for a feature or a fix (the owner, 2026-12-07), and say in the report how each point was met. Each line points to where its rule lives; nothing here replaces them.

1. **Who owns it?** Which of our mods (`systems/README.md`, section 1). Code for another mod: **would we want it even if our progression didn't exist?** Yes: `divine_patches`, with a switch; no: the mod whose feature it serves, in its folder for that mod; either way a row in the index (`systems/README.md`, section 6; D-050). Ask the owner when it isn't obvious (E-11).
2. **Did a test or playtest turn it up?** Then report it with the options, and build only on the owner's answer (E-14). Don't stretch an old decision to cover it.
3. **Least code first:** a mod's config, a datapack, KubeJS, before our own code (`CLAUDE.md` rule 8).
4. **General before specific:** it works for any mod, by what a thing is, never by mod (`vision.md`, "General mechanisms"; E-05). Code written for one mod is an exception the owner approves, and goes where point 1 says (D-046, D-050): our general code never names a mod.
5. **Before the pick, decided early:** locked things are taken out of what the game picks from (D-033, E-01); the work is done when the world loads or a stage changes, never during play, and remembered (E-02, E-03).
6. **The player notices nothing, and vanilla stays vanilla:** no lock icons, messages or barriers (D-031); say what it changes in vanilla (D-032).
7. **Cost:** what it adds where the game spends its time (each new chunk, each spawn, each tick), how it will be measured, and on the large pack (`vision.md`, "Everything optimized"; E-04, E-07). The report gives the numbers.
8. **Another mod's code:** reaching into its internals is a last resort, with a fallback, tied to its version (E-08). A hook that may not apply (an optional one) fails silently: a test must show that it applied.
9. **Tests:** with our tools (`guides/test-tools.md`): checks that can fail (T-15), nothing left out unsaid (T-18), one test server at a time (T-19), an instance's structure-spacing mods left out (T-20); on vanilla, then on the old instance before calling it finished.
10. **Docs, decisions, report:** the definition of done (below); a decision in `decisions.md`, a principle in `vision.md` part 2, a lesson as a rule here.
11. **The code itself:** written by `guides/code-principles.md` (D-051): its **Must** principles hold (client and server kept apart, snapshots for what other threads read, hooks that chain and prove they are in place, hot paths kept to a lookup, failures isolated); a departure from a **Should** is explained in the code; the report names the principles the change touches (`C-##`).

## Definition of done (also in `CLAUDE.md`)
- The change lives in `pack/` or `mods-src/`, never only in an instance.
- Server boot test passes: reaches "Done", with no new ERROR lines attributable to the change.
- Client-affecting changes are verified by the automated client test (`tools\client-test.ps1`, `guides/test-tools.md`) for what has a yes or no answer, and by the owner in the dev instance for how it looks and feels.
- What a player does on the server (kills, pickups, travel, advancements) is verified with the test player (`/testkit`).
- Docs are updated (`docs/README.md`, "Rules for keeping the docs").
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
| E-09 | **Reading what a thing holds can miss what its code makes.** Where it is safe, also ask it (run it with a stand-in) and judge both answers. | Vanilla's map trade asks for a compass its code makes; reading its fields found only the structures (step 4 smoke test, 2026-12-05). |
| E-10 | **Whose code a thing is counts as much as what it holds.** A trade, loot function or modifier from a locked mod's jar doesn't exist yet, even when it holds only vanilla things; nor does a loot entry a locked mod's code added to a table (recorded while the tables load). This is still a general rule (by what the thing is), not a fix per mod. | Illager Invasion's and Prehistoric Fauna's map trades held nothing readable and stayed in the cartographer's list with both mods locked; BetterEnd's code adds a pool with a ghast tear to the End city's treasure, and with BetterEnd locked the ghast tears stayed (2026-12-05). |
| E-11 | **Ask the owner which of our mods a new feature belongs to, before building it, unless it's obvious.** | The owner, 2026-12-06, while splitting our mods by responsibility. |
| E-12 | **A PowerShell script that holds text other than plain ASCII is saved with a UTF-8 byte-order mark,** or kept ASCII (`[char]0x00B7` and the like). Windows PowerShell 5.1 reads a script without the mark in the system code page, so a middle dot or an accent in a replacement turns into two wrong characters in whatever the script writes. | 2026-12-06: a helper script for the mod split wrote "Â·" into the decision log; found by checking the edit, fixed the same hour. |
| E-13 | **Text with backslashes (Windows paths, regular expressions) is changed with the editor, never through `sed` or a here-document handed from one shell to another.** Backslashes get eaten on the way, silently. | 2026-12-06, loot by stage: `\\s+` reached PowerShell as `\s+` (the replacement found nothing), and `'analysis\core'` written by `sed` became `analysis`, a control character and `re`; both caught by reading the result. |
| E-14 | **Ask before building a sizeable fix found on the way.** When a test or playtest turns up a problem whose fix is more than a few lines (a mixin into another mod, a new mechanism, a new place for code), report it with the options, their trade-offs and which of our mods it would live in, and build only on the owner's answer. Don't stretch an old decision to cover a new kind of fix. | The owner, 2026-12-07: "you should ask me before doing that big fix first". Setting up his Chaos Persists playtest, Claude built two fixes before telling him, and put one (a freeze that is Chaos Persists' own bug) in `divine_worldgen` by stretching D-028; it belonged in `divine_patches` (D-046), as `docs/systems/README.md` already said. |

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
| T-09 | **One game client or large test at a time** (16 GB PC; the large client test needs `-Memory 6G`; the absence test's server runs at 5 GB, which peaked at 4.5 GB used and left at least 4 GB of the PC free). A run stopped for low memory is restarted only when the owner says so. Before a large test, check that the owner's game isn't open (his dev client: a `javaw` whose command line names `Divine Dev`). | Two runs stopped for low memory; a third on 2026-12-05: the absence test's world with every mod of the old instance open after the stage (a 6 GB server). On 2026-12-06 two server tests ran while the owner's game was open, unchecked (they passed). |
| T-10 | **A test client "without our mods" still needs the test driver** (`-NoOwnMods -ExtraMods` the testkit jar), or it sits at the main menu. | 2026-12-05. |
| T-11 | **A test must not do what opens the stage it tests.** Keep every stage's trigger (its mob, its item, its place) out of the tests that run before it. | The first step-4 baseline killed every mob, zombies too, and the design opens its stage on a zombie kill: half the "before" results were taken with the stage open (2026-12-05). |
| T-12 | **Give what a test repeats a time budget, and report what hit it.** A few things in a large pack are slow enough to stall a run, and they are findings too. | Treasure-map loot tables search the world on every roll (3.2 s for a shipwreck map); a cartographer's map trade took minutes in the old instance (2026-12-05). |
| T-13 | **Compare what comes out, not only how much.** A table that gives one item per roll is exactly as full with a mod's pool missing or extra; only the items show it. | Step 4's "as full as without the mods" counted stacks only, and passed BetterEnd's ghast tears in the End city's treasure with BetterEnd locked (2026-12-05). |
| T-14 | **Test every world on the same spot.** What a mob is and drops, and some loot, follow the biome under it; the game spreads a joining player over 10 blocks, enough to cross a biome's edge. The world spawn itself can also move when the worlds' mods differ, so the player is put on a fixed spot in every world, on a floor of its own (the ground itself can be a tree over a river: the player drifted 35 blocks in one phase). | Ice and Fire's trolls came out forest-only in one world and mixed in another, which read as a difference in drops (2026-12-05); again on 2026-12-06 with the spawns 3 blocks across and 14 down apart, which led to the fixed spot. |
| T-15 | **See a test fail before trusting its pass.** Check its results against a claim that is false (a design saying what didn't happen) and make sure every false claim fails; a pass from checks that can't fail says nothing. | 2026-12-06, loot by stage: checking the rolls again against a design of false claims first came out "PASS: 2 of 2 checks", because the rerun had read one phase instead of seven. Fixed, it failed all 17 false claims, and the real design still passed its 84 checks. |
| T-16 | **What generated in two different pieces of land is compared part by part,** cell by cell of one biome and one height band, against the rock it sits in there, never as totals; an amount other than none is judged only where the two lands share their biomes. An ore follows the rock at its own heights and in its own biomes (coal high in mountains, gold and quartz twice as dense in the basalt deltas, silver in place of gold in cold biomes with Caverns & Chasms), so two lands' totals differ by more than the effect being tested. When the mod's own counters and the land disagree, suspect the comparison first. | 2026-12-06, rates by stage: coal at half its veins (the counters: 50% of places kept in every phase) came out 0.8 to 1.0 times as dense as with no rates by totals; by height alone the overworld matched but the Nether's gold and quartz, with no rate on them, came out about twice as dense; by biome and height together both matched. In the old instance, gold with no rate on it came out 0.25 to 0.56 times by height alone: the lands, mostly cold and warm oceans, shared no biome. |
| T-17 | **A yardstick is read with the same facts as what it is compared to.** A dump or report made before the rules are loaded lacks what only the rules ask for (the members of the tags they name); take such facts from every run's records, not from the yardstick's alone. | 2026-12-06, rates by stage: forest spawn lists "failed" in every phase because the members of `#minecraft:is_forest` were read from the dump made before the rates were loaded, which named no tags; the mod was right. |
| T-18 | **A check that can't judge says so.** Where the data are too thin (too few rolls, spots or land), the report lists what it didn't judge and why, instead of dropping it from the count. Judge "enough" by how many the data should hold (the rolls times the share), not by a share alone. | 2026-12-07: the loot test checked that an item still comes out only if it was in 10% of rolls with no rules; diamonds are in 9% of the old instance's mineshaft chests (its mods add entries), so three checks vanished without a word (104 against vanilla's 107), though 500 rolls give about 44 of them. The same day the rates test passed over rare structures unsaid. |
| T-19 | **One test server at a time, and none left behind.** Every test server listens on the same ports; one left running (a hung one kept for a thread dump) keeps them, and the next boots without its remote console, never hears "stop", and looks hung itself. Stop or kill each server when its test ends; `tools\server.ps1` now refuses to boot while the ports are taken. | 2026-12-07: a hung server kept for a thread dump held the ports, and the next seven boots "hung" at stop; three of them, Chaos Persists alone, were first read as its own bug. Rerun with the ports free, it was (3 of 3), but those three runs had proved nothing. |
| T-20 | **Tests on an instance's mods leave out the mods that spread structures out** (Structurify, Sparse Structures): they make structures so rare that the land a test can survey holds too few to judge their share. `tools\server.ps1` leaves them out of an instance's jars (`-KeepStructureTuning` keeps them), and says so in its summary. | The owner, 2026-12-08: "for the next tests you can disable structurify and sparse structures in order to be able to check rare structures". The old instance's rates test could judge none of its structures' shares (Structurify doubles every set's spacing there), so their rates were checked only as the mod reports them. Structurify won't be used (D-048). |
| T-21 | **Long tests run from a second checkout kept at a commit,** so that work can go on in the main one while they run (still one large test at a time, T-09 and T-19). Every test tool builds our mods from the folder it sits in when it starts, so a chain of tests started in the folder being edited picks up half-finished code at its next test. The second checkout is a git worktree inside `.cache\` (`git worktree add --detach .cache\wt <commit>`) with links to the shared folders (`.cache\toolchain`, `gradle-home`, `servers`, `packwiz`, `client`; made with `mklink /J`, and removed with `rmdir` on the link itself, never by deleting the folder that holds them) and a `mods-build` of its own. Its reports are copied back and committed from the main checkout. | 2026-12-10, the code audit: the old-instance runs of one step take about six hours, and two steps' code would have been tested as one. |
| T-22 | **A kept game folder keeps its world.** `tools\client-test.ps1 -Keep` (the large pack's folder, kept for its settings) starts in the world of the run before, with the stages that run opened; a script that expects them closed fails on its first line. Pass `-NewWorld` with `-Keep` unless the test is about an old world. | 2026-12-11: the large single-player test "failed" five expectations because both stages of the run before were still open. |
| T-23 | **Mixin's injection count is every mod's, not ours.** Our tools start the game with `-Dmixin.debug.countInjections=true` (D-053), and Mixin then expects every hook of every mod to apply once unless the hook says otherwise. A pack can hold a mod with a hook of its own that doesn't (the old instance's ModernFix): the tools then say so and start again without the count, and never do that for a hook of ours. Read the "hook check" word in a test's first lines before concluding that our optional hooks were proved by it. | 2026-12-10: the first boot of the old instance under the count stopped on ModernFix's `ForgeRegistryMixin`. |
| T-24 | **Know how two mods' hooks meet before trusting a pair of them.** Mixin finds every mod's hook spots in a method before it writes any hook in: a hook "at the end" sits only on the method's own returns (never on the return another mod's cancel adds), and hooks "at the start" run in the order the mods' hooks were applied, which follows from the set of mods installed. To see what really happened, start the test with `-JvmArgs -Dmixin.debug.export=true` and read the class in `.mixin.out\` with `javap -c -p`. | 2026-12-10: the paired hooks passed on the old instance and failed with YUNG's mods alone; the exported class showed two of YUNG's cancels sitting after our start hook. |
| T-25 | **Before blaming or clearing our code with a "nothing changed" check, see what the pack does by itself.** A check that two runs give the same result (the same map after a restart, the same land twice) needs its yardstick first: the same two runs with none of our values, and where it still differs, with our code for that mod switched off. What differs by itself is reported as a finding and listed as not judged, not passed over and not counted against us. | 2026-12-11, biome rates: the Nether's map differed in 8% of points after a restart; three maps in four starts of one world with our BCLib code switched off showed it is BetterNether's own (`docs/systems/worldgen.md`, section 18.6). The block-for-block tool learned the same on 2026-12-08 (a world differs from itself by 0.06%). |
| T-26 | **Change one of the game's objects in place; never put a new one where it was.** Other mods hang things of their own on the game's objects (a field their hook adds), and a fresh object built from the old one's visible parts comes without them. Where a part must change, set that part in the object that is there. The small test sets don't show this: a feature that touches the game's own objects isn't built until it has run on the large pack. | 2026-12-11, biome rates: climate zones built a new climate reading for the dimension; in the old instance another mod keeps the world's seed in it, and the first chunk of a new world crashed. Three small sets had passed. |
| T-27 | **A long run is watched until it ends, however it ends.** Start it as a background task that reports on any exit (never detached, with a "finished" file only a clean end writes), and keep a watch that speaks at each phase, at a failure, when no Java is running and when nothing has been written for ten minutes. Tell the owner what is running and for about how long. | 2026-12-11: the old-instance biome run failed in its second server start; the wait looked only for the "finished" file, and for two hours nothing ran until the owner asked. |
| T-28 | **What a setting takes away, look for with the game's own searches.** When a value can leave a thing with nowhere to exist (a biome at 0, a structure whose biomes are gone), run `/locate` for it and for what depends on it: the game searches out to its limit for what can't be there, and some searches hold the server while they do. | 2026-12-12: with deserts at a share of 0, `/locate structure minecraft:desert_pyramid` held the server for more than ten minutes; the map and land checks had all passed. |
| T-29 | **A cost measured across two worlds needs a control.** Two worlds with different settings hold different land, and land has its own cost. To tell a mechanism's cost from the land's, add a run where the mechanism is in force but changes next to nothing, and time the same step with and without it inside one server start. | 2026-12-12: a Nether chunk took 66 ms with no shares and 89 ms with them; a control (shares in force, refusing nothing) took 67 ms, and the step itself 0.07 ms more: the rest was vanilla's Nether biomes built in BetterNether's place. |
| T-30 | **A check that waits for a result file deletes the old one first.** A file left by the run before is found at once and read as this run's result. | 2026-12-13: a scratch check read the previous run's biome map twice; a fix that had worked looked as if it changed nothing, and an hour went into explaining a result that was stale. |
| T-31 | **The land is checked, not only the map; and a playtest is looked at in the game first.** A reading of a biome map (or of any plan of what will generate) proves the plan, not what the game builds from it: make real chunks and compare them with it, at the surface and below. And before the owner is handed a world to walk in, drive the same mods and settings through the automated client (`tools\client-test.ps1`): go where he will go, use what he will use (a portal, both ways), and look at the screenshots. | 2026-12-13: biome shares passed 133 checks on maps read at y 319; in the owner's playtest lush caves covered the ground (an answer worked out at the bottom of a column was reused at its surface), `/locate` named places the land didn't match, and the copy's portal arrived unlit (the copy's own rules removed the portal library's blocks). None needed him to find: `biomes land` and one client test show all three. |
| T-32 | **A climate map is read at the ground as well as from the sky.** Read from the top of the world a place's depth is about -1.5, and an entry that reaches a hair above the surface (Terralith lists its surface biomes from depth -0.005 to 0) is then strictly nearer than one listed at 0: ties that are real in the land, from depth 0 down, never show. Shares of the map may be read from the sky; who wins where entries overlap is read at depth 0 or in real chunks (`/divineworldgen biomes ties`, `biomes landties`). | 2026-12-13, the list trial: from the sky, ties at 269 of 251,001 points (edges only) and Foolish at 0.000% of the surface; at the ground, ties at 16,131 points (6.4%); in real chunks with no values set, Foolish on 6.3% and 12.2% of the ground at two tie places. |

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
- PowerShell 5.1 reads a `.ps1` file without a byte-order mark in the ANSI code page: keep scripts pure ASCII and build any other character in code (`[char]0x00A7`). A literal section sign in `tools\absence-test.ps1` silently broke a pattern (2026-12-05). Minecraft's own logs are in the system code page too: its colour marks read back as replacement characters.
- Perl one-off edits: use `s#...#...#` delimiters; with `|` as the delimiter a `\|` becomes alternation and the text lands at the top of the file.
- Perl one-off edits of Java: an `@Override` or `@SuppressWarnings` in the replacement is read as an array and vanishes; write `\@`, or put the text in a file and splice it in (2026-12-11, caught by the build).
- `PlayerList.reloadResources()` re-reads players' advancements from disk and loses what they earned since the last save: send tags, recipes and the recipe book directly.
- Forge refuses advancements for a `FakePlayer`: the test player is a real `ServerPlayer` on an embedded connection.
- JEI can't lay pages out inside `onRuntimeAvailable` ("Jei Client Configs have not been created yet"): do it after its start.
- A shell whose working folder is inside a test's run folder (a Bash `cd` there to read results) keeps Windows from deleting that folder: the next run's cleanup fails with an `IOException` and the test never starts (2026-12-06). Read results by full path, or `cd` back first.
- A Mixin `@Redirect` names the exact call in the bytecode: check it with `javap -c` on the mapped jar (`.cache\gradle-home\...\forge-1.20.1-47.4.28_mapped_official_1.20.1.jar`) before writing it. `StructureCheck.checkStart` calls fastutil's `Long2BooleanMap.computeIfAbsent(long, Long2BooleanFunction)`, not the `LongPredicate` version the decompiled source suggests (2026-12-06).
- PowerShell: an `if` that gives back a one-item list gives back the item (`$x = if ($on) { @('-Dflag') } else { @() }` makes `$x` a string). Joined to a list with `+` on its left it is appended; on the left of `+` it glues itself to the first item of the list (`$x + $list` made one broken Java option and the game didn't start, 2026-12-10). Write `@($x) + $list`.
- PowerShell: .NET calls (`[IO.File]::ReadAllText('name.java')`) resolve a relative path against the folder the process started in, not the folder `cd` moved to; the cmdlets (`Rename-Item`) use the `cd` folder. A loop mixing the two renamed two source files and read neither (2026-12-11, caught at once). Give .NET calls full paths.
- PowerShell: a list given to a script started with `powershell -File script.ps1 -Only a,b,c` arrives as the one word `a,b,c`: split it in the script.
- `git add a b c` stages nothing when one of its paths doesn't exist (a file just moved): the next commit then holds only what was staged before. Check `git status --short` between the add and the commit (2026-12-11: step 8's commit held one renamed file).
- A regular expression used to replace full class names with short ones (`java.util.Objects` to `Objects`) also rewrites the `import` lines: exclude lines that start with `import`.
