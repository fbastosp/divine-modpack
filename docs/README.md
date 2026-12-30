# The docs: start here

> **Status:** current · **Updated:** 2026-12-24
> **Scope:** the index of every document, which ones are current, and where a new piece of information goes.
> **For an agent or tool picking this project up:** read `CLAUDE.md` first, then what the table says for your task. Everything current is listed there. `archive/` and `reference/` are **not current**: don't read them
> for how things work today, only for why something was decided or what was tried.

## Current documents
Each topic has exactly one current document.

| Read | Document | What it holds |
|---|---|---|
| always | `CLAUDE.md` (repo root) | what matters, what the pack is, what can't be taken back, how our rules work, where to start, how much to test, how the owner works. It loads by itself |
| with the work | `.claude/rules/` and `.claude/skills/` | the rules of a folder (`mods-src/`, `pack/`, `tools/` and `tests/`, `docs/`) and the procedures (`brainstorm`, `find-mods`, `intake`, `build`, `test`, `playtest`, `wrap`; `tidy` for the owner). Claude Code brings them up; anyone else reads them as plain files |
| for how we work as a whole | [`workflow.md`](workflow.md) | roles, the way a piece of work goes, how the setup with Claude works and grows, sessions, what Claude can reach, and where each rule lives (`S-`, `E-`, `T-`, `R-` numbers) |
| for what comes next | [`roadmap.md`](roadmap.md) | the order of the work: seven phases (P0 to P6), why in this order, what each needs from the owner; the owner's future prompts in his own words, each with an enhanced version; ideas for the game not designed yet; what each phase brings to our tools and rules |
| when picking up the work | [`backlog.md`](backlog.md) | open work only, by system, each item tagged with its phase (P0 to P6); the owner's items marked **(you)** |
| for design | [`vision.md`](vision.md) | part 1: the owner's pitch and core principles, verbatim. Part 2: every principle he has stated while building (the player never notices a lock, prevent don't block, vanilla stays vanilla, general mechanisms, ...), each with its source. Only the owner decides what goes here |
| for a decision's reason | [`decisions.md`](decisions.md) | the decision log (`D-###`), append-only, with an index by topic |
| for our mods | [`systems/README.md`](systems/README.md) | our six mods (D-040): what each owns and never contains, how they connect, the settings each offers, the values that change with the stage and who owns them, the owner's requirements and which mod answers each |
| for the stages | [`systems/stage.md`](systems/stage.md) | `divine_stage`: the stages, what opens and what belongs to each, how the other mods follow them, the design file's settings |
| for what exists yet | [`systems/unlocks.md`](systems/unlocks.md) | `divine_unlocks`: recipes, the recipe viewer (JEI), loot, trades, enchantments, advancements and the safety nets, as built, with measurements, limits, next step |
| for how strong things are | [`systems/scaling.md`](systems/scaling.md) | `divine_scaling` (step 5): how strong mobs, items and the player are, and how old vanilla takes the world to be; how each works, what mobs and items do beyond their stats, how much of it one general way reaches, what waits on the owner |
| for fixes to other mods | [`systems/patches.md`](systems/patches.md) | `divine_patches`: fixes and tweaks to other mods, unrelated to stages, one switch per fix; what each fixes and how it was tested |
| for world generation | [`systems/worldgen.md`](systems/worldgen.md) | `divine_worldgen`: progressive generation, rates by stage (spawns, structures, features) and overworld copies, as built, with measurements and limits; biome values: how common each biome is, set in each kind of map's own mechanism (lists, TerraBlender's regions, BCLib's chances, Blueprint's slices), and patch sizes, per dimension, kept by the world (section 18) |
| for the game's progression | [`progression/README.md`](progression/README.md) | the design file format, the test designs, the previous Miro board (a starting point, D-019) |
| for mods | [`modlist.md`](modlist.md), [`mods/`](mods/) | the mod list (why each mod earns its place) and one evaluation per mod under consideration; problems met in mods not judged yet: `mods/README.md`; surveys of all the mods for one job: `mods/search-mods.md` (faster searches), `mods/attribute-limits.md` (more health and armour than the game allows) |
| for a tool of ours | [`guides/tools.md`](guides/tools.md) | every tool: what for, when, how long, its options |
| for our tools in depth | [`guides/test-tools.md`](guides/test-tools.md), [`guides/balance-toolkit.md`](guides/balance-toolkit.md), [`guides/biome-maps-explained.md`](guides/biome-maps-explained.md) | what each test checks, the test player's commands, the client test's script; the balance toolkit; and, in plain words for the owner, how the game places biomes, the four ways mods add theirs, and what our options do with that |
| for judging a mod | [`guides/mod-intake.md`](guides/mod-intake.md) | the checklist for a mod's code, and the report's template (the steps: the `intake` skill; a content mod's tests and questions: `content-mods.md` beside it) |
| for packs | [`guides/modpack-principles.md`](guides/modpack-principles.md) | how a professional modpack engineer works, from the 28 videos and 3 shorts of the "Modpack Engineer" channel (`MP-01` to `MP-45`: performance and memory, crashes and diagnosis, choosing mods, settings, world generation, balance and progression, servers and players, measuring, updates), each with its source, how to check it on our pack and how it meets our rules; his tools; the mods he praises or warns against (leads for intake); conflicts with ours and the owner's answers. Always taken into account, weighed below the code principles (D-071) |
| for code | [`guides/code-principles.md`](guides/code-principles.md) | the principles our mods' code follows (`C-01` to `C-40`: sides and threads, events, data, settings, networking, hooks into other code, performance, compatibility, errors, tests, build, layout), each with its source and how a review checks it; the same principles judge a mod's code at intake |
| for searches, maps and compasses | [`systems/patches.md`](systems/patches.md), [`systems/worldgen.md`](systems/worldgen.md) (section 15, "Every finder"), [`guides/test-tools.md`](guides/test-tools.md) ("The finders") | every finder in the pack (maps, `/locate`, dolphins, Explorer's and Nature's Compass): its search off the main thread, what its list shows, what can't exist answered at once, how far it reaches (the design file's `reach:`); closed 2026-12-22 (D-080 to D-083; the plan and the worklog: `archive/2026-12-21-search-plan.md`, `archive/2026-12-22-search-work-closed.md`) |
| for what the code audit changed, and what it left | [`systems/code-audit-plan.md`](systems/code-audit-plan.md) | our four mods read against the code principles (2026-12-09), and its eleven refactors as built on 2026-12-10 and 11: each step with what changed, its tests and numbers (section 5), the findings made on the way that wait on the owner (5.3), which of the first findings running confirmed |

