# How we work

> **Status:** current · **Updated:** 2026-12-24
> **Scope:** who does what, the way a piece of work goes, how our setup with Claude works and grows, sessions, what Claude can reach, and where each rule lives.
> **Read when:** you want the whole picture, meet a rule's number (`S-`, `E-`, `T-`, `R-`), or are about to add a rule, a skill or a tool. For everyday work `CLAUDE.md` and the skills are enough.
> **Decisions:** D-086 (how rules are read), D-087 (this setup), D-088 (the intake, by kind of mod), D-090 (its bosses, and what the game tells the player). The owner's plain-language pages of all this, private to him: "How we work", and "A content mod's journey", every step of one from his first word to his playtest.

## Roles
- **Francisco (owner, creative director):** vision, progression, the feel of the game, the final say on every decision, playtests.
- **Claude (lead developer, plus some creative direction):** research (mods' code, data, settings), building, testing, documents. Claude also judges each proposed mod and proposes where it fits. The owner decides (D-013).

## The way a piece of work goes
Vague is fine to start with. A small thing skips most of this; `CLAUDE.md`, "How our rules work", says how to judge it.

| Step | What happens | Skill |
|---|---|---|
| 1. The wish | the owner says what he wants, or a test or a playtest turns something up | |
| 2. Thinking | the design is talked through, options side by side | `/brainstorm` |
| 3. Looking | which mods exist for it, what is known | `/find-mods` |
| 4. Judging | a mod is checked for safety, read in full, booted, reported on; one that adds content is also tested behind a stage | `/intake` |
| 5. Choosing | the owner picks; it is logged in his words | |
| 6. Building | the checklist, small steps, the code principles | `/build` |
| 7. Testing | the test that covers the change, and whether to believe it | `/test` |
| 8. Trying | he plays it: how it looks and feels | `/playtest` |
| 9. Finishing | documents, commit, a message he can use | `/wrap` |

The order of the work itself is the roadmap (`docs/roadmap.md`), its open items the backlog (`docs/backlog.md`).

## How the setup works
Claude only knows what has been read in the conversation at hand, and a long conversation is summarized to make room. So what matters always is always there, and the rest arrives with the work.

| Place | Arrives | After a summary | Holds |
|---|---|---|---|
| `CLAUDE.md` | in every session | comes back | what matters, what the pack is, what can't be taken back, where to start, how much to test, how the owner works |
| `.claude/rules/` (4 files) | when a file of that folder is opened with the file tools: `mods-src/`; `pack/` with the mod list and reports; `tools/` with `tests/`; `docs/` | the last folder's come back (seen in a trial); the others at the next file opened there | what applies to that kind of file |
| `.claude/skills/` (8) | its name and one line always; the rest when it is used, by Claude or by the owner typing `/name`; a page beside it (`content-mods.md`, `long-runs.md`) only when the case comes up | the start of it comes back | a procedure, from start to end |
| `tools/hooks/after-compact.sh` | right after a summary | | what is gone, where it is, what is in progress |
| `tools/git-hooks/` | at a commit | | a reminder about the code principles; a refusal, only for jars, keys and invite links |
| the tools' own warnings | when a run starts | | the owner's game open, low memory, a full disk, an old world |
| `docs/` | when opened | lost | how things work, why, the design, the history |
| Claude's memory on this PC | its index, always | comes back | facts about this PC and pointers; nothing the project depends on |

**Nothing enforces a rule.** They are there to be weighed (D-068, D-086). Three things are guarded because they can't be taken back (D-085): the public repo, the owner's originals (in words only, until he says where a copy goes), a mod nobody checked.

**Limits known today.** A folder's rules don't load when a script changes a file or several commands are chained. A skill may not start when it should: name it. The built-in searching and planning agents see neither `CLAUDE.md` nor the skills.

## How it grows
The roadmap's table "What each phase brings to our tools and rules" says what is coming. Where each new thing goes:
- **A tool:** a row in `docs/guides/tools.md` (for what, when, how long); if it tests a feature, a row in the `test` skill. Not in `CLAUDE.md`.
- **A principle the owner states:** a decision, and a line in `docs/vision.md`, part 2. In `CLAUDE.md`'s short list only if it changes what every session does.
- **A lesson from a mistake:** one or two sentences with the reason, in the file that is open at the moment it's needed, under the next free number (S-05, E-15, T-52, R-05). Its story goes in the worklog. One rule, one place.
- **A procedure:** a skill, once it was done by hand twice and will be done again. Its description decides whether it starts: try it with a sentence or two as the owner writes (`tools/skill-trial.sh`).
- **At the end of a phase:** `/tidy`, started by the owner: count, compare, drop what nobody needs. Sizes to stay under: `CLAUDE.md` 200 lines, a folder file 10 KB, a skill 14 KB (what comes back after a summary).

## How it is going
Counted from the logs Claude Code keeps on this PC (`tools/session-stats.pl`). Opened isn't followed, and the numbers are small.

| Question | Before (13 sessions, 2026-11-28 to 12-23) | Next count (about 2027-01-06) |
|---|---|---|
| How often is a conversation summarized? | 31 times in 26 days | |
| Working rules read again after a summary? | whole 3 of 25; a piece 20; nothing 2 | |
| Code rules in front before the first code edit of a stretch? | 10 of 32; since the reminder of 12-18, 6 of 7 | |
| Skills used? | there were none | |
| Loaded before the first word | about 62,000 tokens, 12,000 of them `CLAUDE.md` (2,700 now) | |

## Sessions
- Start Claude Code **inside this folder**: `cd "$HOME\Documents\Minecraft Project\Divine"`, then `claude`.
- Say "continue", or give the goal. Claude picks up from "Next session first" in the backlog.
- **A new conversation for each piece of work** keeps the rules fresh: it is the summary of a long one that loses them.
- Type `/` and a skill's name to start it yourself, with or without words after it: `/intake <link>`, `/playtest the compasses`.
- Useful to type now and then: `/context` (what is loaded, how full), `/clear` (start clean), `/doctor prompt-audit` (Claude Code's own check of these files; it changes nothing by itself).

## Access map (what Claude can reach)
| Source | How | Status |
|---|---|---|
| This folder (docs, pack, tools) | direct | ready |
| Mod jars: content, data, code | `tools\scan.ps1`, `tools\decompile.ps1`, public repos | ready |
| Old notes, Notion export, old instance | `docs/reference/`, `../Eyes of Divine (Copy)` (read-only) | ready |
| Mod downloads (Modrinth, CurseForge) | packwiz, via `tools\pw.ps1` | ready (D-003) |
| Headless test server | `tools\server.ps1`, synced from the pack | ready (D-007) |
| Mod evaluation | `tools\intake.ps1` (the `intake` skill) | ready |
| Web search | the search tool, with a deeper mode for hard searches | ready (tested 2026-12-18) |
| Web pages | a page reader: CurseForge (a mod's description, not its comments), Modrinth, Forge forums, wikis, modgrade.com | ready (tested 2026-12-18); nothing behind a login |
| Modrinth's data | direct requests to its public service: search, versions, files, descriptions | ready (tested 2026-12-18) |
| CurseForge's data | its service needs a personal API key, kept in `.secrets\` | not set up: optional, the owner requests a key at console.curseforge.com |
| GitHub: mods' code, issues, discussions | GitHub CLI, signed in as the owner: 5,000 requests an hour, 30 searches a minute (code search 10) | ready (checked 2026-12-18) |
| The owner's Chrome | the Claude in Chrome extension: pages that need clicks or scrolling (CurseForge's comments), sites he is logged in to | connected (2026-12-18); a Chrome profile just for research recommended, logged in to nothing personal |
| Reddit | none | **closed to Claude** (2026-12-18): refused by the page reader, by plain requests and by the Chrome extension ("Claude cannot access this site"); search results show a thread's title only. Not worked around: the owner looks, or pastes what he finds |
| Discord | none | **closed to Claude:** servers need an account, and reading them through the owner's would automate it, which Discord's rules forbid. A server's help channels where it publishes them to the web (Answer Overflow); otherwise the owner looks, or pastes what he finds |
| Videos (YouTube) | the owner's Chrome: the whole transcript from YouTube's own panel, with timestamps and chapters (where the video has captions, made by its author or by YouTube), and the picture at any moment chosen (a screenshot); the page reader sees only the title | ready (tested 2026-12-18: a 17-minute Waystones video, its 135 transcript lines, the picture at 3:22). Ads play first; videos opened count in the owner's YouTube history (a separate Chrome profile avoids it); transcripts are summarized, never copied into the docs |
| Dev client | Minecraft Launcher profile "Divine (Dev)", synced by `tools\sync-client.ps1` | ready (D-017) |
| Miro board | Miro connector (a plugin in this app) | available, not tried since the import; the design lives in the docs (D-012), a picture on the board when the owner asks |
| Notion | n/a | retired (D-011) |
| Claude.ai project chats | not reachable from here | paste or export what matters into `docs/reference/` |
| Backup and remote | GitHub CLI, public repo `divine-modpack` | ready: signed in (checked 2026-12-18) |

## Where each rule lives
Every number keeps its meaning. To find one: `git grep -n "T-16" .claude`. The story behind each: `docs/archive/2026-12-23-rules-with-their-stories.md`.

| Rules | Where |
|---|---|
| S-01 (search by what a thing does) | the `find-mods` skill |
| S-02 (understand before testing), S-04 (a mod is known completely) | the `intake` skill; S-02 also `test` |
| S-03 (safety first) | `CLAUDE.md`; the `intake` skill, step 0 |
| E-01 to E-10 (how our mods work); T-24, T-26, T-36, T-37, T-45 (lessons about our code) | `.claude/rules/our-mods.md` |
| E-11 (whose is it), E-14 (ask before a sizeable fix) | the `build` skill, points 1 and 2 |
| E-12, E-13 (scripts, backslashes) | `.claude/rules/tools-and-tests.md` |
| T-01 to T-05, T-07, T-09, T-13, T-15, T-16, T-18 to T-20, T-22, T-23, T-25, T-28, T-29, T-38, T-44, T-46 (choosing, running, believing a test) | the `test` skill |
| T-21, T-27, T-33, T-35, T-39, T-51 (long runs) | `long-runs.md` in the `test` skill |
| T-06, T-08, T-10 to T-12, T-14, T-17, T-30, T-32, T-34, T-40 to T-43, T-47 to T-50 (writing a test) | `writing-a-test.md` in the `test` skill |
| T-31 (look at it in the game first) | the `playtest` skill; also `test` |
| R-01, R-02 (estimates, what wasn't tested), R-03 (finished means the large pack), R-04 (contradictions first) | the `test` skill; R-03 also `playtest`, R-04 also `wrap` |
| the 11-point checklist | the `build` skill |
| what "done" means | the `wrap` skill |
| how much to test | `CLAUDE.md` |
| C-01 to C-40 (code) | `docs/guides/code-principles.md`; the review card: `.claude/rules/our-mods.md` |
| MP-01 to MP-45 (modpacks) | `docs/guides/modpack-principles.md` |
| D-### (decisions) | `docs/decisions.md` |
