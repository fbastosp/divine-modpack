# `divine_core`: the stage core

> **Status:** current, the one document for this system · **Updated:** 2026-12-05
> **Scope:** what `divine_core` is, how it works as built, what is planned, what is measured, its limits, what is next.
> **Read when:** working on stages, triggers, recipes, the recipe viewer (JEI), loot, trades, enchantments, attributes.
> **Code:** `mods-src/divine_core` · **Decisions:** D-015, D-031, D-032, D-033, D-034, D-036 · **Principles:** `docs/vision.md`
> **Not here:** superseded research and option comparisons (`docs/archive/`, listed at the end), open work (`docs/backlog.md`).

## 1. What it is
One small mod of ours that knows which stages the world has unlocked and makes content of a closed stage **not exist** until its stage opens. Every other part of the stack asks it; nothing else keeps a stage list.

Three rules shape every part (full wording in `docs/vision.md`):
- **The player never notices a lock (D-031).** Nothing blocks an action, shows an icon or prints a message. Locked things are absent: not generated, not craftable, not in loot or trades, not listed anywhere.
- **Prevent, don't block (D-033).** Where the game chooses from a set of possibilities, a locked thing is taken out of the set before the choice. Refusing afterwards is only an invisible safety net.
- **Vanilla stays as players know it (D-032).** The core changes nothing about vanilla content unless the design file names it.

## 2. State
| Step | What | State |
|---|---|---|
| 1 | Stages: the list, saving, commands, syncing; `divine_worldgen` reads it | done 2026-12-02 |
| 2 | Triggers: hidden advancements; the generator `tools\progression.ps1` | done 2026-12-02 |
| 3 | Recipes absent, with JEI and its add-ons, the recipe book and brewing following | done; verified by the client tests and by the owner in the large pack (2026-12-05) |
| 4 | Loot, trades and enchantments, by taking locked entries out of what the game picks from | built 2026-12-05 (D-036); every absence check passed on the large pack with 65 mods locked and with Quark alone, and both client tests in single player (section 7.1); not yet played by the owner (section 15) |
| 5 | Attributes: mobs, then items | to do; waits on the owner (section 9) |
| 6 | Rates by stage in `divine_worldgen`: spawn weights, structure spacing, ore amounts | to do; same |
| 7 | The checker, with the leak check | to do |
| 8 | Advancement tabs of locked mods hidden | to do |

## 3. Who owns what
| Piece | Owns | Never contains |
|---|---|---|
| `divine_core` | the stage list, triggers, commands, syncing, the question "is this stage open?"; absence of recipes, loot, trades, enchantments and knowledge (JEI, recipe book, advancements); values that change by stage (attributes, loot) | anything about one specific mod; world generation |
| `divine_worldgen` (`docs/systems/worldgen.md`) | what generates, where and how often, per stage and dimension | a stage list of its own |
| The design file and its generator | `docs/progression/progression.yaml` turned into both mods' config files and a map; later the checker | code |
| `divine_patches` (later, a separate mod) | changes to other mods' code: optimizations, fixes, behaviours per dimension (D-026) | progression rules |
| The guidance system | postponed by the owner | |

## 4. Stages
- A stage is a name (`after_guardian`). The world has one set of open stages, saved with the world, the same for every player. A player who joins later sees the world as it is.
- A stage opens once and stays open. Only an admin command closes it (for testing).
- A stage may require other stages. Its trigger is remembered if it fires early and applied once those are open.
- When the set changes, each part recomputes what it needs once. Nothing is checked per tick.
- In code: `divine.core.Stages` (`isOpen`, `open()`, `onChange`), saved in `StageData`; a change posts `StagesChangedEvent`.

## 5. What opens a stage
A stage opens when **any player earns a hidden advancement** tied to it. Minecraft already detects kills, places entered, items obtained and more at no extra cost. The core writes one advancement per stage (`divine_core:stage/<id>`, no display: no toast, no chat line, no place in the advancement screen) into a datapack of its own at `<gamedir>/divine_core/trigger-pack`.

Triggers the design file can use: `kill`, `enter_dimension`, `enter_biome`, `enter_structure`, `obtain`, an existing `advancement`, any vanilla `criteria`, combined with `any` and `all`. Also a command (`/divine stage unlock <id>`, `/divine stage fire <id>`), for quests, scripts and admins.

At the unlock nothing is shown. The core can run commands listed for the stage, which is where a future guidance system plugs in.

