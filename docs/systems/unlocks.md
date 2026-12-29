# `divine_unlocks`: what a player can make, find, trade and look up

> **Status:** current, the one document for this system · **Updated:** 2026-12-29
> **Scope:** what `divine_unlocks` is, how it works as built, what is planned, what is measured, its limits, what is next.
> **Read when:** working on recipes, brewing, the recipe book, the recipe viewer (JEI), loot, loot by stage, trades, enchantments, the safety nets, advancements, what a datapack does by commands.
> **Code:** `mods-src/divine_unlocks` · **Decisions:** D-031, D-032, D-033, D-034, D-036, D-038, D-040, D-041, D-042, D-043, D-052, D-053, D-055, D-056, D-103, D-104, D-105 · **Principles:** `docs/vision.md` · **Our mods and who owns what:** `docs/systems/README.md`
> **Not here:** the stages and what belongs to them (`docs/systems/stage.md`), world generation (`docs/systems/worldgen.md`), open work (`docs/backlog.md`). Until 2026-12-06 this was part of `divine_core` (`docs/archive/2026-12-06-core.md`); superseded research is listed at the end.

## 1. What it is
The mod that makes a closed stage's content **not exist** wherever a player could make, find, trade or look it up: recipes, brewing, the recipe book, JEI, loot, trades, enchantments, advancements, and the safety nets behind them (D-040); and whose commands don't run until it exists (D-105). Which stage a thing belongs to, and which stages are open, it asks `divine_stage` (`Content`, `Stages`); it is told of every change in order (`docs/systems/stage.md`, section 6).

## 2. State
| Step | What | State |
|---|---|---|
| 3 | Recipes absent, with JEI and its add-ons, the recipe book and brewing following | done; verified by the client tests and by the owner in the large pack (2026-12-05) |
| 4 | Loot, trades and enchantments, by taking locked entries out of what the game picks from | built 2026-12-05 (D-036); every absence check passed on the large pack with 65 mods locked and with Quark alone, and both client tests in single player (section 3.1); passed again after the split (2026-12-06) |
| | Split from `divine_core` (D-040) | done 2026-12-06 |
| | Loot by stage: entries added, removed or made more or less likely, pools added, whole tables swapped, each from a stage on | built 2026-12-06 (D-043); every check passed with a test design, on vanilla and on the old instance (section 3.2); tried by the owner in the dev client the same day: working |
| 8 | Advancements: nothing of a locked mod shows, in a tab of its own or another's, as a pop-up or in the chat; what was earned meanwhile is there, silently, once its stage opens | built 2026-12-29 (D-103); every check passed on a small set in the game window and with the old instance's mods (section 3.3); tried by the owner in his game the same day: "everything went well" |

## 3. Absence, by kind of content
| Content | How it is absent while locked (the set it leaves) | When its stage opens | State |
|---|---|---|---|
| Recipes | the server's recipe list holds only recipes that exist, so tables, furnaces and machines can't make them | the list is rebuilt once | built |
| Brewing | vanilla's and Forge's potion recipe lists; a recipe written as a mod's code is tried once to learn what it takes and gives. The server thread rebuilds them; a player's game does the same for its own copy only on a server elsewhere, and in single player leaves them to the built-in server, whose lists they are (C-02; `/divine brewing` counts any other writer) | rebuilt | built |
| The recipe book | recipes of advancements a player already earned are given when they come to exist, and at login | | built |
| JEI and its add-ons | section 4 | | built |
| Loot | every entry of every loot table, those a locked mod's code added included: a marked entry isn't among what a roll picks from, so a chest holds as much, and the same things, as without the locked mods; their loot modifiers; a table a locked mod replaced rolls the version without it (section 3.1) | marks recomputed | built |
| Trades | each profession's and the wandering trader's possible trades, so a villager never picks a locked one. A villager whose trades a player has seen keeps them | possible again; villagers whose trades no player has seen pick again (D-038) | built |
| Enchantments | what the enchanting table, a loot roll or a librarian picks from | can be picked | built |
| Mob equipment, drops and offers added by a mod's code (also items its code puts into the world as a mob dies) | nothing to take them from: invisible nets remove them before anyone sees them, and record each catch (`/divine nets`). A player's own items are never touched | | built (nets) |
| Advancements | one that doesn't exist yet has nothing to show and hangs from nothing: no tab, no pop-up, no chat line, however its mod gives it (section 3.3). Minecraft's own are never touched | they are there, those already earned ticked, without a word (D-103) | built |
| Guide books and starting items given by mods | each mod's own config first; where it can't, `divine_patches` (the owner, 2026-12-06). Alex's Mobs and Unearthed Journey give theirs at joining | | open |
| Structures, ores, features, mobs | `divine_worldgen` (`docs/systems/worldgen.md`) | | built |
| Modded dimensions | open from the start when their portal is made of vanilla materials (the owner, 2026-12-02); otherwise the item that opens them is itself locked. The Nether is not gated (D-032) | | design rule |

**Safety nets.** Some mods place things from their own code, with no set to take from. There a refusal after the fact is the only tool (D-027, D-029). A net must be invisible and must not waste a vanilla choice.

If a locked item turns up anyway (a route we missed), nothing is done to the player; the leak is to be recorded for fixing (planned with the checker, step 7).

### 3.1 Loot, trades and enchantments (step 4, D-036)
Built 2026-12-05 from the approved plan (`docs/archive/core-step-4-plan.md`) with the owner's four answers. Absence only: loot that changes as the game advances is loot by stage (section 3.2). Everything is worked out when the world loads, when stages change and after a datapack reload; a roll, a trade or an enchanting pick reads what was worked out and costs nothing else.

