> **ARCHIVED 2026-12-05. Not current.** Replaced by `docs/archive/2026-12-06-core.md`. Kept for the dated notes of how steps 1 to 3 were built. (The first lines below, part of the commands table, were misplaced at the top of the file by an editing slip and are left as they were.)

| `/divine recipes` | how many recipes exist now and how many don't yet |
| `/divine leaks` || `/divine stage list`, `unlock <id>`, `lock <id>`, `reset` | see and change the stages |
| `/divine stage info <id>` | open or not, what it requires, whether its trigger is loaded |
| `/divine stage fire <id>` | as if its trigger fired: opens it if what it requires is open, otherwise it waits (for quests and scripts) |
| `/divine stage simulate kill <mob>` | as if a player killed that mob: which stages open, wait, or need more |# `divine_core`: design and spec

Status: **approved by the owner 2026-12-02. Steps 1 to 3 built and verified (step 3's client side by the automated client tests and by the owner in the large pack, 2026-12-05); steps 4 to 8 to do.** The current state, with measurements, is on the status page `docs/archive/2026-12-06-core.md`. (Earlier status, 2026-12-02: steps 1 and 2 built and tested the same day; step 3 built and tested on the server, its client side waiting on the owner's playtest.) The owner chose our own core (D-015) after the survey in `docs/archive/core-stage-mods-survey.md`. Requirements: `docs/archive/2026-12-06-core.md`.

## What it is
One small mod that knows which stages the world has unlocked and makes locked content **not exist** until its stage. Everything else in the stack asks it.

Three rules shape every part:
- **The player never notices a lock (D-031).** Nothing here blocks an action, shows an icon or prints a message. Locked things are absent: not generated, not craftable, not in loot or trades, not listed.
- **Vanilla stays as players know it (D-032).** The core changes nothing about vanilla content unless the design file says so for a specific item.
- **Prevent, don't block (D-033).** Where the game chooses from a set of possibilities, a locked thing is taken out of the possibilities before the choice. Nothing is removed or refused afterwards. See "Prevent, don't block" below.

Not in the core: anything about one specific mod (that goes to the patches mod), world generation (stays in `divine_worldgen`), and the guidance system (postponed).

## The pieces
| Piece | Owns | Status |
|---|---|---|
| `divine_core` | stages, triggers, commands, syncing; absence of recipes, loot, trades and knowledge; values that change by stage (mob and item attributes, loot) | new |
| `divine_worldgen` | what generates, where and how often (structures, features, ores, spawns, copies), per stage and dimension | exists; will read stages from the core |
| Design file and generator | `docs/progression/progression.yaml` turned into both mods' config files, the trigger files and the map; the checker | new tool |
| `divine_patches` | changes to other mods' code: optimizations, fixes, behaviours per dimension | later, separate mod |

`divine_worldgen` will require `divine_core`. Its own stand-in stage list is removed and the saved stages of existing test worlds are carried over.

## 1. Stages
- A stage is a name (`after_guardian`). The world has one set of unlocked stages, saved with the world, the same for every player. A player who joins later sees the world as it is.
- A stage opens once and stays open. Only an admin command closes it again (for testing).
- A stage may list other stages it needs. Its trigger is remembered if it fires early and applied once those are open.
- One question for everyone: "is this stage open?". Our mods ask it in code; scripts and quests through a command and an event. Nothing else keeps a list.
- When the set changes, each part recomputes what it needs once. Nothing is checked per tick.

## 2. What opens a stage
A stage opens when **any player earns a hidden advancement** tied to it. Minecraft already detects, at no extra cost: killing a mob, entering a biome, structure or dimension, obtaining or crafting an item, and much more. The generator writes these hidden advancements from the design file; they have no icon, no toast and no place in the advancement screen.

```yaml
- id: after_guardian
  unlock: { kill: undergarden:forgotten_guardian }
```

Also: a command (`/divine stage unlock <id>`), so quests, scripts and admins can open one.

