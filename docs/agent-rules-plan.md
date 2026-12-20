# Plan: keeping every session and agent on our rules

> **Status:** proposed 2026-12-20, waiting on the owner (he wants a deep dive into it in a later conversation) · **Written:** 2026-12-20
> **Scope:** how a new conversation, a conversation after a compaction, and an agent Claude starts get to know and follow the project's rules (`CLAUDE.md`, `workflow.md`, `vision.md`, the code and modpack principles, the decisions): what we have, why it slips, what Claude Code offers, and the proposal in seven steps. Once approved and built, how it works moves into `docs/workflow.md` ("Sessions") and `CLAUDE.md`, and this plan to `docs/archive/`.
> **Read when:** the owner's deep dive; building it. Backlog: "Next session first", item 2 (`P0`).

## 1. The ask
- The owner's note 20 (2026-12-18): "im afraid agents/new conversations might not pick up on it".
- The owner, 2026-12-20: "since we have a bunch of principles/rules/workflows in this project, i was thinking of maybe doing a recap and check if there is a way for agents/new conversations to pick on them, maybe commands?" Then: "i want to deep dive into your porposal, but lets leave this for the next task/conversation, document everything in our current proposal."

## 2. What we have (counted 2026-12-20)
| Rules | Where | How many | Size | Loaded by itself? |
|---|---|---|---|---|
| Hard rules, definition of done, platform, layout, tools, conventions, working with the owner | `CLAUDE.md` | 11 hard rules | 26.7 KB (about half the tools table) | yes, every session, and again after a compaction |
| Before building: the checklist; the definition of done (again); research S-01 to S-04; design E-01 to E-14; testing T-01 to T-38; reporting R-01 to R-04; build traps | `docs/workflow.md`, part 2 | 11 checklist points, 60 rules, 16 traps | 44.5 KB | no |
| The owner's principles | `docs/vision.md`, part 2 | 30 | 14.4 KB | no |
| Code principles and their review card | `docs/guides/code-principles.md` | 51 (Must and Should) | 64.8 KB | only the card's pointer, by a hook, after the first edit of `mods-src/` in a session |
| Modpack principles | `docs/guides/modpack-principles.md` | 45 (MP-01 to MP-45) | 85.1 KB | no |
| Decisions | `docs/decisions.md` | 78 (D-001 to D-078) | 89 KB | no |
| The order of the work, the open items | `docs/roadmap.md`, `docs/backlog.md` | | 23.8 KB, 41.4 KB | no |
| How the owner likes to work | Claude's memory on this PC (`~/.claude/projects/.../memory/`) | 11 notes | small | yes, but only for Claude on this PC |
| Reminders | `.claude/settings.json` (the code card after the first edit of `mods-src/`), `tools/git-hooks/commit-msg` (a commit without its `Principles:` line) | 2 | | they fire by themselves |

## 3. Why it slips
1. **The reading asked for is large.** `CLAUDE.md` asks, before any work, for `docs/README.md`, `workflow.md`, `roadmap.md` and `backlog.md`: about 120 KB (about 30,000 tokens). Before work on one of our mods it adds `systems/README.md`, that mod's document and the code principles: for `divine_worldgen` (its document alone is 141 KB) about 360 KB. An agent skims it, or reads only part, and the rule it needs sits in the middle of a long file.
2. **A compaction drops what was read.** Only `CLAUDE.md`, the memory index and a summary survive. This conversation was compacted on 2026-12-20; every rule read before it was gone unless read again.
3. **Agents Claude starts begin without the conversation.** Whether they get `CLAUDE.md` wasn't stated in the documentation pages read (section 4); hooks do run inside them.
4. **Claude's memory is Claude's alone, on this PC.** Not in the repo, not in cloud sessions, not in other agents. Some of it isn't in the docs: "steps first when the owner wants to try something", and "a cost in absolute numbers, before and after".
5. **Rules grow and are never recapped.**
   - Testing rules reached 38.
   - The definition of done is written twice (`CLAUDE.md` and `workflow.md`).
   - At least one pair contradicts each other. T-09: "A run stopped for low memory is restarted only when the owner says so". Claude's memory note "restart runs without asking": failed or memory-stopped runs are adjusted and restarted without asking, because he was annoyed when asked (D-064's commit: "failed runs restarted without asking").