## Not current
| Folder | What it holds | Read it when |
|---|---|---|
| [`archive/`](archive/README.md) | superseded designs and proposals, surveys of mods and options we did not choose, evaluations of rejected mods, worklogs of finished rounds, the old backlog in full | you need the reason behind a decision, or to check whether something was already tried |
| [`reference/`](reference/README.md) | read-only copies of the owner's old notes, Notion export and planning files | the owner refers to his earlier material |

Outside `docs/`: `analysis/` holds generated reports (regenerable; `analysis/README.md`); `tests/client/` the client test scripts, `tests/` the other tests' data (a test datapack, the settings a test gives a mod); `pack/` what ships; `mods-src/` our mods.

## Where each thing lives (one source of truth each)
| Thing | Lives in |
|---|---|
| What ships: mods, versions, configs, scripts | `pack/` (instances and servers are built from it) |
| Our own mods | `mods-src/` |
| Something the owner says the pack must be or must never do | a decision in `decisions.md`, and a line in `vision.md`, part 2 |
| A choice between options, made by the owner | `decisions.md` (new id; add it to the topic index) |
| A rule about how we research, build, test or report | the file that is open when it's needed: a folder file in `.claude/rules/` or a skill in `.claude/skills/`, with its reason and the next free number (`workflow.md`, "How it grows"); its story in the worklog |
| Work to do | `backlog.md`, each item with its phase |
| The order of the work (the phases), the owner's future prompts in his words, ideas for the game not designed yet | `roadmap.md` |
| Which of our mods owns a feature, and the settings each offers | `systems/README.md` (ask the owner when it isn't obvious: E-11) |
| How a system works, its state, measurements, limits, next step | `systems/<name>.md`: one file per system, updated in place |
| A plan for a step, waiting for the owner's approval | `systems/<name>-step-N-plan.md`; once built, its content is folded into `systems/<name>.md` and the plan moves to `archive/` |
| The game's progression design | `progression/` |
| A mod under consideration | `mods/<slug>.md` (`tools\intake.ps1` writes the skeleton); accepted: also a row in `modlist.md`; rejected: the file moves to `archive/mods/` |
| How to use a tool of ours | `guides/tools.md` (its row and its options); what a test checks: `guides/test-tools.md`; when to run it: the `test` skill |
| How our code is written and reviewed, and how a mod's code is judged | `guides/code-principles.md` (principles `C-##`); the intake checklist in `guides/mod-intake.md` |
| Output of a tool (reports, matrices) | `analysis/` |
| What was tried, measured and dropped in a round of work | a worklog in `archive/` (`YYYY-MM-DD-<topic>.md`) |
| A document that is no longer how things are | `archive/`, with a banner saying what replaced it |
| The owner's own old material | `reference/`, never edited |

## Rules for keeping the docs
They are `.claude/rules/documents.md`, which loads by itself when a file of `docs/` is opened: one current document per topic, how things are now, nothing deleted (it moves to `archive/` with a banner), the same header on each, every reference fixed when a document moves. What changes at the end of a piece of work: the `wrap` skill.
