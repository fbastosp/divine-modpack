> **ARCHIVED 2026-12-14: built.** How it works now, what was measured, its limits and what is open: `docs/systems/worldgen.md`, section 18. The choices this plan left open, as taken: D-065. How the build went: `docs/archive/2026-12-14-biome-lists.md`. Kept for why things are as they are; where it differs from section 18, section 18 is right.

# Plan: how common biomes are, through each kind of map's own mechanism

> **Status:** approved by the owner 2026-12-13 (D-064), built 2026-12-14 · **Written:** 2026-12-13
> **Scope:** what will be built for biome values (how common each biome is, per dimension and per overworld copy), in what order, how each step is tested, and what the owner gets to playtest. Once built, its content moves into `docs/systems/worldgen.md`, section 18, and this plan to `docs/archive/`.
> **Read with:** `docs/guides/biome-maps-explained.md` (sections 2.4, 5.6 to 5.8: how lists, ties and the libraries work, and the trial), the trial's worklog `docs/archive/2026-12-13-list-trial.md`.
> **Decisions:** D-058 (fixed when a world is made, kept by it), D-061 (the mix), D-062 (best candidate, whole entries, shares deleted, `/locate` always right), D-063 (mods laying entries over a list); D-060 (shares) superseded.

## 1. What is decided, in short
- **One config, the same words for every kind of map, and one piece of code per kind** (D-061): the dimension's own list (vanilla, Terralith, MCreator mods, Galosphere, dimensions with a fixed list), TerraBlender's regions, Blueprint's slices, BCLib's chances. Commoner is possible. Out of scope: mods whose own dimensions have a map of their own (Twilight Forest, Blue Skies).
- **Which entries change hands** (D-062): the best candidate for gameplay: the biome's own climate first (every biome has a temperature and a rainfall, tags or not), kind tags where both biomes have them, then the entries' readings, and names in the design for taste. **Whole entries only**, never split. **Shares are deleted.** **`/locate` is always right** (`vision.md`, part 2).
- **Mods that lay entries over a list** (every MCreator biome mod) **get their land on purpose** (D-063): ties settled, the list's own entry winning; their land given back inside their own climate ranges, by the design's number or **by default what they have today**; their deep copies taken out of a list that has none of its own. All in `divine_worldgen`.
- **Measured when a world is made, with that world's mods and terrain, and kept by the world** (D-058). The config holds wishes, never measurements.

## 2. The design file: the words (proposed)
In the `biomes:` part of the design file (D-041), per dimension, an overworld copy by its id:

```yaml
biomes:
  minecraft:overworld:
    never: [minecraft:dark_forest]          # biomes (an id, a pattern, a #tag) or whole mods: no land at all
    times:                                  # a factor on what the pack gives: 2 twice as much, 0.5 half
      terralith:lavender_valley: 2
      biomeswevegone: 1.5                   # a whole mod: each of its biomes
    land:                                   # a share of the ground, in percent: for any biome, also one with no land today
      foolish:aspen_forest: 0.5
    only: [biomeswevegone, "#minecraft:is_jungle"]   # keep these (and vanilla's oceans, rivers and shores); every other biome's entries go to the most alike kept one
    heirs:                                  # taste, before the rules: where a biome's land goes, or who gives land to it
      minecraft:dark_forest: minecraft:forest
    patch_size: { regions: 2 }              # unchanged: the libraries' own sizes
```

- A biome not named keeps what the pack gives; a biome laid over the list by a mod keeps, by default, what it has today (D-063).
- The generator (`tools/Progression.java`) checks the words and refuses what can't be placed (a share over 100%, a biome named twice in contradiction, a name the pack doesn't have). Shares' old words (`mods`, `biome`, `share_cell`) are refused with a message naming what replaced them.
- `only` in a copy keeps vanilla's oceans, rivers and shores unless they are named out: a copy of jungles still needs its coasts (approved with the plan, D-064; shares' `only` kept all of vanilla's biomes).

## 3. Step 1: the dimension's own list, made real (`divine_worldgen`)
For every dimension whose map is a climate list: the overworld and its copies, with Terralith or without, and any dimension with a fixed list. What the trial did, plus what it lacked.

**When.** At server start, after every mod has added its entries (MCreator mods add theirs then), before TerraBlender sets up its regions (it copies the list then: section 4) and before any level exists.

