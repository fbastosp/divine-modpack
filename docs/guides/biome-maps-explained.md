# Biome maps explained: how the game places biomes, how mods add theirs, and what our options do with that

> **Status:** current · **Written:** 2026-12-13, for the owner, in plain words · **Updated:** 2026-12-14 (the lists built: section 3) · **Scope:** an explanation, not a specification.
> **Read when:** deciding how the pack controls how common biomes are. The technical record (what is built, measured and limited) is `docs/systems/worldgen.md`, section 18; open work is `docs/backlog.md`.
> **How sure each part is:** vanilla, TerraBlender, Blueprint, BCLib and Foolish were read in their code and measured on test servers (section 18.1, 18.7 of `worldgen.md`). What is built since 2026-12-14 (section 3) is tested by `tools\biome-test.ps1` (`worldgen.md`, section 18). "Option 2" stays a proposal: nothing of it is built.

## 1. How vanilla decides the biome of a place

**The game does not draw a map of biomes.** It draws a few maps of *numbers*, and looks the biome up from the numbers.

1. **Six readings for every place.** Each comes from a smooth random pattern laid over the whole world:

   | Reading | In plain words | What it mostly decides |
   |---|---|---|
   | Temperature | cold to hot | snowy, temperate or desert-like biomes |
   | Humidity | dry to wet | desert against jungle, plains against forest |
   | Continentalness | far out at sea to deep inland | ocean, coast or land |
   | Erosion | rugged to flat | mountains against plains |
   | Weirdness | (a wavy pattern) | rivers and valleys (where it is near zero), peaks, and the odd variants of biomes |
   | Depth | at the surface to deep below | cave biomes against surface biomes |

2. **One list.** The dimension holds a long list of entries of the form *"when the readings are in this range: this biome"*. Vanilla's overworld list has about 7,600 entries for about 50 biomes: one biome appears many times, once for each slice of terrain it belongs on.

3. **The lookup.** For a place, the game takes its six readings and picks the entry that fits them best. That entry's biome is the biome of the place.

Three things follow, and they explain most of what we ran into:

- **There are no weights.** No biome has a "how common" number. A biome is as common as the range of readings its entries cover, and as common as those readings are in the world.
- **The ground and the biome come from the same readings.** Continentalness, erosion and weirdness also shape the terrain. That is why a river biome lies in a river bed and a peak biome on a peak: both come from the same numbers.
- **A biome's patch is not a thing the game knows.** A "patch" is just all the neighbouring places whose readings happen to fall in the same biome's ranges. The game never draws its outline; it only answers place by place.

### 1.1 The lookup has no candidates and no dice
A question that comes up naturally: several entries hold the same biome, so doesn't an entry sometimes have several candidates, and how does the game choose without weights?

- **One entry, one biome.** An entry says "these six ranges: this one biome". No entry offers a choice.
- **The entries tile the readings without overlapping.** Vanilla builds its list like a grid. It splits temperature into 5 bands and humidity into 5 bands, and for each kind of terrain (coast, near inland, far inland, valleys, low and high slopes, peaks) it fills a 5 by 5 table with one biome per cell. A place's readings fall inside exactly one cell.
- **So there is one answer, and nothing random.** The game takes the entry nearest the place's readings (zero when the readings are inside its ranges). It finds it with a search tree rather than by measuring every entry, which matters only when two entries are exactly as near: a tie, settled as section 2.4 tells. (Corrected 2026-12-13: this line said "the one earlier in the list wins"; that is true only of a lookup the game keeps for testing, not of the one it plays with.)
- **The same biome is in many entries** only because it belongs in many cells of those tables, not because it competes with others inside one entry.

Where vanilla's variety comes from, then: from the readings changing as you walk. Temperature and humidity change slowly, so you cross from one cell of a table to the next (plains, forest, taiga); weirdness flips some cells to their variant (forest to flower forest, plains to sunflower plains). A biome is common because its cells cover a wide range of readings, or readings that occur often.

**Why not put weights inside the list?** It is the natural idea. Two things stop it: it would only reach the mods that use the list (regions, slices and BCLib place biomes through their own layers, section 2), and the game reads an entry as one biome, so several weighted biomes in an entry means changing the lookup itself, which other mods replace or wrap when the server starts (Foolish does).

### 1.2 Cave biomes: the same list, told apart by depth
Cave biomes have no list of their own. **The game decides a biome for every small cube of the world, at every height,** not one per column. Five of the six readings are the same all the way down a column; only **depth** changes: about 0 at the surface, rising to about 1 near the bottom of the world. Every entry of the list says which depth it is for:

| Kind of entry | Depth it is listed at |
|---|---|
| A surface biome (plains, forest ...) | twice: at depth 0, and again at depth 1 |
| A cave biome (lush caves, dripstone caves) | the range 0.2 to 0.9 |
| The deep dark | about 1.1, the very bottom |

Digging straight down from a forest, with the other five readings unchanged:
1. **At the surface (depth 0)** the forest entry fits exactly: forest.
2. **A little down (depth 0.3)** the forest's two entries, at 0 and at 1, both miss by a little. If the place is humid enough for lush caves, that entry holds depth 0.3 exactly and fits better: **lush caves**. If no cave biome's other readings fit here, forest is still the nearest entry: **forest, underground**.
3. **Near the bottom (depth 1)** the forest's second entry fits exactly again, unless the deep dark's conditions are met.

That is why most caves are simply "forest" or "plains" underground, and cave biomes appear only where their own conditions are met (humidity for lush caves, far inland for dripstone). A mod that adds a cave biome (Galosphere) adds entries of this same sort; they win underground where their conditions are met, without removing anything (section 2.3).

This is also where the surface fault of the playtest of 2026-12-13 came from: a cave biome is meant to win only underground, by depth; our replacement worked an answer out deep in a column, where a cave biome fitted, and used it again at the surface.

## 2. How mods add biomes: four ways

Some mods **add to** vanilla's list, some **replace** it, and some **put another layer on top** of the lookup. This is the answer to "do they change how the map is built, or simply add to it": it depends on the mod.

