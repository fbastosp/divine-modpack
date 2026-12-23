---
name: playtest
description: Set the owner up to try something himself in his game, with exact steps, and handle what he reports back. Use when he says he wants to try, see, test or play something, when a build is ready for his eyes, and when he answers with what he saw.
argument-hint: "[what he wants to try]"
---

# Playtest: the owner tries it himself

He plays to judge how it looks and feels. What has a yes or no answer was already asked of our tools (T-01).

## Setting him up
**His setup and steps come first; documents, commits and pages come after.** He once waited through all of it and asked "why did it take so long just to set things up?".

1. **Say at once** what the setup involves and about how long it takes. If a check he needs might change something, say that before starting it.
2. **Go there before he does** (T-31): the same mods, settings and seed in the automated client (`tools\client-test.ps1`), through every place and use on his list, a portal both ways. Look at the screenshots. A plan or a map that reads right has still been wrong on the ground. Each step's expected result is asked of the test player on a server too, when it can be.
3. **Sync his game:** `tools\sync-client.ps1`, with `-ExtraMods` for our jars and mods that aren't in the pack, `-ConfigFrom` for an instance's settings, `-ExtraConfig` for a design's. It refuses while his game is open: ask him to close it.
4. **Write the steps** (below), and only then the rest of the work.

A build isn't handed over as finished before it ran with the old instance's mods (R-03). An early look is fine when he wants one: say what hasn't been tested.

## The steps, as he needs them
- Which profile ("Divine (Dev)" in the Minecraft Launcher), new world or which one, creative or survival, cheats on or off, the seed.
- Numbered, one action each. Commands in full, ready to paste. After each, what he should see.
- What to pay attention to: the part only he can judge.
- What was tested already, what wasn't, and anything that can look odd and is known.
- How long it takes, and that he can stop anywhere.

If the launcher can't sign in: how the game was started without it, `docs/archive/2026-12-22-compass-fixes.md`.

## When he answers
- **His words, as written,** go in the worklog, and in `docs/decisions.md` when they decide something. A principle he states also goes in `docs/vision.md`, part 2.
- **Each finding:** see it happen yourself first, then its cause. A small clear fix goes ahead. A sizeable one: options, and his answer (E-14).
- **His questions** get an answer each, in plain words.
- What he liked is worth writing down too: it says what not to change.
- A mistake of ours that our tools could have shown becomes a check in the test.

## Afterwards
`docs/backlog.md` says what his game holds now (which mods, which design, which world), so that the next setup starts from the truth.
