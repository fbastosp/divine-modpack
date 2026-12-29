# Worklog: a locked mod shows nothing in the advancements (step 8, 2026-12-29)

> **Archive, not current.** How it works today: `docs/systems/unlocks.md`, section 3.3; the test: `docs/guides/test-tools.md`, "Advancements". The owner's choice: D-103.

## What was asked
The owner, 2026-12-29: "a mod that is still locked shows nothing in the advancements. Today its tab can appear in the advancement screen and the chat announces its advancements. I saw "[Unearthed Journey!]" and "[Ice and Fire]" on 5 December." His four rules are in D-103. Options first, for what is earned while the mod is locked; the problem seen in the automated game, then the fix; tested on the small set and with the old modpack's mods.

## What the old modpack has (its 175 jars read, no game)
- 936 advancements with something to show, of 43 mods; 29 tabs; 157 of them hang in somebody else's tab, most in Minecraft's own.
- **21 of the 29 tabs are earned without meeting the mod:** 16 by being in the world, 1 by the mod's code at joining (Unearthed Journey), 4 with everyday things (any item picked up, entering the Nether). About ten other advancements that announce themselves need only vanilla things (smelting copper, entering the End, saddling a pig).
- 257 are given by the mod's own code, which says nothing of what they are about.
- **Caverns and Chasms hangs two of Minecraft's own** (`spyglass_at_parrot`, `lightning_rod_with_villager_no_fire`) under one of its own. Hiding everything below a locked one would have taken them along.
- Everything in Ice and Fire's tab hangs from its book.
- Mods made with MCreator ask for their advancement by name and use it without looking: gone from the game's list, Unearthed Journey would stop the game at joining (read in its code, not tried). Some mods use theirs as memory (Twilight Forest, Born in Chaos).

## What was considered
| Way | Why not, or why |
|---|---|
| Hooks where the game decides what a player is sent and where it writes the chat line (what the backlog had noted) | five hooks; and a hidden one still takes its place in the layout, so Minecraft's own tabs would show holes where locked ones hang |
| Take locked ones out of the game's list, as for recipes | the purest, but it stops the game with every MCreator mod, and loses what mods remember in them |
| **Leave them in the list with nothing to show and hanging from nothing,** set in the game's own objects (chosen) | no hook at all; the game's own code does the rest for any way of giving them; the tab is laid out without them |

Told to the player's game as at joining: that message shows no pop-up, which is what the owner picked ("already earned, silently").

## How each point of the checklist was met
1. Whose: `divine_unlocks` (what a player can look up), as planned since D-040.
2. From the owner's playtest of 2026-12-05; the one open choice went to him first.
3. Less than code: no setting of the game or datapack hides another mod's advancements by stage. Our own hidden stage advancements can't: they add, they don't take away.
4. Any mod: by what an advancement asks for and shows. What it doesn't reach is in the limits of section 3.3.
5. Early: read once when the rules or tags load; a stage opening compares names.
6. The player notices nothing; Minecraft's own are untouched, and go back to their place where a locked mod had moved them.
7. Cost: `docs/systems/unlocks.md`, section 8. A stage opening: about 5 ms on the server for 65 mods at once, against 3 ms for loot, trades and enchantments and 0.3 s for the longest frame of all together (JEI and the recipe book).
8. No other mod's code is reached into.
9. The test first: written from his four rules, seen failing on the build before.
10. Section 3.3, D-103, the guides, the backlog.
11. The review card: C-08 (forgotten when the server stops), C-17 and C-19 (nothing hooked), C-31 (a failure leaves the advancements as they would be without us, and says so), C-34, C-35 (the rules as pure logic with nine unit tests).

## Seen, before and after
| | The build before | With step 8 |
|---|---|---|
| Joining, three mods locked | tabs of Ice and Fire and Unearthed Journey (22 advancements), and in the chat "[Unearthed Journey!]" and "[Ice and Fire]" | an empty screen, an empty chat |
| A copper ingot picked up | "Coppin' Copper" popped up and written; two of Minecraft's own hang from it | nothing; the two hang where Minecraft has them |
| The hippogryph alone opened (a zombie killed) | the same 19 of Ice and Fire as before | its tab with "Buck Beak" alone, under the tab's first one, which shows the hippogryph's talon instead of a dragon's skull. "Monster Hunter", earned by the same kill, pops up as it should |
| The three mods opened (a skeleton) | nothing new | their tabs, what was earned ticked, no pop-up, no chat line; no dragon anywhere |
| Dragons opened with the screen open (a spider) | nothing new | they arrive, the screen stays on its tab |

The client script: 30 expectations wrong before, none after. The server test: every look wrong before while something was locked, none after.

**With the old modpack's mods,** 65 locked, 909 advancements earned at once on top of the 23 it had by itself: all as expected (`analysis/core/advancements-old-instance.md`). The first try of that run stopped at a question too long for the server (below), the second found four of Blue Skies' "missing": the mod keeps them under one with nothing to show, so they only ever pop up; the test's mistake.

