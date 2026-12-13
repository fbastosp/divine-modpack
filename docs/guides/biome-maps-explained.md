# Biome maps explained: how the game places biomes, how mods add theirs, and what our options do with that

> **Status:** current · **Written:** 2026-12-13, for the owner, in plain words · **Scope:** an explanation, not a specification.
> **Read when:** deciding how the pack controls how common biomes are. The technical record (what is built, measured and limited) is `docs/systems/worldgen.md`, section 18; open work is `docs/backlog.md`.
> **How sure each part is:** vanilla, TerraBlender, Blueprint, BCLib and Foolish were read in their code and measured on test servers (section 18.1, 18.7 of `worldgen.md`). "Option 2" is a proposal: nothing of it is built or tested.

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
- **So there is one answer, and nothing random.** The game measures how far the place's readings are from every entry (zero when they are inside its ranges) and takes the nearest; if two tie, the one earlier in the list wins.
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
- **B (Foolish).** It adds entries on top of the ones that are there, removing none (section 2.3), so how much land it gets depends on which entries it happens to overlap and beat. Measured: alone on vanilla's list it holds 5.6% of the overworld; under Terralith's list with Tectonic's terrain it appears at the surface; under Terralith's list without Tectonic it holds 0.00% of the surface and exists only deep underground. Nothing about Foolish changed between those: the lists and terrain around it did.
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
- **Where the new entry and an old one fit equally, it is a tie.** Foolish's entries are ordinary ranges at the surface (read in its code: for one biome, temperature -0.15 to 0.3, humidity -0.7 to 0.3, well inland, erosion -0.5 to 0.8, weirdness 0.3 to 0.9, listed at depth 0 and at depth 1). Vanilla's entries already cover all of that, so a place there fits both exactly. The game then keeps whichever of the two its search meets first, which comes from how it sorted the list internally, not from anything a pack maker sets. **Not traced by us:** which one wins in each case. What is measured is the outcome: Foolish holds 5.6% of the overworld on vanilla's list, appears at the surface under Terralith's list with Tectonic's terrain, and holds no surface land at all under Terralith's list without Tectonic (only the deep underground, where its depth-1 entries meet no rival because Terralith lists its own surface biomes at depth 0 only).

So the honest answer to "to add entries, don't you have to replace vanilla's?": **no entry is replaced in the list, but in the world the added biome does take places that other biomes would have had,** and with this way neither the mod's author nor we choose how many. It is the least controllable of the four ways, and the one a filter or a library's dial can do least about.

### 2.4 Tectonic: the same list, other readings
Tectonic adds **no biome and changes no list** (its jar holds no biome and no biome list; read 2026-12-13). It replaces the other half of the system: **where the readings come from, and how they become ground.**

- **The patterns behind the readings.** The game takes each reading from a smooth random pattern. Tectonic supplies its own patterns for how far inland a place is (continents), erosion and the ridges that make rivers and peaks, each at a scale of its own choosing (its settings: continents 0.13, erosion 0.25, ridges 0.25), and it also sets the scale of temperature and of humidity (0.25 each, with a multiplier and an offset). So the same place in the same seed has other numbers with Tectonic than without.
- **How the numbers become ground.** It replaces the rules that turn those readings into height: taller mountains (a vertical scale of 1.125), deeper oceans, wide rivers, islands, underground rivers, rolling hills.
- **The list is untouched.** The lookup then runs as always, with Tectonic's numbers, in whatever list is there (vanilla's, Terralith's, a region's).

What follows: **changing Tectonic moves every biome without touching any of them.** A biome's land is "how often its entries' readings occur", and Tectonic decides how often each reading occurs. That is why Foolish had surface land under Terralith's list with Tectonic and none without (section 2.3): the entries were the same, the numbers weren't. It also means a measurement of "how much land does this entry give" holds only for the terrain it was measured with: a copy with Tectonic and an overworld without it need measuring apart.

## 3. What we have built: a filter on the answer

Our mod does not touch any list, region or map. It stands at the very end, where the game has already got its answer, and may change that answer.

- You write a **share** from 0 to 1 for a mod or a biome.
- The world is cut into large areas (about 1 km). A share of 0.3 means the biome is **allowed** in 3 areas of 10.
- Where the answer is a biome that is not allowed there, a similar allowed biome is put in its place.

Because it works on the answer, it works whichever of the four ways a biome came by. Its limits are the ones you found by playing:

| Limit | Why |
|---|---|
| It can only make a biome rarer | It says yes or no to an answer; it has no way to give an answer the map didn't |
| A biome the map never places gets nothing (Foolish at 0.02) | 2% of no land is no land |
| Patches are cut | The yes or no is per area, and an area's edge can cross a patch |
| What a number gives depends on the mods around it | It multiplies whatever the map happened to produce |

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

### 5.2 A filter on the answer: shares (built 2026-12-12, what is in the mod now)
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
| State | retired | built, in the mod | proposed |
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
- **Ties** (section 2.3) have to be understood first, since they decide who wins among overlapping entries.

**Claude's view.** For every map that is a list, this is a sounder base than changing the answer afterwards, and it removes the parts that broke in the playtests. It doesn't escape having a piece per library, so it trades "one mechanism for everything" for "one idea, a few pieces, and a map that is simply right". A mix is possible: the lists where there are lists, BCLib's own weights where there are none, and the filter kept only as the fallback for a map of a kind we haven't met. To be tried small before anything is built on it.
**How this differs from the first approach** (section 5.1), which it resembles: both have one piece of code per library. The first approach turned only the weights that choose *which list a cell uses* (a region's, a slice's), so it moved a whole mod at a time and had nothing for a mod with no library. This one changes *the entries inside each list*, so a single biome can be moved in every list, including the dimension's own (vanilla, Terralith, Foolish). The two fit together: a region's weight for "more or less of this whole mod", the entries for "more or less of this biome". The owner, 2026-12-13: "we need to actually pay attention to each system from a mod and adapt to it"; the first approach "may actually be better than we thought".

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
| Share | the filter's number, 0 to 1: the part of the areas where a biome is allowed |
| Weight | Option 2's number: how often a biome is drawn against others of its kind |
| Kind | what sort of biome one is (forest, ocean, cave ...), read from its tags |
| Tag | a label a mod or the game puts on a biome, such as "is a forest" |
| Cell | a large square-ish piece of the world that a library gives to one region or slice (TerraBlender, Blueprint), or in which a library draws one biome (BCLib) |
| Region | TerraBlender's word for **a list, not a place**: a mod's whole "these readings: this biome" list, with a weight (how likely a cell is to pick it); a cell that picked it uses that list |
| Slice | Blueprint's unit: a small list (one biome or one family), with a weight; it shows only where its climate fits |
| Dial | a setting a library offers of its own (a region's weight, a slice's weight, a biome's chance) |