At the unlock nothing is shown by default. The core fires an event and can run commands listed in the design file, which is where the future guidance system will plug in.

## 3. Absence, by kind of content
| Content | How it is absent while locked | When its stage opens |
|---|---|---|
| Structures, ores, features, mobs | `divine_worldgen` (built and tested) | new land gets structures, ores and features; mobs appear everywhere |
| **Recipes** | the server's recipe list holds only unlocked recipes, so crafting tables, furnaces and modded machines can't make them, and players' clients never receive them | the list is rebuilt once and sent to every client |
| **JEI / EMI, recipe book** | they show what the client has, so locked recipes are simply not there; locked items are also taken out of the item list | they refresh with the new list |
| **Loot** | every loot table (chests, mob drops, fishing, archaeology, bartering, gifts) is rebuilt without its locked entries, so a roll picks among what exists and a chest is as full as in vanilla (D-033). A check after the roll remains only as a net for loot added by a mod's code | the tables are rebuilt with them |
| **Trades** | a locked trade is taken out of the possible trades of its profession and level, so a villager never rolls it; vanilla's trades stay. Existing villagers keep what they have | the trade is possible again: villagers get it when they level up, as in vanilla |
| **Enchantments** | a locked enchantment is not among those an enchanting table, a loot roll or a librarian can pick | it can be picked |
| **Advancements** | a locked mod's advancement tabs are not sent to players | they appear |
| **Guide books and starting items** given by mods | per mod, in the patches mod or the mod's own config | |
| **Modded dimensions** | open from the start when their portal is made of vanilla materials (the owner, 2026-12-02); otherwise the item that opens them is itself locked | |

**What belongs to a stage.** By default a whole mod: its items, recipes, loot, mobs, structures and features. The design file can move single ids or tags to another stage, or leave them always available.

**If a locked item turns up anyway** (a route we missed), the core does nothing to the player: no blocking, no message. It records the item and where it came from, and `/divine leaks` lists them so the route gets fixed.

## Prevent, don't block (D-033)
The owner's principle, 2026-12-04. Wherever the game chooses from a set of possibilities, a locked thing leaves the set before the choice; the game then chooses from what remains, exactly as it would without the mod. Nothing is refused, removed or emptied after the choice.

