# A content mod: what its intake adds

For a mod that adds creatures, places, worlds, or more than a few items: `tools\intake.ps1` names it as such in its output. One that is only partly content (a backpack, a waystone) gets the questions that apply. Everything in `SKILL.md` comes first and still counts.

Written 2026-12-24 (D-088) and rehearsed once, on Born in Chaos. No content mod has gone through it for real yet: what the first ones show missing goes in here.

**It ends with facts and two or three places the mod could go, never with one placement.** The real progression isn't written yet (`docs/progression/README.md`), and it is the owner's.

## 1. Three tests, one command
`tools\content-tests.ps1 -Batch <batch>`, in the background, once the malware check has passed. One test server at a time: about 20 minutes for a mod the size of Born in Chaos (86 creatures, 352 items and blocks).

| Test | What it settles | Read |
|---|---|---|
| strength | how much its creatures and bosses take and deal, its gear against vanilla's, what each boss drops and what that makes (killed for real too, since a drop given in code is in no loot table: the Wither's star is one) | `analysis\balance\<mod>\`: `bosses.md`, `boss-loot.md`, `gear.md`, `progression-items.md` (eyes, keys, summons); every creature: `mobs.csv` |
| land | behind a stage, none of its blocks, creatures or places in new land, and all of it once the stage opens; the same land in an overworld copy that allows it; none of it in an overworld that leaves it out | its row and its note in `analysis\worldgen\compat-matrix.md` |
| items | behind a stage, none of its things in loot, drops, trades and enchanting, and all of them once it opens (bosses' drops are the strength test's: this one leaves bosses out) | `analysis\core\<mod>-intake.md` |

- **"Little of it generates at the places tested"** means the land test proved little: its places are rare. Then `tools\worldgen-test.ps1 -Instance .cache\eval\<batch>\instance -Lock <mod> -Structures <ids>`, which looks for them by name.
- **Events by the real date** (Halloween, Christmas) change what a mod spawns and drops: the report says on which day it was tested.
- **A failure is not a verdict on the mod.** Find the cause in its code, say which of our mods would own the fix (`docs/systems/README.md`, section 1), and bring options (E-14).
- **What the three don't see:** recipes and the recipe viewer (our lock covers any mod's; one with crafting screens or viewer pages of its own is looked at with `tests\client\jei-stage-quiet.json`, its id in place of Alex's Mobs'), advancement tabs (not hidden yet: step 8), its own screens and books, how it feels.

## 2. The questions
A line or three each in the report, saying where the answer comes from: the map, its code, a test, players.

1. **Its pieces.** Which of its bosses, creatures, places, worlds and gear could open apart, and what has to stay together? A whole mod in one stage is the easiest to write, but the design doesn't follow mod lines (D-069).
2. **Its own order.** What needs what: a key, an altar, a boss's drop (`boss-loot.md`, its recipes and advancements). The owner keeps a mod's own progression where it makes sense.
3. **Each boss,** and each creature that is one in all but name. Where or how it is met, how strong it is against iron, diamond and netherite gear, what it drops, what that makes. The pack is a boss hunt in disguise: every boss counts (`docs/roadmap.md`, prompt 8f).
4. **Can each be found without luck?** The compasses, maps and `/locate` find the game's structures. Nothing finds a building placed as a feature, or a creature that just spawns. Does the mod bring a finder of its own, and how does that one search (part 4 of the code checklist)?
5. **Gone before its stage, all there after?** The land and items tests, and what they don't see.
6. **Does it show itself?** Locks or "you need X first" of its own, quests, warnings, announcements, a book given at joining: the player never sees a lock (D-031), and hints are ours to give (D-069). Which setting turns each off; where none does, a fix in `divine_patches`.
7. **Does it get harder by itself?** With distance from spawn, days played, the real date, how many or how strong the players are. The pack gets harder by stage only (D-039). Which setting turns it off.
8. **Which world?** Biomes are never behind a stage (D-035): there from the start, or in a copy or a dimension reached later. A dimension whose portal is made of vanilla things stays open from the start. Code that names the overworld may behave differently in a copy (the land test shows it). Which of the owner's themes would it suit (`docs/roadmap.md`, prompt 15)?
9. **How rare can we make it?** Its own settings first, then the design file's `spawns`, `structures` and `features`, by id. A generator of its own that none of them reaches needs a folder in our mods (D-050).
10. **What is too strong?** Gear, effects, mounts, tamed creatures, flight, healing: against vanilla's tiers (`gear.md`) and what other packs weaken or remove (step 4). An item's stats don't change with a stage (D-039): a strong one opens late, is weakened for good, or goes.
11. **What does it repeat, and what could it join?** A creature, a material or a job another mod already has (MP-20; case by case, D-075). Drops, recipes or keys that could lead into another mod, or from one into it ("Integration over addition").

## 3. Where it could go
Two or three places, a few lines each: which world and when (early, mid, late); what would open it and what it would open; what we would have to do (a setting, a rate, a fix, something new); which principle it bends. Then the one you'd pick, and why. The previous board (`docs/progression/previous-board.md`) may have a place for it already: one option, not the plan (D-019).

## 4. After his yes
It enters `pack/` like any mod (`SKILL.md`), with the settings that questions 6, 7 and 9 asked for.

Putting it in the stages is a piece of work of its own, done together, and again whenever the design moves: `/brainstorm` for the options; the design file, `docs/progression/progression.yaml`, checked by `tools\progression.ps1`; `/test` for what it changed; `/playtest`. Its skill is written when the first real mod is placed.
