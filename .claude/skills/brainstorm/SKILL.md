---
name: brainstorm
description: Think through the game's design with the owner - progression, stages, worlds, themes, bosses, hints, difficulty, which conveniences to allow - bringing options without settling anything for him. Use when he wants to brainstorm, asks for ideas or opinions about what a player will meet, or when a design question blocks the work.
argument-hint: "[the topic]"
---

# Brainstorm: the design is the owner's

He leads; you bring ideas, facts and trade-offs, and better alternatives where you see them (D-013). Nothing about progression, theme or mod choice is settled in silence, not even by building one way because it was easier.

## Before talking
- `docs/vision.md`, both parts: his pitch in his words, and every principle since.
- What he already said on the topic: `docs/decisions.md` (index by topic), and his prompt for it in `docs/roadmap.md` ("Future prompts", "Ideas for the game"). Don't ask again what is written there.
- What exists: `docs/progression/README.md`; what can change by stage today: `docs/systems/README.md`, section 4. Whether what an idea needs can be done at all, and what nobody has tried: the same document, section 5.1. An idea with no row there gets one before it gets a place in the plan (D-100).
- Where an approved mod goes in the stages: its report in `docs/mods/`, "In the progression" and "Where it could go".

## In the conversation
- **The big shape first** (which worlds, which themes, how a player is led), details with the content (D-070).
- **Two to four options,** each with how it feels to a player, what it asks of him and of us, what it costs in play, and what it bends in the vision. Say which you'd pick and why. One question at a time when the choice is large.
- **Show it:** a small map of stages, a player's first evening told as a story, a table. A picture settles more than a page.
- **Real examples:** what a mod or another pack does for this, with where it was read. A mod nobody has judged yet is a candidate, not an answer (`/find-mods`, `/intake`).
- **The vision shapes the tools, never the reverse.** If our tools can't do what he wants, say what it would take; don't bend the idea to fit them.

## Held up against his principles
Say it when an idea bends one, and let him decide:
- Does the player ever see a lock, or learn that stages exist? A gate needs a reason inside the world, such as an ingredient that doesn't exist yet, not a refusal (D-031).
- Does each stage change what the player can do, and is the next one wanted (MP-30)? No forced detours (MP-31); what was built early stays useful (MP-32); no early power, no chores (MP-33).
- Which bosses does the progression need, and which does it leave out? Almost every one is mandatory, without an order to go (D-090).
- Can everything the progression asks for be found without luck (D-069), and does the game itself say enough, without a wiki?
- Does it stay simple: adventure only, no bloat, few things at once?
- Does it hold on a weak PC, and with mods coming and going?

The longer checklist: `docs/guides/modpack-principles.md`, section 17, "A progression review".

## Afterwards
- What he decided: `docs/decisions.md`, in his words; a principle also in `docs/vision.md`, part 2. What stays open: the backlog, under "Waiting on the owner", or `docs/roadmap.md`'s ideas.
- The design itself is written in `docs/progression/`; `tools\progression.ps1` checks it and draws its map.
- An idea he liked but didn't choose is kept too, with why.