**How a thing is judged** (`Holds`, no mod named): the object (a loot entry with its functions, a possible trade, a loot modifier) is searched for what it holds: items, stacks and the ids their data names, ingredients, potions, enchantments, effects, mobs, ids, and tags (a choice among their members). **Whose code it is counts too** (E-10): a trade, loot function or modifier whose class comes from a locked mod's jar doesn't exist yet, whatever it holds (a mod's map trade to its own structure holds nothing readable: its code picks the structure); nor does a loot entry a locked mod's code added to a table, whatever it gives (BetterEnd's code adds a pool with a ghast tear to the End city's treasure). The answer is what it waits for: stages that must all be open, and choices that need one open option (a tag; a list of enchantments to pick one from; the structures a map may point to; an item per villager type). Worked out once per thing until the rules or tags change; a stage opening only compares names.

**A recipe** is locked when its id, what its id is named after (`breeding/alexsmobs/anaconda`), what it makes, or an ingredient that can only be locked things belongs to a closed stage. What each recipe waits for is worked out once, when the rules or tags load; opening a stage only compares names.

**Loot** (`Loot`):
- Every entry of every loot table (9,930 tables in the old instance) is judged once, after every mod has finished changing the tables. Each entry carries a mark; the game asks each entry "can you run?" when a pool expands its candidates, and a marked entry answers no. So it isn't a candidate and its weight isn't counted: the roll picks among the rest, at any depth (inside alternatives, groups, a shulker box's contents). A pool rolls as often as before; a pool with nothing left gives nothing, as in a world without those mods.
- **Entries a mod's code added** (E-10): while the tables load (a world opening, `/reload`), every entry built in code rather than read from a data file records the mods' code on the way from it to the loader (Forge's and Fabric's loot events, a library's helpers). An entry built by a mod in a stage waits for that stage, whatever it gives, so a locked mod's pool of vanilla things is gone with it. Forge notes per thread when it is reading a table file, so telling a file's entry from a built one is a lookup; nothing is recorded during play.
- Tag entries ("any item of this tag"): the tag's locked items are left out when the roll expands it (remembered per tag until the stages change).
- Forge's loot modifiers: one of a locked mod, or one that adds something locked, is taken out of the list a roll runs.
- **A table a locked mod replaced** (answer 1): while the mod is locked, the version below it in the data stack (vanilla's own, or the next open mod's) rolls instead, loaded the way the game loads tables (Forge's load event fires, so other mods add their pools as usual). The installed table is left whole, so what other mods read of it (JER's loot pages) is the table as installed; those pages follow the recipe viewer's rules (section 4).
- A chest generated before a stage and opened after it gets the loot of the moment it is opened (answer 2: vanilla stores only the table's name).

**Trades** (`Trades`): Forge rebuilds the villagers' and the wandering trader's lists at every server start; at world load they are kept aside, and each list is replaced by the trades that exist (`VillagerTrades.TRADES`, whoever filled it: Forge's event, Zeta, Blue Skies directly). Each possible trade is judged by what it holds and, where it can be done safely, by asking it a few times for an offer with a stand-in villager (catches what its code makes besides what it holds). A trade whose code makes maps is never asked (making a map searches the world); it is judged by the structures it can point to, and vanilla's map trade also takes a compass. The librarian's book isn't judged: its pick is filtered where it is made. An emptied wandering-trader rare list holds one trade that gives nothing (vanilla picks one from it and can't pick from none). A villager whose trades a player has seen keeps them, traded with or not; new possible trades are picked up at its next level and by new villagers. **Villagers whose trades no player has seen pick again** (D-038, the owner's choice after his playtest; it replaces D-037; the owner may revisit it). A villager picks its trades within minutes of getting its job even if nobody looks at it (the game asks for them whenever it saves the villager, and when the villager restocks at its job block), so without this a villager that got its job before a stage would never offer what the stage opens. When a villager picks trades it remembers the stages open then; when a player opens its trading screen it remembers that its trades have been seen (for the job it has: a new job means new trades nobody has seen). When a player is about to open the screen of a villager whose trades no player has seen, picked while other stages were open, it drops them and the game picks again from the lists of now: the player sees only the new pick, so no player ever sees a villager's trades change. Decided at that moment, so villagers in unloaded chunks follow too, with no sweep of the world: a lookup per right-click on a villager. `/divine trades` counts the villagers that picked again. (The marks are saved on the villager as `divine_unlocks:trades_picked_under` and `divine_unlocks:trades_seen`; a villager of a world from before the split has neither and counts as never seen.)

**Enchantments** (`Enchants`): the enchanting table's choice (also enchanted loot and villagers' enchanted items), loot with one random enchantment (any, or from a table's list) and the librarian's book each pick from the enchantments that exist: the game is handed the open ones instead of every one installed. If a design ever locked every tradeable enchantment, the librarian's book trade gives nothing instead of failing.

**Nets** (`Nets`, invisible, each catch recorded, `/divine nets`): what a roll produced after every loot modifier ran (Forge's, and those Balm and Majrusz's library run at the end of a roll); a mob's drops just before they land; an item a mod's code puts straight into the world while a mob dies, outside its drops (Born in Chaos's Easter eggs from rabbits); what a mob wears and holds when it comes into the world (answer 3: it spawns without it); a merchant's offers as its trading screen opens (merchants of mods that keep their own lists: Goblin Traders, Ice and Fire's myrmex, Rediscovered's pigmen, Blue Skies' Gatekeeper; offers mods add in code, like Quark's pathfinder quill on every wandering trader). A player's own items are never touched: a player's death drops and items someone threw pass as they are.

**Verified** with the absence test (`tools\absence-test.ps1`, `docs/guides/test-tools.md`) on the old instance, 2026-12-05 (reports in `analysis/core/`):

| | 65 mods behind one zombie kill | Quark alone |
|---|---|---|
| Leaked before step 4 (`*-baseline.md`) | 4,506 items from 94 loot tables; 102 from 9 mobs' drops; 160 in 21 villager levels; 594 from wandering traders; 1,015 locked enchantments from the table | 1,387 items from 64 loot tables; 75 in librarians; Quark's quill on 400 of 400 wandering traders |
| With step 4, before the stage | **nothing locked** from loot (2,604 tables, 66,895 rolls), drops (87 mobs, 1,740 kills), villagers (70 profession levels) or enchanting (124 items, 17,360 picks); quills only before the trading screen, taken by the net | **nothing locked** from loot (7,843 tables, 217,034 rolls), drops (939 mobs, 18,280 kills), villagers (110 profession levels), goblin traders (800 met) or enchanting (1,798 items, 251,720 picks); quills taken by the net |
| As without the mods (`yardstick`): as much, and the same things item by item | **pass** on every loot table, mob, profession level, the wandering trader and every enchantable item (worst 3.3 standard errors) | **pass** (worst 3.1), Quark's 17 stand-in glass tables included |
| After the stage, as with no rules | **pass** (worst 3.6) | **pass** (worst 3.3) |
| Caught by the nets | Ice and Fire's witherbones on wither skeletons, Rediscovered's plate armour on skeletons, Quark's quill on wandering traders (in other runs also Critters and Companions' clam on drowned, Born in Chaos's Easter eggs from rabbits): all added in those mods' code | Quark's quills |

These are the final runs of step 4 (the evening of 2026-12-05), every world made the same way: the test player on its world's spawn itself (within 3 blocks across the worlds), villagers not raised to a level whose trades make maps (the cartographer from level 2, Blue Skies' stargazer from 3; `/divine trades` checks those lists, and a small set of the mods with map trades raised them through every level: section 9). After the split (D-040) the same runs were made again on the split mods: `docs/archive/2026-12-06-mod-split.md`.

### 3.2 Loot by stage (D-043)
Built 2026-12-06 as a tool, proved with a test design (the owner: "it's just a mechanism that should work and be tweakable"). What loot tables give changes as stages open, as the design file says under each stage (`loot:`; the format is in `docs/progression/README.md`). The generator writes it into this mod's settings, `divine_unlocks.json` (`loot_by_stage`, D-041). Any table can change (chests, mobs, fishing, archaeology, blocks), in five ways, each from a stage on:

| Change | Once its stage is open |
|---|---|
| `add` | entries (an item, its weight, a count or a range) join one of the table's pools, the first unless an entry names another (`pool: 2`), and are picked against that pool's own entries |
| `add_pool` | a pool of its own (`rolls`, `entries`), rolled beside the others: extra loot that takes nothing from the rest |
| `remove` | every entry of the table that gives these items (ids or `#tags`) is gone, those other stages add included |
| `weight` | every entry that gives these items is picked that many times as often as the pack has it (`2`: twice; `0.5`: half; `0`: never) |
| `replace` | the whole table rolls another one instead |

**Stages override each other** (D-044, the owner's rule): on each entry, the last word of the open stages wins, in the order they opened (a `remove`, a `weight`, or for an entry a stage adds, its `add`), so a later stage can bring back what an earlier one removed or set to 0, and a later factor replaces an earlier one (always against the pack's own weight). Of several open stages replacing a table, the one opened last wins. Within one stage, its `remove` beats its `weight`, and its `weight` reaches what it adds.

**How it works** (`LootByStage`): built on step 4. When the loot loads, the entries and pools the stages add are put into the tables once, and the entries the stages remove or reweight are found; an added entry is an ordinary entry of its pool, judged by step 4 like any other (an added item of a locked mod also waits for that mod) and kept out of rolls the same way, by a mark the roll reads. When the stages change, only those marks, the changed weights and the replacements are set again; a roll reads them and nothing else. A stage closing (`/divine stage lock`, for tests) puts the loaded tables back as they were; a datapack reload (new tables) and `/divine reload` (new settings) put the changes on again. Something a rule names but the game doesn't have (a table, a pool, an item no entry of the table gives) is written to the log and shown by `/divine loot`.

**Tested** with `tools\loot-test.ps1` (`docs/guides/test-tools.md`; design `docs/progression/test-design-loot.yaml`), 2026-12-07, with stages overriding each other (D-044), on vanilla with our mods only (`analysis/core/loot-test.md`). The test player rolls each table the design changes 500 times, and kills 30 of each mob whose drops it changes: with no rules, with the rules read but no stage open, after each of three stages opens, with every stage locked again, with all three opened again in the reverse order, and after a datapack reload. **All 107 checks passing.** What a stage adds comes out from that stage on and never before; what a stage removes never comes out while it has the last word (by id, the table's own or what an earlier stage added, and by `#tag`: every kind of rail); a factor of 0 never; a later stage's factor replaces an earlier one's (golden apples in 29% of mineshaft chests with no rules, 64% at the first stage's 4, then 16% and 9% at the second's 0.5); name tags, at 0 from the first stage, back at the third's 1 (22%); emeralds the first stage added and the second removed come back where the third adds them (7%); a replaced table gives only the replacement of the stage opened last; an added item that step 4 keeps out until a later stage waits for that stage (the heart of the sea, 25% from the third). Opened again in the reverse order, the first stage, now opened last, wins wherever they meet: the weaponsmith's chest rolls its end city treasure, emeralds come out again (17% of mineshaft chests, every zombie), golden apples at its 4 (45%), name tags at its 0, while the diamonds the second stage removed stay out (no later stage gives them back). A table no rule touches gives what it gives with no rules. The same rolls checked against a design claiming what multiplying, or a remove that holds whatever comes after, would give (`test-design-loot-wrong.yaml`) fail 29 of 61 checks, so the checks can fail. Cost when a stage opens: 1 ms or less; at `/divine reload` 15 ms; at a datapack reload 16 ms (on the old instance: 1 ms or less, 161 ms and 73 ms). **On the old instance's mods and settings**, the same day: **all 107 checks passing** (`loot-old-instance.md`; 89 on 2026-12-06 with the rule of that day): its mods' own entries left as they are, each stage overriding as on vanilla (golden apples in 24% of mineshaft chests with no rules, 53% at the first stage's 4, then 15% and 7% at the second's 0.5, 39% with the first opened last); the same rolls against the wrong claims fail 29 of 61. That an item a rule names still comes out is judged when the phase's rolls should give it 10 times or more; a rarer one is listed in the report as not judged (the test first asked for 10% of rolls, and so left out three checks there without a word: diamonds are in 9% of the old instance's mineshaft chests, its mods add entries). The design uses the mineshaft's chest, not the dungeon's: in the old instance a mod adds a treasure map to the dungeon's chest, and every map searches the world, one to two seconds a roll (the test now fails plainly on a table it could roll only a few times).

Limits:
- `remove` and `weight` find single item entries. An entry that gives a tag's items, rolls another table, or is of a kind a mod defines itself is left as it is (change the other table itself).
- Loot that a loot modifier (Forge's global loot modifiers) adds after the roll isn't in the table: `remove` and `weight` don't reach it; step 4 still takes out what is locked. A replaced table still gets the modifiers that go with the original's id.
- While a locked mod's version of a table is replaced by the version without it (answer 1, section 3.1), that stand-in rolls without the table's loot-by-stage changes; they apply once the mod's stage opens. The fix, if a design ever meets this: put the same changes on the stand-in.
- A table rolled instead gets what the game gives the original (a chest's place, a mob's killer): a mob's table in a chest's place can leave out what needs a killer. The generator warns when the kinds differ.
- Run on the old instance with the test design's vanilla tables; a real design's modded tables are still to try. With these patches in place, step 4's absence test there passed every check as before, at the same cost per roll (section 10).

### 3.3 Advancements (step 8, D-103)
Built 2026-12-29. What the owner asked, in his words: D-103.

**Which are there, and what each hangs from:**
1. **Minecraft's own are always there,** as the game has them: those its own data holds (one a mod adds under Minecraft's name is judged like any other).
2. **Another one is there once what it asks for and what its picture shows exist:** the creature to kill, the item to hold, the place to be in. Of several ways to meet a goal one is enough; every goal is needed. One that asks for nothing of its own mod (being in the world, a vanilla item, any of a list that has a vanilla thing in it, something the mod's code gives) goes with the one above it, and a tab's first one with its mod. A design can also name an advancement itself, by its id or a pattern.
3. **It hangs from the nearest one above it that is there.** Everything in Ice and Fire's tab hangs from its book: a creature opened before the book still shows. Caverns and Chasms hangs two of Minecraft's own under one of its own: while it is locked they are back where Minecraft has them. With nothing above it there, it isn't there either (what an add-on puts in a locked mod's tab).
4. **A tab's first one is there too while anything of its mod in the tab is:** the game draws the tab from it. If its own picture is of something that isn't there yet, it shows the picture of the first one that is.

**How it works** (`Advancements`; the rules alone, unit tested: `AdvancementTree`; what a goal asks for: `Holds.goal`, the search the loot rules use). No hook, and nothing checked during play. While its stage is closed, an advancement has nothing to show and hangs from nothing, set in the game's own object; the game itself then draws no tab for it, pops nothing up and writes nothing in the chat, whichever way a mod gives it. When the stages change:
- what is there is worked out again (what each one waits for was read once, when the rules or the tags loaded: only names are compared);
- the objects of the tabs that changed are set, and those tabs laid out anew, so that nothing leaves a gap;
- each player's game is told everything it shows from nothing, the way the game does when somebody joins. With that message no pop-up comes for what was earned before: that is what makes it silent. What was earned a moment ago goes out first, with its pop-up (the kill that opens a stage is often an advancement too), and whoever has the screen open stays on their tab.

**They can still be earned while locked,** and that is on purpose. Mods made with MCreator ask for their advancements by name and stop the game when one is missing (Unearthed Journey would at joining; read in its code), and some mods keep their own progress in them (Twilight Forest's locks). So nothing is taken out of the game's list: it only has nothing to show.

**Tested** (2026-12-29; `docs/guides/test-tools.md`, "Advancements"; the first two seen failing on the build before):
- **In the game window,** a small set (`tests/client/advancements.json`): joining, earning while locked, `/reload`, the hippogryph alone opened out of Ice and Fire, whole mods opened, dragons opened with the screen open, a stage locked again; also with the old instance's mods that touch that screen or the pop-ups (Better Advancements, Immersive UI, Bad Optimizations, Bookshelf), and with the pack's own seven mods.
- **On a server with the old instance's mods,** 65 of them locked (`analysis/core/advancements-old-instance.md`): with every advancement of every mod earned while they were locked, nothing of theirs showed, popped up or was written; Minecraft's 110 were all there, each where the game's own files have it. After the kill all of them were there, ticked, with nothing announced; the same after leaving and joining.
- **In the game window with the old instance's whole set** (`tests/client/big-advancements.json`: 172 mods with their own settings, 65 of them behind one kill, everything of every mod and of Minecraft's earned at once while they were locked): nothing of the 37 that have advancements showed, popped up or was written; after the kill all of it was there, ticked, with nothing announced.
- **What each one asks for, read right?** A made-up design with a stage of its own for each of the 1,955 things the 936 name, and what the mod says each waits for beside what the files say: 893 of the 932 loaded the same, the other 39 looked at one by one and right (files another mod replaces, one in an old format that the game itself reads as "anything", things named in a picture's data). With everything locked, none of the 932 is there. It found two faults that every other test had passed (the worklog, `docs/archive/2026-12-29-locked-advancements.md`).

Limits:
- **What a title or a description says isn't read:** an open advancement that names something locked shows the name (Twilight Forest's for killing the Naga names "the Lich's tower"). It takes a mod opened in parts; about 60 of the old instance's 936 could. Left so (D-104).
- **One given by a mod's own code says nothing of what it is about,** so it goes with the one above it (257 of the old instance's 936). Where that isn't right in a mod opened in parts, the design names it with a pattern (`born_in_chaos_v1:*pumpkinhead*` reaches the creature, its drops and its advancement).
- **A goal that can't be read to the end** (a mod's own object that fails when it is looked into) goes by what was found, and the log names it once per load. None of the old instance's 932 (2026-12-29).
- **A mod whose data goes by another name than its id** is reached by its id all the same (since D-105: `docs/systems/stage.md`, section 5). Until then Ultris' tab was there from the start in that window test, although the design locks it.
- **A file that a locked mod replaced stays that mod's version** (Ancient Aether replaces some of the Aether's; YUNG's mods two of Minecraft's, which look the same and are met the same way).
- **What an advancement gives comes when it is earned,** locked or not: a book given by one at joining would come out empty while its mod is locked, and never again. None in the old instance gives one that way.
- **Mods that add goals to Minecraft's own** (Quark and the mods built on Blueprint: more creatures in Monsters Hunted, more food in A Balanced Diet) add them while locked too: such an advancement can't be finished until that mod opens. Left so (D-104).
- **The Statistics screen** (Esc, Statistics) lists a locked mod's own counters, at zero ("Blue Skies Bosses Defeated"; five of the old instance's mods; read in their files, not seen in the game). Left so (D-104).

### 3.4 What a mod does by commands (D-105)
A datapack has no code: it acts through **functions**, lists of commands that the game runs when it loads, 20 times a second, or when an advancement is earned. With those alone Ultris makes its Giant of any zombie that a strength potion hits, and every five minutes gives each player's surroundings a small chance of one of its bosses. Taking its recipes, loot, dungeons and advancements away leaves all of that running. So (`Functions`), when the world loads and when a stage changes, in the game's own objects, with nothing asked while anybody plays:
1. **A function of something that doesn't exist yet has nothing in it.** Whoever runs it (the game's own lists, another function, a timer, an advancement, an operator) runs zero commands. It goes by the function's own name, as every rule does.
2. **An advancement that runs such a function asks for nothing,** so the game doesn't watch for it and nobody can earn it yet. Datapacks use hidden ones to notice what a player does, and their function takes the advancement back so that it can happen again: earned while the function does nothing, it would never work again for that player. (Every other advancement of a locked mod can be earned, section 3.3.)
3. **When its stage opens both are put back, and what it runs on loading is run once,** at the start of the next tick, before anything of it that runs on every tick: where the game itself does it at each start and `/reload`. At a start nobody is in the world yet, so what such functions write in the chat ("Successfully loaded Ultris: Boss Expansion") is never read. Here no system line reaches a player's chat in that one tick, so nothing tells what opened: neither the loading, nor the greeting many packs give a player they haven't met yet, by what they run on every tick or by an advancement.

**Tested** (`tools\datapack-mod-test.ps1`, 2026-12-29): with a tiny datapack in a mod file made for it, and with the real Ultris and Towns and Towers. On the build before, all the checks with the stage closed were wrong; now none, also after closing the stage and opening it again. Then with the old instance's whole set in the game window (`tests/client/big-advancements.json`, which asks for Ultris too since then).

Limits: a title or a sound that a datapack plays on loading would reach the players in the world as its stage opens (none of the old instance's three datapacks with such a function plays one). Any other system line of that twentieth of a second is lost too (a death message, somebody joining), only when the stage brings something that runs commands. What a datapack had already put into a world while its stage was open (a boss, a score) stays if an admin closes the stage again.

## 4. The recipe viewer: the "quiet viewer" (D-034)
The problem: JEI rebuilds itself whenever the recipe list changes, which froze the game for 4.2 s at every stage opening in a 175-mod pack.

How it works now (on by default; `"quiet_viewer": false` in `divine_unlocks.json` goes back to the usual way):
1. **The game's own recipe list on the player's computer holds only what exists**, as on the server, so no other mod's screen sees a locked recipe.
2. **JEI alone is shown everything, once.** The server sends the recipes that don't exist yet aside; while JEI builds itself they are put in place, then taken out again (`ViewerRecipes`, with a patch in JEI's start-up code, `compat/jei/mixin/JeiStarterMixin`). JEI hides the locked ones and reveals a stage's recipes when it opens, with no restart. How the viewer keeps up rides on `divine_stage`'s message to the player (`UnlocksNetwork`, a part of `StageNetwork`), so it follows the stages and rules in the same moment; the recipes that don't exist yet come right after it on this mod's own channel.
3. **JEI's lists** (items, fluids, effects, mods' own kinds): locked entries are hidden; also locked items JEI's list never had (kept out of creative tabs), so that a slot cycling through a tag doesn't show them.
4. **Information pages** (mob drops, anvil, fuel, breeding: pages that aren't recipes) are checked in the background a few ms per tick. If an inventory-like screen opens first, the rest is done at once before it shows, so nothing locked is ever seen. JEI's own page kinds are judged from what they say they hold; add-ons' pages by what their slots show and what the page is about (`compat/jei/JeiCompat`, `client/Subjects`).
5. **When a stage opens:** entries and pages come back with one refresh; that work is never hurried.

JEI is the pack's viewer (D-097); which version is chosen in P3, with its add-ons. Prices accepted by the owner: the patch and two places that reach into JEI's hidden record are tied to **JEI 15.20** and must be redone for another version; locked recipes' data is on the player's computer, never displayed. A `/reload` rebuilds JEI once, as any reload does.

**Potion recipes while JEI builds, in single player (D-055).** "Put in place" for potion recipes means the game's own two lists, and in single player those are also the built-in server's: for the seconds JEI builds (0.4 s with JEI alone, 3.9 s with the old instance's mods; at joining and after `/reload`) a brewing stand reads the locked recipes too. JEI doesn't read the lists in one place (Forge's list once, vanilla's through `PotionBrewing.isIngredient` and `mix`, asked for every item), so the viewer keeps this way of seeing them and **a net on the server stands at the end of every brew** (`Nets.brewing`, on Forge's event before the brew): a bottle that would come out as something that doesn't exist yet is left as it is, the stand's other bottles are brewed as the game would, and the catch is recorded (`/divine nets`). It also catches a brewing recipe a mod adds in code after the lists were judged. What it leaves: the client still rewrites those lists while the viewer builds (`/divine brewing` counts it; the one place where the two sides aren't kept apart), and, for those seconds, the stand itself is kept from starting (next paragraph). Test: `tests/client/sides.json`.

**A stand never starts on a potion that doesn't exist yet (D-056, the owner, 2026-12-11).** One hook on the stand's own tick (`BrewingStandBlockEntityMixin`; it adjusts the game's answer to "can I brew?", C-17) asks, for a stand that isn't brewing and that the game's lists would let start, whether one of its bottles would come out as something that exists (`Nets.startable`, the net's question asked before the start): if every bottle that would change would come out as something that doesn't exist yet, the arrow doesn't start and no fuel is used, as if those recipes weren't there. A stand already brewing costs one comparison a tick; the question itself is asked once a tick only for a stand that is ready and not brewing (one without fuel, or one being held back). `/divine brewing` counts the ticks in which a stand was held back. Measured on a real stand (the test kit's `brewstand`): before the hook, across `/reload` with JEI alone, the arrow ran for 20 ticks and one of the 20 fuel charges was used; with it, 0 ticks and no fuel, the stand held back in 19 ticks (JEI alone) and 76 (the old instance's mods), and once the stage opens a full brew (400 ticks) gives the potion; a stand left waiting with the bottle and ingredient starts by itself then (45 ticks running within 2 s, JEI alone; **not run with the old instance's mods**, whose Radium puts idle stands to sleep: `docs/backlog.md`). Cost, one run each: a ready stand without fuel ticks in about 2.4 to 2.6 µs with locks on against 0.8 to 0.9 µs with nothing locked. What is left, read in the code and not tested: for those seconds the ingredient slot would accept an item that is an ingredient only of recipes that don't exist yet (the lists are the client's doing, D-055); it would sit there and nothing would start.

Rejected, with measurements (`docs/archive/core-recipe-viewer-options.md`): restarting JEI at once or at a calm moment, sending everything and hiding in JEI, telling JEI only about new recipes, EMI.

## 5. Settings
`config/divine_unlocks.json`, written by the generator from the design file (D-041; `tools\progression.ps1`), or with this mod's defaults when missing; read when the server starts and by `/divine reload`. A key the file doesn't have keeps its default. What belongs to each stage is not set here: it is `divine_stage`'s.

| Key | Default | Does |
|---|---|---|
| `loot_by_stage` | none | stage, then loot table, then its changes (section 3.2), written from the design file's `loot:` sections |
| `quiet_viewer` | `true` | the quiet viewer (section 4); `false`: the game sends the new recipe list and JEI restarts when a stage opens. Not in the design file yet: a technical switch keeps its default |

## 6. Commands (admins only, under `/divine`)
| Command | Does |
|---|---|
| `/divine why <id>` | which stage a thing belongs to, by which rule, whether it exists now: as an item, as a recipe, and as an advancement (what it waits for, what it hangs from) |
| `/divine recipes` | how many recipes exist now and how many don't yet |
| `/divine loot` | loot entries left out now, loot modifiers left out, tables rolling the version without a locked mod, enchantments that don't exist yet, the last timing; loot by stage: entries and pools added, entries out now, reweighted, tables rolling another, and what a rule names that the game doesn't have |
| `/divine trades [PROFESSION LEVEL]` | possible trades left out now, by profession; how they were judged; villagers that picked again (D-038). With a profession and level: each possible trade, what it waits for, in or out |
| `/divine brewing` | the potion recipes in the game's lists now, how many of them are of things that don't exist yet, and how many times the lists were rewritten from outside the server thread while this game's own server ran (single player, C-02; a test expects none: `docs/guides/test-tools.md`); and in how many ticks a brewing stand was kept from starting on something that doesn't exist yet (D-056) |
| `/divine advancements` | how many of mods' advancements are there now, tabs there for a part of their mod, and what the last change took |
| `/divine functions` | how many functions have nothing in them now, how many advancements that run one ask for nothing, and what the last change took |
| `/divine nets`, `/divine nets reset` | what the safety nets caught (where, what, how often) |
| planned: `/divine leaks`, `/divine cost` | with the checker |

## 7. Where the code is
Its hooks on Minecraft and Forge (`mixin/`) must apply, or the game doesn't start (D-053): a mod added later that takes one of those spots for itself stops the boot test instead of letting a locked thing through. None owns the call it hooks: each adjusts what the game's own call gave or wraps it (`@ModifyExpressionValue`, `@WrapOperation`; MixinExtras, bundled in the jar, D-052), so another mod hooking the same spot applies on top. The hook into JEI is optional and proved in the client tests. Unit tests (`src/test/java`, run by every build): `LootByStageTest`, reading `loot_by_stage` and which stage has the last word; `AdvancementTreeTest`, which advancements are there and what they hang from, on trees like those of real mods. Version 1.2.0 since 2026-12-29 (advancements); it needs `divine_stage` 1.1.0.

| File (`mods-src/divine_unlocks/src/main/java/divine/unlocks/`) | What |
|---|---|
| `DivineUnlocks` | set-up, events, commands, the order things happen in when the stages change |
| `UnlocksConfig` | `divine_unlocks.json` |
| `Recipes`, `Brewing` | the server's recipe and potion lists; whether a recipe exists |
| `UnlocksNetwork` | this mod's part of `divine_stage`'s message to each player, and the recipes that don't exist yet |
| `ClientHooks`, `client/ViewerRecipes` | the quiet viewer (the viewer's start and stop, called from its folder's hook) |
| `client/Subjects` | what a viewer's page is about when that isn't in a slot (a mob, a profession), found by looking; the viewer's own classes are named to it by its folder |
| `compat/jei/` | everything for JEI (D-050): `JeiCompat` (its plugin: JEI's lists and pages; names JEI's classes to `Subjects`), `mixin/JeiStarterMixin` (the one hook into JEI's inner code, its start and stop, with its own mixin settings in `resources/divine/unlocks/compat/jei/mixins.json`; each part logs the first time it applies: `divine_unlocks: hook jei|start applies`) |
| `Holds` | what a loot entry, a possible trade or a loot modifier holds, or an advancement's goal asks for, and the stages it waits for |
| `Loot`, mixins `LootPoolSingletonContainerMixin`, `LootPoolEntryContainerMixin`, `TagEntryMixin`, `LootTableMixin`, `LootPoolMixin`, `CompositeEntryBaseMixin`, `ForgeHooksMixin`, `LootModifierManagerMixin` | loot entries' marks, whose code built an entry, tag entries, loot modifiers, the version without a locked mod (answer 1) |
| `LootByStage`, mixin `LootItemAccessor` (and the loot mixins above: an entry's second mark and its weight, a pool's entries, a table's pools and its replacement) | loot by stage (section 3.2) |
| `Trades` | the villagers' and the wandering trader's possible trades |
| `Villagers`, mixins `VillagerMixin`, `AbstractVillagerMixin` | villagers whose trades no player has seen pick again after a stage opens (D-038) |
| `Enchants`, mixins `EnchantmentHelperMixin`, `EnchantRandomlyFunctionMixin`, `EnchantBookForEmeraldsMixin` | the three enchantment picks |
| `Advancements`, `AdvancementTree`, mixins `AdvancementAccessor`, `PlayerAdvancementsAccessor` | step 8: advancements that don't exist yet have nothing to show; the two mixins only open fields of the game's, they hook nothing |
| `Functions`, mixins `CommandFunctionAccessor`, `AdvancementRewardsAccessor`, `AdvancementAccessor`, `PlayerAdvancementsAccessor`, and one hook, `ServerPlayerMixin`'s second (the silence of rule 3) | what a mod does by commands (section 3.4) |
| `Nets`, mixins `ServerPlayerMixin`, `BrewingStandBlockEntityMixin` | the safety nets: after a roll, drops, equipment, a merchant's offers, the end of a brew (D-055); and a brewing stand kept from starting on what doesn't exist yet (D-056) |

Dev-only companion: `mods-src/divine_tools` (the test kit: the test player and the client driver; `docs/guides/test-tools.md`).

## 8. Measured (the old instance, about 175 mods; 65 of them behind one zombie kill; the owner's PC, 2026-12-05)
**After the code audit (2026-12-11; hooks that chain, D-052):** the absence test with the same 65 mods passes as before (`analysis/core/all65-audit.md`), a loot roll costs 6.06 µs with the 65 mods locked, 9.75 µs with everything open and 4.99 µs without the mods installed (6.03, 10.53 and 5.37 on 2026-12-06), and the longest frame when the 65-mod stage opens is 226 ms in `big-all.json` (299 ms then). The numbers below are those of 2026-12-05.

| Moment | Longest frame |
|---|---:|
| The kill that opens the stage | about 0.3 s (0.06 s when the stage brings one mod) |
| Inventory opened one second after the kill | 0.2 s |
| Stage opens while the inventory is open | 0.19 s |
| Inventory opened right after a `/reload` | 0.11 s |
| Inventory opened right after joining | about 0.65 s, once (0.41 s without our mods) |
| Before the quiet viewer, one mod behind the kill | 4.2 s |

| Work | Cost |
|---|---:|
| The server's recipe step at a stage opening (12,345 recipes) | 0.02 s |
| The player's recipe step | 0.10 s |
| The whole look at 23,000 information pages, in the background | 0.4 to 0.6 s of work |
| Working out what every recipe waits for, once at world load | 0.2 to 0.5 s |

Step 4 on the server (the same instance and design: 9,952 loot tables, 23,020 entries judged, 75 of them added by a locked mod's code, 755 possible trades, 83 enchantments; the final build, a 5 GB server):

| Moment | Step 4's cost | Limit set before building |
|---|---:|---:|
| A stage opening | 3 ms with 65 mods at once (loot 2 ms); 1 ms with Quark alone | 100 ms |
| A `/reload` | 260 ms (65 mods), 233 ms (Quark: loot 224, trades 7) | 1 s |
| World load | 669 to 701 ms (65 mods; three boots), 642 ms (Quark): loot about 250 (recording whose code built the entries mods' code added: 4 ms of work while the tables load), trades about 400 (most of it the first asking of every trade: classes loading) | 1 s |
| A loot roll | over vanilla's 71 chest-like tables, the median of 200 timed rounds: **9.1 us with Quark locked, 10.7 without Quark installed, 10.5 with no rules**. With 65 mods locked 5.2 us (73 tables: Born in Chaos keeps 7 chest tables under Minecraft's name, empty while it is locked), 8.8 without the mods installed (66 tables). Repeated in a small set (the four mods whose trades make maps; three fresh boots of each world, the bench once Java has warmed up): **4.55 us with the rules, 4.57 with no rules, 4.36 without the mods installed**, boots of the same world ±5%. The first rolls after a start are slower everywhere (7 to 9 us) and a little more with the rules (8.5 against 6.9 to 7.3: more code to warm up) | no measurable change once warm |
| The player's computer | nothing: all of step 4 runs on the server (in single player, the built-in server) | nothing |

Tests (`tests/client/`): `jei-stage-quiet.json`, `jei-reload-quiet.json` (small set); `big-all.json` (inventory closed), `big-all-open.json` (opened a second after the kill), `big-all-held.json` (joining, reload, stage opening with the inventory open), `big-join-baseline.json` (without our mods). What was tried on the way and dropped: `docs/archive/2026-12-05-big-stages.md`.

Step 8 (advancements), the old instance with 65 mods locked and every advancement earned, the most there can be (2026-12-29, a 5 GB server; the small set in brackets):

| Moment | Cost |
|---|---:|
| World load, `/reload` | 75 to 90 ms to read and judge mods' 932 advancements, once (10 ms), and 4 ms to put it in place; 132 ms in the game window, which loads everything else at the same time |
| A stage opening | 5 ms on the server: 2 ms for 32 tabs changed and laid out anew, 3 ms to tell one player everything (2.5 ms); each other player online adds their own 3 ms (by how it works; measured with one). In the game window with the whole set 3.4 ms: 1.4 and 2.0 |
| The player's game | 3.6 ms to take in all 1,045 at once (a message of 435 KB), in the real window with the whole set; 0.4 ms for 81 (36 KB). The longest frame as those 65 mods open: 189 ms, nearly all of it the recipe lists (226 ms before step 8) |
| The owner's own game, the same day (the pack's seven mods and three content mods, 55 advancements; from its log) | 1.8 to 2.5 ms at each of his three stages; 10 ms as the world loaded |
| During play | nothing: no hook, nothing asked |
| A datapack's functions (section 3.4) | 13 ms as the world loads and 3.8 ms as a stage opens (3,283 functions, 959 of them locked, the old instance in the game window); nothing during play |

## 9. What it touches in vanilla (D-032)
| Hook | Effect on vanilla content |
|---|---|
| the server's recipe list | none: vanilla recipes are never locked by default |
| potion recipe lists | none by default |
| the recipe book | players get recipes of advancements they already earned when those recipes come to exist |
| JEI | hides what doesn't exist yet |
| loot entries, loot modifiers, villagers' and the wandering trader's possible trades, the three enchantment picks | none by default: only what the design names is left out. If the design locks a vanilla item, chests, drops and trades that gave it stop giving it until its stage, and the rest of each pool takes its share |
| a vanilla loot table that a locked mod replaced | rolls vanilla's own version while that mod is locked (answer 1) |
| loot tables, by stage (section 3.2) | none by default: only what the design's `loot:` sections say, from their stage on |
| villagers whose trades no player has seen | after a stage opens, they pick their trades again just before a player first opens their trading screen (D-038); no player ever sees a villager's trades change. Villagers whose trades a player has seen are untouched. Only in a world with stages |
| advancements | none: Minecraft's own are never judged, and one that a locked mod hung elsewhere is back in its place. In its tabs a locked mod's aren't there, and leave no gap |
| functions (section 3.4) | none: Minecraft has none of its own, and a world's own datapacks run as always unless the design names them |
| the nets (after a roll, drops, items put into the world as a mob dies, mob equipment, a merchant's offers, the end of a brew) | none by default: they only remove what doesn't exist yet, and never a player's own items. The net at the brewing stand leaves a bottle as it is when it would come out as something that doesn't exist yet; a potion that exists brews as in vanilla. A brewing stand doesn't start (no arrow, no fuel used) while every bottle in it that would change would come out as something that doesn't exist yet (D-056); any other stand ticks as in vanilla |

## 10. Limits, and what is next
Known limits:
- Alex's Mobs and Unearthed Journey give their guide books to new players before their stage; starting items are switched off in each mod's own config, or by `divine_patches` where a config can't (the owner, 2026-12-06).
- Single player is what is tested; a dedicated server with several players is not.
- Text a page writes among things that exist (one locked enchantment named in a list) isn't caught.
- A modded machine that keeps its own copy of the recipe list may not notice a stage change until a reload (assumed, unverified).

**Step 4, tested** (reports `analysis/core/all65-step4.md`, `quark-step4.md`; again after the split, 2026-12-06, every check passing: `all65-split.md`, `quark-split.md`, `maps-split.md`, and the large client test; `docs/archive/2026-12-06-mod-split.md`; and with loot by stage's patches, the same day: `quark-lootstage.md`, every check passing, one roll 10.6 µs with the rules against 10.2 and 10.8 µs without; `docs/archive/2026-12-06-loot-by-stage.md`): both designs, every check, on the large pack (section 3.1); the roll cost against the worlds without the rules; the cartographer's lists with 65 mods locked (`/divine trades`: Blue Skies', Illager Invasion's and Prehistoric Fauna's map trades out, vanilla's in); the net for items put into the world as a mob dies, directly (500 rabbits with Born in Chaos locked: 9 Easter eggs stopped, none out; with no rules, 8 came out); in single player, the small recipe-viewer test and the large one (`big-all.json`, 65 mods behind one kill), both passing.

Villagers whose trades no player has seen picking again (D-038): tested on the large pack with 65 mods locked. 325 villagers of 13 professions, 65 of each kind: unseen (no player looked before the stage), looked at for the first time before the stage, looked at, traded once, apprentices. With no stage change none picked again, also after a restart (villagers loaded from disk); after the zombie kill all 65 unseen ones did, and none of the 260 others, including those looked at but never traded with; a second look changed nothing. The new offers can hold what the stage opened. The absence test checks this in every rules world (section 5 of its report; shown to fail when a seen villager picks again).

Villagers raised through the levels whose trades make maps: tested in a small set of the four mods that have such trades (Quark, Blue Skies, Illager Invasion, Prehistoric Fauna; `analysis/core/maps-step4.md`), where the map search takes a moment. 20 villagers of every profession through all 5 levels, every check passes: with the mods locked the cartographer offers vanilla's trades only, the same as without the mods (at level 5 only the globe banner pattern; with Quark open, its pathfinder quills).

**Step 4, not yet tested:**
- In the large pack, a villager raised to a level whose trades make maps (the cartographer from level 2, Blue Skies' stargazer from 3): a map search took over 15 minutes there in 2026-12-05's runs (searches no longer stop the game since D-080 to D-083: `docs/systems/patches.md`; not run again here). The small set above covers the pick; the large pack's lists are checked with `/divine trades`.
- A dedicated server with several players. The owner's own playtest of the trades was dropped (2026-12-29, D-096): he meets villagers in the pack itself.

Step 4's limits (loot, trades, enchantments):
- **Merchants that keep their own trade lists** (Goblin Traders, Ice and Fire's myrmex, Rediscovered's pigmen, Blue Skies' Gatekeeper) aren't reached before the pick: the net at the trading screen removes a locked offer, so such a merchant can show one offer fewer than it would without the locked mod. In the old instance their lists hold only their own and vanilla items. Reaching their lists would need one hook aimed at each mod (an exception to E-05): **accepted as it is, the net stays** (D-042).
- **The version standing in for a table a locked mod replaced** (answer 1) is loaded with Forge's load event, so mods that add pools there add them as usual; changes other mods make outside that event (KubeJS editing table files, PuzzlesLib's and Blueprint's own loot changes) aren't on it. Also: a locked mod's built-in data packs (inside its jar, registered separately) aren't recognised as that mod's. **Accepted as it is** (D-042).
- **A trade is judged by whose code it is, what it holds and what it gives when asked**; a trade whose code makes maps can't be asked. Left uncovered: an open mod's map trade that points to a locked mod's structure chosen in its code (it would be a wasted pick: the structure doesn't generate yet), and a locked mod's trade built from vanilla's own kinds of trade with vanilla items (the record of whose code built a thing, which loot entries now use, could tell it apart; not built for trades: no mod in the old instance does it, and vanilla builds its own trade lists in code too, which would need care).
- **A loot entry built in code is credited to every mod in a stage whose code is on the way from it to the loader.** A library building entries for a locked mod is right that way (the entry waits for that mod); a locked mod's code handing out an open mod's additions would hold them back too (none seen). Functions or conditions a locked mod's code adds to an open entry aren't recorded (none seen).
- **The net for items put into the world in code covers a mob's death** (between the first and last handler of its death event); a mod putting a locked item into the world at another moment isn't caught (none seen).
- A sequence entry (`sequence` in a loot table, rare) treats a locked child as failed, so the sequence stops there; without the mod the sequence would go on to the next child.
- A loot entry of a kind a mod defines itself (not a single item, tag, table or group entry) isn't judged; the net after the roll stays.
- The nets record catches but don't tell the player anything (by design); the record is lost when the server stops.
- What other mods read of loot tables (JER's pages in JEI) is the table as installed, also for a table that rolls another version while a mod is locked: such a page shows the installed (locked mod's) version and is hidden while it shows locked things.

**Next:** nothing planned in this mod until a real design meets one of the limits above, or a hint, a guide book or a changed recipe needs something of it (the trials, `docs/backlog.md`).

## 11. Superseded material (in `docs/archive/`, not current)
| File | What it was |
|---|---|
| `2026-12-06-core.md` | the document of `divine_core` (stages and what exists yet in one mod) just before the split |
| `core-design-2026-12-02.md` | the design as approved, with the dated notes of steps 1 to 3 as they were built |
| `core-recipe-viewer-options.md` | options A to F for the recipe viewer, with measurements; D was chosen |
| `core-step-4-plan.md` | the plan for step 4 as the owner approved it (D-036), with his four answers |
| `2026-12-05-core-step-4.md` | worklog of step 4: what the merchant mods and the game's code said, the tests, what leaked before, what was tried and measured |
| `2026-12-05-big-stages.md` | worklog of the stage-opening performance round |
| `2026-12-06-mod-split.md` | worklog of the split (D-040) |