| Way | Mods we met | What it does to vanilla's system | Changes how the map is built? |
|---|---|---|---|
| **A. Its own list in vanilla's place** | Terralith (a datapack inside a mod) | Throws away vanilla's overworld list and supplies its own: about 1,700 entries for about 150 biomes (its own and vanilla's). The lookup itself is unchanged. | No: same lookup, another list |
| **B. A few entries added to the list** | Foolish, and every mod made with MCreator; Galosphere | When the server starts, copies whatever list the dimension has and adds a handful of entries for its own biomes. | No: same lookup, a slightly longer list |
| **C. Regions or slices laid over the lookup** | TerraBlender (Biomes O' Plenty, Biomes We've Gone, Regions Unexplored), Blueprint (Atmospheric, Environmental, The Outer End) | Cuts the world into large cells. Each cell is given to one mod by a weighted draw. In a mod's cell the lookup uses *that mod's* list (usually vanilla's layout with some places swapped for its biomes); in the other cells, the normal list. | Yes: a layer above the lookup chooses *which list* to look in |
| **D. A whole map of its own** | BCLib (BetterNether, BetterEnd) | Replaces the Nether's and the End's biome map completely: cells, each drawing one biome by a chance per biome. No climate readings at all. | Yes: the lookup is gone |

What each way means in practice:

- **A (Terralith).** Its biomes are spread through the list like vanilla's. Nothing marks them as "Terralith's region": they are simply entries. Terralith also ships its own terrain, tied to the same readings, so its dramatic biomes sit on ground shaped for them.
- **B (Foolish).** It adds entries on top of the ones that are there, removing none (section 2.3), so how much land it gets depends on which entries it happens to overlap and beat. Measured: alone on vanilla's list it holds 5.6% of the overworld (read from the sky in a scan); under Terralith's list, about 1% of the ground, won in ties (section 2.4; an earlier line here said 0.00%, read from the sky, where Terralith's entries win outright). Nothing about Foolish changed between those: the lists and terrain around it did, and so did how the place was asked.
- **C (TerraBlender, Blueprint).** These are the only ones with real weights, but the weight is on the *mod's cells*, not on biomes. A mod's cell holds its biomes only where the climate suits them, and vanilla biomes elsewhere, so the land a mod gets is well below its share of cells (Biomes We've Gone: 35% of the cells, 9% to 12% of the land).
- **D (BCLib).** The one true weighted draw per biome, but only in the Nether and the End, and only for biomes that go through that library.

**Tectonic** adds no biomes. It reshapes the terrain's readings (continents, mountains, rivers). Because the biome lookup reads the same numbers, changing the terrain also moves where every biome lands, which is why Foolish came and went with it.

**The lesson of these four ways:** there is no single place where "how common is this biome" lives. Each way stores it differently or not at all, and a mod made tomorrow may use a fifth.

### 2.1 TerraBlender and Blueprint, step by step
The short version is right: **the readings and the lookup are still there; what changes from cell to cell is which list the lookup uses.**

**Two words that are easy to mix up.** A **cell** is a place: the world is cut into a grid of large squares (about 512 blocks across), and that grid is the only "where". A **region is not a place: it is a list**, a complete "these readings: this biome" list that belongs to a mod (TerraBlender's name for it misleads). Each cell of the grid picks one list, and the lookup inside that cell uses it. **A region's weight is how likely a cell is to pick that list, and nothing more.**

An example with three lists: vanilla's (weight 10), Biomes We've Gone's three (2 each: 6), Quark's (1). A cell picks vanilla's 10 times in 17 (59%), Biomes We've Gone's 6 in 17 (35%), Quark's 1 in 17 (6%). A small piece of the world, one letter a cell, each drawn once from the seed:

```
V B V V B
B V V Q V
V V B V B
```

In a **B** cell the game reads a place's six numbers as always and looks them up in Biomes We've Gone's list. That list is mostly a copy of vanilla's with some entries swapped ("warm and wet inland: jungle" becomes "jacaranda jungle"); where nothing was swapped, the place gets the vanilla biome it would have had anyway. So the weight decides how many cells are **B**, never how much of one biome there is, and a **B** cell is not full of the mod's biomes. Switching a biome off undoes that one swap: the cell still uses the mod's list, with the vanilla biome back in that entry.

**TerraBlender** (Biomes O' Plenty, Biomes We've Gone, Regions Unexplored, Quark):
1. Each mod registers one or more **regions**. A region is a whole list of its own, plus a weight. Usually it is vanilla's layout with some cells of the tables swapped for the mod's biomes (a mod's "forest" where vanilla has forest, and so on). "Region 0" is the dimension's normal list (vanilla's, or Terralith's when Terralith is installed), with its own weight.
2. The world is cut into large cells (about 512 blocks across by default; a setting doubles or halves it). Each cell is given to one region by a weighted draw fixed by the seed.
3. For a place: find its cell, take that cell's region, and do the normal lookup **in that region's list** with the place's six readings.
4. Where a region's list has nothing for a kind of place (a mod that adds no oceans), it falls back to region 0.

What follows from that:
- The terrain doesn't change at a cell's edge: the readings are the same on both sides. Only the list changes, so a forest may turn into a mod's forest across an invisible line.
- A mod's weight is its chance of getting a **cell**, not land for its biomes. Inside its cell most places still get vanilla biomes, because the region is mostly vanilla's layout. Measured: Biomes We've Gone had 35% of the cells and 9% to 12% of the land.
- There is no weight for a single biome: inside a region, a biome's land is again "how much of the readings its entries cover".
- All regions weigh against each other. Adding a mod with regions thins every other mod's cells.

**Blueprint** (Atmospheric, Environmental, The Outer End, Endergetic):
1. Each mod ships **slices**: a slice is a small list (often one biome or one family: "rainforest", "dunes") with a weight and the dimensions it applies to. "The original map" is itself a slice, of weight 100.
2. The world is cut into cells (256 blocks by default). Each cell draws one slice by weight.
3. For a place in a mod's slice: if the place's readings fit one of the slice's entries, that biome; if they don't, the draw is made again among the other slices, until one fits or the original map answers.

What follows: a slice only shows where its climate fits, so its land is far below its share of the draw (measured: the mods' slices held 65% of the draws and 3.5% of the land). Blueprint wraps whatever map the dimension has, so it can sit on top of TerraBlender's regions, or of BCLib's map in the End.

**Both together** (the old instance): the place is first looked up through TerraBlender's regions, and Blueprint's slices may then put their biome over that answer. Two draws, one over the other, each with its own weights and cell sizes.

### 2.2 The settings these mods offer themselves, and what each really moves
Read from their settings files (2026-12-13). **None of them offers a weight per biome.** What they offer:

| Mod | File | What you can set |
|---|---|---|
| TerraBlender | `terrablender.toml` | the weight of vanilla's own region in the overworld and in the Nether (10 each); the size of the cells (2 to 6; 3 in the overworld, each step twice as wide) |
| Biomes We've Gone | `biomeswevegone/world_generation.json5` | **one** weight for all three of its regions together (8 by default; 2 in the old instance); each biome **on or off** |
| Biomes O' Plenty | `biomesoplenty/generation.toml`, `biome_toggles.json` | a weight for each of its regions: primary 10, secondary 8, rare 2 (overworld); 13 and 2 (Nether); each biome on or off |
| Regions Unexplored | `regions_unexplored/ru-common.toml`, `ru-primary-region.toml`, `ru-secondary-region.toml` | a weight for each of its regions: primary 11, secondary 8, rare 1, Nether 14; each biome on or off; and, behind a switch, **the tables of its regions themselves**: which biome sits in each climate slot ("cool and wet: boreal taiga") |

**How a region's weight works.** Every cell of the world draws one region; a region's chance is its weight over the sum of all weights. With vanilla at 10 and Biomes We've Gone at 2 for each of three regions (6 in all) and Quark at 1: Biomes We've Gone gets 6 of 17 cells, 35%. Measured: 35.3%.

What that does and doesn't give:
- **It moves a whole mod, not a biome.** Raising a region's weight gives the mod more cells; every biome of that region rises together, and every other mod's cells shrink.
- **More cells is not that much more land.** Inside its cell a region is mostly vanilla's layout with some slots swapped (section 2.1). Biomes We've Gone at 35% of the cells held 9% to 12% of the land.
- **"Rare" regions** (Biomes O' Plenty, Regions Unexplored) are how those mods make some biomes rare: they sit in a separate region with a small weight. It is the mod's own grouping; you can't move one biome from the common region to the rare one by a setting (except through Regions Unexplored's tables).
- **A biome switched off** leaves its slot to the vanilla biome of that slot (Biomes We've Gone's file says so). It is the mod's own "never", exact and without cut patches.
- **Regions Unexplored's tables** are the one place a single biome can be made commoner by a mod's own settings: write the same biome into more slots of a table. It is by climate slot (25 per table), only for that mod's regions, and its file warns that new biomes of later versions then have to be added by hand.
- **None of it reaches** Terralith, Foolish, vanilla's own biomes, Blueprint's or BCLib's mods; and each file has its own format.

Our retired approach of 2026-12-11 (section 5.1) turned exactly these weights, from one design file, per dimension and kept by the world.

### 2.3 Adding entries without replacing any (Foolish, Galosphere)
**Nothing is taken out of the list.** The mod puts more entries into it; every vanilla (or Terralith) entry stays. The new entries **overlap** the old ones: the same readings now fit two entries. What decides is the lookup's own rule, "the entry that fits best":

- **Where the new entry fits better than any old one, it wins.** This is how cave biomes work, vanilla's own and Galosphere's. Surface biomes are listed at depth 0 and again at depth 1; a cave biome is listed for the depths in between (0.2 to 0.9). Underground, a cave entry fits the depth exactly and the surface entries miss it, so the cave biome wins wherever its other readings fit too. No surface entry had to be removed. Galosphere's three cave biomes are entries of this sort, for chosen ranges of the readings (read in its code).
- **Where the new entry and an old one fit equally, it is a tie.** Foolish's entries are ordinary ranges at the surface (read in its code: darkened forest at temperature -0.15 to 0.3, humidity -0.7 to 0.3, well inland, erosion -0.5 to 0.8, weirdness 0.3 to 0.9; aspen forest at temperature -0.3 to 0.3, humidity -0.4 to 0.3, inland, erosion -0.5 to 0.1, any weirdness; each listed at depth 0 and at depth 1). The list's own entries already cover all of that, so a place there fits both exactly. Who wins is traced in section 2.4: the game's search, by the order it asks in, not anything a pack maker sets. Measured under Terralith's list (2026-12-13): 6.4% of the ground is such a tie, and Foolish wins 13% to 22% of it depending on how the place is asked: 0.8% to 1.4% of the ground, in patches, with no value of ours set. (Written here before: "no surface land at all under Terralith's list without Tectonic". That was a reading from the sky, where Terralith's entries reach a hair above depth 0 and win outright; in the land, at depth 0 and below, the tie is real.) Deep underground Foolish wins outright: Terralith lists its own surface biomes from depth -0.005 to 0 only, so below about half-way down Foolish's depth-1 entries are the nearest. **That deep land is an accident, not something Foolish offers** (the owner, 2026-12-13: "it only offers surface biomes"): MCreator lists each surface biome a second time at depth 1, copying vanilla's habit (vanilla lists every surface biome again deep down, so the rock under a forest counts as forest where no cave biome fits); Terralith has no such deep copies, so Foolish's claim the deep underground across its whole climate range, under Terralith's own plains, forests and highlands. Measured at y 31 with no values set: Foolish's two biomes on 0.53% of the map under Terralith, 1.52% with Tectonic too; they show as Foolish's biome in caves (F3, `/locate`, the mobs that spawn there, the biome's fog or music if it has any). The list trial, which edited the surface, left it in place (5.7, point 6).

So the honest answer to "to add entries, don't you have to replace vanilla's?": **no entry is replaced in the list, but in the world the added biome does take places that other biomes would have had,** and with this way neither the mod's author nor we choose how many. It is the least controllable of the four ways, and the one a filter or a library's dial can do least about.

### 2.4 Who wins a tie (read in the game's code and measured, 2026-12-13)
When two entries hold a place exactly as well (both contain the readings), nothing a mod or a pack maker sets decides it. The game's search does:

1. **The game doesn't check every entry.** It keeps the list as a search tree: entries grouped by their ranges, groups of groups, so a lookup looks at a few dozen entries instead of 1,700.
2. **It starts from its last answer.** Each of the game's threads remembers the entry it answered last. A new lookup starts with that entry as the one to beat and replaces it only with an entry that is **strictly** nearer. So on a tie, **the entry the same thread answered just before wins**, if it is one of the tied ones.
3. **Otherwise, the tree's order:** the first of the tied entries the search meets, which follows from how the game sorted the list into its tree (by the middles of the entries' ranges). No one chose it.
4. The game keeps a second, simple lookup that checks every entry in list order and keeps the first of a tie (**the earlier entry wins**), but only for its own testing; play never uses it.

**Terralith sidesteps most ties above the ground.** It lists its surface biomes for depth -0.005 to 0, a hair above vanilla's and mods' single value 0. Above the ground (depth below 0, which is where a reading from the sky is taken) Terralith's entry is strictly nearer than Foolish's, so it wins with no tie. **At the ground and below** (depth 0 and more) the two are exactly as near: a tie. That is why every reading from the sky (y 319) found no Foolish at the surface, and why it turned up in the land.

**Measured** (Terralith and Foolish, seed `divine`, the ground read at a point every 64 blocks over 32 km, no land made):
- **6.4% of the ground is a tie** (15,950 of 251,001 points), every tie between an entry of the list's own and one of Foolish's (forest against aspen forest, yellowstone against aspen forest, highlands against darkened forest ...).
- **Asked afresh** (each place right after a place no entry near it holds, so the tree's order decides): Foolish's entry wins at 2,152 of them (13%). It depends on the pair: aspen forest takes 36% of its ties with forest; where forest and both Foolish biomes tie, Foolish takes every one; darkened forest takes none of its ties with highlands.
- **Asked in a scan** (each place right after its neighbour, as our measure and a chunk ask): Foolish wins at 3,576 (22%), and **the two ways of asking give different biomes at 2,237 places**. Once a scan answers Foolish's large entry, the next place inside it keeps that answer even where a fresh search gives a river or a taiga.
- Where there is no tie, the game's search and a check of every entry agree at every one of the 251,001 points.

What follows: **in a tie zone the biome of a place depends on what the game asked just before.** A chunk asks its places in a fixed order (bottom to top, row by row) and starts afresh at the bottom, so the same chunk comes out the same each time it is made; but a single question about a place (`/locate`, a structure checking its biome, a mod's compass, our measures) can get the other tied biome. That is one way `/locate` and the land can disagree, with no mod of ours involved.

### 2.5 Tectonic: the same list, other readings
Tectonic adds **no biome and changes no list** (its jar holds no biome and no biome list; read 2026-12-13). It replaces the other half of the system: **where the readings come from, and how they become ground.**

- **The patterns behind the readings.** The game takes each reading from a smooth random pattern. Tectonic supplies its own patterns for how far inland a place is (continents), erosion and the ridges that make rivers and peaks, each at a scale of its own choosing (its settings: continents 0.13, erosion 0.25, ridges 0.25), and it also sets the scale of temperature and of humidity (0.25 each, with a multiplier and an offset). So the same place in the same seed has other numbers with Tectonic than without.
- **How the numbers become ground.** It replaces the rules that turn those readings into height: taller mountains (a vertical scale of 1.125), deeper oceans, wide rivers, islands, underground rivers, rolling hills.
- **The list is untouched.** The lookup then runs as always, with Tectonic's numbers, in whatever list is there (vanilla's, Terralith's, a region's).

What follows: **changing Tectonic moves every biome without touching any of them.** A biome's land is "how often its entries' readings occur", and Tectonic decides how often each reading occurs. That is why Foolish had surface land under Terralith's list with Tectonic and none without (section 2.3): the entries were the same, the numbers weren't. It also means a measurement of "how much land does this entry give" holds only for the terrain it was measured with: a copy with Tectonic and an overworld without it need measuring apart.

## 3. What we have built: the numbers go into each kind of map's own mechanism (2026-12-14)

> **Parked on 2026-12-18 (D-066): off unless a design says `biome_values: on`.** Off, our mod changes nothing about biomes: every map is as the pack makes it, as if the feature didn't exist (proved cell by cell: with it off, our mods leave every biome where a pack without them has it, except Blueprint's slices, which a separate fix of ours keeps in the same order at every start). What follows is how it works when it is on.

Since 2026-12-14 (D-061 to D-065) our mod works **inside** each kind of map, not on its answer. When a world is made, it reads your numbers for each dimension and turns them into what that kind of map is made of:

| Kind of map | What a number becomes |
|---|---|
| The dimension's own list (vanilla, Terralith, MCreator mods, Galosphere) | whole entries handed from one biome to another; no entry removed, no range changed |
| TerraBlender (Biomes We've Gone, Biomes O' Plenty ...) | the same, in the dimension's list and in each region's list, all measured together |
| BCLib (BetterNether, BetterEnd) | each biome's chance in its cells' draw |
| Blueprint (Atmospheric, Environmental ...) | each slice's weight |

The words you write (in the design file's `biomes:` part, per dimension or overworld copy):

- **`never`**: no land at all. Its entries go to the most alike biomes: the same climate (snowy with snowy, hot with hot, dry with dry), land with land (a land biome's place never becomes a river, an ocean or a shore, even when its tags say nothing: such a biome counts as land), the same kind first (a forest's land to a forest), then the nearest in the list by the ground's shape and the climate.
- **`times`**: a factor on what the pack gives: 2 is twice as much, 0.5 half. Commoner takes alike entries next to it; rarer hands away its entries farthest from its own middle, so it keeps its heart.
- **`land`**: a share of the ground in percent, for one biome; also one that has none today (it takes entries inside its own climate ranges, where its author put it).
- **`only`**: keep these (and vanilla's oceans, rivers and shores unless you name them out); every other biome's land goes to the most alike kept one, land to land (a desert in a copy of forests becomes forest, not beach). A cave biome with no kept cave biome at its depth is taken out: the land above reaches down, as in vanilla wherever no cave biome fits.
- **`heirs`**: your taste: where a biome's land goes, or who gives land to it first.

What it does by itself, with no number set, in a pack with a mod like Foolish (every MCreator biome mod): where such a mod's entries tie with the list's own, the list's own entry wins every time (so `/locate` and the land always agree), and the mod's biomes get back the land they had by luck, now by rule and in whole patches inside their own climate ranges; their deep copies leave a list that has none of its own (the caves under Terralith's land stop being Foolish's). In vanilla alone, with no number set, nothing changes.

What a number gives is measured when the world is made, with that world's own mods and terrain (Tectonic included), and kept by the world: a later version of the pack never redraws land not yet made of an existing world. `/divineworldgen biomes plan` shows, per number, what the pack gave, what you asked and what the world got, and where the land changed.

**How far a number goes** (the final runs, 2026-12-15). A biome made commoner grows only by what alike biomes can give, each keeping at least half its land, and only in whole entries. So a very large ask stops short: the whole of Biomes We've Gone made twice as common reached 1.37 times; its biomes decided first got their double and the last got nothing. And a biome whose land is one big entry can't give at all: with Biomes We've Gone installed each vanilla ocean is one entry, so a modded ocean can't grow from them. The plan says how far each number got. What to do about both is your choice (`docs/systems/worldgen.md`, 18.8, items 6 and 7). Your example asks for less than that, and every number in it landed, or came as near as the land allows (fragment jungle: 11.6% of the copy for 15.1% asked, all its alike biomes could give).

**The filter on the answer** (shares, built 2026-12-12) is deleted (D-062). Its limits were the ones you found by playing: it could only make a biome rarer, a biome the map never placed got nothing, patches were cut at the edges of its areas, and a number meant different things in different packs.

## 4. Option 2: a weighted draw per patch (proposed, not built)

**Your summary was close.** Corrected in one sentence: *Option 2 leaves the biome map alone, uses it only to know where each patch is and what kind of biome it holds, and then chooses which biome of that kind goes in the patch, by weights that you set.* The tags don't give the weights: the tags say which **kind** a biome is; the weights are yours.

Step by step:

1. **The map answers as always** (any of the four ways): "this place is vanilla forest".
2. **We read two things from that answer:** the outline of the patch this place belongs to, and the kind of the biome. Kinds come from the labels mods already put on their biomes (tags): forest, jungle, taiga, savanna, desert, badlands, mountain, swamp, ocean, river, beach, cave and so on.
3. **We gather the group:** every biome of that kind, from every installed mod, whichever way that mod adds biomes, and even if the map never placed it.
4. **We draw one biome for the whole patch,** by weight. A weight of 1 is normal, 3 is three times as likely, 0.1 is rare, 0 is never. The draw comes from the world's seed, so a world always gets the same result.

| | The filter (built) | Option 2 (proposed) |
|---|---|---|
| Uses the mods' map for | everything; it only removes | the patches' outlines and the kind of each |
| A number means | the part of the areas where a biome is allowed | how often it is drawn against others of its kind |
| More common | not possible | a weight above 1 |
| A biome the map never places | never appears | appears, by its weight |
| Decided for | an area of about 1 km | one patch |
| Cut patches | yes | no |
| Where a mod's biomes can be | only where its author's way put them | wherever a biome of the same kind is |
| What we must know of a biome | nothing | its kind |

**What it does not do.** It doesn't change the terrain, the size of patches or how much forest-kind land a world has: those stay the mods' (and Tectonic's, Terralith's). It re-deals the biomes over the patches that exist.

**What is uncertain, and would be answered by a trial before building:**
- **Kinds.** How many biomes of popular mods carry usable tags, and what to do with one that carries none or several.
- **Patches.** The game has no notion of a patch (section 1), so our mod must find a patch's outline itself, and cheaply. Very large patches (oceans) need a limit.
- **Biomes bound to their terrain.** A volcano or floating islands only make sense on the ground their mod shaped for them (way A). They need a "leave alone" list: never drawn elsewhere, their own patches never re-drawn.
- **Authors' intent.** A mod's biome will appear where its author's way would not have put it. That is the point of the option, and it is also the thing to be comfortable with.

### 4.1 Biome tags: what they are, who has them, and what about the ones that don't
**A tag is a named list of biomes**, kept in a small data file. `minecraft:is_forest` is a file listing every biome that counts as a forest. A tag changes nothing by itself: it is a label other things ask about. The game uses tags to decide where structures may start ("villages in `#has_structure/village_plains`"), which mobs or features follow which biomes, what music plays. Three families exist: the game's own (`minecraft:is_forest`, `is_jungle`, `is_taiga`, `is_ocean`, `is_river`, `is_beach`, `is_mountain`, `is_badlands`, `is_savanna` ...), Forge's (`forge:is_hot`, `is_cold`, `is_wet`, `is_dry`, `is_swamp`, `is_desert`, `is_plains`, `is_peak`, `is_cave` ...) and Fabric's (`c:` ...). **Any mod can add its own biomes to any tag,** and a biome can be in several.

**Nothing forces a mod to tag its biomes.** Mods that want vanilla's structures, mobs and other mods' features to treat their biomes properly do it; others don't.

**Counted from the jars** (2026-12-13; the old instance's mods plus the ones fetched for tests; a "kind" tag is one that says what sort of place a biome is, not "is in the overworld" or "has this structure"):

| Mod | Biomes | With a kind tag | Note |
|---|---:|---:|---|
| Terralith | 99 | 99 | |
| Biomes We've Gone | 54 | 54 | |
| Regions Unexplored | 71 | 69 | |
| Biomes O' Plenty | 69 | 65 | the 4 without are its End biomes |
| Atmospheric | 16 | 13 | |
| Environmental | 8 | 8 | |
| Incendium, Nullscape | 11 | 11 | |
| BetterEnd | 25 | 19 | the 6 without are cave biomes |
| Galosphere | 3 | 2 | |
| Foolish | 27 | 2 | most of its biomes are in its own dimension |
| The Outer End | 3 | 0 | |
| BetterNether | 22 | 0 in its files | its library may add tags in code: not checked |
| Mods with a dimension of their own (Aether and its add-ons, Twilight Forest, Blue Skies, the Undergarden, Prehistoric Fauna, Unearthed Journey, Rediscovered) | 130 | 0 | their biomes live in their own dimensions |
| Vanilla | about 64 | all | its tags are in the game itself |

So: **the mods that add biomes to the overworld are almost entirely tagged** (308 of 317 in the six above), mods of the Nether and the End partly, and mods with a dimension of their own not at all. How good the tags are as *kinds* (one biome with several, two mods meaning different things by "forest") is not looked at yet: that is what a trial would show.

**For a biome with no kind tag, the choices are:**
1. **Leave it alone:** it is never drawn into another patch, and its own patches are never re-drawn. It behaves as it does without our mod. The safe default, and right for a mod's own dimension.
2. **You give it a kind** in the design file ("this biome is a forest"). Exact, and a few lines for a mod like The Outer End.
3. **Work its kind out from where its mod puts it:** from its entries in a list where it has them (section 1), or from what the map shows around it. Automatic, but a guess.

A biome's kind can also be **set by you against its tags**, the same way, where a mod's tag is wrong for our purpose.

## 5. The three approaches side by side

### 5.1 Through each library's own dials (built 2026-12-11, retired 2026-12-12)
**How it worked.** Each way of adding biomes that has a dial got its dial turned from the design file. TerraBlender: the weight of a mod's regions (so its cells are drawn more or less often). Blueprint: the weight of a mod's slices. BCLib: the chance of each biome in its draw. A separate setting stretched temperature and humidity to make climate zones wider. You wrote a factor per mod (0.25, 3) and, for BCLib only, per biome.

| For | Against |
|---|---|
| Uses each mod's own mechanism, so the result is laid out exactly as that library would lay it out: no cut patches, nothing replaced by hand | **Three systems, not one** (and a fourth for climate), each behaving differently |
| Could make things **more common** as well as rarer | **Reaches only mods that use one of the three libraries.** Terralith, Foolish, datapacks and vanilla's own biomes had no dial at all |
| Single biomes worked exactly in the Nether and the End (BCLib) | Single biomes worked **only** there; in the overworld a factor was per mod |
| No cost while the game runs (the dials are set once) | A factor was a factor on a *draw of cells*, not on land: "a quarter" gave 17% where 9% was meant, and how far off depended on the mod |
| | A mod using a way we hadn't written code for was not reached: against "must work with mods we haven't met" |

### 5.2 A filter on the answer: shares (built 2026-12-12, deleted 2026-12-14: D-062)
**How it works.** Section 3: at the end, after any of the four ways has answered, a biome that isn't allowed in an area is swapped for a similar allowed one. A share from 0 to 1 per mod, per biome, per tag, or a whitelist.

| For | Against |
|---|---|
| **One rule for every mod and every way**, known or not, in every dimension and in copies | **Only removes.** Nothing can be made more common |
| A number lands close to what is asked: Terralith at 0.3 went from 23.6% of the map to 7.4% (7.1% asked) | **A biome the map doesn't place gets nothing** (Foolish at 0.02 in an overworld where it has no surface land) |
| Single biomes, tags and whitelists everywhere, not only where a library allows | **Cuts patches** at the edges of its areas: slivers and odd small pieces ("rarer, not smaller" was the aim) |
| Cheap: at most 2 ms on a chunk that takes 275 ms; nothing measurable with no shares set | The result still depends on what the mods' maps happen to produce, so the same number means different things in different packs |
| `/locate` and structures follow it | A rare mod is met as "all of it in one area, none in the next", which is not the same as "rare" |
| | Needed several repairs after playtests (cave biomes on the surface, micro biomes, a rare biome used as a replacement): the replacement is the fragile part |

### 5.3 A weighted draw per patch: Option 2 (proposed, not built, not tested)
**How it would work.** Section 4: the map is used only for each patch's outline and kind; one biome of that kind is drawn for the whole patch, by your weights, from every installed mod.

| For | Against |
|---|---|
| **One rule for every mod**, as the filter | **Not built or tried**: everything here is expected, nothing measured |
| **A number means what it says**: 3 is three times as often, 0.1 is rare, 0 is never | Needs each biome's **kind**. Most mods tag their biomes, but not all, and some carry several tags |
| **A biome can be given land the map never gave it** (Foolish at a small weight exists, rarely) | Needs our mod to find a **patch's outline**, which the game has no notion of: new, with a cost to measure; oceans and other huge patches need a limit |
| **Whole patches** by construction: nothing is cut | A mod's biome appears where its author's way would not have put it |
| A curated dimension is natural: high weights for what you want, 0 for what you don't | Biomes bound to their terrain (a volcano, floating islands) look wrong elsewhere: they need a "leave alone" list |
| | Doesn't change how much forest-kind or jungle-kind land a world has: a biome is drawn only into patches of its kind |
| | A larger build than the filter was |

### 5.4 The three in one table
| | Library dials | Filter (shares) | Weighted draw (Option 2) |
|---|---|---|---|
| State | retired | deleted (2026-12-14); the lists (5.5 to 5.8) built in their place | proposed, not built |
| Reaches | 3 libraries | everything | everything |
| Rarer | yes | yes | yes |
| More common | yes | no | yes |
| A biome with no land | no | no | yes |
| Single biomes in the overworld | no | yes | yes |
| Whole patches | yes | no | yes |
| A number means | a factor on a draw of cells | the part of the areas allowed | how often drawn, within a kind |
| Depends on the mods' maps for | everything | which biomes exist where | outlines and kinds only |
| Needs to know about a biome | which library it uses | nothing | its kind |

### 5.5 The owner's idea (2026-12-13): work in the lists themselves
**The idea.** Every way of adding biomes comes down to a lookup table of entries; so let our mod change the entries, instead of changing the answer afterwards (the filter, Option 2).

**How far the premise holds.**
- **True** for vanilla's list, a datapack's (Terralith), entries added to it (Foolish, Galosphere), **and for the inside** of TerraBlender's regions and Blueprint's slices: each of those is a list of entries.
- **Not the whole story for TerraBlender and Blueprint:** above their lists is the draw of cells that picks which list a cell uses (section 2.1). Entries don't decide that; the libraries' weights do.
- **False for BCLib** (the Nether and the End with BetterNether and BetterEnd): no readings and no list, a weighted draw of biomes per cell. And for a mod with a map of its own in its own dimension.
- Tectonic changes the readings, not the list: the same entries give other land.

**What editing entries can do** (not built; worked out from how the lookup works):

| Wish | In the list | How good |
|---|---|---|
| A biome never | every entry of it is handed to another biome | exact; the patch keeps its outline; nothing is cut; no cost while playing |
| A biome commoner | some entries of similar biomes are handed to it | exact and whole; which entries to hand over comes from the list itself: the neighbours in climate |
| A biome rarer | some of its entries are handed to others | whole patches; but in steps, one entry at a time: an entry is one slot of climate on one kind of terrain |
| A biome with no land gets some (Foolish) | it is given an entry that wins | yes |
| A whitelist | every entry of a biome not kept is handed to a kept one | yes |

**What speaks for it, against the filter and Option 2:**
- **The map itself is right.** The game, `/locate`, structures and every other mod see the result with no hook of ours into them. (The filter needed four hooks for that, and each was a place for a fault.)
- **No patches to find, nothing to cut, no replacement to choose place by place:** a patch is simply what an entry produces. The three faults of the playtests (cave biomes on the surface, micro biomes, cut patches) can't happen in this design.
- **No cost for a new chunk:** the work is done once, when the world is made.
- **It is how the mods themselves do it,** so the land looks as natural as theirs.

**What speaks against it:**
- **One piece of code per kind of list-holder:** the dimension's own list (covers vanilla, Terralith, Foolish, Galosphere at once), TerraBlender's regions, Blueprint's slices; and BCLib needs its own weights turned, as it has no list. A library we haven't met isn't reached until a piece is written for it. That is the weakness the first approach had (section 5.1), though here one idea runs through all the pieces and single biomes work in each.
- **How much land an entry gives isn't written in the list:** it depends on how often its readings occur in the world. To turn "three times as common" into "these entries", our mod has to measure that when the world is made (it can: reading the map without making land is what our measure does).
- **Steps, not a dial:** a biome can't be made rarer than its smallest entry without shrinking that entry, which makes its patches smaller.
- **The lists must be changed at the right moment:** after every mod has finished with them (Foolish adds its entries when the server starts) and before any land is made, and in place, since mods keep hold of these objects (rule T-26).
- **Ties** have to be understood first, since they decide who wins among overlapping entries. (Traced and measured since: section 2.4; the trial settles them, section 5.6.)

**Claude's view.** For every map that is a list, this is a sounder base than changing the answer afterwards, and it removes the parts that broke in the playtests. It doesn't escape having a piece per library, so it trades "one mechanism for everything" for "one idea, a few pieces, and a map that is simply right". A mix is possible: the lists where there are lists, BCLib's own weights where there are none, and the filter kept only as the fallback for a map of a kind we haven't met. To be tried small before anything is built on it.
**How this differs from the first approach** (section 5.1), which it resembles: both have one piece of code per library. The first approach turned only the weights that choose *which list a cell uses* (a region's, a slice's), so it moved a whole mod at a time and had nothing for a mod with no library. This one changes *the entries inside each list*, so a single biome can be moved in every list, including the dimension's own (vanilla, Terralith, Foolish). The two fit together: a region's weight for "more or less of this whole mod", the entries for "more or less of this biome". The owner, 2026-12-13: "we need to actually pay attention to each system from a mod and adapt to it"; the first approach "may actually be better than we thought".

### 5.6 The trial (2026-12-13): the overworld's own list, edited when the world is made
A small piece of our mod, switched on only by a test's file (shares untouched beside it), tried the idea of section 5.5 on the one kind of list every climate map has: the dimension's own. Details and every number: `analysis/worldgen/list-trial-tf.md` (Terralith and Foolish) and `list-trial-tft.md` (the same with Tectonic); worklog `docs/archive/2026-12-13-list-trial.md`.

**What the trial does to the list.** The overworld's list here (Terralith's, with Foolish's entries added) has 1,709 entries. An entry is six ranges and a biome. One of lavender valley's two entries: temperature -0.155 to 0.2, humidity 0.1 to 0.3, how far inland 0.03 to 1, erosion 0.4 to 0.565, weirdness any, depth -0.005 to 0: lavender valley. A place gets the biome of the entry whose six ranges hold its six readings (two entries holding them is a tie, section 2.4; none holding them, the nearest entry). The trial changes **only the biome written in some entries**. It removes no entry, adds none and changes no range, so every place falls in the same entry as before, and what changes is the biome that entry gives. A removed entry would leave places that no entry holds; they would take the nearest entry's biome, and that can be a cave biome's at the surface.

**How it measures each entry's land.** The list doesn't say how much land an entry gives: that depends on how often its readings occur in the world. So, when the server starts and before any land exists, the trial takes 251,001 places on a grid (one every 96 blocks over a square 48 km across around 0 0), works out each place's six readings exactly as the game will (the same noise functions, the same seed; depth set to 0, the ground), checks all 1,709 entries for each place and finds the one that holds it. It counts the places each entry wins; an entry's land is its count over 251,001. One place is 0.0004% of the ground: an entry with 0.1% of the ground wins about 250 places. Lavender valley's two entries won about 1,260 places together: 0.503% of the ground. This takes 1.5 s (3 s with Tectonic).

**How a number becomes entries.**
- **A factor** (lavender valley 2): the goal is its land times the factor, 0.503% × 2 = 1.006%, so 0.503% more is needed. The candidates are entries of other biomes whose ranges touch one of lavender's, in order of likeness: a difference in how far inland, erosion or weirdness (the shape of the ground) counts 100 times a difference in temperature or humidity, so entries on the same kind of ground come first, then the nearest climate. Going down the candidates, each is taken if adding its land brings the total nearer the goal and skipped if it would overshoot by more than it helps; no biome is left with less than half its own land. Taken: 8 entries, from lush valley (0.134% of the ground), Siberian taiga (0.108%), savanna badlands (0.088%), sakura valley (0.061%), blooming plateau (0.060%), jungle (0.053%) and a river (0.009%): 0.513%, so 1.016% expected for 1.006% asked.
- **A share of the ground** (aspen forest 0.5%): the goal is the share itself; aspen had none. The candidates are entries of other biomes lying inside aspen's own ranges, as Foolish's code gives them (temperature -0.3 to 0.3, humidity -0.4 to 0.3, inland 0.3 to 1, erosion -0.5 to 0.1), in order of how much of each lies inside; the same taking rule. Taken: 9 entries, from plains (0.365%), meadow, spruce taiga, pine taiga and forest: 0.518%.
- **Never** (dark forest): no number to reach. Each of its 33 entries gets the biome of its most alike entry: one whose ranges touch it, at the same depth, in the same order of likeness. Entry by entry, so its land went to several biomes (sakura grove 0.52%, taiga 0.42%, old-growth spruce taiga 0.33%, birch forests 0.20%).
- **Ties:** where one of Foolish's entries and one of the list's own both hold a place, the trial adds a hair to the later entry's distance (its offset, a number every entry has), so the list's own wins every time, however the game asks. Then Foolish's land is exactly the entries given to it.

Results come in steps of one entry's land (0.508% for 0.5% asked).

**How the result is measured**, apart from the trial's own count, after the world is made: the biome map read at 251,001 places over 32 km around 0 0, and at 251,001 over 64 km around 100,000 100,000 (land the trial never counted), each biome's share compared with the same seed without the edit; real chunks made at 15 places (49 chunks each, a column every 4 blocks: 784 columns a place), the biome of each column's top block compared with what the list gives there; and the automated client test at those places (screenshots, the biome at the ground checked).

**What it does, in order, when the server is about to start** (after every mod has added its entries, before any land or structure plan exists):
1. **Measures** how much ground each entry wins: the world's readings, made exactly as the game will make them, at a point every 96 blocks over 48 km, at the ground (depth 0: section 2.4 says why not from the sky), each looked up in the whole list. 251,001 points: 1.5 s (3.2 s with Tectonic).
2. **Decides** from the file's wishes. *Never* dark forest: each of its 33 entries goes to its most alike neighbour (an entry that meets it, the ground's shape first, then the climate). Lavender valley *twice*: entries of other biomes that meet its own, most alike first, while each brings it nearer the goal. Foolish's two biomes *0.5% of the ground* each (they had none): entries lying inside Foolish's own climate ranges, where its author put it, most inside first. No biome gives away more than half its land; an entry takes its twin at depth 1 with it, so a column stays one biome down to the caves.
3. **Hands over whole entries, removing none and changing no range.** The list still covers every climate it covered: a removed entry would leave a gap, and in a gap a cave biome can be the nearest entry at the surface.
4. **Settles every tie:** where two entries of different biomes overlap, the earlier one wins (the later gets a hair more distance, as the game's own test lookup decides). Done after the hand-over: Terralith's list holds overlapping entries of one biome, harmless until one of them is handed to another biome (the first run missed this; section "What it taught").
5. **Puts the result into the game's own list** (in place, rule T-26) and has the map work out its possible biomes again, so a search for a biome that is gone answers at once (rule T-28).

**Did it land near what was asked?** Measured from the sky (the maps) on two squares, and in real chunks made at 15 places; each claim also checked on the same seed without the edit, where it must fail:

| Wish | Without the edit | Asked | With the edit: map near the spawn (32 km) | map far away (64 km) | In the land made where it changed |
|---|---|---|---|---|---|
| never dark forest | 1.29% / 1.71% of the map | 0 | 0.00% | 0.00% | 0 of 11,760 ground columns (2,199 before); `/locate` "could not find" in 0.2 s |
| lavender valley twice | 0.44% / 0.30% | 2 times | 0.94% (2.13 times) | 0.66% (2.18 times) | 77% to 100% of the ground at its 3 places |
| Foolish's darkened forest | 0 (wins only some ties: section 2.4) | 0.5% | 0.59% | 0.47% | 87% to 99% at its 3 places |
| Foolish's aspen forest | 0 | 0.5% | 0.44% | 0.46% | 72% to 87% at its 3 places (the rest rivers) |

That is Terralith and Foolish; all 23 claims held with the edit and failed without it. The trial predicted each result before the world was made (lavender 1.016% for 1.006% asked; Foolish 0.508% and 0.518%), and the land agreed with the map: where no entry ties, the land made holds the list's best entry at 11,748 of 11,748 ground columns.

**How each number became entries.** Never: 33 entries; dark forest's 1.5% of the ground went to sakura grove 0.52%, taiga 0.42%, old-growth spruce taiga 0.33%, birch forests 0.20%. Twice: 8 entries, the largest worth 0.13% of the ground, from lush valley, Siberian taiga, savanna badlands, sakura valley, blooming plateau, jungle and a river. Foolish: 8 and 9 entries (the largest 0.2%), from highlands and pine taiga, and from plains, meadow and spruce taiga. So a number lands within about half of one entry's land: steps, not a dial.

**How it looks.** `analysis/worldgen/list-trial-tf.png`: the map from the sky before and after, the trial's biomes in their own colours. In the game, `list-trial-tf-client.jpg` (the automated client test, seed `divine`, the same places without and with the edit, from above and near the ground): the red-mushroom dark forest becomes tall old-growth spruce taiga; a jungle hilltop and a pink sakura valley turn to purple lavender valley; Terralith's open grassy highlands become Foolish's near-black darkened forest; plains around a lake become golden aspen forest. The checks in the game held at all 8 places, and `/locate` found no dark forest. Every change follows the land's own outlines: a patch changes biome whole, or grows or shrinks along the lines where the climate already changes biome. Nothing is cut at an invisible line; no entry's ranges change, so a cave biome holds exactly the places it held before (at one former dark forest place lush caves went from 4.5% to 6.4% of the columns counted: the check reads each column's top block, leaves included, and the dense dark forest kept 709 of 784 readings up in its canopy, against 464 under the spruce taiga that replaced it); and the edit costs nothing while playing.

**Cost, in absolute time.** Once, when the server starts: 1.86 s with Terralith and Foolish (the measure 1.53 s, deciding 0.11 s, putting it in 0.07 s). A new chunk: the lookup of its 1,536 places takes 514 microseconds on the list as the pack makes it and 457 on the edited list (one start, the same readings; making the readings takes 21.8 ms a chunk). A whole new chunk: 106.5 ms without the edit, 109.1 ms with it (another land in each world: within what land differs by itself).

**With Tectonic** (the same wishes; `analysis/worldgen/list-trial-tft.md`). Tectonic changes the readings, so the same list gives other land: dark forest 0.88% of the ground before, lavender valley 0.12%. Never: 0.78% and 1.41% of the two maps to 0. Lavender valley twice: 2.39 times near the spawn, 1.86 times far away (5 entries, the largest 0.04%). Aspen forest: 0.54% and 0.62% for 0.5% asked (8 entries, one of them a river's: Foolish's aspen range takes any "weirdness", the reading that makes rivers). **Darkened forest missed: 0.68% near the spawn and 1.06% far away, for 0.5% asked.** Its entries included one big one (a forest entry winning 0.48% of the ground around the spawn); the pick, one entry at a time, took two small ones first and then that one, expecting 0.71%; and far away the same entries won about half as much ground again. With Tectonic's broader landforms, how much land a big entry wins changes from one region of the world to another. Ties: 4.4% of the ground before (with no values set, Foolish's aspen forest held 21% of the ground at one place checked, from ties alone), 0.08% after. In the land made at the places the edit changed, the new biome holds 86% to 100% of the ground. In the game (`list-trial-tft-client.jpg`, one place per wish): the dark forest becomes **pink sakura grove**; a **snowy Siberian taiga becomes a lavender valley, with no snow**; a green forest becomes Foolish's near-black darkened forest; Terralith's stony spruce shield becomes golden aspen forest. The first two show plainly what section 5.7, point 2 is about. Of the 23 claims, 20 held with the edit and failed without it; the 3 that failed are darkened forest's two maps and lavender valley near the spawn (2.40 times, just over the line of 2.4 set beforehand; few points there, the biome holds 0.11% of that square). Picture: `list-trial-tft.png`. Cost: 3.59 s once at server start (the measure 2.98 s); a new chunk's lookup 395 microseconds before and 419 after, beside 73.9 ms to make its readings; a whole new chunk 275.8 ms before, 278.7 ms after. One more cost, of the wish rather than the edit: with dark forest gone, woodland mansions stand only in sakura groves here, the nearest 12,246 blocks away, and `/locate structure minecraft:mansion` held the server 54 s (11 s before).

**What it taught.**
- **Ties are real and the game settles them by accident** (section 2.4): 6.4% of the ground under Terralith and Foolish, and `/locate` can disagree with the land there. Any work in the lists has to settle them; settling them is itself a choice with a visible effect (Foolish's tie land goes, unless it is given land on purpose).
- **An edit can make new ties:** two overlapping entries of one biome become a tie when one of them is handed away. The first run left 1.2% of the ground tied that way (dark forest's heirs split its patches; a lavender place kept savanna badlands); settling ties after the hand-over removed it.
- **"Most alike" by the list's numbers is not "most alike" to the eye:** dark forest's main heir is pink sakura grove; lavender valley took valley-shaped places from a jungle's and a Siberian taiga's climate, and one river entry. Which entries change hands needs a better rule: section 5.7.
- **A big entry is coarse twice over:** a big step, and a size that changes across the world. With Tectonic, darkened forest's pick overshot near the spawn and doubled what was asked far away (above). A better pick (the set of entries closest to the number) helps with the first, not the second: that needs big entries cut smaller, and a measure spread wide and sparse rather than dense around the spawn (the same cost, a truer average).
- **The world as the pack makes it already has cave biomes at the ground in places:** lush caves on 4.5% of the ground at one dark forest place, dripstone caves on 3% to 16% at highlands places, with no value of ours set.
- **Terralith lets woodland mansions stand in sakura groves,** so with dark forest gone a mansion was still found, in a sakura grove that took dark forest's land.

### 5.7 How the mix works (decided: D-062, D-063, D-065; built 2026-12-14)
What follows is how each point was worked out with the owner on 2026-12-13; the answers are D-062 and D-063, and the choices left open by the plan were taken in D-065 (section 3 says what is built). Each point ended with Claude's recommendation. **The owner's answers of 2026-12-13 (D-062):** point 1, whole entries only, no entry split ("the whole point of tectonic is for biomes to be bigger so i dont want patches for now"); point 2, the best candidate for gameplay ("look at the noisemaps and filtering the best one, if tags help so be it"), the biome's own climate covering biomes with no tags; point 5, shares deleted ("this will be entirely replaced"); point 6, "locate should always work", Foolish's tie land doesn't matter; still open on point 6: settling ties in every world means a mod living only in ties has surface land only where the design gives it some. **Proposed with it, the same day:** a mod's deep copies (its surface biomes listed again at depth 1, as MCreator does) are taken out of a list that has no deep copies of its own (Terralith's): they never hold the surface, so no gap opens there, and the underground becomes what the list gives without the mod (the surface biome reaching down, or a cave biome); in a list with deep copies (vanilla's) they tie with the list's own and are settled as every tie. Where the design gives such a mod surface land, the caves beneath follow it, since the entries handed to it reach down. **The owner, the same day: left open**, "we would probably make a fix in divine patches to make sure foolish get right on its list with no ties". Neither the ties nor the deep copies are Foolish's alone (every MCreator biome mod adds its entries this way), so the fix would be general, by what the entries are, with the choice of who wins a tie inside it. Not left open: the list piece in `divine_worldgen` settles ties in every list it edits, Foolish or not, because its own hand-over makes ties.

**The complete solution for a mod like Foolish** (proposed 2026-12-13, after the owner asked why ties are settled at all and how such a mod keeps its land). Why ties are settled: in a tie the game decides by luck, and luck can't follow a number (which places end up Foolish's can't be known in advance), can make `/locate` point where the land holds something else, and our own hand-over makes ties too. Settling means every place has one answer, decided by a rule. Then, in four steps: (1) ties settled, the list's own entry winning: Foolish's luck land goes, to be given back on purpose; (2) entries inside Foolish's own climate ranges, where its author put it, handed to its biomes until they reach its number: whole patches, its own surface blocks, `/locate` exact (what the trial did); (3) the number: the design's when it names one; **when it names none, by default what the biome has today by luck**, measured when the world is made (about 0.8% of the ground under Terralith), now by rule and in whole patches, so a biome never disappears for not being named (other defaults: nothing, so it disappears unless named; or its whole climate range, about 6.4% of the ground under Terralith); (4) its deep copies taken out where the list has none of its own, so the caves beneath its patches are its and the rest aren't. Where it lives is the open item: all four steps are one mechanism with the list piece in `divine_worldgen`; part of it (`/locate` truthful in every world) is a fix we'd want without our progression, hence `divine_patches` was named. **Claude's recommendation, corrected the same day: all four steps in `divine_worldgen`.** They can't be separated: settling a tie decides who loses that land, giving it back needs the measure and the hand-over (the list piece), and the default has to be measured before the ties are settled; a `divine_patches` fix would need its own copy of that machinery. Nothing in it is per mod: an entry laid over the list is recognised by what it is (its ranges overlap the list's own entries of another biome), so every MCreator mod, and any datapack or mod adding entries the same way, is covered with no name in the code. Step 4 is general too ("a mod's deep copy in a list without deep copies of its own") but acts only on lists built like Terralith's: in vanilla's list a mod's deep copy overlaps vanilla's own, which makes it a tie, settled in step 1.

**1. How a number in the config becomes entries.** The trial turned a number into land with a measure made when the world is made (1.5 to 3 s, once), and land into whole entries; the result is known before the world exists and lands within about half of one entry's land. Terralith's entries are small (most under 0.2% of the ground), so "twice" came out at 2.13 and 2.18 times and 0.5% at 0.44% to 0.59%; but one big entry makes a coarse step (0.48% with Tectonic), and picking one entry at a time can overshoot where a better set exists. Two kinds of number are needed: **a factor** (2, 0.5, 0 for never), relative to what the pack gives, which can't give a biome with no land anything; and **a share of the ground** (0.5%), for a biome with no land, which works when the biome has entries of its own to say where it belongs. Finer than an entry, a range can be cut (the line between two entries moved): a real dial, not tried. Rarer means handing some of a biome's own entries away; the trial tried only more and never. With Tectonic one more limit showed: a big entry's land changes from one region of the world to another (darkened forest got 0.68% near the spawn and 1.06% far away for 0.5% asked). **What an entry is worth depends on the pack** (the owner's question, 2026-12-13): on the list (which mods replace it or add to it) and on the readings (Tectonic and other terrain mods change how often each reading occurs). The same list gave dark forest 1.50% of the ground without Tectonic and 0.88% with it, lavender valley 0.50% and 0.12%. That is why nothing is measured beforehand and nothing is carried over from one pack to another: the mod measures each world's own list and readings, with whatever mods are installed, when that world is made, and decides then; the config holds only wishes. A factor follows the pack by itself (twice whatever there is); a share of the ground means the same in any pack, and how nearly it can be reached depends on the pack. The one extrapolation is inside a world: a sample of 251,001 places stands for the whole world, which holds because the readings' formulas behave the same everywhere (it did without Tectonic; with it, a wider and sparser sample would do better). For writing the numbers: settle the mods, read what each biome is worth in that pack (the trial's dry run reports it, as does `tools\biome-test.ps1`), write the numbers, and let the generator say what each will give before a world exists; a world then keeps what it was made with (D-058), which a real version would do by recording its edit in the world. *Recommendation:* both kinds of number; measure a wide, sparse area (the same cost as a dense square at the spawn, and nearer the world's true average); pick the set of entries whose land is closest to the number, not one at a time; cut any entry that is big next to the number asked; the generator tells you, before a world exists, what each number will give.

**2. What decides which entries are handed over.** The trial used the list's own geometry: the ground's shape first, then the climate (never, times), or "inside the biome's own ranges" (land). It worked as arithmetic and looked odd in places: dark forest's main heir is pink sakura grove; lavender valley took valley-shaped places from a jungle's and a Siberian taiga's climate, and one river entry. The options: (a) climate first, staying in the same temperature and humidity band; (b) kinds from the biomes' tags as a fence: a land biome never takes a river, ocean, beach or cave entry, and a forest takes forest-kind entries first (most overworld biomes carry kind tags: section 4.1); (c) heirs and givers named in the design ("dark forest becomes forest", "lavender takes from plains and meadow"); (d) a mix. *Recommendation:* (d), in this order: **the biome's own climate first**, which every biome has in its own definition, tags or not (a temperature, which decides snow or rain, and a rainfall): snowy only with snowy, hot only with hot (this alone would have stopped the Siberian taiga turning into a lavender valley with no snow); then **kind tags where the biome has them** (where it has none, that step is skipped); then the entries' numbers; and **a name in the design** for taste (dark forest into pink sakura grove passes the fence: both are temperate forests). A report of who gave and who took, to read before playing. The owner, 2026-12-13, on the tags: "it makes sense, but what if there aren't tags?": hence the biome's own climate as the first rule.

**3. How region weights and entries fit together** (TerraBlender, Blueprint). A region is a list, so the same piece of code can edit the entries inside each region's list (a Biomes We've Gone biome made commoner inside its own regions), while the region's weight stays the dial for the whole mod. A biome's land is then the share of cells whose list holds it times its land inside that list: **a number for a mod turns its regions' weight (or slices' weight); a number for a biome turns its entries in every list that holds it.** To measure a region's entries the readings are taken in the cells drawn for that region (the draw is fixed by the seed, so it can be measured when the world is made). Not tried: it needs TerraBlender's and Blueprint's code read again for when they build their lists and search trees, to edit them in place at the right moment.

**4. BCLib** (the Nether and the End with BetterNether and BetterEnd). No list: each cell draws a biome by chance, each biome with its own chance. Its piece sets each biome's chance from the number: 2 is twice as often, exactly, and 0 never. The first approach already did this and it worked per biome (section 5.1); the code is in the project's history. Sub-biomes and edges have chances of their own inside their parent's cells.

**5. What becomes of shares.** (a) Retired: the list pieces and BCLib's chances do the work; what shares brought that is general stays (the world's record, the measure, the land check, the searches answering at once for what is gone). (b) Kept only as the fallback for a map no piece reaches (a mod's own map we haven't met), for "never" and "only", with their cut patches accepted there. (c) Kept beside the lists: two mechanisms for one job. *Recommendation:* (b), unused unless a value names a biome no piece reaches, and the checker names such values.

**6. Ties (a new question from the trial).** A list we edit has to have its ties settled, but settling them changes the land of mods that live in ties: Foolish under Terralith holds about 1% of the ground only through ties, and loses it (unless given land on purpose). The options: (a) settle ties only in a list we edit, the earlier entry winning; (b) settle them in every world, values or not, as a fix we'd want even without our progression (`/locate` and structures would always agree with the land); (c) let the later entry win, so a mod that adds entries gets its whole range (Foolish would take all 6.4% of the ground its entries tie on). *Recommendation:* (a) for now; (b) is your call, since it changes how much of such a mod a world has.

### 5.8 The proposal for the libraries (2026-12-13; its shape decided: D-061; built 2026-12-14, section 3)
**The owner's answer, the same day:** "this shape works as long as it produces the intended results, we would need to follow these tests"; commoner biomes are wanted ("a copy with tectonic and several more common bwg biomes"); every library met is to be supported "except those mods that apply in their own dimensions like twilight forest, blue skies etc". What is still open: section 5.7 (which entries change hands, ties, shares, cutting big entries).

**One config, the same words everywhere** (a factor, a share of the ground, never, only; for one biome or for a whole mod), and **one piece of code per kind of map**, each turning those words into that map's own mechanism. Every kind is measured the same way when a world is made: sample places, work out what the map gives at each, count.

| Kind of map | Mods we know | A number for one biome becomes | A number for a whole mod becomes | Where we stand |
|---|---|---|---|---|
| The dimension's own list | vanilla, Terralith, Foolish and every MCreator mod, Galosphere; dimensions with a fixed list (Incendium's Nether, Nullscape's End, the Aether, the Undergarden) | its entries rewritten (the trial) | the same, for each of its biomes | trialled in the overworld |
| TerraBlender | Biomes O' Plenty, Biomes We've Gone, Regions Unexplored, Quark | entries rewritten inside each region list that holds it | its regions' weight | not tried |
| Blueprint | Atmospheric, Environmental, The Outer End, Endergetic | its slice's weight (most slices hold one biome) | its slices' weights | our hook exists (`compat/blueprint`) |
| BCLib | BetterNether, BetterEnd | its chance in the draw | its biomes' chances | our hook exists (`compat/bclib`); the first approach did this |
| A mod's own map | Twilight Forest, Blue Skies | the fallback: shares, for never and only | the same | shares exist |
| Terrain only | Tectonic | nothing to edit: its readings are part of what is measured | | done |

- **The dimension's own list:** the trial's piece made real: the world records its rewrites (so it keeps its land if the pack changes, D-058), the set of entries closest to the number is picked, a fence by kind decides which entries may change hands (5.7, point 2), and "rarer" hands some of a biome's own entries away. It covers most mods met so far.
- **TerraBlender:** a region is itself a list, so the same rewriting works inside each region's list (one Biomes We've Gone biome made commoner inside its own areas); the region weight stays the dial for the whole mod. Measured place by place: the region the place's area drew (the measure of shares already reads it), then the entry of that region's list holding it. Unknown: when TerraBlender builds its region lists and its lookups, which the edit must follow and precede any land; its code is to be read again first. The largest piece.
- **Blueprint:** a slice is a small list, usually one biome, with a weight; its land is the areas that draw it times how often the climate there fits it. A number for that biome becomes the slice's weight (0 never, higher commoner), found by trying a few weights on the sampled places. Our hook already sets every slice's weight in every world (today, as the pack has them).
- **BCLib:** no list; each area draws a biome by its chance. The number multiplies the chance (2 twice as often, 0 never), exact per biome; our hook already sets every chance. BetterNether's map changing between starts is BCLib's own bug, still open (`docs/systems/worldgen.md`, 18.8).
- **A mod's own map:** nothing to edit without reading that mod's code; shares stay as the fallback there, for never and only, their cut patches accepted. The checker would name the numbers that fall to it.
- **Layers over each other** (Blueprint over TerraBlender in the old instance): the measure reads the final answer at each place and credits it to the layer that produced it; each piece turns its own dial with every layer in place.

**Order of building, each on the owner's go:** the dimension's own list made real; BCLib's chances (small: the hook exists); Blueprint's slice weights (small: the hook exists); TerraBlender (large: code to read, measuring per region); shares reduced to the fallback. Factors can be written before the mod list is settled (they follow the pack); shares of the ground need the settled list (5.7, point 1).

**As built (2026-12-14, section 3), where it differs from this proposal:** shares were deleted rather than kept as a fallback (D-062), and a mod's own map is out of scope (D-061), so a number for a biome on such a map does nothing and the plan says so; a number for a whole TerraBlender mod goes into its biomes' entries in every list, its regions' weights staying the pack's (D-065); the order was the plan's (the lists, TerraBlender, then BCLib and Blueprint).

## 6. The other options, in one line each

| Option | Idea | Why not the first choice |
|---|---|---|
| 1. Repair the filter | whole patches, and "this biome becomes that one" rules | still only removes unless a rule says otherwise; Foolish's case stays |
| 3. Our own layout | ignore the mods' maps; lay biomes out in our own cells by weight | breaks the tie between ground and biome (section 1); Terralith's and Tectonic's places land on the wrong terrain |
| 4. Write the list as data | generate the dimension's list from the design, as Terralith does by hand | fights ways B, C and D, which act while the game runs |
| 5. An existing mod | Biome Replacer ("A becomes B"), Biolith (partial replacement) | Biome Replacer has no weights or rarity; no Forge 1.20.1 build of Biolith was found |

## 7. Words used here

| Word | Meaning |
|---|---|
| Reading | one of the six numbers a place has (section 1) |
| List | a dimension's entries "these readings: this biome" |
| Entry | one line of that list |
| Patch | neighbouring places with the same biome |
| Share | the filter's number, 0 to 1: the part of the areas where a biome is allowed (deleted 2026-12-14: D-062) |
| never, times, land, only, heirs | the design's words for biome values (section 3): no land at all; a factor on what the pack gives; a share of the ground in percent; keep only these; who takes a biome's land, or gives land to it, first |
| Laid over | entries a mod adds on top of a list's own, covering the same readings (every MCreator biome mod): they win their places only at ties, by luck, until the edit gives them their land by rule (D-063) |
| Deep copy | a mod's second entry for a surface biome, at cave depth, in a list whose own surface biomes have none: it puts that biome in the caves under others; the edit takes it out |
| Climate fence | who may take a biome's land: the same temperature band (snowy, mild, hot), dry with dry, land with land and water with water (section 3) |
| Weight | Option 2's number: how often a biome is drawn against others of its kind |
| Kind | what sort of biome one is (forest, ocean, cave ...), read from its tags |
| Tag | a label a mod or the game puts on a biome, such as "is a forest" |
| Cell | a large square-ish piece of the world that a library gives to one region or slice (TerraBlender, Blueprint), or in which a library draws one biome (BCLib) |
| Region | TerraBlender's word for **a list, not a place**: a mod's whole "these readings: this biome" list, with a weight (how likely a cell is to pick it); a cell that picked it uses that list |
| Slice | Blueprint's unit: a small list (one biome or one family), with a weight; it shows only where its climate fits |
| Dial | a setting a library offers of its own (a region's weight, a slice's weight, a biome's chance) |
