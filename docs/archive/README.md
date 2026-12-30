# Archive: not current

> **Status:** archive · **Updated:** 2026-12-29
> Nothing here describes how things work today. The current documents are listed in `docs/README.md`.
> Read the archive for the reason behind a decision, or to check whether something was already tried.
> Files here are not edited, except to fix a path when a document moves. Each starts with a banner naming what replaced it.

## Superseded designs and research
| File | What it was | Replaced by |
|---|---|---|
| `core-design-2026-12-02.md` | the `divine_core` design as the owner approved it, with dated notes of steps 1 to 3 as they were built | `docs/systems/stage.md`, `docs/systems/unlocks.md` (D-040; `2026-12-06-core.md` in between) |
| `core-requirements-and-options.md` | the progression requirements, with History Stages and AStages scored against them | `docs/systems/README.md`, section 5 (D-015: neither mod is used) |
| `core-stage-mods-survey.md` | existing stage mods against our vision: Game Stages family, AStages, History Stages, OtherStage, Decursio Stages, NoreStages | D-015: our own core; none of these mods is used |
| `core-tech-options.md` | the first survey of all tech options for progression (History Stages, AStages, KubeJS only, Game Stages, Decursio, our own) | D-015 |
| `core-recipe-viewer-options.md` | how the recipe viewer catches up when a stage opens: options A to F with measurements | D-034 chose D (the quiet viewer); `docs/systems/unlocks.md`, section 4 |
| `core-step-4-plan.md` | the plan for step 4 (loot, trades, enchantments by absence) as the owner approved it, with his four answers | built 2026-12-05: `docs/systems/unlocks.md`, section 3.1 |
| `2026-12-06-core.md` | the document of `divine_core` (the stages and what exists yet, in one mod) as it stood just before the split | `docs/systems/stage.md`, `docs/systems/unlocks.md`, `docs/systems/README.md` (D-040) |
| `worldgen-proposal-2026-11-29.md` | the `divine_worldgen` proposal: comparison with History Stages, AStages and Dimension Separator, then dated notes of everything built | `docs/systems/worldgen.md` |
| `worldgen-compat-test-plan.md` | the plan for testing the old instance's worldgen mods (carried out 2026-12-02) | results: `analysis/worldgen/compat-summary.md`, `compat-matrix.md` |
| `code-for-other-mods-plan.md` | the plan for organizing the code we have for other mods by D-050 (a folder per mod, Blueprint's fix moving to `divine_patches`, Tectonic untangled) and the Chaos Persists knobs (D-049), as the owner approved it | built 2026-12-08: `docs/systems/README.md`, sections 1 and 6; `docs/systems/worldgen.md`, section 15 |
| `progression-format-proposal-2026-11-28.md` | the proposal for the progression design format (D-014), written when History Stages was the expected core; also suggests Obsidian for reading the docs | `docs/progression/README.md` |

## Mods evaluated and not used (`mods/`)
| File | Why it is here |
|---|---|
| `mods/history-stages.md` | a stage mod; D-015 chose our own core |
| `mods/lootr.md` | came in as History Stages' dependency |
| `mods/custom-portal-api-reforged.md` | the library the copies' portals were built on until 2026-12-28, dropped for its faults (D-092) |
| `mods/dimension-separator.md` | reference only: its approach to per-dimension gating is what `divine_worldgen` reuses with stages added |
| `mods/structurify.md` | fixed structure spacing, read for step 6 (rates by stage); not used (D-048) after its cost was measured: the game's structure-spot answer 16 times as slow as vanilla's in the old instance |

## Worklogs: what was done, tried and measured
| File | What |
|---|---|
| `2026-12-05-backlog-snapshot.md` | the complete backlog from the start of the project to 2026-12-05: M0 (workspace and toolchain), the `divine_worldgen` work, the test tools, step 3 of the core, with every measurement |
| `2026-12-05-big-stages.md` | the stage-opening performance round (D-034): 19 things tried, what each measured, what was kept |
| `2026-12-05-core-step-4.md` | step 4 of the core: what the merchant mods and the game's code said, the tests written first, what leaked before, what was tried and measured |
| `2026-12-06-mod-split.md` | the split of `divine_core` into `divine_stage` and `divine_unlocks`, the test kit and probe merged into `divine_tools`, and `divine_worldgen` asking `divine_stage` (D-040): what moved where, and every test run again |
| `2026-12-06-loot-by-stage.md` | loot by stage built and tested (D-043): what was built, the choices made while building, the tests (with the negative control) and what was found on the way |
| `2026-12-06-rates-by-stage.md` | rates by stage (step 6, D-043) built and tested: Structurify, Sparse Structures and Featurify read (and why Structurify misses MCreator mods), what was built, the choices (D-044, D-045 proposed), the tests on vanilla and the old instance with the negative control, the cost |
| `2026-12-08-code-for-other-mods.md` | the code we have for other mods organized by D-050, in seven changes (the seventh found by the search the rule asks for), and the Chaos Persists knobs (D-049): what each change built, how each was tested, the checklist for each, the owner's playtest steps for the knobs, what was found on the way |
| `2026-12-09-code-principles.md` | the code principles researched and written (the sources and their versions, the three mods read and those set aside, the overlap scan's first try and why it failed), the audit of our four mods, the owner's four decisions (D-051 to D-054), his question about consulting it all with another agent and the answer |
| `2026-12-10-code-audit.md` | the code audit's eleven steps built in one unattended run (2026-12-10 and 11): the three findings made by reading confirmed by running, the fixes (the client no longer writes server state; wrappers around every note a thread carries; hooks that chain and prove they apply; a net at the end of a brew), unit tests, the overlap scan as a tool; what was tried and dropped, what was found on the way (how Mixin orders two mods' hooks; its injection count is global), what is left |
| `2026-12-11-brewing-stand-and-hooked-boot.md` | the two points the audit left with the owner, answered and built the same day: a brewing stand never starts on a potion that doesn't exist yet (D-056: one hook on the stand's tick, measured on a real stand before and after), and the hooked-mods boot (D-057: `tools\hooked-boot.ps1`, the hook check for a whole pack, step 5b of mod intake); one step not run with the old instance's mods (low memory) |
| `2026-12-11-biome-rates.md` | biome rates studied and built through each biome library's own dials, the world's record and climate zones (D-058, D-059) |
| `2026-12-12-biome-share-trial.md` | the trial of one general mechanism for how common biomes are (shares on the map's answer), before it was built |
| `2026-12-12-biome-shares-built.md` | shares built in place of the libraries' factors (D-060), and the owner's two playtests of 2026-12-13 with what each found |
| `2026-12-13-list-trial.md` | the list trial: the overworld's own biome list edited when the world is made (Terralith, Foolish, once with Tectonic): who wins a tie, whether never, twice and a little land land near what is asked, how it looks, the cost |
| `2026-12-14-biome-lists.md` | biome values built in each kind of map's own mechanism (D-061 to D-065), without the owner's input (D-064): what was built in four steps, every fault the runs found and its fix, the runs with their numbers, the owner's playtest steps |
| `2026-12-18-roadmap.md` | the owner's notes of 2026-12-18 organized into the roadmap (D-069, D-070): the reading, the 45 notes with where each went, the duplicates and contradictions found, the questions and his answers |
| `2026-12-18-modpack-principles.md` | the 28 videos and 3 shorts of the "Modpack Engineer" YouTube channel read in full, notes video by video with every timestamp, his pinned comments and replies, the tools he shows identified; what came out (`docs/guides/modpack-principles.md`, a draft), the conflicts with ours, the proposals and the questions for the owner |
| `2026-12-20-catch-all.md` | the catch-all `*:*` checked after D-078: five findings read in the code, the owner's answers (D-079), the catch-all made the weakest rule and kept to the vanilla dimensions and the copies, the copies' restored vanilla structures following the rates, the sets shared by several structures listed; the rates test extended (`-Copy`, `-StartsIn`, `-WorldgenJar`) and run with the build before as the negative control, and a fault of the checker found and fixed |
| `2026-12-20-search-fix.md` | searches answer "not here" at a spot a structure gives up before the game's prediction (D-080), measured before and after on vanilla, in a copy and on the old instance; what remains for a structure at rate 0 (the game's disk read, vanilla bug MC-179688) and three options for it; the survey of mods that make searches faster (`docs/mods/search-mods.md`) |
| `2026-12-20-search-mods-intake.md` | the intake of Structure Layout Optimizer, Resourceful Config and Async Locator: the same structures with and without the first (tested), and the fixes the third needs, seen in tests |
| `2026-12-21-async-locator-fixes.md` | Async Locator's fixes and the game's own search made safe off the server thread, built after the owner chose them (D-082): the checklist, what was built, what the runs found (a flaw in the test's own witness, corrected), the final runs |
| `2026-12-22-search-work-closed.md` | the search work closed (D-083): the measurements before and after on vanilla and on the old instance, the three intakes, searches and new maps moved off the main thread, the compasses following the stages and the design's reach, the finders test; the one departure from the plan, what was found on the way, what is left for the owner |
| `2026-12-22-compass-fixes.md` | after the owner's playtest of the search work (D-084): both compasses into the pack; their own faults fixed in `divine_patches` (a search per compass, a search begun again when its player joins, a find kept to its dimension) and Async Locator's chest told it changed; the compasses tested in an overworld copy; what the tests found on the way (T-47, T-48); the steps of his second playtest |
| `2026-12-28-copies-portals.md` | the copies' portals (D-091): the missing swirl, the arrivals in the sea and the sizes reproduced in the real game beside a nether portal, their causes in the portal library, how far dry land is and what finding and making it costs, what was proposed to the owner |
| `2026-12-29-copies-as-the-overworld.md` | what a copy has of the overworld beyond its land: what the game ties to the overworld, the build, the tests (D-093, D-094) |
| `2026-12-29-roadmap-revised.md` | the roadmap checked against what is built, and its order revised (D-096 to D-101): what was found, what the owner chose, his first goals each with its place, where each of the backlog's 111 items went, the two playtests dropped with their steps |
| `2026-12-29-backlog-snapshot.md` | the complete backlog, and the roadmap's phases, as they stood that day before the order was revised |
| `2026-12-29-locked-advancements.md` | step 8 (D-103): what 936 advancements of the old modpack ask for, the three ways considered, before and after, the reading check that found two faults, what was found and not done |
| `2026-12-29-datapacks-as-mods.md` | a lock reaches a datapack offered as a mod (D-105): Ultris and Towns and Towers seen getting past a lock, the ways considered, the names and the commands, what the first version got wrong |
| `2026-12-29-mob-and-item-powers.md` | step 5 before any code: what every mob, boss and item of the old modpack does beyond its stats, read from the code by `tools\powers.ps1`; what the program got wrong and how it was checked against the arena; the numbers |
| `2026-12-29-mob-and-item-strength.md` | step 5 as built, step by step: mobs' stats, the damage of all they do, items' stats, the player's own power, vanilla's better gear by stage; the checklist answered before the code, what each test turned up, the runs with the old modpack, the cost |

## Plans carried out
| File | What | Replaced by |
|---|---|---|
| `worldgen-biome-rates-plan.md` | the plan for biome rates (D-058, D-059), built 2026-12-11 but for part C | `docs/systems/worldgen.md`, section 18 |
| `2026-12-14-biome-lists-plan.md` | the plan for biome values in each kind of map's own mechanism (approved D-064), built 2026-12-14 and 15 | `docs/systems/worldgen.md`, section 18 |
| `2026-12-21-search-plan.md` | the plan that closed the search work, approved by the owner ("go with your picks", D-083): every finder in the pack and how it searched before, what was missing, his decisions, the work in order with its tests; carried out 2026-12-21 and 22 (one step built differently: its worklog, `2026-12-22-search-work-closed.md`) | `docs/systems/patches.md`, `docs/systems/worldgen.md` (section 15, "Every finder") |
| `2026-12-23-agent-rules-plan.md` | our setup for working with Claude, measured on past sessions, and the plan in eight steps that rebuilt it, with what was built and how each part was seen working (D-085 to D-087) | `docs/workflow.md`, `CLAUDE.md`, `.claude/` |
| `2026-12-24-content-intake.md` | the intake's page for content mods (D-088): the trial conversations before and after, the new tool, and the rehearsal on Born in Chaos with its answers to the eleven questions |
| `2026-12-24-other-packs-first-look.md` | eight other modpacks' own files, read for how they balance their progression: what opens each step, what makes it harder, the same bosses tuned four ways, how to get and read a pack | the study itself: `docs/roadmap.md`, prompt 17 |
| `2026-12-24-intake-bosses-and-books.md` | bosses, encounters and in-game help added to the intake (D-090): what our tools missed, measured against the quests of seven other packs, and what was changed | `.claude/skills/intake/content-mods.md`, sections 2 and 3 |
| `2026-12-23-rules-with-their-stories.md` | the working rules whole, as they stood before they moved into the skills and folder files: 70 rules, each with what taught it, the checklist, the traps | `docs/workflow.md`, "Where each rule lives" |

## Writing a worklog, when a round of work ends
One file, `YYYY-MM-DD-<topic>.md` (the day it ended):
1. **Header:** the system, the decisions that came out of it, the rules it taught.
2. **What the owner asked for**, in his words where possible.
3. **What was tried, in order:** a table of attempt, result with numbers, kept or not. Dropped attempts stay in: they are what stops us trying them again.
4. **Where it ended:** the final measurements, and the owner's verdict if he tried it.
5. **Found on the way:** facts about the game or other mods worth keeping.
6. **Left open:** pointing at `docs/backlog.md`.
