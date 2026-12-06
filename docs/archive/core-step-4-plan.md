> **ARCHIVED 2026-12-05. Not current.** The plan as approved (D-036); built the same day. How step 4 works now: `docs/archive/2026-12-06-core.md`, section 7.1; what was read, tried and measured: `docs/archive/2026-12-05-core-step-4.md`.

# `divine_core` step 4: loot, trades and enchantments (plan)

> **Status:** plan, **approved by the owner 2026-12-05 with his answers (section 10); not built yet** · **Written:** 2026-12-05
> **Scope:** how content of a closed stage is kept out of loot, villager trades and enchanting, the hard cases, the tests, the cost limits, and the questions for the owner.
> **Read when:** approving or building step 4. Once built, its content is folded into `docs/archive/2026-12-06-core.md` and this file moves to `docs/archive/`.
> **Rules it follows:** D-031 (the player never notices a lock), D-033 (prevent, don't block), D-032 (vanilla stays vanilla), and `docs/workflow.md` part 2 (E-01 to E-08, T-01 to T-10).

What each statement below rests on is marked: **[code]** read in the game's or Forge's code, **[scan]** found by scanning the old instance's 173 mod jars (`.cache/step4/scan.tsv`), **[assumed]** not verified yet.

## 1. The idea in one paragraph
Loot, trades and enchantments are each a choice the game makes from a set. For each, the mod finds the set, takes out what belongs to a closed stage, and lets the game choose from what is left, exactly as it would if the locked things weren't installed. The sets are rebuilt when the world loads and when a stage changes; killing a mob, opening a chest, trading or enchanting costs nothing extra. Where a mod adds things from its own code after the choice, there is no set to take from: those get an invisible safety net, and every catch is recorded so the source can be looked at.

## 2. Loot

### Where the set is
- **Loot tables.** Every chest, mob drop, block drop, fishing catch, archaeology find, piglin barter, cat gift and sniffer dig is a loot table: pools, each with weighted entries. The game expands a pool's entries into candidates and picks by weight **[code: `LootPool.addRandomItem`]**. The old instance's mods ship **9,016 loot tables** **[scan]**.
- **Tables changed in code at load.** Forge fires an event for each table as it loads, and some mods add pools to vanilla's tables there (Ice and Fire, Galosphere, Illager Invasion, Dungeon Now Loading, and libraries others use: PuzzlesLib, Zeta, Moonlight, Architectury) **[scan]**. The result is still an ordinary table **[code: `ForgeHooks.loadLootTable`]**.
- **Global loot modifiers.** Forge's second mechanism: a list of modifiers, each a piece of a mod's code that changes the items *after* the roll **[code: `ForgeHooks.modifyLoot`, `LootModifierManager`]**. 72 modifier files in 12 mods (Aether and its add-ons, Alex's Mobs, End Remastered, Twilight Forest, Unusual Fish, Critters and Companions, Rediscovered, Void Totem, Biomes We've Gone) **[scan]**.
- **Drops added in code** at the moment a mob dies (Aether, Alex's Mobs, Blue Skies, Ice and Fire, Curios, FTB Quests, KubeJS, Zeta, PuzzlesLib) **[scan]**.

### What is built
| Set | How locked things leave it | When |
|---|---|---|
| A vanilla table a locked mod replaced | vanilla's own version (or the next open mod's) is in place while the mod is locked (answer 1) | world load, `/reload`, stage change |
| A loot table's entries | each table is judged entry by entry after every mod has finished changing it; a filtered copy of each pool's entry list is put in place, the full one kept aside. An entry leaves when the item it gives, or what its functions put on that item (a potion, an enchantment, a map to a structure), belongs to a closed stage. The remaining entries share the weight | world load, `/reload`, stage change |
| A tag entry ("any item of this tag") | the tag's locked items are skipped when the entry is expanded, by a lookup in the remembered set | at the roll, a lookup per item |
| A table of a locked mod | nothing to do: its mobs don't spawn and its structures don't generate | |
| The modifier list | a modifier that belongs to a locked mod is taken out of the list, so it never runs | world load, `/reload`, stage change |

- **Chests are as full as in vanilla:** a pool rolls the same number of times; only what it can land on changes. A pool with nothing left gives nothing, which is what the same world without that mod would give.
- **A chest generated before a stage and opened after it** gets the loot of the moment it is opened: vanilla stores only the table's name in an unopened chest **[code]**. Opened chests keep what they had.
- What each entry waits for is worked out once (E-03) and remembered until the rules, the tags or the datapacks change.

### Safety nets (invisible, each catch recorded)
| Where | Why there is no set |
|---|---|
| The items a roll produced, after the modifiers ran | a modifier of an *unlocked* mod adding a locked item |
| The drops of a mob, just before they appear | drops added in code |
| What a mob wears and holds when it spawns | equipment given in code |

## 3. Trades

### Where the set is
- **Villagers:** for each profession and level, a list of possible trades; at each level the villager picks two at random from it **[code: `VillagerTrades.TRADES`, `AbstractVillager.addOffersFromItemListings`]**. Forge builds these lists once, when the server is about to start, from vanilla's plus what every mod adds through its event **[code: `VillagerTradingManager`]**. 15 mods add trades this way (several are libraries other mods use) **[scan]**.
- **The wandering trader:** two lists (ordinary and rare), built the same way **[code]**.
- A possible trade is a small piece of code that makes an offer when asked; it carries no label **[code: `ItemListing.getOffer`]**.

### What is built
- After Forge has built the lists, each possible trade is judged once: first by reading what it holds (vanilla's trade kinds keep their item in a field **[code]**; a mod's own are searched the same way the JEI pages are, for items, stacks, potions and enchantments), and, where that tells nothing, by asking it once for an offer with a stand-in villager. A trade that sells or asks for something locked is locked.
- Each list gets a filtered copy; the full one is kept aside. Swapped at a stage change.
- **Never asked for an offer:** the map trades. Making one searches the world for a structure **[code: `TreasureMapForEmeralds`]**. They are judged by the structures they point to; a map to locked structures leaves the list.
- **Existing villagers keep their trades.** A newly possible trade is picked up when a villager next gains a level, and by new villagers, as in vanilla (the owner's answer, 2026-12-02).

## 4. Enchantments

### Where the set is
The game builds the set of enchantments to pick from in three places, each time from the full list of enchantments installed **[code]**:
1. the enchanting table, enchanted loot and enchanted items in trades (`EnchantmentHelper.getAvailableEnchantmentResults`);
2. loot that gets one random enchantment (`EnchantRandomlyFunction`), which can also carry an explicit list;
3. the librarian's enchanted book (`EnchantBookForEmeralds`).

### What is built
- At each of the three places, locked enchantments are left out of the set before the pick. The check is a lookup in a remembered set.
- An explicit list in a loot function is filtered when its table is (section 2); if nothing is left, the entry leaves.
- Enchanted books and items already in the world are untouched. Combining at an anvil needs the book, which doesn't exist.

## 5. Hard cases, named up front
| Case | Mods in the old instance | What happens | Open? |
|---|---|---|---|
| **A locked mod replaced one of vanilla's tables** with its own version | 52 vanilla tables replaced: Incendium 21, Quark 17, Born in Chaos 7, Dungeon Now Loading 3, four mods 1 each **[scan]** | **decided (answer 1):** while the mod is locked the table is vanilla's own version (or the next open mod's), read from the data stack without the locked mod, the way `divine_worldgen` does for worldgen files. It is put in place when the world loads, before anyone can play, so from the player's side the table is vanilla's from the start and becomes the mod's when its stage opens | no |
| **A modifier that reads another table** and adds its result | End Remastered (17 files), probably the Aether family **[scan; one file read]** | the modifier leaves the list with its mod. If its mod is open but the table it reads has locked items, that table is filtered like any other | no |
| **A modifier of an open mod that adds a locked item in code** | unknown until run | the net after the roll catches it; recorded | no |
| **Goblin Traders: its own trade system** from its own data files (9 files), not villagers' **[scan]** | not covered by section 3. To read: how it picks; then its lists get the same treatment through one hook aimed at it, or it is left to the net | **to read before building** |
| **Mods with their own merchants** | Ice and Fire (35 references to trade classes: snow villagers, myrmex), Blue Skies (16), Quark (23), Rediscovered (16) **[scan]** | if they register through Forge's event they are covered; if they keep lists of their own, each needs a look | **to read before building** |
| **Trades added by script** | MoreJS, KubeJS **[scan]** | they go through Forge's lists, so they are covered **[assumed]** | check |
| **Treasure bags and loot given by a difficulty mod** | Majrusz's Progressive Difficulty **[scan]** | ordinary tables are covered; anything given in code goes to the net | check |
| **Enchantment mods with their own picking** | none found: Easy Magic changes the table's screen, not the picking **[assumed]** | | check |
| **Fabric mods through Sinytra Connector** | BetterEnd, BetterNether, Frostiful, Wetlands | their tables are ordinary data; trades through Fabric's own API are translated by Connector **[assumed]** | check |

## 6. Tests, written before the code (T-08)
The test player gains what it needs to act as a player would, on the headless server:

| Test | What the test player does | Fails if |
|---|---|---|
| Chest loot | rolls a table many times (vanilla's own chests, and tables of open mods) | any locked item appears; or the average number of stacks per roll differs from the same table in a world **without the locked mods installed** (the yardstick, as for spawns) |
| Mob drops | kills many of a mob with the game's own death path | any locked item among the drops |
| Fishing, bartering, archaeology, gifts | rolls each table | any locked item |
| Villager trades | raises many villagers of each profession through every level | any locked item bought or sold; or a level with fewer trades than in the yardstick world |
| Wandering trader | spawns many | any locked item |
| Enchanting | asks the table's choice for many items and levels; reads the books librarians and loot give | any locked enchantment |
| Stage opens | the same tests after the stage | the locked things do **not** appear with the frequency of the no-rules world |
| The nets | reads the record of catches | a catch in a case this plan says is covered by a set |

All on the large pack (T-02), with one mod locked and with 65 locked (T-03).

## 7. Cost limits, set before building (measured on the old instance; if one can't be met the owner hears before it is worked around)
| Moment | Limit |
|---|---|
| World load, added by step 4 (9,000 tables, every trade, every enchantment judged once) | 1 s |
| A stage opening, added on the server | 0.1 s |
| A `/reload`, added | 1 s |
| Per loot roll, per trade pick, per enchanting pick | lookups only: no measurable change against the no-rules world |
| On the player's computer | nothing: all of step 4 is on the server |

## 8. What it changes in vanilla (D-032)
- Nothing by default: vanilla's items, trades and enchantments aren't locked unless the design file names them.
- If the design locks a vanilla item, chests, drops and trades that gave it stop giving it until its stage, and the rest of each pool takes its share.
- While a mod that replaced a vanilla table is locked, that table is vanilla's own (answer 1).

## 9. Order of work
1. The tests and the test player's new abilities; run them on today's build to record what leaks now (the baseline).
2. Loot tables: entries, tag entries, the modifier list, the three nets.
3. Trades: villagers and the wandering trader; then the mods with their own merchants, read one by one.
4. Enchantments: the three places.
5. Measure against section 7 on the large pack; fold the result into `docs/archive/2026-12-06-core.md`; a worklog.

## 10. The owner's answers (2026-12-05)
1. **A locked mod that replaced a vanilla table:** the table is vanilla's until the mod's stage opens ("it should always be vanilla in the first place unless the stage is unlocked"). Technically the game reads the mod's version at start-up, so our mod puts vanilla's in place at world load; a player never sees the mod's version before its stage.
2. **A chest generated before a stage and opened after it gets the later loot,** as vanilla stores chests (only the table's name until opened). The owner is fine with either; this is the one chosen, with no extra work. The alternative, not built: fix a chest's loot by the era of its chunk.
3. **A mob given a locked item as equipment by another mod's code spawns without it.** No vanilla replacement.
4. **Step 4 builds absence only:** locked things are not in loot, trades or enchanting. *Changing* loot as the game advances (adding, removing or replacing entries, rarity by stage) is not part of this step; it belongs with rates and attributes, a separate task the owner has not designed yet (`docs/archive/2026-12-06-core.md`, section 9).
