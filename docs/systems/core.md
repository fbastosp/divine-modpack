# `divine_core`: the stage core

> **Status:** current, the one document for this system · **Updated:** 2026-12-05
> **Scope:** what `divine_core` is, how it works as built, what is planned, what is measured, its limits, what is next.
> **Read when:** working on stages, triggers, recipes, the recipe viewer (JEI), loot, trades, enchantments, attributes.
> **Code:** `mods-src/divine_core` · **Decisions:** D-015, D-031, D-032, D-033, D-034 · **Principles:** `docs/vision.md`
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
| 4 | Loot, trades and enchantments, by taking locked entries out of what the game picks from | **plan approved (D-036), not built yet:** `docs/systems/core-step-4-plan.md` |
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
| Loot | each loot table's entries, so a chest is as full as in vanilla; a check after the roll only as a net for loot added by a mod's code | tables rebuilt | step 4 |
| Trades | each profession's possible trades, so a villager never rolls a locked one. A trade is a piece of code with no label, so each is asked for an offer once when the game loads. Existing villagers keep what they have | possible again | step 4 |
| Enchantments | what a table, a loot roll or a librarian can pick | can be picked | step 4 |
| Advancements | a locked mod's tabs aren't sent | they appear | step 8 |
| Guide books and starting items given by mods | to handle at the source; open (Alex's Mobs gives its book at joining) | | open |
| Modded dimensions | open from the start when their portal is made of vanilla materials (the owner, 2026-12-02); otherwise the item that opens them is itself locked. The Nether is not gated (D-032) | | design rule |

**Safety nets.** Some mods place things from their own code, with no set to take from. There a refusal after the fact is the only tool (D-027, D-029). A net must be invisible and must not waste a vanilla choice.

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

| What | Controlled by | Where |
|---|---|---|
| Mob spawn weights, by mob, mod, biome and dimension | weight multipliers | `divine_worldgen` |
| Structure rarity (spacing), by structure and dimension | spacing overrides; new land only | `divine_worldgen` |
| Ore and feature amounts | count multipliers; new land only | `divine_worldgen` |
| Mob attributes: health, damage, armour, speed, knockback resistance, follow range | multiply or add, by mob, tag, mod and dimension; **fixed when the mob spawns** (the owner, 2026-12-02) | `divine_core` |
| Item properties: attack damage and speed, armour, toughness | per item or tag | `divine_core` |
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

Tests (`tests/client/`): `jei-stage-quiet.json`, `jei-reload-quiet.json` (small set); `big-all.json` (inventory closed), `big-all-open.json` (opened a second after the kill), `big-all-held.json` (joining, reload, stage opening with the inventory open), `big-join-baseline.json` (without our mods). What was tried on the way and dropped: `docs/archive/2026-12-05-big-stages.md`.

## 14. What it touches in vanilla (D-032)
| Hook | Effect on vanilla content |
|---|---|
| the server's recipe list | none: vanilla recipes are never locked by default |
| potion recipe lists | none by default |
| the recipe book | players get recipes of advancements they already earned when those recipes come to exist |
| JEI | hides what doesn't exist yet |
| planned: loot, villager offers, enchantment choices, mob attributes at spawn | only where the design file names something of vanilla's |

## 15. Limits, and what is next
Known limits:
- Alex's Mobs gives its guide book to new players before its stage; starting items of locked mods need a general answer.
- Single player is what is tested; a dedicated server with several players is not.
- Text a page writes among things that exist (one locked enchantment named in a list) isn't caught.
- A modded machine that keeps its own copy of the recipe list may not notice a stage change until a reload (assumed, unverified).
- Fabric mods' world generation under a lock is untested (`docs/systems/worldgen.md`).

**Next: step 4** (loot, trades, enchantments). Its plan is `docs/systems/core-step-4-plan.md`, approved by the owner (D-036); it builds absence only, not loot that changes by stage. What a step plan must contain:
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
| 5 | Items can't be obtained by any route: crafting, chests, drops, trades, bartering, fishing, archaeology, mob equipment, spawners | crafting and brewing done; the rest step 4 |
| 6 | Recipes absent, and not shown in JEI or the recipe book; later changing recipes and unifying duplicates | absent and hidden: done |
| 7 | Modded dimensions out of reach for an in-world reason; vanilla's stay reachable as in vanilla | design rule (section 7) |
| 8 | Structures, ores, features and mobs absent from generation, then present in new land | done: `divine_worldgen` |
| 9 | Knowledge hidden: advancements, guide books, item lists | item lists done; advancements step 8; guide books open |
| 10 | Nothing visible about a lock | by design |
| 11-13 | Rates of mob spawns, structures, ores and features, by stage and dimension | step 6 |
| 14-16 | Mob attributes, item properties, the player's own power, by stage | step 5 |
| 17 | Every kind of loot, able to change with the stage | step 4 |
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
| `2026-12-05-big-stages.md` | worklog of the stage-opening performance round |