## 6. What belongs to a stage
The design gives each stage what it opens (`opens:`), as rules:

| Rule | Matches | Weight |
|---|---|---:|
| `alexsmobs` | everything of a mod (by id namespace) | 1 |
| `#forge:ores/silver` | a tag | 2 |
| `alexsmobs:*_egg` | a pattern | 3 |
| `alexsmobs:banana` | one id | 4 |

The most specific rule wins. A top-level `always:` list names things that are never locked, whatever their mod's stage. **By default a whole mod; single things where the design needs them** (the owner, 2026-12-02).

How a thing is judged (`divine.core.Content`), with no mod named in the code:
- **An id** (item, mob, effect, enchantment, recipe, structure): by the rules above.
- **A stack:** its item, or anything its data names by id. A potion, tipped arrow or enchanted book of a locked mod is locked though the item is vanilla's; so are trims, paintings, goat horns, a mod's spell scrolls or tool materials.
- **A recipe:** locked when its id, what its id is named after (`breeding/alexsmobs/anaconda`), what it makes, or an ingredient that can only be locked things belongs to a closed stage. What each recipe waits for is worked out once, when the rules or tags load; opening a stage only compares names.
- **Fabric mods through Sinytra Connector** are covered like any other: rules go by mod id (tested with BetterEnd, BetterNether, Frostiful, Wetlands).

If a locked item turns up anyway (a route we missed), nothing is done to the player; the leak is to be recorded for fixing (planned with the checker, step 7).

