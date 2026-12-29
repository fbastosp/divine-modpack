# A content mod: what its intake adds

For a mod that adds creatures, places, worlds, or more than a few items: `tools\intake.ps1` names it as such in its output. One that is only partly content (a backpack, a waystone) gets the questions that apply. Everything in `SKILL.md` comes first and still counts.

Written 2026-12-24 (D-088, D-090) and rehearsed once, on Born in Chaos, before sections 2 and 3 joined it. No content mod has gone through it for real yet: what the first ones show missing goes in here.

**It ends with facts and two or three places the mod could go, never with one placement.** The real progression isn't written yet (`docs/progression/README.md`), and it is the owner's.

## 1. Four tests, one command
`tools\content-tests.ps1 -Batch <batch>`, in the background, once the malware check has passed. One test server at a time: about 20 minutes for a mod the size of Born in Chaos (86 creatures, 352 items and blocks).

| Test | What it settles | Read |
|---|---|---|
| strength | how much its creatures and bosses take and deal, its gear against vanilla's, what each boss drops and what that makes (killed for real too, since a drop given in code is in no loot table: the Wither's star is one) | `analysis\balance\<mod>\`: `bosses.md` (with the strong creatures that have no boss bar), `boss-loot.md`, `gear.md`, `progression-items.md` (eyes, keys, summons); every creature: `mobs.csv` |
| land | behind a stage, none of its blocks, creatures or places in new land, and all of it once the stage opens; the same land in an overworld copy that allows it; none of it in an overworld that leaves it out | its row and its note in `analysis\worldgen\compat-matrix.md` |
| items | behind a stage, none of its things in loot, drops, trades and enchanting, and all of them once it opens (bosses' drops are the strength test's: this one leaves bosses out) | `analysis\core\<mod>-intake.md` |
| advancements | behind a stage, no tab, no pop-up and no chat line of its, even with all of them earned; once it opens, every one there (D-103). What its titles say isn't read, and isn't looked for (D-104). A datapack offered as a mod is covered by its id like any other, its commands too (D-105) | `analysis\core\advancements-<mod>.md` |

- **"Little of it generates at the places tested"** means the land test proved little: its places are rare. Then `tools\worldgen-test.ps1 -Instance .cache\eval\<batch>\instance -Lock <mod> -Structures <ids>`, which looks for them by name.
- **Events by the real date** (Halloween, Christmas) change what a mod spawns and drops: the report says on which day it was tested.
- **A failure is not a verdict on the mod.** Find the cause in its code, say which of our mods would own the fix (`docs/systems/README.md`, section 1), and bring options (E-14).
- **What the four don't see:** recipes and the recipe viewer (our lock covers any mod's; one with crafting screens or viewer pages of its own is looked at with `tests\client\jei-stage-quiet.json`, its id in place of Alex's Mobs'), its own screens and books, how it feels.

## 2. Every boss and encounter
**Almost every boss is mandatory** (D-090): the progression needs something from it, and nobody is told to go. "Our pack is essentially a disguised boss hunt" (D-069). So the list has to be complete, and each one on it needs a job.

**Spot them all.** No single list has them:
- `bosses.md`, both tables. The first goes by the boss bar. The second has the strong creatures without one: the signs are *never* in the wild, a lot of experience (XP), a drop nothing else has.
- What isn't a creature: places with a fight in them, spawners that send waves, raids and invasions, events of the night, rituals and altars. Look at its structures, its summoning items (`progression-items.md`), its advancements, its book and its page.
- Several forms of one fight are one boss (Born in Chaos' Lord Pumpkinhead is three creatures).

**One row each, in the report:** its name; where or how it is met; how a player learns of it and finds it; how strong, against iron, diamond and netherite gear; what it drops and what that makes; **what the progression could need from it**; mandatory or not.
- **What the progression could need:** its drop in a recipe, the key or the eye it guards, its defeat opening a stage. Never an order, never a wall: the next thing simply can't be had without it (D-031). If nothing it gives is worth needing, say what we could make of its drop.
- **Not mandatory only for a reason, and he decides:** it comes only on a real date; it can't be found without luck and no finder of ours could help; it repeats another's fight; it's a secret meant to be stumbled on; it runs badly on a weak PC.
- **Count them.** Each mandatory boss asks for a place in the progression: part of what the mod costs.

## 3. What the game tells the player
"players should not have to rely on wikies and information outside the pack or in the internet. the pack should inform" (D-069). **Could someone play this mod without ever opening a browser?**
- **What it brings:** the report's line "Explains itself with" (guide books, things to read, advancements). A guide drawn by the mod's own code isn't in that line: look for its screens, its tooltips, its pages in the recipe viewer. How does the player get the book?
- **Read it as a player would,** then put it beside its wiki or its page: what does only the wiki know? For each boss above all: that it exists, where, how it is called, what its drop is for.
- **Too early:** does it name what isn't open yet (D-031)? Can its pages wait for a stage, or be edited?
- **Wrong once it's ours:** what it says of recipes, drops, places or rarity that we would change.
- **What is missing, and the cheapest way to fill it:** a change to its own book, a hint, an entry in a bestiary, a page of ours (`docs/roadmap.md`, prompt 10).

## 4. The other questions
A line or three each in the report, saying where the answer comes from: the map, its code, a test, players.

1. **Its pieces.** Which of its bosses, creatures, places, worlds and gear could open apart, and what has to stay together? A whole mod in one stage is the easiest to write, but the design doesn't follow mod lines (D-069).
2. **Its own order.** What needs what: a key, an altar, a boss's drop (`boss-loot.md`, its recipes and advancements). The owner keeps a mod's own progression where it makes sense.
3. **Its bosses as a whole** (each one: section 2). How many places in the progression do they ask for, does one lead to the next, and is it more of the same fight?
4. **Can each be found without luck?** The compasses, maps and `/locate` find the game's structures. Nothing finds a building placed as a feature, or a creature that just spawns. Does the mod bring a finder of its own, and how does that one search (part 4 of the code checklist)?
5. **Gone before its stage, all there after?** The land and items tests, and what they don't see.
6. **Does it show itself?** Locks or "you need X first" of its own, quests, warnings, announcements, a book given at joining: the player never sees a lock (D-031), and hints are ours to give (D-069). Which setting turns each off; where none does, a fix in `divine_patches`.
7. **Does it get harder by itself?** With distance from spawn, days played, the real date, how many or how strong the players are. The pack gets harder by stage only (D-039). Which setting turns it off.
8. **Which world?** Biomes are never behind a stage (D-035): there from the start, or in a copy or a dimension reached later. A dimension whose portal is made of vanilla things stays open from the start. Code that names the overworld may behave differently in a copy (the land test shows it). Which of the owner's themes would it suit (`docs/roadmap.md`, prompt 15)?
9. **How rare can we make it?** Its own settings first, then the design file's `spawns`, `structures` and `features`, by id. A generator of its own that none of them reaches needs a folder in our mods (D-050).
10. **What is too strong?** Gear, effects, mounts, tamed creatures, flight, healing: against vanilla's tiers (`gear.md`) and what other packs weaken or remove (step 4). An item's stats don't change with a stage (D-039): a strong one opens late, is weakened for good, or goes.
11. **What does it repeat, and what could it join?** A creature, a material or a job another mod already has (MP-20; case by case, D-075). Drops, recipes or keys that could lead into another mod, or from one into it ("Integration over addition").

## 5. Where it could go
Two or three places, a few lines each: which world and when (early, mid, late); what would open it and what it would open; which of its bosses the progression would need there; what we would have to do (a setting, a rate, a fix, something new); which principle it bends. Then the one you'd pick, and why. The previous board (`docs/progression/previous-board.md`) may have a place for it already: one option, not the plan (D-019).

## 6. After his yes
It enters `pack/` like any mod (`SKILL.md`), with the settings that questions 6, 7 and 9 asked for.

Putting it in the stages is a piece of work of its own, done together, and again whenever the design moves: `/brainstorm` for the options; the design file, `docs/progression/progression.yaml`, checked by `tools\progression.ps1`; `/test` for what it changed; `/playtest`. Its skill is written when the first real mod is placed.