**The reading check** found what nothing else had. For each thing the advancements' files name, a stage of its own; then what our mod says each one waits for, beside the files. 887 of 932 the same at the first try. Two were faults of ours:
- **A list that mixes the mod's things with vanilla's** ("plant any of these flowers on a muddy pig", Environmental) was taken as asking for the mod's own, so the advancement stood by itself, waited for nothing and would have shown while its mod was locked. The large run hadn't seen it: that design leaves Environmental open. A choice counts as the mod's now only when every option is. In the permanent test since.
- **A block without an item** (Prehistoric Fauna's portals, a plant's stem) wasn't read. A goal's block is read by its own name now.
- The others were right as they were: files another mod replaces (Ancient Aether, the Aether's), old-format files the game itself reads as "anything", things named in a picture's data that the comparison didn't look into.

After the two fixes: 893 of 932 the same, the other 39 looked at one by one and right, and with everything locked none is there (before, one was: Environmental's).

**The last round, on the build that went to the owner's game:** the server test and the client script on the small set; the client script on his own set (the pack's seven mods and the three that show the difference), where one expectation doesn't apply (it asks for Environmental, which isn't in it) and all others held; one advancement a datapack puts under Minecraft's own name, asking for a locked mod's item: away until the stage, there after; the intake's new step on Born in Chaos: 62 of 62. After that round only the wording of `/divine why` changed; that jar was booted once more, locked and opened.

## Met on the way
- The first search of what a goal asks for went twelve levels deep into anything. Read again before testing: a mod's own object could have led it into half the game. The game's own conditions don't count as levels now, everything else keeps the four the loot rules have.
- The server test cried wolf once: "Suit Up" is both Ice and Fire's and Minecraft's, and chat lines were told apart by their title. They are told apart by the title's own name in the game now.
- The server's remote console hangs up on a question longer than some 1,400 letters.
- The search is the one the loot and trade rules use, so they were compared before and after, in the same worlds: the same 845 of 845 loot entries, 28 of 388 trades and 982 of 2,159 recipes on the small set, and on the old modpack the very numbers of 2026-12-06 (9,296 of 9,296 loot entries, 32 loot modifiers, 22 tables, 188 of 755 trades, 9,055 of 11,475 recipes).

## Found, not done
In the backlog: mods that add goals to Minecraft's own advancements; the statistics screen naming locked mods' counters; a mod whose data goes by another name than its id.

## The owner's look (2026-12-29)
"just did the play test, everything went well". His game's log agrees: in the chat one line of Minecraft's own ("Monster Hunter") and nothing of a locked mod, and no error of ours. What it cost there: 2.1, 2.5 and 1.8 ms at his three stages (0.3 to 0.8 ms to put them in place, 1.5 to 1.7 ms to tell his game), 10 ms as the world loaded. His game was put back the same day.

He asked about five things in our closing message; four of them were right but said in our own words:
- **"is that extra time just time that was already at start up that was moved into the stages when unlocking or is our mod just that expesnive":** neither. The game tells a player the whole list when they join, and is asked to do it again when a stage opens, since the list has changed. The longer part, reading what each one asks for, is done as the world loads. The table he was given also said "5 ms for each player online": it is 2 ms once, and 3 ms for each player.
- **"i should be able to run it wym?"** (the whole old modpack in the game window): he can, and did: his game's logs have all of its mods in "Divine (Dev)" on 2026-12-05 and 06, once for 24 minutes. What can't always is our test: Claude Code stops what it started when the PC runs low on memory. It wasn't tried this time, because the same set had been stopped the day before with more memory free. The trial will start the game from his launcher (`docs/backlog.md`, "Trials").
- **What "titles aren't read" means.** An example was looked for: the texts of all 936 searched for the creatures' names. Twilight Forest's advancement for the Naga names the Lich's tower. 103 name a creature they don't ask for: in 60 it is one of their own mod, 15 of those given by the mod's code; in the other 43 it is nearly always an everyday word ("fish", "ghost") that another mod uses for a creature.
- **What was found and not done, and what the next step is about.** Told again with an example each, and what he has to do about it (nothing now). The `wrap` skill asks for that from now on.

## With all of it in the game window, and his second answers (2026-12-29)
"so run it?? dont stop a game from the memory getting low". Run the same evening: the old modpack's 172 mods with its own settings, and ours; 6 GB for the game, 9.1 GB free before it. **It passes, in 223 seconds,** with 3.5 GB of the PC's memory still free at the lowest. So what he had been told, that there was too little memory, was wrong. Claude Code stops a run only when memory is critically low and the conversation sits idle; this time the work went on beside it (`long-runs.md`, in the `test` skill).
- With the 909 of the mods and Minecraft's 110 earned at once while 65 mods were locked, nothing of the 37 that have advancements showed, popped up or was written. After the kill all of it was there, ticked, without a word.
- **The real cost, the most there can be:** 1.4 ms to put them in place, 2.0 ms to tell the player, 3.6 ms in the player's game for all 1,045: 7 ms, once, as 65 mods open at the same moment. 0.13 s as the world loads. The longest frame of that moment was 189 ms, nearly all of it the recipe lists (226 ms before step 8).
- 94 frames a second in the first 23 seconds and 109 in the ten around the kill: standing still, a small window, a view of 8 chunks. A first look, not a measurement.
- **Ultris' tab was there from the start, although that design locks Ultris:** the mod with two names, seen happening. The mod is `ultris_mr`, its things are `1_splatus`. All 172 mods were then searched for the same: only Towns and Towers does it too.

The other finds he settled: "forget the titles thing that is being too picky"; "the advancements you cant finish and statistics are ok and pose no threat, keep it as it is" (D-104). Of the small trials as the next step: "what? those are the next steps? that weird? arent those from other stages?? where are you reading that??". They were put there by Claude on 2026-12-29, out of his principle (D-100), and each already had its item in its own phase. He was asked whether to move them back.