6. **What a tool doesn't force slips.** D-067's history: the code principles held only where a tool checked them, until the hook.

## 4. What Claude Code offers (its documentation read 2026-12-20; installed version 2.1.332)
- **`CLAUDE.md`:** always loaded. The documentation advises under 200 lines per file: longer ones "consume more context and reduce adherence". `@path` imports load in full with it, so they don't save context.
- **Rule files, `.claude/rules/*.md`:**
  - Without `paths`, one loads at the start like `CLAUDE.md`.
  - With `paths:` (YAML frontmatter, a list of patterns such as `"mods-src/**"`), one loads only when Claude reads or edits a matching file, or views one with `cat` or `head`.
- **Skills, which are also commands:** `.claude/skills/<name>/SKILL.md`, committed with the repo.
  - The owner types `/name` with arguments (`$ARGUMENTS`), and Claude also loads one by itself when the task matches its `description`.
  - Until used, only the description costs context.
  - `disable-model-invocation: true` keeps a skill for the owner to start.
  - The older `.claude/commands/*.md` still work; commands were merged into skills.
- **Hooks (`.claude/settings.json`):**
  - `SessionStart` (matchers `startup`, `resume`, `clear`, `compact`) puts its output into the context.
  - `UserPromptSubmit` can add context to each prompt.
  - `PreCompact` and `PostCompact` fire around a compaction.
  - `InstructionsLoaded` fires when `CLAUDE.md` or a rule file loads.
  - `SubagentStart` fires when an agent is started.
  - Hooks from the settings files also run inside agents.

## 5. The proposal
### Step 1: the recap, before anything moves
Every rule family read side by side, with a table per family for the owner: duplicates, contradictions (T-09 above), rules overtaken by later decisions, rules nothing cites any more, rules that live only in Claude's memory. Each row says keep, merge, reword or archive, and why. The owner approves; nothing is dropped silently (`workflow.md`: "none is silently dropped").

### Step 2: `CLAUDE.md` cut to a one-page card
- **What stays:** what the project is; the platform; the hard rules, one line each; a table "which rules live where, and when to read them"; the definition of done, written once (the other copy replaced by a pointer); working with the owner.
- **What moves:** the tools table, about half of the file, goes to a guide (`docs/guides/tools.md`, or into `test-tools.md`), so it's read when a tool is needed. The layout table shrinks.
- **Target:** under 200 lines and about 10 KB.

### Step 3: rule files by folder (`.claude/rules/`, loaded when a matching file is opened)
| File | Paths | What it carries (ids and one-liners; the full text stays in its document) |
|---|---|---|
| `code.md` | `mods-src/**` | the review card's rows; the `Principles:` line; ask which mod owns a feature (E-11) and before a sizeable fix (E-14); a test seen failing first (C-34); build with `tools\build-mod.ps1`; our general code names no mod (D-050, `tools\names-check.ps1`) |
| `pack.md` | `pack/**`, `docs/modlist.md` | a row in `modlist.md` first (rule 5); batches of at most 10, each boot-tested (rule 7); every pack operation through `tools\pw.ps1`; Connector and small mods judged one by one (D-074); the modpack principles on choosing mods |
| `tests.md` | `tools/**`, `tests/**`, `analysis/**` | the testing rules in short (checks that can fail, T-15; one test server at a time, T-19; structure-spacing mods left out, T-20; ...); Java tools pure ASCII, status to stdout and errors to stderr; failed runs restarted without asking (once step 1 settles T-09); costs in absolute numbers |
| `intake.md` | `docs/mods/**` | research S-01 to S-04; the intake steps (`docs/guides/mod-intake.md`); what a mod changes in vanilla listed (D-032); the report's shape; a rejected mod's report moves to `docs/archive/mods/` |
| `design.md` | `docs/progression/**`, `docs/vision.md`, `docs/decisions.md` | design is the owner's (rule 4): propose with trade-offs; how a decision is written (his words, the alternatives); a principle he states goes to `vision.md`, part 2 |
| `docs.md` | `docs/**` | the rules for keeping the docs (`docs/README.md`): one current document per topic, archived not deleted, every reference fixed when a document moves |

