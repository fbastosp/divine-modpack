---
name: wrap
description: Finish a piece of work properly - what "done" means here, which documents change, the decisions to log, the commit, and the message to the owner. Use when a task, a step or a session is ending, before saying something is done, and when the owner says to wrap up, stop here or continue another day.
---

# Wrap: finishing a piece of work

A question answered needs none of this. A change to the project needs the parts that apply.

## Is it done?
- The change lives in `pack/` or `mods-src/`, not only in an instance or a server.
- A server with it reaches "Done" with no new error lines of ours.
- What a player does was checked with the test player; what a person sees, with the automated client; how it feels is the owner's.
- What wasn't tested is known, and will be said.
- No test server or game of ours is left running, and the throwaway servers of finished runs are gone from `.cache\servers\` (keep those whose world a tool reuses).

## Written down
| What happened | Goes to |
|---|---|
| the owner chose something | `docs/decisions.md`: the next number, his words, the alternatives, its row in the index |
| he said what the pack must be, or must never do | also `docs/vision.md`, part 2 |
| how something of ours works changed | its document in `docs/systems/`, in place |
| work was finished, or found | `docs/backlog.md`: finished items out, new ones in with their phase, "Next session first" true again |
| attempts, measurements, dead ends, how each checklist point was met | a worklog in `docs/archive/` |
| a mistake taught something | a rule, one or two sentences with its reason, in the file that is open when it's needed (`docs/workflow.md`, "Where each rule lives"); the story in the worklog |
| a tool was added or changed | `docs/guides/tools.md`; the `test` skill's table if it tests a feature |
| a phase began or ended | `docs/roadmap.md`; at an end, tell him `/tidy` is due |

## The commit
One logical change each, pushed (D-009). The message says what changed and why, goes through `.cache\commit-msg.txt` and `git commit -F`, names the principles when `mods-src/` changed, and ends with the Co-Authored-By line. Look at `git status --short` first.

## The message to the owner
He isn't a programmer, and he reads this message, not the diff.
1. **The result first,** in a sentence: what is different for the pack or for him.
2. **What was tested, and what wasn't,** said as what was done: "I didn't run X, because...", never as something that can't be run. What was assumed. A number says what it measured; a cost is time before, time after, and where it is paid.
3. **What was done differently** from our rules or from what he asked, and why. The checklist isn't recited.
4. **If something now contradicts what was said before,** it goes first (R-04).
5. **What he can try,** if anything, with the steps (the `playtest` skill).
6. **Questions that are his,** each one answerable without opening a file, with a recommendation.
7. **Other work worth doing:** a short list at the end, not done.
8. **A limit, a find, a next step: what it looks like in the game,** with one example, and whether he has to do anything about it. A prompt for the next step comes with what each part is for; its details stay in the backlog. (2026-12-29: four parts of a closing message, right but in our own words, had to be explained again.)