**The measure.** 251,001 places at the ground, as in the trial, but spread wide and sparse (for example one every 512 blocks over 256 km) rather than dense around the spawn: the same cost, nearer the world's true average (with Tectonic a big entry's land changed from one region to another). Both spreads are compared on the first test set before one is kept. For each entry: the places it wins. For entries laid over the list: also the places they win by luck today (the game's own search, asked afresh at each tie), for their default.

**What it recognises, by what the entries are** (no mod is named):
- *laid over the list*: an entry whose ranges overlap an earlier entry of another biome (mods add theirs after the list's own);
- *a deep copy*: a surface biome's entry at depth 1, in a list whose own surface biomes have none (Terralith's);
- *twins*: the same biome's entries with the same ranges at another depth (they move together).

**Deciding, in this order.** (1) Ties settled: the list's own entry wins. (2) Biomes laid over the list get their default land (today's) unless the design names them. (3) `never` and `only`. (4) `times` and `land`: commoner and rarer. (5) Stray deep copies taken out. (6) Ties settled again (the hand-over makes its own, as the trial found).
- *Candidates* (D-062): a name in `heirs` first; then only biomes with the same climate (the biome's own temperature: snowy with snowy, hot with hot; and rainfall: dry with dry); among those, kind tags where both biomes have them (a land biome never takes a river, ocean, beach or cave entry; a forest takes from forests first); then the entries' readings (an entry whose ranges touch, the same shape of ground first, then the nearest climate).
- *The pick*: the set of entries whose land is closest to the number: the most alike candidates, enough to hold three times the goal, taken largest first, each kept only if it brings the total nearer. A giver keeps at least half its land. Whole entries only.
- *Rarer*: the biome hands away its own entries, those farthest from the middle of its climate first, so it keeps its heart.

**Applying.** Into the game's own list object, in place (rule T-26); the map's possible biomes worked out again (rule T-28: `/locate` for a biome that is gone answers at once; a structure whose every biome is gone is left out of the game's searches by the game itself); the chunk generator's feature list worked out again when a biome is new to a dimension (`only` in a copy can bring one).

**Kept by the world** (D-058). The world's record holds the edit: each entry changed, by its ranges and its original biome, with its new biome and its offset, and the deep copies taken out; written when the world is made, applied at every later start to the list as the pack has it. An entry the record doesn't know (a biome mod added later) counts as laid over the list and gets no land, as a library's late entry gets weight 0 today; an entry the record knows that is gone (a mod removed) is skipped and said in the log. A world made with shares in its record: the shares are ignored (deleted) and the log says so; its map changes for land not yet made (test and playtest worlds only).

**Commands.** `biomes values` (the record), **`biomes plan`** (what the design does in this world, per wish: before, asked, expected, how many entries from which biomes; and the dimension's biomes that carry no kind tag, for the owner to name if their climate alone picks badly), and the trial's checks `biomes ties` and `biomes landties`.

**Shares deleted** (D-062): `BiomeShare`, `ShareCells` and their unit tests, the four hooks on the map's answer, the share parts of the record and of the design. Kept: the world's record (`BiomeValues`), the measure (`BiomeMap`), the land check (`BiomeLand`), the tie checks. The trial (`ListTrial`) becomes this piece and its test file goes.

## 4. Step 2: TerraBlender
**Read for this plan (TerraBlender 3.0.1.10, 2026-12-13).** TerraBlender sets up at server start, at the lowest priority (`LevelUtils.initializeOnServerStart`, then `initializeBiomes` for each dimension). For each dimension it builds one search tree per region and keeps them in fields it adds to the dimension's list object (`MixinParameterList.uniqueTrees`): region 0's tree is **a copy of the list's entries taken at that moment**, the others are built from each region's own entries (`Region.addBiomes`). From then on the game looks biomes up through TerraBlender: the region of the place's area (its uniqueness layer), then that region's tree; a region's placeholder falls back to region 0. So:
- step 1 must edit the dimension's list **before** TerraBlender copies it (step 1 runs at a priority just above TerraBlender's), or the edit must also go into region 0's tree;
- a region's own list exists only while TerraBlender builds its tree, so the region piece edits it there.

**The piece** (`compat/terrablender`, D-050). Inside our existing wrap of TerraBlender's `initializeBiomes` (`TerraBlenderLevelUtilsMixin`), right after TerraBlender has built a dimension's trees: measure per region (each sampled place's region, from TerraBlender's own layer), decide for every region's list with step 1's rules, and rebuild the trees that changed, in place (found in TerraBlender's array by their type; if that fails, the trees stay as TerraBlender made them and the log says so: C-28, tied to its version). A number for a whole mod turns its regions' weight (our existing hook, `TerraBlenderRegionWeightMixin`) as well as, or instead of, its entries: to be settled by the measure (whichever lands nearer). Per dimension: the main overworld and each copy already have their own region lists (our existing narrowing, `TerraBlenderRegionsMixin`).

**Its test: the owner's example.** A copy with Tectonic's terrain, jungles, and several Biomes We've Gone biomes made commoner, and the main overworld with Biomes We've Gone at a factor. Then his playtest.

## 5. Step 3: BCLib and Blueprint (small: the hooks exist)
- **BCLib** (`compat/bclib`, the Nether and the End with BetterNether and BetterEnd): each biome's chance set from the number (our hook already sets every chance from the world's record); a share of the ground found by measuring; `never` is 0.
- **Blueprint** (`compat/blueprint`): each slice's weight set from the number (our hook already sets every weight); a share of the ground found by trying a few weights on the sampled places.

## 6. Tests, written first (T-08), for every step
- **Unit tests** (D-054), each on a made-up list: the climate fence, kind tags, heirs, the closest set, rarer, `only`, defaults for biomes laid over the list, deep copies, ties settled after the edit, the record read back and applied to a changed list.
- **The test tool:** `tools\biome-test.ps1` and `tools/BiomeTest.java` brought to the new words, the trial's runner and checker folded in. Phases as now: a world with no values, a world made with design A, the same world started again with design B (its map must not change), a new world with B, and a world made without a mod then started with it. Every claim checked with its negative control on the world with no values (T-15): the maps on two squares, near the spawn and far away; real land at the places the design changed; ties at the ground (only edges left); `/locate` for what is gone (answered at once) and for what got land (found where the land holds it), a structure whose biomes are gone (T-28); the cost in absolute time: once at server start, the lookup per chunk before and after in one start, whole chunks (T-29).
- **Test designs:** `docs/progression/test-design-biomes.yaml` rewritten with the new words, and a wrong one whose every claim must fail.
- **Sets, in order:** vanilla alone; Terralith; Terralith and Foolish; the same with Tectonic; a copy with `only` and `times`; TerraBlender with Biomes We've Gone, alone and in a Tectonic copy (the owner's example); BCLib (BetterNether, BetterEnd); Blueprint (Atmospheric, Environmental); then the old instance (T-02), with the overlap scan, the names check and the hooked-mods boot.
- **The client test:** `tests/client/biome-lists.json` (spectator mode, clouds off, the camera set by the ground's height): the places a design changed, without and with it, and the biome at the ground checked; looked at before the owner is handed a world (T-31).

## 7. Order, and what the owner playtests
1. Step 1 with its tests on the small sets: a report with numbers and pictures.
2. Step 2 (TerraBlender), ending with the owner's example world, client-tested, then synced to his dev client: **his playtest**.
3. Step 3 (BCLib, Blueprint).
4. The old instance, everything: a report with numbers; shares gone from the mod.

Estimates (R-01: to be replaced by what it takes): step 1 about one session of building plus a few hours of test runs; step 2 about one session; step 3 half a session; the old instance's runs a few hours of machine time.

## 8. The checklist (`workflow.md`, part 2), point by point
1. **Who owns it:** `divine_worldgen` (biome values: D-040, D-061, D-063); code that reaches into TerraBlender, BCLib and Blueprint in their folders (D-050).
2. **Turned up by a test:** no new fix: the MCreator cases are part of the design (D-063).
3. **Least code first:** a datapack can't edit a list after mods add their entries at server start, nor TerraBlender's trees: code.
4. **General before specific:** rules by what entries are; library code only in its folder; the names check run after.
5. **Decided early:** at server start, before any land; kept by the world.
6. **The player notices nothing; vanilla stays vanilla:** no messages. With no values set the list piece still changes two things in a pack with MCreator-style mods: their land becomes decided by rule (in whole patches, the same amount as today), and their deep copies leave the caves under other biomes (D-063). Vanilla alone is untouched.
7. **Cost:** once per server start (1.9 s to 3.6 s in the trial), nothing per chunk; measured on the old instance; a target of under 5 s at server start there, to confirm.
8. **Another mod's code:** TerraBlender's trees reached with a fallback and tied to its version, a test proving the edit applied (the measure per region, before and after).
9. **Tests:** section 6.
10. **Docs:** `worldgen.md` section 18 rewritten (shares out), the explainer, the test guide, decisions, a worklog.
11. **Code principles:** C-03 and C-04 (the server thread before levels exist; the edit finished before any world-generation thread reads it), C-08 (nothing kept between worlds), C-12 (the design checked when read, a bad value never stops the game), C-17 to C-20 and C-28 (hooks into TerraBlender optional, in its folder, proven applied, with a fallback), C-26 (the measure's arrays dropped after it), C-27 (no mod named in general code), C-31 and C-32 (one dimension's failure leaves the others, and says so), C-34, C-40.

## 9. Risks and open points
- **A mod that adds entries after step 1** (a later priority) isn't caught; the checks show it (ties left over).
- **TerraBlender's layout** (its array of trees) can change with its version: the fallback and the version tie; the hooked-mods boot proves the hook.
- **The measure's spread** (wide and sparse against dense at the spawn) is compared on the first set.
- **Worlds made with shares** (test and playtest worlds) change for land not yet made.
- **`only` and vanilla's coasts:** settled, kept by default (D-064).
- **Not in this plan:** overworld patch size beyond the libraries' own (no continent scaling, 18.8); the owner's open items on copies' portals (`backlog.md`, item 01).