Why it matters: a choice that lands on a locked thing and is thrown away is a wasted choice. With spawns it meant fewer mobs (the owner's first catch, measured in `docs/systems/worldgen.md`). With loot it would mean emptier chests; with trades, villagers missing a trade.

| Where | The set the game chooses from | Follows the principle? |
|---|---|---|
| Mob spawning | each biome's spawn list | yes: lists rebuilt before the pick |
| Structures | the structures that may start in a chunk | yes: a locked structure never starts, and is left out of searches |
| Structure pieces | each piece pool | yes: locked pieces leave the pool before the shuffle |
| Features and ores of a whole mod | each biome's feature list | yes: lists rebuilt without the mod, vanilla's order restored |
| A single locked feature id | the same list | partly: skipped when its turn comes. Invisible, wastes nothing of vanilla's |
| Recipes | the server's recipe list | yes |
| Brewing | the two potion recipe lists | yes |
| Loot | each loot table's entries | to build this way (step 4); the first plan filtered after the roll and was dropped |
| Trades | each profession's possible trades | to build this way (step 4) |
| Enchantments | the enchantments a table, a loot roll or a librarian can pick | to build this way (step 4) |

**Safety nets.** Some mods place blocks or creatures from their own code, with no set of possibilities to take from. There a refusal after the fact is the only tool (D-027, D-029). A net must be invisible, must not waste a vanilla choice, and what it catches is recorded so the source can be fixed.

**Display.** The recipe viewer rebuilds itself from the game's lists each time a stage opens, so where a list is right its pages are right from the start, with nothing to check. Two things have no list of ours behind them, because they come from everything installed: the viewer's list of all items, fluids and effects (one pass of lookups takes the locked ones out), and pages add-ons build from that (a mob's page). Only those pages are looked at, once per viewer start; pages that are the game's own recipes are skipped. The log gives the count hidden per category and the time, so a category that appears there points at a source still to fix. **Measured in the owner's client, 2026-12-04** (JEI 15.20, Alex's Mobs, JER, JEP, JEED, JEBr; about 3,200 pages): looking at the 1,750 to 1,950 pages that aren't game recipes takes 124 to 196 ms. The first version ran that pass inside JEI's startup call, where JEI can't lay out its own pages yet: about 1,500 errors with stack traces per start, a 10-second freeze and a 20 MB log. Fixed by running the pass after JEI has started; confirmed in the next run (no errors, 57 KB log). That run still had a hitch when the stage opened, 0.66 s in all: JEI's own restart 397 ms, then our pass twice (139 and 118 ms) because both the stage message and the restart asked for it. The pass now runs once per state and in slices of 3 ms per game tick, so only JEI's restart remains as a pause; to confirm. At world join JEI's start took 4.3 s, of which Just Enough Resources' own page building was 3.2 s. Pages hidden in that run, by category: the anvil (338), brewing (30) and composting (3) pages JEI builds from every item; JER's mob (93), enchantment (41) and dungeon (18) pages; JEED's effect pages (22). Just Enough Breeding 3.1.2 needs a newer JEI than 15.20 (it fails on its own, with or without our mod); the JEI version is a choice for the mod list.

**Trades and other possibilities written as code.** A possible trade is a small piece of code that, when asked, makes an offer; it carries no label saying what it sells. The mod has to judge every trade of every mod by itself, including mods added later, so it asks each trade for an offer once when the game loads and looks at what comes out. Brewing recipes written as code are judged the same way.

## 4. Values that change with the stage
The same shape everywhere: a base value, and overrides that apply once a stage is open (the latest opened one wins).

| What | Controlled by | Where |
|---|---|---|
| Mob spawn weights, by mob, mod, biome and dimension | weight multipliers | `divine_worldgen` |
| Structure rarity (spacing), by structure and dimension | spacing overrides; new land only | `divine_worldgen` |
| Ore and feature amounts | count multipliers; new land only | `divine_worldgen` |
| Mob attributes: health, damage, armour, speed, knockback resistance, follow range | multiply or add, by mob, tag, mod and dimension; set when the mob spawns | `divine_core` |
| Item properties: attack damage and speed, armour, toughness | per item or tag | `divine_core` |
| Loot | add, remove or replace entries in a table, or swap a whole table | `divine_core` |
| The player's own power (caps, bonuses) | attributes by stage | `divine_core`, later |

```yaml
- id: after_guardian
  mobs:
    "minecraft:zombie": { health: x1.5, damage: +2 }
    "#divine:act2_monsters": { health: x1.25 }
  spawns:
    "alexsmobs": { weight: x0.5, in: minecraft:overworld }
```

## 5. One design file, and a checker
`docs/progression/progression.yaml` (D-014) is the only place a rule is written. One command turns it into the config files of both mods, the hidden advancements and the readable map.

The checker runs with it and fails on:
- an id that doesn't exist in the pack (it reads the real lists from the test server);
- a **leak**: a locked item that some unlocked recipe, loot table or trade can still produce;
- a mod that is in the pack but belongs to no stage and isn't marked "always available";
- a stage nothing can open.

## 6. Commands (admins only)
| Command | Does |
|---|---|
| `/divine stage list`, `unlock <id>`, `lock <id>`, `reset` | see and change the stages |
| `/divine why <item, mob or structure>` | which stage it belongs to and whether it is open |
| `/divine leaks` | locked items that turned up, and from where |
| `/divine cost` | what each part costs, measured on the spot |
| `/divine reload` | read the config files again |

## 7. Cost
Nothing runs per tick. Every answer is worked out once when stages or config change and then looked up. Each part reports its cost through `/divine cost`, and each milestone's test records it.

## 8. What it touches in vanilla
For D-032, the vanilla machinery the core hooks into. Vanilla *content* stays unchanged unless the design file names it.

| Hook | Effect on vanilla content |
|---|---|
| the server's recipe list | none: vanilla recipes are never locked by default |
| loot rolls | none: only locked items are removed, and vanilla items aren't locked by default |
| villager offers | none by default |
| advancements sent to players | vanilla tabs untouched |
| mob attributes at spawn | only where the design file sets a value for a vanilla mob |

## 9. Build order
Each step ends with a server test and a report; nothing is built ahead of your approval of this document.

1. **Stages:** the list, saving, commands, syncing; `divine_worldgen` reads it. **Done 2026-12-02** (`mods-src/divine_core`). Tested on the server: commands, a bad name refused, stages kept across a restart, an old world's stages carried over, `divine_worldgen` following every change, and a lock and unlock of Alex's Mobs (0 while locked, 9 after, 9 in its own world). Not tested yet: the client receiving the list (nothing uses it until step 3).
2. **Triggers:** hidden advancements; first version of the generator. **Done 2026-12-02.** `tools\progression.ps1` turns a design file into `config/divine_core.json` and a map; the core writes one hidden advancement per stage into a datapack of its own. Triggers: kill, enter a dimension, biome or structure, obtain an item, an existing advancement, any vanilla criterion, with "any" and "all". Tested on the server with `docs/progression/test-design.yaml`: all six triggers load; a kill by id and by tag fires its stage; a stage that fires early waits and opens with the one it requires; its commands run; "all" needs every part; lock and fire again; waiting triggers survive a restart; a broken design is refused with every error listed. **Not tested: a real player's kill reaching the core** (the server test checks each trigger with the game's own matching, but Forge gives no advancements to stand-in players); to check in the dev client.
3. **Recipes** absent, with JEI/EMI and the recipe book following. **Built 2026-12-02; client side verified 2026-12-05** (automated client tests, small set and old instance; the owner's playtest in the old instance with 65 mods behind one kill). The design gives each stage what it opens (`opens:` whole mods, ids, patterns with `*`, `#tags`; `always:` for exceptions; the most specific rule wins). The server's recipe list holds only recipes that exist: a recipe is absent when its id, what it makes, or an ingredient that can only be locked items belongs to a closed stage. Rebuilt once per stage change (5 to 35 ms for 1,258 recipes) and after each datapack reload, then sent to clients as a reload sends it. Tested on the server with Alex's Mobs: 130 of 1,258 recipes absent while the stage is closed, all back when it opens, absent again after `/reload`; a mod, an id, a pattern and a tag each lock what they should; `always` wins over the mod and the tag; a smithing recipe needing a locked item is absent. A JEI plugin takes locked items out of JEI's list. **To check in the dev client:** JEI and the recipe book follow; a crafting table refuses nothing visibly (the recipe just isn't there). EMI: not done (the pack hasn't chosen between JEI and EMI). **Owner's playtest 2026-12-02:** the real kill opened the stage, JEI and the crafting table followed, the mobs appeared. Two problems found and fixed the same day: (1) potions, tipped arrows and enchanted books of a locked mod stayed in JEI, because they are vanilla items carrying a locked potion or enchantment: a stack is now judged by what it carries too, and potion brewing recipes (vanilla's list and Forge's) are absent like other recipes (18 of 73 in the test); (2) a recipe missing from the vanilla recipe book after its stage opened, because vanilla adds a recipe to the book once, when the player first holds an ingredient, and it didn't exist then: players now get the recipes of advancements they already earned when those recipes come to exist, and at login. Both fixes pass on the server; to re-check in the client. **Made general the next day (2026-12-03), for a heavily modded pack** (the owner: "it will be highly modded so I want to cover those cases", with Just Enough Resources, Breeding, Professions and Effect Descriptions planned): (a) a stack is judged by anything its data names by id, not only potions and enchantments: trims, paintings, goat horns, a mod's spell scrolls or tool materials, and one variant can be given to a stage on its own; (b) a brewing recipe written as a mod's own code is tried once with every item and potion to learn what it takes and gives; (c) the JEI plugin checks every kind of thing JEI lists (fluids, effects, mods' own kinds) and every page of every category, by what its slots show and by what the page is about (a mob, a profession), without naming any add-on. Built; the server tests still pass; **the JEI side is unverified until the owner's next run** (it can't be run on the server). Known limit: text a page writes among things that exist (one locked enchantment in a list). **Still open, for step 4:** locked enchantments can still come from the enchanting table, loot and villagers. Unverified assumption: modded machines that keep their own copy of the recipe list may not notice a stage change until a reload.
4. **Loot, trades and enchantments,** each by taking locked entries out of what the game picks from (D-033); then loot rules by stage.
5. **Attributes:** mobs, then items.
6. **Rates by stage** in `divine_worldgen`: spawn weights, structure spacing, ore amounts.
7. **The checker,** with the leak check.
8. **Advancement tabs** of locked mods hidden.

To verify while building (assumed, not yet tested): that JEI and EMI refresh on their own when the server sends a new recipe list, and that machines from the big tech and magic mods read recipes through the game's recipe list.

## Open: the pause when a stage opens (the recipe viewer's restart)
> **Closed 2026-12-05 by D-034** (the quiet viewer): 4.2 s became about 0.1 s in the old instance. The full comparison is `docs/archive/core-recipe-viewer-options.md`, the round's worklog `docs/archive/2026-12-05-big-stages.md`. What follows is kept as written while it was open.

**All the options, with how they work, their limitations and consequences: `docs/archive/core-recipe-viewer-options.md`** (2026-12-05). The notes below are the earlier, shorter version.

Left open by the owner on 2026-12-04 ("it's still noticeable ... leave it as open").

**Measured** in his client (JEI 15.20, Alex's Mobs, JER, JEP, JEED; about 3,200 pages), at the moment a stage opens:
| Part | Time | Grows with the mod list? |
|---|---:|---|
| The server rebuilds its recipe list | 5 to 7 ms for 1,274 recipes | yes, in proportion: about 5 microseconds a recipe |
| JEI restarts, because it received a new recipe list | 393 ms | **yes, and this is the pause that is felt.** It is JEI rebuilding every category of every mod |
| Our look at JEI's pages | 138 ms of work | yes, but it is done 3 ms per tick in the background, so it only takes longer, it isn't felt |

At world join JEI's start took 4.4 s, 3.1 s of it Just Enough Resources building its own pages (with or without our mod).

**Not known:** how long JEI's restart takes with the full mod list. To measure as soon as a large set is in the pack.

**Options, compared (2026-12-04):**
| | What changes | Stage-opening pause | Downsides |
|---|---|---|---|
| A. As built | the client gets the new recipe list at once, JEI restarts | JEI's restart, whenever the stage opens (often mid-fight) | the pause |
| B. Delay the update to a calm moment | the server is right at once; each client gets the new list when the player next opens a screen (inventory, crafting table, chest), or at once if one is open | the same restart, but at the moment a screen opens, not mid-fight | none to the principles; a first screen opening after an unlock is slower |
| C. Everything sent from the start, hidden by JEI | clients hold every recipe; JEI hides locked ones and reveals them | none | breaks "prevent, don't block" on the client; other screens that list recipes on their own (another viewer, a guide book, a machine's hint) can show locked recipes; a mod that previews crafting on the client could show a result the server then refuses; every mod category's pages must be looked at again (in the background), and until that finishes after joining they are visible |

**A real number for a large pack (2026-12-04).** The old instance's own logs (JEI 15.20, growing to about 180 jars) record 110 JEI starts: mostly 2 to 6 s, the longest 14.7 s; with the final mod set, 8 to 11 s for the first start of a session and 2 to 3 s for the others. So with a pack of that size, option A would freeze the game for seconds at each stage opening, and B would move those seconds to the next screen opened. Only an option without a restart stays instant as the pack grows.

**D. C without its leaks (the one to try first).** The game's recipe list on the client stays filtered, as now, so other screens, guide books and crafting previews only ever see what exists. JEI alone is shown everything: the full list is kept aside on the client and put in place only while JEI builds itself, then taken out again; JEI hides the locked recipes and reveals a stage's recipes when it opens, with no restart. Recipes that are the game's own are judged directly (about 5 microseconds each), so that part is done at once when JEI starts; only pages a mod wraps in its own objects need the slower look, in the background. Prices: the locked recipes' data is present on the client (never shown); the swap depends on JEI building itself in one go, which holds for JEI 15.20 and must be re-checked for any other version; it needs the automated client test to be trusted.

## Answers from the owner (2026-12-02)
1. **Whole mod by default,** with single items, structures, ores, mobs and so on placed independently of their mod where the design needs it.
2. **A locked item that slips through** stays usable; the leak is recorded.
3. **Mob attributes are fixed when the mob spawns.**
4. **Who owns rates and attributes: open, to brainstorm.** See the next section.
5. **Modded dimensions whose portal is made of vanilla materials are open from the start,** like the Nether. No portal patches.

## Rates and attributes: ours, existing mods, or both (open)
The owner's worry: attributes and generation rates are not easy, and mods already do them (In Control!, Structurify, Featurify, attribute mods, KubeJS), though perhaps not dynamically. Checked in their source on 2026-12-02 (read, not tested in game):

| Job | Existing mod | What it does, and its limits | Ours |
|---|---|---|---|
| Mob attributes at spawn | **In Control!** | health, damage, speed, armour, toughness, attack speed, follow range, knockback: set, multiply or add, by mob, mod, dimension, biome and more. **It is dynamic:** it has world-wide "phases", switched by a command or by its own events (a mob killed), and rules can depend on a phase. It evaluates its rules on every spawn | the same mechanism (attribute changes when the mob spawns); a small amount of code |
| Mob attributes, fixed | **AttributeSetter** | default attributes of mobs and items from datapack files; server side. Not by stage | covered by the row above |
| | **Custom Entity Attributes** | by dimension, biome, time. On Forge it needs a Fabric compatibility layer: not for us | |
| Mob spawning | **In Control!** | allows or denies a spawn after the game has picked the mob, which wastes the pick: the "empty world" problem measured in `docs/systems/worldgen.md`. It can also add spawns with its own spawner. No spawn weights | already better: lists are rebuilt before the pick. Weights by stage are a small extension |
| Structure spacing | **Structurify** | spacing, separation, biomes, flatness and overlap checks per structure set, with an in-game screen. Mature: it carries special handling for mods with their own placement (Cataclysm, Repurposed Structures, YUNG's, Structure Gel, Lithostitched). **Pack-wide and fixed:** not by dimension, not by stage | spacing by stage and dimension for ordinary structures is easy; matching its special cases is a long tail and not worth redoing |
| Features and ores | **Featurify** | early development: switches features and biomes on or off and edits their biome lists. **No amounts** | on and off is done; amounts by stage are a medium job (new land only) |
| Loot | KubeJS with LootJS | scripts; can check a condition at each roll | one filter plus rules by stage |

What this suggests:
- **Fixed, pack-wide tuning can stay with existing mods** where they are mature: Structurify for structure spacing.
- **Anything that depends on the stage or the dimension is ours,** except possibly mob attributes, where In Control! already has stages of its own ("phases") that our core could switch with one command per unlock.
- **A fair test instead of a guess:** build our attribute step, set up the same rule in In Control!, and compare the values on spawned mobs and the cost per spawn. The owner picks with the result.