## 7. Absence, by kind of content
| Content | How it is absent while locked (the set it leaves) | When its stage opens | State |
|---|---|---|---|
| Structures, ores, features, mobs | `divine_worldgen`: spawn lists, feature lists, structure starts and piece pools | new land gets structures, ores and features; mobs appear everywhere | built |
| Recipes | the server's recipe list holds only recipes that exist, so tables, furnaces and machines can't make them | the list is rebuilt once | built |
| Brewing | vanilla's and Forge's potion recipe lists; a recipe written as a mod's code is tried once to learn what it takes and gives | rebuilt | built |
| The recipe book | recipes of advancements a player already earned are given when they come to exist, and at login | | built |
| JEI and its add-ons | section 8 | | built |
| Loot | every entry of every loot table, those a locked mod's code added included: a marked entry isn't among what a roll picks from, so a chest holds as much, and the same things, as without the locked mods; their loot modifiers; a table a locked mod replaced rolls the version without it (section 7.1) | marks recomputed | built |
| Trades | each profession's and the wandering trader's possible trades, so a villager never picks a locked one. A villager whose trades a player has seen keeps them | possible again; villagers whose trades no player has seen pick again (D-038) | built |
| Enchantments | what the enchanting table, a loot roll or a librarian picks from | can be picked | built |
| Mob equipment, drops and offers added by a mod's code (also items its code puts into the world as a mob dies) | nothing to take them from: invisible nets remove them before anyone sees them, and record each catch (`/divine nets`). A player's own items are never touched | | built (nets) |
| Advancements | a locked mod's tabs aren't sent | they appear | step 8 |
| Guide books and starting items given by mods | to handle at the source; open (Alex's Mobs gives its book at joining) | | open |
| Modded dimensions | open from the start when their portal is made of vanilla materials (the owner, 2026-12-02); otherwise the item that opens them is itself locked. The Nether is not gated (D-032) | | design rule |

**Safety nets.** Some mods place things from their own code, with no set to take from. There a refusal after the fact is the only tool (D-027, D-029). A net must be invisible and must not waste a vanilla choice.

### 7.1 Loot, trades and enchantments (step 4, D-036)
Built 2026-12-05 from the approved plan (`docs/archive/core-step-4-plan.md`) with the owner's four answers. Absence only: changing loot as the game advances belongs with rates and attributes (section 9). Everything is worked out when the world loads, when stages change and after a datapack reload; a roll, a trade or an enchanting pick reads what was worked out and costs nothing else.

**How a thing is judged** (`Holds`, no mod named): the object (a loot entry with its functions, a possible trade, a loot modifier) is searched for what it holds: items, stacks and the ids their data names, ingredients, potions, enchantments, effects, mobs, ids, and tags (a choice among their members). **Whose code it is counts too** (E-10): a trade, loot function or modifier whose class comes from a locked mod's jar doesn't exist yet, whatever it holds (a mod's map trade to its own structure holds nothing readable: its code picks the structure); nor does a loot entry a locked mod's code added to a table, whatever it gives (BetterEnd's code adds a pool with a ghast tear to the End city's treasure). The answer is what it waits for: stages that must all be open, and choices that need one open option (a tag; a list of enchantments to pick one from; the structures a map may point to; an item per villager type). Worked out once per thing until the rules or tags change; a stage opening only compares names.

**Loot** (`Loot`):
- Every entry of every loot table (9,930 tables in the old instance) is judged once, after every mod has finished changing the tables. Each entry carries a mark; the game asks each entry "can you run?" when a pool expands its candidates, and a marked entry answers no. So it isn't a candidate and its weight isn't counted: the roll picks among the rest, at any depth (inside alternatives, groups, a shulker box's contents). A pool rolls as often as before; a pool with nothing left gives nothing, as in a world without those mods. (The plan's "filtered copy of each pool's entry list", built as a mark: same result and timing, and it reaches nested entries a copy of the top-level list would miss.)
- **Entries a mod's code added** (E-10): while the tables load (a world opening, `/reload`), every entry built in code rather than read from a data file records the mods' code on the way from it to the loader (Forge's and Fabric's loot events, a library's helpers). An entry built by a mod in a stage waits for that stage, whatever it gives, so a locked mod's pool of vanilla things is gone with it. Forge notes per thread when it is reading a table file, so telling a file's entry from a built one is a lookup; nothing is recorded during play.
- Tag entries ("any item of this tag"): the tag's locked items are left out when the roll expands it (remembered per tag until the stages change).
- Forge's loot modifiers: one of a locked mod, or one that adds something locked, is taken out of the list a roll runs.
- **A table a locked mod replaced** (answer 1): while the mod is locked, the version below it in the data stack (vanilla's own, or the next open mod's) rolls instead, loaded the way the game loads tables (Forge's load event fires, so other mods add their pools as usual). The installed table is left whole, so what other mods read of it (JER's loot pages) is the table as installed; those pages follow the recipe viewer's rules (section 8).
- A chest generated before a stage and opened after it gets the loot of the moment it is opened (answer 2: vanilla stores only the table's name).

**Trades** (`Trades`): Forge rebuilds the villagers' and the wandering trader's lists at every server start; at world load they are kept aside, and each list is replaced by the trades that exist (`VillagerTrades.TRADES`, whoever filled it: Forge's event, Zeta, Blue Skies directly). Each possible trade is judged by what it holds and, where it can be done safely, by asking it a few times for an offer with a stand-in villager (catches what its code makes besides what it holds). A trade whose code makes maps is never asked (making a map searches the world); it is judged by the structures it can point to, and vanilla's map trade also takes a compass. The librarian's book isn't judged: its pick is filtered where it is made. An emptied wandering-trader rare list holds one trade that gives nothing (vanilla picks one from it and can't pick from none). A villager whose trades a player has seen keeps them, traded with or not; new possible trades are picked up at its next level and by new villagers. **Villagers whose trades no player has seen pick again** (D-038, the owner's choice after his playtest; it replaces D-037). A villager picks its trades within minutes of getting its job even if nobody looks at it (the game asks for them whenever it saves the villager, and when the villager restocks at its job block), so without this a villager that got its job before a stage would never offer what the stage opens. When a villager picks trades it remembers the stages open then; when a player opens its trading screen it remembers that its trades have been seen (for the job it has: a new job means new trades nobody has seen). When a player is about to open the screen of a villager whose trades no player has seen, picked while other stages were open, it drops them and the game picks again from the lists of now: the player sees only the new pick, so no player ever sees a villager's trades change. Decided at that moment, so villagers in unloaded chunks follow too, with no sweep of the world: a lookup per right-click on a villager. `/divine trades` counts the villagers that picked again.

**Enchantments** (`Enchants`): the enchanting table's choice (also enchanted loot and villagers' enchanted items), loot with one random enchantment (any, or from a table's list) and the librarian's book each pick from the enchantments that exist: the game is handed the open ones instead of every one installed. If a design ever locked every tradeable enchantment, the librarian's book trade gives nothing instead of failing.

**Nets** (`Nets`, invisible, each catch recorded, `/divine nets`): what a roll produced after every loot modifier ran (Forge's, and those Balm and Majrusz's library run at the end of a roll); a mob's drops just before they land; an item a mod's code puts straight into the world while a mob dies, outside its drops (Born in Chaos's Easter eggs from rabbits); what a mob wears and holds when it comes into the world (answer 3: it spawns without it); a merchant's offers as its trading screen opens (merchants of mods that keep their own lists: Goblin Traders, Ice and Fire's myrmex, Rediscovered's pigmen, Blue Skies' Gatekeeper; offers mods add in code, like Quark's pathfinder quill on every wandering trader). A player's own items are never touched: a player's death drops and items someone threw pass as they are.

Commands: `/divine loot` (entries left out, modifiers left out, tables rolling another version, timings), `/divine trades [PROFESSION LEVEL]` (with a profession and level: each possible trade, what it waits for, in or out), `/divine nets [reset]`.

**Verified** with the absence test (`tools\absence-test.ps1`, `docs/guides/test-tools.md`) on the old instance, 2026-12-05 (reports in `analysis/core/`):

| | 65 mods behind one zombie kill | Quark alone |
|---|---|---|
| Leaked before step 4 (`*-baseline.md`) | 4,506 items from 94 loot tables; 102 from 9 mobs' drops; 160 in 21 villager levels; 594 from wandering traders; 1,015 locked enchantments from the table | 1,387 items from 64 loot tables; 75 in librarians; Quark's quill on 400 of 400 wandering traders |
| With step 4, before the stage | **nothing locked** from loot (2,604 tables, 66,895 rolls), drops (87 mobs, 1,740 kills), villagers (70 profession levels) or enchanting (124 items, 17,360 picks); quills only before the trading screen, taken by the net | **nothing locked** from loot (7,843 tables, 217,034 rolls), drops (939 mobs, 18,280 kills), villagers (110 profession levels), goblin traders (800 met) or enchanting (1,798 items, 251,720 picks); quills taken by the net |
| As without the mods (`yardstick`): as much, and the same things item by item | **pass** on every loot table, mob, profession level, the wandering trader and every enchantable item (worst 3.3 standard errors) | **pass** (worst 3.1), Quark's 17 stand-in glass tables included |
| After the stage, as with no rules | **pass** (worst 3.6) | **pass** (worst 3.3) |
| Caught by the nets | Ice and Fire's witherbones on wither skeletons, Rediscovered's plate armour on skeletons, Quark's quill on wandering traders (in other runs also Critters and Companions' clam on drowned, Born in Chaos's Easter eggs from rabbits): all added in those mods' code | Quark's quills |

These are the final runs (the evening of 2026-12-05), on the final build, every world made the same way: the test player on its world's spawn itself (within 3 blocks across the worlds), villagers not raised to a level whose trades make maps (the cartographer from level 2, Blue Skies' stargazer from 3; `/divine trades` checks those lists, and a small set of the mods with map trades raised them through every level: section 15). The first item-by-item comparison found what the count-only one had passed: BetterEnd's ghast tears in the End city's treasure (fixed: entries a locked mod's code added, E-10); and one run found a Born in Chaos Easter egg from a rabbit (fixed: the net for items put into the world as a mob dies). The worklog has the whole sequence.

## 8. The recipe viewer: the "quiet viewer" (D-034)
The problem: JEI rebuilds itself whenever the recipe list changes, which froze the game for 4.2 s at every stage opening in a 175-mod pack.

How it works now (on by default; `"quiet_viewer": false` in the config goes back to the usual way):
1. **The game's own recipe list on the player's computer holds only what exists**, as on the server, so no other mod's screen sees a locked recipe.
2. **JEI alone is shown everything, once.** The server sends the recipes that don't exist yet aside; while JEI builds itself they are put in place, then taken out again (`ViewerRecipes`, with a patch in JEI's start-up code, `JeiStarterMixin`). JEI hides the locked ones and reveals a stage's recipes when it opens, with no restart.
3. **JEI's lists** (items, fluids, effects, mods' own kinds): locked entries are hidden; also locked items JEI's list never had (kept out of creative tabs), so that a slot cycling through a tag doesn't show them.
4. **Information pages** (mob drops, anvil, fuel, breeding: pages that aren't recipes) are checked in the background a few ms per tick. If an inventory-like screen opens first, the rest is done at once before it shows, so nothing locked is ever seen. JEI's own page kinds are judged from what they say they hold; add-ons' pages by what their slots show and what the page is about (`JeiCompat`, `Subjects`).
5. **When a stage opens:** entries and pages come back with one refresh; that work is never hurried.

Prices accepted by the owner: the patch and two places that reach into JEI's hidden record are tied to **JEI 15.20** and must be redone for another version; locked recipes' data is on the player's computer, never displayed. A `/reload` rebuilds JEI once, as any reload does.

Rejected, with measurements (`docs/archive/core-recipe-viewer-options.md`): restarting JEI at once or at a calm moment, sending everything and hiding in JEI, telling JEI only about new recipes, EMI.

## 9. Values that change with the stage (planned; open question for the owner)
The same shape everywhere: a base value, and overrides that apply once a stage is open (the latest opened wins).

**Decided (D-039, 2026-12-06):** every row below must be tweakable per stage when the progression is traced; scaling comes from stages only, never from distance to spawn or time played; an existing item's stats never change with a stage (later stages bring new, stronger items), so item properties are fixed tuning, not values by stage. Still open: who owns each row (below).

| What | Controlled by | Where |
|---|---|---|
| Mob spawn weights, by mob, mod, biome and dimension | weight multipliers | `divine_worldgen` |
| Structure rarity (spacing), by structure and dimension | spacing overrides; new land only | `divine_worldgen` |
| Ore and feature amounts | count multipliers; new land only | `divine_worldgen` |
| Mob attributes: health, damage, armour, speed, knockback resistance, follow range | multiply or add, by mob, tag, mod and dimension; **fixed when the mob spawns** (the owner, 2026-12-02) | `divine_core` |
| Item properties: attack damage and speed, armour, toughness | per item or tag, fixed: not by stage (D-039) | open |
| Loot | add, remove or replace entries, or swap a table | `divine_core` |
| The player's own power (caps, bonuses) | attributes by stage | `divine_core`, later |

**Open: who owns rates and attributes, ours, existing mods, or both?** The owner's worry: these aren't easy, and mods already do them, though perhaps not dynamically. Read in their source on 2026-12-02 (not tested in game):

| Job | Existing mod | What it does, and its limits | Ours |
|---|---|---|---|
| Mob attributes at spawn | In Control! | sets, multiplies or adds, by mob, mod, dimension, biome. Dynamic: world-wide "phases" switched by command or its own events. Evaluates its rules on every spawn | the same mechanism; a small amount of code |
| Mob attributes, fixed | AttributeSetter | defaults from datapack files; not by stage | covered by the row above |
| Mob spawning | In Control! | allows or denies after the game picked the mob, which wastes the pick (the "empty world" problem). No spawn weights | already better: lists rebuilt before the pick |
| Structure spacing | Structurify | mature, with special handling for many mods. Pack-wide and fixed: not by dimension or stage | by stage and dimension for ordinary structures is easy; its special cases aren't worth redoing |
| Features and ores | Featurify | early development: on and off, no amounts | on and off done; amounts by stage a medium job |
| Loot | KubeJS with LootJS | scripts; can check a condition at each roll | one filter plus rules by stage |

What this suggests: fixed, pack-wide tuning can stay with mature existing mods (Structurify); anything that depends on the stage or dimension is ours, except possibly mob attributes, where In Control!'s phases could be switched by our core. A fair test, not a guess: build our attribute step, set up the same rule in In Control!, compare values and cost per spawn; the owner picks.

## 10. The design file, the generator, the config
- **Design file:** YAML, one stage per entry: `id`, `name`, `requires`, `unlock`, `opens`, `commands`; top-level `always`. Format: the header of `tools\Progression.java`. The real one will be `docs/progression/progression.yaml` (D-014); today there are two test designs in `docs/progression/`.
- **Generator:** `tools\progression.ps1 -Design <yaml> -Out <dir>` checks the design and writes `<Out>\config\divine_core.json` and `<Out>\map.md` (a Mermaid picture); it writes nothing on an error.
- **Config the mod reads:** `config/divine_core.json` (generated, never edited by hand): `stages` (each with `id`, `requires`, `unlock`, `advancements`, `commands`, `content`), `always`, `quiet_viewer`.
- **The checker (step 7)** will fail on: an id that doesn't exist in the pack; a leak (a locked item some unlocked recipe, loot table or trade can still produce); a mod in the pack that belongs to no stage and isn't `always`; a stage nothing can open.

```yaml
stages:
  - id: first_blood
    unlock: { kill: minecraft:zombie }
    opens: [alexsmobs]
always: [alexsmobs:banana]
```

## 11. Commands (admins only)
| Command | Does |
|---|---|
| `/divine stage list` | the stages, open or not |
| `/divine stage info <id>` | open or not, what it requires, whether its trigger is loaded |
| `/divine stage unlock <id>`, `lock <id>`, `reset` | change the stages |
| `/divine stage fire <id>` | as if its trigger fired: opens it if what it requires is open, otherwise it waits |
| `/divine stage simulate kill <mob>` | as if a player killed that mob: which stages open, wait, or need more |
| `/divine why <id>` | which stage a thing belongs to and whether it is open |
| `/divine recipes` | how many recipes exist now and how many don't yet |
| `/divine loot` | loot entries left out now, loot modifiers left out, tables rolling the version without a locked mod, enchantments that don't exist yet, the last timing |
| `/divine trades` | possible trades left out now, by profession; how they were judged |
| `/divine nets`, `/divine nets reset` | what the safety nets caught (where, what, how often) |
| `/divine reload` | read the config again |
| planned: `/divine leaks`, `/divine cost` | with the checker |

## 12. Where the code is
| File (`mods-src/divine_core/src/main/java/divine/core/`) | What |
|---|---|
| `DivineCore` | set-up, commands, the order things happen in when a stage changes |
| `Stages`, `StageData`, `StagesChangedEvent` | the stage set |
| `StageConfig` | reads the config, writes the trigger datapack |
| `Triggers` | advancements earned, early firings, commands, `simulate` |
| `Content` | the rules: which stage a thing belongs to |
| `Recipes`, `Brewing` | the server's recipe and potion lists |
| `StageNetwork` | what the server sends each player |
| `client/ViewerRecipes`, `mixin/JeiStarterMixin` | the quiet viewer |
| `compat/JeiCompat`, `compat/Subjects` | JEI's lists and pages |
| `Holds` | step 4: what a loot entry, a possible trade or a loot modifier holds, and the stages it waits for |
| `Loot`, mixins `LootPoolSingletonContainerMixin`, `LootPoolEntryContainerMixin`, `TagEntryMixin`, `LootTableMixin`, `LootPoolMixin`, `CompositeEntryBaseMixin`, `ForgeHooksMixin`, `LootModifierManagerMixin` | loot entries' marks, whose code built an entry, tag entries, loot modifiers, the version without a locked mod (answer 1) |
| `Trades` | the villagers' and the wandering trader's possible trades |
| `Villagers`, mixins `VillagerMixin`, `AbstractVillagerMixin` | villagers whose trades no player has seen pick again after a stage opens (D-038) |
| `Enchants`, mixins `EnchantmentHelperMixin`, `EnchantRandomlyFunctionMixin`, `EnchantBookForEmeraldsMixin` | the three enchantment picks |
| `Nets`, mixin `ServerPlayerMixin` | the safety nets: after a roll, drops, equipment, a merchant's offers |

Dev-only companions: `mods-src/divine_testkit` (the test player and the client driver; `docs/guides/test-tools.md`).

## 13. Measured (the old instance, about 175 mods; 65 of them behind one zombie kill; the owner's PC, 2026-12-05)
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

## 14. What it touches in vanilla (D-032)
| Hook | Effect on vanilla content |
|---|---|
| the server's recipe list | none: vanilla recipes are never locked by default |
| potion recipe lists | none by default |
| the recipe book | players get recipes of advancements they already earned when those recipes come to exist |
| JEI | hides what doesn't exist yet |
| loot entries, loot modifiers, villagers' and the wandering trader's possible trades, the three enchantment picks | none by default: only what the design names is left out. If the design locks a vanilla item, chests, drops and trades that gave it stop giving it until its stage, and the rest of each pool takes its share |
| a vanilla loot table that a locked mod replaced | rolls vanilla's own version while that mod is locked (answer 1) |
| villagers whose trades no player has seen | after a stage opens, they pick their trades again just before a player first opens their trading screen (D-038); no player ever sees a villager's trades change. Villagers whose trades a player has seen are untouched. Only in a world with stages |
| the nets (after a roll, drops, items put into the world as a mob dies, mob equipment, a merchant's offers) | none by default: they only remove what doesn't exist yet, and never a player's own items |
| planned: mob attributes at spawn | only where the design file names something of vanilla's |

## 15. Limits, and what is next
Known limits:
- Alex's Mobs gives its guide book to new players before its stage; starting items of locked mods need a general answer.
- Single player is what is tested; a dedicated server with several players is not.
- Text a page writes among things that exist (one locked enchantment named in a list) isn't caught.
- A modded machine that keeps its own copy of the recipe list may not notice a stage change until a reload (assumed, unverified).
- Fabric mods' world generation under a lock is untested (`docs/systems/worldgen.md`).

**Step 4, tested** (the final runs, the evening of 2026-12-05; reports `analysis/core/all65-step4.md`, `quark-step4.md`): both designs, every check, on the large pack (section 7.1); the roll cost against the worlds without the rules; the cartographer's lists with 65 mods locked (`/divine trades`: Blue Skies', Illager Invasion's and Prehistoric Fauna's map trades out, vanilla's in); the net for items put into the world as a mob dies, directly (500 rabbits with Born in Chaos locked: 9 Easter eggs stopped, none out; with no rules, 8 came out); in single player, the small recipe-viewer test and the large one (`big-all.json`, 65 mods behind one kill), both passing.

Villagers whose trades no player has seen picking again (D-038): tested on the large pack with 65 mods locked. 325 villagers of 13 professions, 65 of each kind: unseen (no player looked before the stage), looked at for the first time before the stage, looked at, traded once, apprentices. With no stage change none picked again, also after a restart (villagers loaded from disk); after the zombie kill all 65 unseen ones did, and none of the 260 others, including those looked at but never traded with; a second look changed nothing. The new offers can hold what the stage opened (an unseen villager's book with Stalwart Dungeons' Thunder Strike; under D-037's test of 780 villagers, Alex's Mobs' and Dungeon Now Loading's enchantments). The absence test checks this in every rules world (section 5 of its report; shown to fail when a seen villager picks again).

Villagers raised through the levels whose trades make maps: tested in a small set of the four mods that have such trades (Quark, Blue Skies, Illager Invasion, Prehistoric Fauna; `analysis/core/maps-step4.md`), where the map search takes a moment. 20 villagers of every profession through all 5 levels, every check passes: with the mods locked the cartographer offers vanilla's trades only, the same as without the mods (at level 5 only the globe banner pattern; with Quark open, its pathfinder quills).

**Step 4, not yet tested:**
- In the large pack, a villager raised to a level whose trades make maps (the cartographer from level 2, Blue Skies' stargazer from 3): a map search took over 15 minutes there (an open problem of the pack, `docs/backlog.md`). The small set above covers the pick; the large pack's lists are checked with `/divine trades`.
- The test player stands on each world's own spawn, which can sit a few blocks apart when the worlds' mods differ (3 blocks in these runs): biome-dependent drops are compared on nearly, not exactly, the same ground. Every comparison passed.
- A dedicated server with several players; no playtest by the owner yet.

Step 4's limits (loot, trades, enchantments):
- **Merchants that keep their own trade lists** (Goblin Traders, Ice and Fire's myrmex, Rediscovered's pigmen, Blue Skies' Gatekeeper) aren't reached before the pick: the net at the trading screen removes a locked offer, so such a merchant can show one offer fewer than it would without the locked mod. In the old instance their lists hold only their own and vanilla items. Reaching their lists needs one hook aimed at each mod (an exception to E-05): **the owner's call**.
- **The version standing in for a table a locked mod replaced** (answer 1) is loaded with Forge's load event, so mods that add pools there add them as usual; changes other mods make outside that event (KubeJS editing table files, PuzzlesLib's and Blueprint's own loot changes) aren't on it. Also: a locked mod's built-in data packs (inside its jar, registered separately) aren't recognised as that mod's.
- **A trade is judged by whose code it is, what it holds and what it gives when asked**; a trade whose code makes maps can't be asked. Left uncovered: an open mod's map trade that points to a locked mod's structure chosen in its code (it would be a wasted pick: the structure doesn't generate yet), and a locked mod's trade built from vanilla's own kinds of trade with vanilla items (the record of whose code built a thing, which loot entries now use, could tell it apart; not built for trades: no mod in the old instance does it, and vanilla builds its own trade lists in code too, which would need care).
- **A loot entry built in code is credited to every mod in a stage whose code is on the way from it to the loader.** A library building entries for a locked mod is right that way (the entry waits for that mod); a locked mod's code handing out an open mod's additions would hold them back too (none seen). Functions or conditions a locked mod's code adds to an open entry aren't recorded (none seen).
- **The net for items put into the world in code covers a mob's death** (between the first and last handler of its death event); a mod putting a locked item into the world at another moment isn't caught (none seen).
- A sequence entry (`sequence` in a loot table, rare) treats a locked child as failed, so the sequence stops there; without the mod the sequence would go on to the next child.
- A loot entry of a kind a mod defines itself (not a single item, tag, table or group entry) isn't judged; the net after the roll stays.
- The nets record catches but don't tell the player anything (by design); the record is lost when the server stops.
- What other mods read of loot tables (JER's pages in JEI) is the table as installed, also for a table that rolls another version while a mod is locked: such a page shows the installed (locked mod's) version and is hidden while it shows locked things.

**Next:** step 5 and 6 (values that change with the stage) wait on the owner's brainstorm (section 9). Steps that don't: 7 (the checker, with the leak check) and 8 (advancement tabs). What a step plan must contain:
1. Where each list lives in the game (loot tables, trade lists, enchantment pools), read from the game's code, and where mods add to them in code instead of data.
2. How locked entries come out of each list and when (world load, stage change), with nothing done during play.
3. The hard cases named up front: which mods in the old instance build loot or trades in code, and what happens for each.
4. The tests, written first: what the test player does (kill, open chests, trade, enchant) and what counts as a failure.
5. The cost limits, set before building and measured on the large pack.
6. What it changes in vanilla, if anything.
7. Questions for the owner.

## 16. Requirements this system answers
The owner's list ("full control of the pack", 2026-12-02), with where each stands.

| # | Requirement | State |
|---|---|---|
| 1 | One world-wide list of stages, saved with the world and sent to clients | done |
| 2 | Unlock triggers: boss kill, advancement, entering a place, obtaining an item, a quest; a late joiner sees the world as it is; one player unlocks for all | done (quests through the command) |
| 3 | Admin commands: set, reset, inspect | done |
| 4 | One place every gate asks "is this unlocked?" | done |
| 5 | Items can't be obtained by any route: crafting, chests, drops, trades, bartering, fishing, archaeology, mob equipment, spawners | done (steps 3 and 4): crafting, brewing, chests, drops, bartering, fishing, archaeology, gifts, villagers' and the wandering trader's trades, enchanting, mob equipment; merchants with their own lists by the net; spawners: structures' are `divine_worldgen`'s, and no mod in the old instance adds mobs to vanilla dungeons' |
| 6 | Recipes absent, and not shown in JEI or the recipe book; later changing recipes and unifying duplicates | absent and hidden: done |
| 7 | Modded dimensions out of reach for an in-world reason; vanilla's stay reachable as in vanilla | design rule (section 7) |
| 8 | Structures, ores, features and mobs absent from generation, then present in new land | done: `divine_worldgen` |
| 9 | Knowledge hidden: advancements, guide books, item lists | item lists done; advancements step 8; guide books open |
| 10 | Nothing visible about a lock | by design |
| 11-13 | Rates of mob spawns, structures, ores and features, by stage and dimension | step 6 |
| 14-16 | Mob attributes, item properties, the player's own power, by stage | step 5 |
| 17 | Every kind of loot, able to change with the stage | locked loot absent: done (step 4); changing loot with the stage: with rates and attributes (answer 4) |
| 18 | One design file, generated into each tool's format, with a checker | generator done; checker step 7 |
| 19 | Each control's cost measured | done for what is built |
| 20 | Changes to other mods' code kept apart from progression | `divine_patches`, later |
| 21 | A very minimalist guidance system | postponed by the owner |

## 17. Superseded material (in `docs/archive/`, not current)
| File | What it was |
|---|---|
| `core-design-2026-12-02.md` | the design as approved, with the dated notes of steps 1 to 3 as they were built |
| `core-requirements-and-options.md` | the requirements with History Stages and AStages scored against them |
| `core-stage-mods-survey.md`, `core-tech-options.md` | the surveys of existing stage mods and tech options that led to D-015 (none of those mods is used) |
| `core-recipe-viewer-options.md` | options A to F for the recipe viewer, with measurements; D was chosen |
| `core-step-4-plan.md` | the plan for step 4 as the owner approved it (D-036), with his four answers |
| `2026-12-05-core-step-4.md` | worklog of step 4: what the merchant mods and the game's code said, the tests, what leaked before, what was tried and measured |
| `2026-12-05-big-stages.md` | worklog of the stage-opening performance round |
