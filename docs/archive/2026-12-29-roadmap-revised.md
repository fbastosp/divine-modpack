# Worklog: the roadmap checked against what is built, and its order revised (2026-12-29)

> **Archive, not current.** How things are: `docs/roadmap.md`, `docs/backlog.md`. The decisions: D-096 (the order), D-097 (JEI), D-098 (the old modpack's second copy), D-099 (the design talk out of P1), D-100 (first see whether it can be done), D-101 (mob and item stats in P1). The tables below are as of the last. The backlog and the roadmap's phases as they stood before: `2026-12-29-backlog-snapshot.md`.
> Nothing was built: documents, one copy of the old modpack, and a page for the owner to read it all on (private to him: "The new roadmap").

## What the owner asked
"Let's revise the roadmap before starting anything new. Don't build anything in this conversation." The copies were finished, and step 7 (the checker) or step 8 (advancement tabs) was next: was that still the right order, and "does the checker need real mods or a real stage design before it's useful?" Five questions: where we are, step 7 or 8, what is out of date or repeated or misplaced, what waits on him, and the order recommended with what each move delays.

His answer to the proposal: "1. yes jei is good 2. ok a second copy is fine 3. wym by dropeed? i think those 2 playtests can be dropped yes. yes i trust on your choices. please make sure nothing gets lost and the orginial goals are still there. feel free to execute the new proposal of the roadmap. in the end leave everything explicit for me in a html for me to revise".

## What was looked at, and found
Read: the three documents, every system's document, the decisions, the worklogs since 2026-12-18, our mods' code, the last test reports. No game or server was started.

| Looked at | Found |
|---|---|
| What is built | as the documents say: stages, absence, loot and world generation by stage, copies, portals, searches. Nothing of step 8 (no code touches the advancement screen), of `divine_scaling`, or of the leak check |
| The design file's reader, with six small designs holding a mistake each | all six accepted. Without a word: a misspelled mod, a misspelled word at the top of the file, a biome mod behind a stage, a stage opened by the boss it brings in itself (it can never open). With a note only: a misspelled word under a stage, a stage without a trigger. A seventh, with a copy written in it: the copy ignored without a word |
| The real progression | not one stage written. The sessions about it had run "alongside" since 2026-12-18 and had not begun |
| Performance | four of its mods in the pack since the search work, no average frame rate ever measured |
| The backlog | five items finished but still listed, one of them a test run on 2026-12-11 for another reason (the rates test without Structurify: 3,563 of 3,563); JEI or EMI asked in five places; things decided listed as waiting on the owner |
| How big step 8 is (the game's code, read) | which advancements a player is sent is decided in one place, the chat line written in another |
| Can a copy join a world that already exists? Our notes said both | by the game's code yes, at the next start (`WorldDimensions.bake`); never tried |

**Is the checker useful without mods or a design?** It is two jobs. Mistakes in the design need no mods, only a design worth checking. Leaks need both: a leak is something a design forgot to lock, and the test designs lock whole mods, so they can't forget.

## What was proposed, and chosen
| | Options | Chosen |
|---|---|---|
| When performance comes | A: before the recipe viewer, recipe editing, hints and books. B: after them, as D-070 had it | A |
| Finding leaks | A: with the first real mods in stages. B: now, on the old modpack | A |
| JEI or EMI | JEI (EMI froze 1.2 s at a stage opening, 2026-12-05) | JEI |
| A second copy of the old modpack | yes or no | yes: `D:`, 3,246 files, each compared by SHA-256, none missing or different; copied in 6 s, checked in 35 |
| Two playtests | drop or keep | dropped |

**The order before:** step 7 or 8, then the rest of P1 (the design file writing copies, other people's system mods, settings in a played world), P2, P3, P4, P5, P6; talks about the design alongside.
**The order now:** step 8; small trials; the design file writes the copies and refuses mistakes; mob and item stats (step 5); a design changed in a played world (P1 ends); P2; P3 with other people's system mods; P4; P5 with leaks and the real numbers; P6. Beside them, a shortlist of content mods by theme, then the first sketch of the progression (D-099).

**Against his note of 2026-12-18:** the order of the phases is still his (systems, performance, utility, visual, content). One part differs, and he was told: "progression/system mods like our divine ones and other candidates" came first in it, and the other candidates now follow performance.

**Changed the same day, after he read the page.** The proposal had put a talk about "the big shape of the design" in P1, right after step 8. He asked what it was and why it was there, and then: "but those depend on content mods no? my vision is still blured because i still am not sure what joins the pack". He was right: nothing before P5 needs it, and the reason given (the design file's step) didn't hold, since that step can be built on a made-up design as the others were. So the mods come first, as a shortlist by theme that he marks, and the sketch follows from it (D-099: "yes that makes sense!").

**Changed once more, the same day: a missing system.** "now do we already have the system for tweaking mobs and itesm stats? i dont remeber if its in place or not and dont see it in the roadmap either". It wasn't built; the proposal had put it in P5, and the page named it without items. To the offer of P1: "yes move it to p1 we need the system itself first. you should have spotted this earlier, i wanted you to take everything into consideration... we need to see if a system is doable before executing the idea, that way we know our scope and what we are dealing with" (D-100, D-101).

**What had gone wrong:** the first check started from the backlog's 111 items and asked of each where it belongs. It never started from the vision and asked of each system it needs whether it exists, or could. So a system set aside since 2026-12-12 was moved with a reason that sounded right and wasn't, and systems in nobody's list stayed unseen. The roadmap now says to go through the list of systems first ("How it is kept").

**What the second check did,** on paper, nothing run: 32 systems beyond what is done, each with whether it can be done and why (`docs/systems/README.md`, section 5.1): 13 yes, 4 with limits, 11 not tried, 3 case by case, 1 no. What it turned up:
- **Mob damage:** of 93 strong creatures whose real hits were measured on the old instance, 39 hit for what their damage stat says. The obvious mechanism would have missed the other 54 (`docs/systems/scaling.md`, section 3).
- **A stage's hidden advancement reaches one player only,** the one who sets the stage off (`Triggers`: nothing gives it to the others). Hints and guide books go by it.
- **Items of our own** (keys, eyes) had no maker in any list.
- **The ports:** AoA has a version for Forge 1.20.1 and Eternal Starlight only ones for 1.21 (Modrinth, that day). Claude took AoA's port for unneeded; the owner: "the aoa for the current version is incomplete". A version that exists says nothing of what is in it.
- **Guide books:** Patchouli's documentation has entries tied to an advancement that don't show at all until then (`secret`). **Hints:** Questlog 3.6.0 has hidden quests and a requirement on an advancement (its source and documentation). Neither was run.

## His first goals, and where each is now
Every place was looked up by a script on the day: 30 goals, 44 places, none missing. `docs/vision.md` was not touched.

**The first roadmap, as he wrote it (`docs/vision.md`, part 1):**

| The goal, in short | State | Where it is now |
|---|---|---|
| Utility mods list (check the Fantasia modpack) | ahead | P3: one list made from all your older ones, Fantasia Foundations among them |
| A pitch for the vision of the modpack (cohesion) | done | `docs/vision.md`, part 1, in your words; not touched today |
| Mod list for progression and tweaking | ahead | P3 (recipes, hints, books) and P5 (content mods) |
| A mod for structures and mods appearing with the progression | done | built: the stages, and what generates by stage (`divine_stage`, `divine_worldgen`) |
| Alternate dimension mod | done | built: the overworld copies and their portals; you approved them on 29 December |
| Porting mods (AoA, DawnCraft's mobs, Eternal Starlight) | ahead | P5, or later. AoA's version for ours is incomplete, as he said |
| Changing mods (Dungeons Combat, Epic Fight) | ahead | P5, or later, in the same item |
| Tweak progression and scaling | ahead | the system for mob and item stats in P1; a first sketch from the shortlist of mods; the real numbers in P5 |

**His notes of 2026-12-18 (20 paragraphs; all 45 notes one by one: `2026-12-18-roadmap.md`):**

| The goal, in short | State | Where it is now |
|---|---|---|
| Search deeper, by what a mod does | done | rule S-01, in `/find-mods` |
| Optimization is the most important part | moved up | P2, now right after our own systems |
| Understand a mod before testing it | done | rule S-02, in `/intake` |
| Check a mod's safety, code, bugs and changes to vanilla | done | `/intake`, every mod |
| The order: systems, performance, utility, visual, content | kept | the same order. One difference: other people's system mods (recipes, hints, books) now come after performance |
| Voice proximity chat | ahead | P3 |
| No coordinates; travel, inventory, a kinder death | ahead | P3 (prompt 6) |
| Sparse Structures, or our own | done | our own (decided 20 December) |
| Hints, not quests | ahead | P3 (prompt 8a), with a talk about how they should feel |
| A boss hunt in disguise, with every boss | ahead | in the first sketch, then boss by boss in P5 (prompt 8f) |
| Portals of any size | done | built 28 December |
| The pack speaks for itself: books, a bestiary | ahead | P3 (prompt 10) |
| Many stages, themed questlines that cross | ahead | in the first sketch, then P5 in detail |
| A list of the ways mods move a player forward | alongside | research between builds (prompt 12) |
| Editing recipes, everywhere at once | ahead | P3 (prompt 13) |
| Everything the progression needs can be found | half done | maps and compasses done; the notice P3; new finders P5 (prompt 14) |
| Worlds by theme, and one built by hand | ahead | the shortlist of mods by theme comes first (prompt 15), built in P5 |
| The vision shapes the tools | kept | it is why finding leaks now waits for your design |
| Learn balance from other packs | ahead | P5, its first step (prompt 17) |
| Change settings in a world already being played | ahead | P1, the last step |
| Exploits and repeats between mods | ahead | at each mod's intake, P5 for leaks, P6 over the whole pack (prompt 19) |
| Agents should read the documents | done | how we work, rebuilt on 23 December |

## Where each of the 111 items went
67 stay as they were, 12 are in another phase or list, 18 were joined with others about the same thing, 5 were split in two, 5 were finished, 2 are covered elsewhere, 2 were dropped. A script built the new backlog from the old one and stopped unless each item had its place; 63 of them are there word for word (three with a pointer to a renamed section put right). "Was" is the phase it carried.

| # | The item, in short | Was | What happened | Where it is now | Why |
|---|---|---|---|---|---|
| 001 | The copies' portals | P1 | finished | `docs/systems/worldgen.md`, section 10 | approved by the owner on 2026-12-29: "its perfect" (D-092) |
| 002 | `/tidy` about 6 January | P0 | stays | Waiting on the owner, now |  |
| 003 | What is tied to the overworld, in copies | P1 | in two | done for vanilla (D-094); a mod's own: `divine_worldgen`, P5; a nether portal in a copy: Foundation, P3 | approved by the owner on 2026-12-29: "its working" |
| 004 | Values by stage: loot, and how often things appear | P1 | finished | `docs/systems/unlocks.md`, section 3.2; `docs/systems/worldgen.md`, section 15 | both built on 2026-12-06; the third of them, step 5, is item 049 |
| 005 | The Chaos Persists playtest | parked | joined with others | `divine_worldgen`, parked, one item with 039 |  |
| 006 | Step 7 or step 8: which one next | P1 | finished | Next session first | decided: step 8 first, step 7 in two halves (D-096) |
| 007 | Playtest of the villagers' trades (step 4) | P1 | **dropped** | its steps: this worklog | "i think those 2 playtests can be dropped yes" |
| 008 | Biome values | parked | joined with others | `divine_worldgen`, parked, one item with 037 |  |
| 009 | A spare copy of the old modpack, and a lock on the originals | P0 | in two | the copy: done (D-098); the lock: Waiting on the owner, now |  |
| 010 | Reading the page "How we work"; `/doctor prompt-audit` | P0 | already covered | `docs/workflow.md`, "Sessions" | an invitation, not a task; both stand there |
| 011 | The second compass playtest | P1 | **dropped** | its steps: `docs/archive/2026-12-22-compass-fixes.md` | "i think those 2 playtests can be dropped yes" |
| 012 | The "experimental settings" warning | P6 | stays | Waiting on the owner, P6 |  |
| 013 | The compasses' settings that are design | P3 | stays | Waiting on the owner, P3 |  |
| 014 | Villagers picking their trades again (D-038), open to change | P1 | another phase or list | Waiting on the owner, P5 |  |
| 015 | Vanilla's local difficulty | parked | joined with others | Waiting on the owner, P1, one item with 050 | asked when step 5 is built |
| 016 | The talk about hints | P1 | joined with others | The mods our systems work through, P3, one item with 057 | it waited on research, not on the owner |
| 017 | Progression sessions with the owner | alongside | stays | Alongside: the first sketch of the progression | now with a shortlist of content mods before it (D-099) |
| 018 | ProbeJS | P1 | joined with others | The mods our systems work through, P3, one item with 061 and 106 |  |
| 019 | JEI or EMI, and which version | P1 | joined with others | The mods our systems work through, P3, one item with 034, 060, 062 and 068 | JEI decided: "yes jei is good" (D-097); the version stays open |
| 020 | Which tool edits recipes | P1 | another phase or list | Waiting on the owner, P3 |  |
| 021 | A notice when a stage adds to the compasses | P1 | another phase or list | Waiting on the owner, P3 |  |
| 022 | The weakest PC the pack targets | P2 | stays | Waiting on the owner, P2 |  |
| 023 | Who has to sleep to end the night | P3 | another phase or list | Foundation, P3 | decided already (D-095), so no longer listed as waiting on the owner |
| 024 | Coordinates | P3 | stays | Waiting on the owner, P3 |  |
| 025 | Which conveniences | P3 | stays | Waiting on the owner, P3 |  |
| 026 | A look at the F3 line, and at rain and snow on high hills | P1 | in two | the F3 line: with the coordinates, P3; the snow: with Tectonic, P5 |  |
| 027 | The link through which a hint mod reads our stages | P1 | another phase or list | `divine_stage`, P3 |  |
| 028 | A dedicated server with several players | P6 | stays | `divine_stage`, P6 |  |
| 029 | Step 8: advancement tabs | P1 | stays | `divine_unlocks`, P1: the next task |  |
| 030 | Loot by stage with real modded tables | P5 | stays | `divine_unlocks`, P5 |  |
| 031 | Trades a locked mod builds from vanilla's own kinds | P5 | stays | `divine_unlocks`, P5 |  |
| 032 | The 0.3 s frame when a stage brings 65 mods | P6 | stays | `divine_unlocks`, P6 |  |
| 033 | Recipe memory on a dedicated server | P6 | stays | `divine_unlocks`, P6 |  |
| 034 | Our viewer code tied to JEI 15.20 | P1 | joined with others | The mods our systems work through, P3, with 019 |  |
| 035 | Operator items in JEI | P6 | stays | `divine_unlocks`, P6 |  |
| 036 | Biome mods and stages | alongside | stays | `divine_worldgen`, alongside | talked about with the first sketch |
| 037 | Biome values, open ends | parked | joined with others | `divine_worldgen`, parked, one item with 008 |  |
| 038 | How often things appear, open ends | P5 | stays | `divine_worldgen`, P5 |  |
| 039 | The Chaos Persists tests | parked | joined with others | `divine_worldgen`, parked, one item with 005 |  |
| 040 | How often things appear, with a real design | P5 | stays | `divine_worldgen`, P5 |  |
| 041 | The rates test on the old modpack without Structurify | P1 | finished | `docs/systems/worldgen.md`, section 15 | it had run on 2026-12-11: all 3,563 checks passed |
| 042 | Mobs added to dungeon spawners | P5 | joined with others | `divine_worldgen`, P5, one item with 078 |  |
| 043 | The full run on the old modpack, postponed | P6 | stays | `divine_worldgen`, P6 |  |
| 044 | Mods that generate in code | P5 | stays | `divine_worldgen`, P5 |  |
| 045 | Lithostitched in Tectonic's copy | P5 | stays | `divine_worldgen`, P5 |  |
| 046 | Maps and `/locate` in a copy that allows mods | P1 | another phase or list | `divine_worldgen`, P5 | with the first such copy |
| 047 | A design changed in a world being played | P1 | stays | `divine_worldgen`, P1 |  |
| 048 | A test tool that can fail by chance | P1 | another phase or list | `divine_worldgen`, any time | when that tool is next used |
| 049 | Step 5: mob and item stats, and the player's power | parked | another phase or list | `divine_scaling`, P1 | from parked: "we need the system itself first" (D-101) |
| 050 | Vanilla's local difficulty | parked | joined with others | Waiting on the owner, P1, one item with 015 |  |
| 051 | Guide books given at joining | P5 | stays | `divine_patches`, P5 |  |
| 052 | What a search still costs, and slow new land | P2 | stays | `divine_patches`, P2 |  |
| 053 | A mod's behaviour kept out of one dimension | P5 | stays | `divine_patches`, P5 |  |
| 054 | Forced chunks lost at a restart | P2 | stays | `divine_patches`, P2 |  |
| 055 | The wait at every change of dimension | P2 | stays | `divine_patches`, P2 |  |
| 056 | The cat spawner's freeze | P2 | stays | `divine_patches`, P2 |  |
| 057 | The hint mod | P1 | joined with others | The mods our systems work through, P3, one item with 016 |  |
| 058 | Guide books and a bestiary | P1 | another phase or list | The mods our systems work through, P3 |  |
| 059 | Nature's and Explorer's Compass, what is left | P1 | another phase or list | The mods our systems work through, P3 and P5 |  |
| 060 | JER's missing trade pages | P3 | joined with others | The mods our systems work through, P3, with 019 |  |
| 061 | A tool for editing recipes | P1 | joined with others | The mods our systems work through, P3, with 018 and 106 |  |
| 062 | The recipe viewer | P1 | joined with others | The mods our systems work through, P3, with 019 |  |
| 063 | The second audit of our code | parked | stays | Our code against the code principles, parked |  |
| 064 | Not tested without a second game | P6 | stays | Our code against the code principles, P6 |  |
| 065 | The hooked-mods boot, a client version | P5 | stays | Our code against the code principles, P5 |  |
| 066 | The overlap scan and Fabric names | P5 | stays | Our code against the code principles, P5 |  |
| 067 | What an ingredient leaves in a brewing stand | P5 | stays | Our code against the code principles, P5 |  |
| 068 | Brewing while the recipe viewer builds | P1 | joined with others | The mods our systems work through, P3, with 019 |  |
| 069 | A waiting brewing stand with Radium | parked | stays | Our code against the code principles, parked | comes back if Radium is picked in P2 |
| 070 | Notes on threads | any | stays | Our code against the code principles, any time |  |
| 071 | Unit tests | any | stays | Our code against the code principles, any time |  |
| 072 | The design file writes the copies; and mob strength | P1 | in two | The generator, P1; `divine_scaling`, P1 |  |
| 073 | Technical switches in the design file | P1 | stays | The generator, P1 |  |
| 074 | A note when a rate is below the smallest share | P1 | stays | The generator, P1 |  |
| 075 | Step 7: mistakes in the design, and leaks | P1 | in two | The checker: mistakes P1, leaks P5 |  |
| 076 | Refuse a biome mod behind a stage | P1 | stays | The checker, P1 |  |
| 077 | Villagers with a vanilla job block | P1 | another phase or list | The checker, P5 | it goes with the leaks |
| 078 | Flag mods that add to dungeon spawners | P1 | joined with others | `divine_worldgen`, P5, one item with 042 |  |
| 079 | The search for other mods' names in our code | P1 | already covered | `tools\names-check.ps1` | the tool does it by itself and has nothing to do with the design; no need to move it |
| 080 | Two more kinds of leak: taking apart, teleporting | P1 | another phase or list | The checker, P5; each mod's intake before that |  |
| 081 | Exploits and repeats over the whole pack | P6 | stays | The checker, P6 |  |
| 082 | The foundation lists, one row per mod | P2 | stays | Foundation, P2 |  |
| 083 | Approving the list of mods | P2 | stays | Foundation, P2 and P3 |  |
| 084 | The mods into the pack | P2 | stays | Foundation, P2 |  |
| 085 | The standard measurement | P2 | stays | Foundation, P2: where P2 begins |  |
| 086 | A measuring kit | P2 | stays | Foundation, P2 |  |
| 087 | A profiler of new land | P2 | stays | Foundation, P2 |  |
| 088 | Frame dips, and time by mod | P2 | stays | Foundation, P2 |  |
| 089 | What each mod registers | P2 | stays | Foundation, P2 |  |
| 090 | A test game that joins a server | P2 | stays | Foundation, P2 |  |
| 091 | Performance mods judged like any other | P2 | stays | Foundation, P2 |  |
| 092 | The foundation playtest, with numbers | P3 | stays | Foundation, P3 |  |
| 093 | The tag `v0.1.0-foundation` | P3 | stays | Foundation, P3 |  |
| 094 | Visual and feel mods | P4 | stays | Visual and feel, P4 |  |
| 095 | How other packs balance their challenge | P5 | stays | Content and progression, P5: where P5 begins |  |
| 096 | Every boss with a job | P5 | stays | Content and progression, P5 |  |
| 097 | A skill for putting a mod in the stages | P5 | stays | Content and progression, P5 |  |
| 098 | Content mods in batches of ten | P5 | stays | Content and progression, P5 |  |
| 099 | The design in detail | P5 | stays | Content and progression, P5 | its first sketch comes before, from the shortlist of mods |
| 100 | Ports and changes to other mods; the world built by hand | P5 | stays | Content and progression, P5 |  |
| 101 | Updating a world being played | P6 | stays | Polish and release, P6 |  |
| 102 | A release in steps | P6 | stays | Polish and release, P6 |  |
| 103 | The catalogue of progression mechanics | alongside | stays | Alongside |  |
| 104 | The path from the design file to each mod's settings | P1 | finished | `docs/progression/README.md` | works for stages, loot, rates and searches; what is missing is items 049 and 072 |
| 105 | A game start without a window | P5 | stays | Content and progression, P5 |  |
| 106 | KubeJS's helper files | P1 | joined with others | The mods our systems work through, P3, with 018 and 061 |  |
| 107 | Starting points for the performance phase | P2 | stays | Foundation, P2 |  |
| 108 | The balance tools, second version | P5 | stays | Content and progression, P5 |  |
| 109 | Settings changed in the game, back into the pack | P3 | stays | Foundation, P3 |  |
| 110 | The owner's list of less-known mods | P5 | stays | Content and progression, P5 |  |
| 111 | Biome Makeover's Adjudicator | P5 | stays | Content and progression, P5 |  |

Not items, and gone from the backlog: the paragraph "Code for other mods" (it only pointed at `docs/systems/README.md`), and the heading "Later" (its items now sit with their subject).

## The two dropped playtests, if they are ever wanted
- **The compasses' second playtest:** `2026-12-22-compass-fixes.md`, "The owner's second playtest". His game still holds what it needs. Every step had been run by our tools with the result expected.
- **The villagers' trades (step 4).** Tested without him: 325 villagers of 13 professions on the old modpack, and the absence tests. His steps, as the backlog had them: 
  > Playtest step 4's trades in the dev client (it holds Chaos Persists alone, our mods with `divine_patches`, and its design since 2026-12-07: Claude puts the 65-mod design back first; it was set up 2026-12-06 with the split mods: the old instance's 173 jars and settings, our build, the 65-mod design: `tools\sync-client.ps1 -ExtraMods <the old instance's jars and ours> -ConfigFrom "..\Eyes of Divine (Copy)" -ExtraConfig .cache\progression\all\config\divine_stage.json`). In a new world with cheats on: `/divine trades "minecraft:cartographer" 2` and `5` (each possible trade, in or out), villagers and wandering traders summoned before and after a zombie kill opens `first_blood`, `/divine nets`. Avoid cartographers at levels 2 and 3 there: their map search can freeze the game for minutes (the open problem in the performance phase). D-038 to see too: a villager summoned before the kill and first opened after it offers a pick from the opened lists; one opened before the kill keeps its trades. A world made before 2026-12-06 keeps its open stages (carried over from `divine_core`'s name), but its villagers count as never seen.
  (The freeze of a cartographer's map search it warns of is gone since D-080 to D-083.)

## Corrected in other documents
- `docs/decisions.md`: five lines of D-092 (the portals) stood under D-095 since the decisions of 2026-12-29 were put in between; back in their place. D-022, built long ago, no longer stands under "waiting on the owner".
- `docs/systems/README.md`: `divine_patches` has 18 fixes, not three; the mods' versions.
- `docs/systems/worldgen.md`: a copy and a world that exists; the rates test's run of 2026-12-11.
- `docs/systems/unlocks.md`: the 15-minute map search was one of 2026-12-05.
- Where the phases are named: `stage.md`, `scaling.md`, `modlist.md`, `mods/jei.md`, `guides/modpack-principles.md`, `.claude/rules/the-pack.md`.

**Seen and left:** `docs/vision.md` still lists "who owns rates and attributes" as open, though D-043 settled it (ours); only the owner changes that page. `docs/systems/code-audit-plan.md` says two points wait on him; he answered both on 2026-12-11 (D-056, D-057). It stays where it is as the model for the second audit.

## The prompt for the first task
Given to the owner with this work; the item itself: `docs/backlog.md`, `divine_unlocks`.

> Let's build step 8: a mod that is still locked shows nothing in the advancements.
>
> Today its tab can appear in the advancement screen and the chat announces its advancements. I saw "[Unearthed Journey!]" and "[Ice and Fire]" on 5 December.
>
> What I want:
> 1. While a mod is locked, nothing of it shows: no tab, no advancement inside another tab, no pop-up, no chat line.
> 2. When its stage opens, its tab can appear as it normally would. Nothing tells the player why.
> 3. If only part of a mod is open, only the advancements of that part show.
> 4. Vanilla's own advancements stay exactly as they are.
>
> Read first: docs/backlog.md ("Next session first" and divine_unlocks), docs/systems/unlocks.md and docs/systems/stage.md. Use /build.
>
> Before any code, bring me options for the one part that is my choice: a player can earn an advancement while its mod is still locked. When the stage opens, should it show as already earned, without a word, or be announced then?
>
> See the problem happen in the automated game first. Then fix it, and test it on the small set and with the old modpack's mods. Tell me what it costs when a stage opens, and what you didn't test.
>
> When it's done: update the documents, commit, tell me what I can look at myself in the game, and give me the prompt for the next step, the small trials.
