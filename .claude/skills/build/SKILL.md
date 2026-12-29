---
name: build
description: From an idea to a tested build in one of our own mods (mods-src/). Use when the owner asks for a new feature or behaviour in the game, for a change or a fix, or when a test turned up something of ours to fix, and before writing mod code. Carries the 11-point checklist.
argument-hint: "[what to build or fix]"
---

# Build: a feature, a change or a fix in our mods

This is the way that has worked here. How much of it a piece of work needs is yours to judge:

| The work | What it needs |
|---|---|
| a slip: a wrong number, a typo, an obvious crash of our own | fix it, a unit test if it is logic, build, one line in the report |
| a change inside something that exists | the checklist in your head, the review card of `mods-src/` (it loads with the first file you open), the test that covers it |
| a new mechanism, any new hook (into the game or a mod), a new place for code | everything below, starting with options for the owner, and the checklist answered in writing before the first line of code |

**What the change adds decides the row, not how it came up.** A fix found in the middle of a conversation that needs a new hook or a new rule about what is locked is the third row. On 2026-12-29 one was treated as the second: no options, no checklist, and it checked for locks during play, points 1, 5 and 6 below unasked. Every test passed; the owner found it by asking whether it followed our principles.

Where you do something differently, the report says so in a line.

## The checklist (before any code)
The owner's, 2026-12-07: he counts on it being gone through every time. It isn't recited to him afterwards: the worklog keeps how each point was met (written there before the code, for a new mechanism), and the report names what departs, what was assumed and what wasn't tested (D-087).

1. **Whose is it?** Which of our mods owns it: `docs/systems/README.md`, section 1. For code about another mod: would we want it even if our progression didn't exist? Yes: `divine_patches`, with a switch. No: the mod whose feature it serves, in a folder named after the other mod. Either way a row in that document's section 6. When it isn't obvious, ask the owner (E-11, D-050).
2. **Did a test or a playtest turn it up?** A sizeable fix goes to him first: what is wrong, the options with their trade-offs, which mod it would live in. Build on his answer. An old decision isn't stretched to cover a new kind of fix (E-14). A small, clear fix to our own code just goes ahead. A flaw of the game itself that blocks nothing waits for P2: a performance mod may already fix it.
3. **Can less than code do it?** A mod's settings, a datapack, a script, and only then our code.
4. **Does it work for any mod?** By what a thing is, never by which mod it comes from: no mod list exists yet, so it meets mods we haven't seen. Say plainly which kinds of mod it doesn't reach (E-05).
5. **Is it decided early?** Locked things leave the list before the game picks; the work is done when the world loads or a stage changes, and remembered (E-01 to E-03).
6. **Will the player notice nothing, and vanilla stay as it was?** No lock icons, messages or barriers (D-031). What it changes in vanilla is said (D-032).
7. **What does it cost?** Where the game spends its time (each new chunk, spawn, tick, frame), how it will be measured. Given to the owner as time before, time after, and where it is paid.
8. **Does it reach into another mod's code?** Last resort: with a fallback, tied to its version, and a test that shows the hook applied (E-08).
9. **Which tests?** Written before the code where they can be, able to fail, run with our tools (T-08, T-15): the `test` skill, and "How much to test" in `CLAUDE.md`.
10. **What gets written down?** The mod's document, a decision, a principle, a lesson: the `wrap` skill.
11. **Does it follow the code principles?** The review card, before writing, while writing, and on the diff (D-067). A principle weighed and set aside ("it is cheap enough") is the owner's to know: it goes in the report, never only in the worklog.

A mechanism that needs more and more rules for its own side effects, or costs the player time, is a reason to stop and talk to the owner, not to add another rule (D-066).

## The way
1. **Read** the mod's document in `docs/systems/`, then the code it touches. If another mod is involved, its code too: its source repo, or `tools\decompile.ps1`.
2. **Options, when the table above asks for them:** two or three, what each does for the player, what it costs in play and to build, what it can't do, the one you recommend and why. Plain words: he isn't a programmer. His choice goes in `docs/decisions.md`, in his words.
3. **A plan for big work** (several days, several mods): `docs/systems/<name>-step-N-plan.md`, in steps he can approve one by one. It is archived once built.
4. **The test first,** where the change can be tested by a tool: what the test player does and what counts as a failure.
5. **Small steps,** each built (`tools\build-mod.ps1 <mod>`) and committed with its `Principles:` line and its `Departs:` line (what it breaks, or "nothing", read on the final diff).
6. **Test,** then **wrap** (those skills).

## Words that mean something here
- **"Done and tested on vanilla"** is not **"finished"**: a mechanism is finished once it has run with the old instance's mods. He asked, the one time it was mixed up: "i thought that this step was finished before".
- **The old instance** (`../Eyes of Divine (Copy)/`, about 175 mods) is test material, not the plan for the pack.