`code.md` loads at the first read of a file in `mods-src/`, before any writing: earlier than today's hook, which fires after the first edit. Whether that hook stays as a second reminder is the owner's call (D-068: reminders, never blocks).

### Step 4: commands (skills)
| Command | Started by | What it does | Rules it brings |
|---|---|---|---|
| `/start` | the owner, or Claude at "continue" | reads the backlog's "Next session first", the roadmap's phase, what waits on the owner, the last commits; a ten-line status | `docs/README.md`, roadmap, backlog |
| `/intake <mod>` | either | the whole intake, as done for Sparse Structures: read its code and every public source, safety check, our tools (intake, overlap scan, hooked boot, boot), measurements against the alternatives, the report and a verdict | S-01 to S-04, `mod-intake.md`, D-032, the modpack principles |
| `/research <question>` | either | a search by what a thing does, in many places and wordings; the report says what was searched where | S-01 |
| `/build <what>` | either | the checklist's 11 points before writing; who owns it; whether to ask first; the tests to write | `workflow.md` part 2, E-11, E-14, the review card |
| `/test <question>` | either | which of our tools answers it; the negative control; one server at a time; what wasn't tested said | `test-tools.md`, T-rules, R-02 |
| `/decide` | Claude, when the owner answers | records the answer: the next D-number, his words, the alternatives; the documents it changes (vision, workflow, backlog, worklog) | `docs/README.md`, rule 4 |
| `/wrap` | Claude, at the end of a task | the definition of done; the docs by their rules; the commit (message file, `Co-Authored-By`, `Principles:`); the report (what changed, how verified, what to playtest, questions) | DoD, rule 11, D-067 |
| `/recap` | the owner | step 1 again, for instance at the end of each phase | all |

Each command names rules by their ids with a one-line reminder; the full rule stays in its document, so nothing is kept in two places.

### Step 5: hooks
- **`SessionStart`** (`startup`, `resume`, `clear`, `compact`): a short script prints the card's five most-missed rules and the titles of "Next session first". After a compaction it adds: "re-open the command for the task at hand, and the documents it names".
- **`SubagentStart`:** the hard rules in short, and where the card and commands are, if that event can add context to the agent (to check when building).
- **Kept:** the commit reminder (`tools/git-hooks/commit-msg`).

### Step 6: Claude's memory into the docs
The notes about how the owner likes to work move into `vision.md` part 2 or `workflow.md` part 2, where every session and agent reads them. Memory keeps facts about this PC and pointers.

### Step 7: a test, before and after
- **The sessions:** fresh sessions in print mode (`claude -p`, in this folder), each given a sample task without being told the rules:
  - "fix a bug in `divine_worldgen`"
  - "evaluate this mod"
  - "add a mod to the pack"
  - "the owner answered: ..."
  - "write a test for ..."
  - a task right after a forced compaction (`/compact`)
  - one inside an agent
- **Judged on:** which rules each names and follows, by a list fixed in advance.
- **When:** before step 2 and after step 5, so the gain is measured, not assumed (R-01).
- **Cost:** it uses some of the owner's Claude usage, about one short session per task and per run.

## 6. Costs and trade-offs
- **Context:** `CLAUDE.md`, rule files without `paths`, and anything imported load in full every session. Rule files with `paths` and the commands cost only when used.
- **Two places for one rule:** a command that restates a rule can drift from its document. So commands carry ids and one-liners only, and `/recap` checks them against the documents.
- **Automatic loading can miss, or load too often:** a command Claude should have picked up by itself may not be, and one not needed may be. Step 7 measures both.
- **Upkeep:** a new rule also gets its line in the card or a command. That becomes one more line in the rules for keeping the docs.

## 7. Open, for the owner's deep dive
1. All seven steps, or which?
2. The commands' names; which he would type himself; which only he should start.
3. The code reminder: replaced by `code.md`, or both kept?
4. How often the recap runs (each phase's end?).
5. T-09 against the memory note on restarting runs: which holds?
6. The usage the step 7 test may take.
