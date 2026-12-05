# The docs: where everything is

Each kind of information has one home. When something new comes up, the table at the bottom says where it goes.

## Read first
| Document | What it holds | Who changes it |
|---|---|---|
| [`vision.md`](vision.md) | the owner's pitch and core principles, verbatim | the owner only |
| [`principles.md`](principles.md) | every philosophy of the pack in one place: the vision's, and those stated while building (the player never notices a lock, prevent don't block, vanilla stays vanilla, general mechanisms, ...), each with its source | the owner decides; Claude records |
| [`workflow.md`](workflow.md) | roles, the loop every piece of work follows, milestones, sessions, what Claude can reach | both |
| [`engineering.md`](engineering.md) | how we build and test: definition of done, design rules, testing rules, reporting rules, build traps, each with what taught it | Claude, whenever a mistake or playtest teaches one |
| [`backlog.md`](backlog.md) | open work only | Claude; the owner's items are marked **(you)** |
| [`decisions.md`](decisions.md) | the decision log (`D-###`), append-only, with an index by topic | Claude records; the owner decides |

## By area
| Folder | What it holds |
|---|---|
| [`systems/`](systems/README.md) | what we build, one folder per system, each with a **status page** (`README.md`), its design and its documents: [`core/`](systems/core/README.md) (the stage core, `divine_core`), [`worldgen/`](systems/worldgen/README.md) (`divine_worldgen`) |
| [`progression/`](progression/README.md) | the game's progression design: the format (D-014), the previous Miro board, the test designs; the real `progression.yaml` when it exists |
| [`modlist.md`](modlist.md), [`mods/`](mods/) | the mod list (why each mod earns its place) and one evaluation report per mod looked at |
| [`guides/`](guides/) | how to use our tools: [`test-tools.md`](guides/test-tools.md) (the test player and the automated client test), [`balance-toolkit.md`](guides/balance-toolkit.md), [`mod-intake.md`](guides/mod-intake.md) |
| [`history/`](history/README.md) | what was done, tried and measured: the backlog up to 2026-12-05 in full, and a worklog per round of work |
| [`reference/`](reference/README.md) | read-only copies of the owner's old notes, Notion export and planning files |

Outside `docs/`: `analysis/` holds generated reports (regenerable; `analysis/README.md`), `tests/client/` the client
test scripts, `CLAUDE.md` the standing instructions for Claude (hard rules, tools table).

## Where does a new thing go?
| It is... | It goes in... |
|---|---|
| something the owner says the pack must be or must never do | a decision in `decisions.md`, and a line in `principles.md` |
| a choice between options, made by the owner | `decisions.md` (new id), and the topic index at its top |
| a rule about how we work, test or report, learned from a mistake or a playtest | `engineering.md` (new `E-`, `T-` or `R-` number, with what taught it) |
| a change to roles, the loop, milestones | `workflow.md` |
| work to do | `backlog.md`, under its system or milestone |
| work that is finished | out of `backlog.md`, into a worklog in `history/`; the system's status page updated |
| a design for something to build | `systems/<name>/design.md` (new system) or `systems/<name>/step-N-plan.md` (a step), approved by the owner before building |
| a comparison of options with measurements | a document in the system's folder, linked from its status page |
| experiments: what was tried, what it measured, what was dropped | the round's worklog in `history/` |
| the current state of a system (built, measured, limits, next) | `systems/<name>/README.md` |
| a mod looked at | `mods/<slug>.md` (`tools\intake.ps1` writes the skeleton); a mod accepted also gets its row in `modlist.md` |
| how to use a tool of ours | `guides/`, and its row in the tools table of `CLAUDE.md` |
| output of a tool (reports, matrices) | `analysis/` |
| the owner's own old material | `reference/`, never edited |

## Keeping the docs (at the end of every step or round)
1. Update the system's status page (`systems/<name>/README.md`).
2. Move finished items out of `backlog.md` into the round's worklog in `history/`.
3. Record decisions in `decisions.md`; new principles in `principles.md`; new working rules in `engineering.md`.
4. If a document moves or is renamed, fix every reference to it (search the repo for its old path), in docs, code comments, tools and tests.
5. Nothing is deleted: superseded text is kept and marked as superseded, with what replaced it.
6. Commit, one logical change per commit.
