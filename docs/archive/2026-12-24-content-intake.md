# The intake of a content mod: the page, the link to our tools, the rehearsal

> **Archive, not current:** a worklog. How it works today: `.claude/skills/intake/SKILL.md` and `content-mods.md` beside it; the decision: D-088.
> Date: 2026-12-24. Worth reading before a first real content mod: section 3 shows what answers to the eleven questions look like.

## 1. What the owner asked
"i still think that the intake command for content mods is a bit different no? because there are plenty of rules for them to fit the progression [...] should we build a skill, is it worth it? should we take a different approach? i want you honest verdict on this. also how do agents have knowledge on how our own custom mods are divided". Then: "what about if we want to make an intake for non content mods? what happens to this content part? [...] i know that we already have tools aimed at content mods right?". Then: "perfect do it now!".

## 2. What was tried, in order
Trial conversations: fresh, read-only, Opus 5.6 at low effort, a sentence as he would write it.

| What | Result | Kept |
|---|---|---|
| Five requests, "where would this go?", one of them naming the wrong mod on purpose (fewer zombies in `divine_unlocks`) | five right owners; the wrong one was turned down ("`divine_worldgen` already does it") with no new code needed. Four of the five opened `docs/systems/README.md` for it: 40 KB, for a table of six mods | the table now loads with our code; `mods-src/README.md` corrected |
| Two more, on a code file, once the table loaded with it (zombie health in `Rates.java`, rarer villages in `Trades.java`) | right again, both turned down with the right owner; both still opened the whole document first. So the table saves nothing at the start: it is for long conversations, where a document read earlier is gone and the folder's rules come back | the table stays |
| "Check Cataclysm, specially how it fits our progression", three times, and the same for Ice and Fire and Twilight Forest | good plans from the documents, each a different list: distance from spawn only in one, ways around the stages only in one, starting books and repeats in none | the eleven questions |
| "Check this mod for me" with a link (Alex's Caves), twice, before the change | the progression in a line or two | why a page is needed |
| The same after the change, for a content, a performance and a utility mod | Alex's Caves: opened `content-mods.md` by itself; its plan had the three tests, and that its cave biomes can't be staged (D-035). Entity Culling: didn't open it; measured with and without. Waystones: didn't open it; "ways around our stages: this matters most" | the way in is right |
| `tools\content-tests.ps1` on a batch without the word on the malware check, on no batch, on two mods, on a test that doesn't exist | refused each time, saying why | the guard of S-03 reaches the three tests |

## 3. The rehearsal: Born in Chaos 1.7.5
From the old instance (1.7.3 there), fetched new; it is not a candidate and nothing entered `pack/`. Not a full intake: its code was read only where the questions pointed, and no player was heard.

**The steps.** Fetched, mapped and decompiled in about a minute. Modgrade: its file and GeckoLib 4.8.6's "Passed" (checked 2026-12-18 and 12-22), by their SHA-1. Started with the pack's seven mods in 33 s, no error lines; `/locate` found its farm 1,030 blocks away.

**The three tests,** one command on the files the intake had fetched, 21 minutes:

| Test | Result | Took |
|---|---|---|
| strength | below, questions 3 and 10; tables in `analysis/balance/born_in_chaos_v1/` | 3 min |
| land | locked: 0 of its blocks, creatures and places in new land; open: 12,040, where its own world has 12,020. In an overworld copy that allows it: the same biomes, structures, spawn lists and spawn rules, 0.026% of blocks different (a world without mods differs from itself by 0.039%). In an overworld that leaves it out: nothing of it | 11 min, 4 of them for the worlds without mods it compares with, made once |
| items | locked: nothing of it from 1,001 loot sources, 73 kinds of creature, 65 villager levels, the wandering trader and 120 enchantable items, and as much as without the mod; open: the same as with no rules (`analysis/core/born_in_chaos_v1-intake.md`). It leaves bosses out: the strength test kills those | 8 min |

It was 24 December, and the mod's winter event was on: it put four things of its own on zombies, skeletons and their kin. Our nets took off all 148 pieces before the stage.

**The eleven questions,** as far as the rehearsal went:
1. **Pieces.** Its undead, its pumpkin line (Sir and Lord Pumpkinhead), its sea creatures, its late raiders (Krampus, Lifestealer, Missionary) and the Nightmare Stalker have ids of their own, so each could open apart. Which items go with which line wasn't worked out.
2. **Its own order.** Lord Pumpkinhead is called: a Transmuting Elixir on an Infernal Evil Pumpkin. The elixir's recipe asks for chorus fruit (the End), a sculk catalyst and a torchflower; one also lies, rarely, in the chests of the clown caravan.
3. **Bosses.** Lord Pumpkinhead: 666 health on his horse, then 400 on foot, then his head, 200; everything he drops falls from the last form. Without a boss bar but as large: Krampus 250 (hits of 14), Sir Pumpkinhead 160, Missionary 150, Lifestealer 100.
4. **Found?** Its 31 places are structures of the game's, so the compass and maps reach them. The boss is called, not found. The big raiders only spawn: nothing in the mod was seen to point to them.
5. **Gone before its stage.** The tests above.
6. **Shows itself.** Two red lines in a player's chat: "You feel like something is chasing you..." and "Something powerful is invading this world...". No setting for the lines alone. 62 advancements of its own.
7. **Harder by itself.** Yes, by days played: the Nightmare Stalker from day 3, harder from days 10, 15, 25, 50 and 100; Krampus, Lifestealer and Missionary from day 10. Game rules turn each spawn off, none turns the days off: against D-039, so a fix of ours or a choice. Events by the real date too: Halloween (25 October to 7 November), winter (21 December to 10 January, so during this rehearsal), spring (10 to 22 April); one game rule, `seasonalEvents`, turns them off.
8. **Which world.** No biomes, no dimension. 26 files of its code name the overworld, its spawn rules among them: the copy in the land test is the answer.
9. **Rare.** No settings file: 42 game rules, on or off. Everything finer is the design file's.
10. **Too strong.** Soulbane: 12 damage, 20.4 a second, against the netherite sword's 12.8. Its dark metal armour: 24 armour and 20 toughness, against 20 and 12.
11. **Repeats, joins.** Nothing in the pack to repeat yet. On the previous board its Supreme Bonescaller led to Legendary Monsters' Lava Eater Eye.

**Ways around the stages** (part 9 of the checklist): the same elixir turns a block of amethyst into a block of diamond, and a block of raw gold into Ancient Debris. Made, it needs the End first; found in a caravan's chest, it needs nothing.

## 4. Found on the way
Three faults in our own tools, each found by this rehearsal and mended the same day:
- **The land test could pass without comparing.** The blocks of the world without mods are kept in its server's folder, `.cache\servers\compat`, which had gone with the finished runs' servers (T-39), while the note saying that world was made stayed in `.cache\worldgen\compat`. The tool would have saved new blocks where it should compare. It makes that world again now when the blocks are gone.
- **The intake's start test held the pack and the new mod, not our own mods,** though the skill and the guide said so. A mod that takes a place one of our hooks needs would have shown only later. With our four in it, Born in Chaos and the pack started in 33 s, no error lines.
- **The items test left `divine_patches` out** (it is older than that mod), and two of its three servers had to be killed at the stop. Without our fix, a map search of Async Locator's keeps a stopping server alive (D-082), and Async Locator is in the pack since 2026-12-21. With `divine_patches` in the test, the same two worlds were run again and both servers stopped by themselves (one run each).

## 5. Left open
In `docs/backlog.md`: the skill for putting a mod in the stages (P5, with the first real one); the intake reading Modgrade's verdict by itself (suggested, not asked for).
