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
- **B (Foolish).** Its entries are tiny (a single point of climate, not a range), so how much land it gets depends on luck: on whether its points happen to be the best fit anywhere. Measured: alone on vanilla's list it holds 5.6% of the overworld; under Terralith's list with Tectonic's terrain it appears at the surface; under Terralith's list without Tectonic it holds 0.00% of the surface and exists only deep underground. Nothing about Foolish changed between those: the lists and terrain around it did.
- **C (TerraBlender, Blueprint).** These are the only ones with real weights, but the weight is on the *mod's cells*, not on biomes. A mod's cell holds its biomes only where the climate suits them, and vanilla biomes elsewhere, so the land a mod gets is well below its share of cells (Biomes We've Gone: 35% of the cells, 9% to 12% of the land).
- **D (BCLib).** The one true weighted draw per biome, but only in the Nether and the End, and only for biomes that go through that library.

**Tectonic** adds no biomes. It reshapes the terrain's readings (continents, mountains, rivers). Because the biome lookup reads the same numbers, changing the terrain also moves where every biome lands, which is why Foolish came and went with it.

**The lesson of these four ways:** there is no single place where "how common is this biome" lives. Each way stores it differently or not at all, and a mod made tomorrow may use a fifth.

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

## 5. The other options, in one line each

| Option | Idea | Why not the first choice |
|---|---|---|
| 1. Repair the filter | whole patches, and "this biome becomes that one" rules | still only removes unless a rule says otherwise; Foolish's case stays |
| 3. Our own layout | ignore the mods' maps; lay biomes out in our own cells by weight | breaks the tie between ground and biome (section 1); Terralith's and Tectonic's places land on the wrong terrain |
| 4. Write the list as data | generate the dimension's list from the design, as Terralith does by hand | fights ways B, C and D, which act while the game runs |
| 5. An existing mod | Biome Replacer ("A becomes B"), Biolith (partial replacement) | Biome Replacer has no weights or rarity; no Forge 1.20.1 build of Biolith was found |

## 6. Words used here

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
