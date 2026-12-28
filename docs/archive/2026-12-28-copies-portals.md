# Worklog: the copies' portals: the swirl, the sea, any size (begun 2026-12-28)

> **Archive, not current.** How things are today: `docs/systems/worldgen.md`, section 10; the portal library's review: `docs/archive/mods/custom-portal-api-reforged.md`; the tests: `docs/guides/test-tools.md`, "The copies' portals". The decisions behind it: D-023, D-091.
> **State:** each problem reproduced in the real game, the causes found, the land search measured. What to build is with the owner (`docs/backlog.md`, "Next session first", item 1). Nothing of the feature is built.

## What the owner asked (2026-12-28)
> 1. The travel animation. In survival, standing in a copy's portal should show the same swirl as a nether portal, in the portal's own colour, and stepping out should cancel the trip. Today there's no swirl and stepping out doesn't cancel.
> 2. No portal in the ocean. When I go through, I should arrive on dry land, in both directions, and going back should bring me to the portal I came from. Finding land can't freeze the game or make the trip much longer.
> 3. Portals of any size, like the nether portal in vanilla: whatever size I build should light and work both ways.

Reproduce first, then what was found, what is proposed and what it costs, with options where the choice is his; build on his yes. Nether portals must still work as in vanilla. The other portal ideas (lighting a nether portal inside a copy) wait.

## Reproduced, in the real game
Survival, single player, our four mods and Custom Portal API Reforged 1.0.2, the seed `divine`, a copy that allows no mod; portals lit by a real click. The scripts: `tests\client\copy-portals-*.json`.

| Asked | Nether portal | Copy's portal |
|---|---|---|
| the swirl | from the 2nd tick, full at the 81st (4 s) | never, in five trips |
| out after 3 s | no trip | no trip: stepping out does cancel |
| out just after 4 s, the other side not made yet | (vanilla shows its loading screen by then) | the trip happens all the same, 5.8 s after stepping in |
| the game stands still, first trip | 1.9 to 2.3 s, behind the loading screen | 1.6 to 2.3 s, with nothing on the screen |
| ... a trip already made once | not measured | 0.7 to 0.8 s |
| over the sea | (the Nether has none) | the portal hangs in the air over open water: 97% of the land within 8 blocks is sea |
| back again | not asked | the same portal, to the block |
| sizes | 21x21 lights, 22x22 doesn't | 2x3, 3x3, 5x5, 2x21, 21x3, 21x21, turned the other way and without corners light; 22x22 and 1x3 don't |
| 5 wide, there and back from the right end | not asked | works, but on the way back the player appears inside the frame and is pushed out |
| the widest (21), in at its last column | not asked | arrives inside the frame and is pushed out; in two runs of three it was then sent back by itself, 4 s later. It never comes back to the portal it left by: a second one is built, on top of the first or in the ground under it |

So of the three: the swirl is missing outright; stepping out works until the 4 seconds are up, and what the owner met is the time after them, when the server is busy making land and nothing says so; any size already lights, and it is the trip back that breaks, for the widest.

## The causes
In the library's code (1.0.2; `docs/archive/mods/custom-portal-api-reforged.md` lists every fault with its place):
- **The swirl:** the port's own copy of vanilla's method asks "am I in a nether portal?" in the branch it only enters when the answer is no.
- **The trip that can't be stopped:** vanilla tells the player's game of the trip (the loading screen) and then makes the land; the library makes the land first. Both do it inside one server tick, so the game stands still.
- **The sea:** it looks 16 blocks around for room anywhere in a column, from the top down to y 3, and with none builds at the height the player left from. Over the sea that means in the air above it, or in a cave under its bed.
- **The sizes:** the place inside a portal is carried over as a share of its width and never kept within the edges; and from the last column of a 21-wide portal the library can't find its own frame.

**Found beside them:** with the library installed, the first moment after arriving through a **nether** portal is black where vanilla's is purple (mean colour of the screen 15, 11, 9 against 66, 18, 121 without it). It breaks "vanilla stays as players know it" (D-032) in every world, copies or not. The portal's drifting specks and hum are missing too (a newer build of the library mends only those), and with a renderer that replaces the game's own (Xenon, Embeddium's kind; a pack for weak PCs will have one) the portal loses its colour and is nearly black.

## Measured for the proposal
**How far dry land is, and what finding it costs** (`testkit landsearch`, no land made): the dimension's own generator is asked, ring by ring, for the nearest place whose biome is no ocean or river and whose ground stands above the sea and is level. 400 places at random over 60,000 blocks in each of five worlds (the overworld and four copies, five seeds), 918 of them at sea:

| | |
|---|---|
| dry land found | for all 918 |
| distance | half within 128 to 143 blocks, nine in ten within 345 to 389, the farthest 861 |
| one search's work | half within 0.08 s, the longest 0.34 s, off the server's thread |

**Where the library puts arrivals today** (`testkit arrivals`, its own method, places picked at random, land made fresh):

| Copy | Dry land under the sky | Over open water | In a cave under the sea | The game stands still, each time |
|---|---:|---:|---:|---|
| as vanilla (30 places) | 15 | 8 | 7 | 0.8 s (half the time), 12.1 s the first |
| shaped by Terralith and Tectonic (12 places) | 7 | 2 | 3 | 5.0 s (half the time), 24.5 s the longest |

**How level the ground must be for a bigger portal on the other side** (places at sea, as above; "wide" is the whole frame): as vanilla, half the time within 143 blocks for a frame 4, 7 or 12 wide and 202 for the widest (23), the farthest 730 to 771; with Terralith and Tectonic 231, 231, 256 and 286, the farthest 1,313. The looks cost more: 0.06 s for 4 wide and 0.28 for 23 (as vanilla), 1.0 and 2.9 s (Terralith and Tectonic), the longest 0.4, 2.2, 4.3 and 21 s, all off the server's thread.

**The other side got ready in the background** (`testkit landready`, beside the watch of the server's ticks; fresh land, places at random, the nearest dry land searched for and then the 3 by 3 chunks around it made while the game goes on):

| Copy | The search | The land | The longest server tick meanwhile |
|---|---|---|---|
| as vanilla (12 places) | 0.05 s half the time, 0.10 the longest | 1.4 s half the time, 3.8 the longest | 80 ms (no standstill) |
| Terralith and Tectonic (12 places) | 0.55 s, 1.95 | 5.5 s, 16.8 | 68 ms |

So a first trip in a copy as vanilla takes the 4 seconds of the swirl and no more. With Terralith and Tectonic it would take about 6 seconds where today it is 4 and then a standstill of about 5; at the worst about 19 where today it was 28. Every later trip finds the land made.

**Learned on the way:** the game drops its own request for land around a portal after 15 seconds, so land that takes longer never comes unless it is asked for again; and that request asks for 7 by 7 chunks where 3 by 3 are enough. A first timing on a kept world counted land already made (half the places) and was thrown away.

**Not tested:** the old instance's mods in the game; whether the terrain formula's dry ground is what the land really has there (trees, lava, a village on the spot): checked while building. Two players at once.

## Proposed to the owner (2026-12-28), nothing built
**A portal of our own in `divine_worldgen`, in place of the library's.** Kept: the design (D-023: a frame of the copy's block, its item, its colour; lit anywhere; back to the overworld from inside its copy). Gone: the library, which patches eleven of the game's classes. The game's own functions do the rest, so nothing hooks into the game: standing in our block tells the player's game "you are in a portal", as the nether portal's block does, and vanilla's own code draws the swirl, plays the sounds and closes a screen in the way; the colour is laid on through Forge's event for that overlay. (Alternative: keep the library and mend it. About as much code, since the trip, the place and the sizes would be ours either way, and all of it as hooks into another mod's insides.)

1. **The swirl and stepping out:** as vanilla's, tick for tick, in the copy's colour, with the specks and the hum. The other side is got ready while the player stands there, in the background: the game doesn't stand still, and stepping out stops the trip at any moment, also when the land takes longer than the 4 seconds (the swirl stays full until it is ready).
2. **Dry land, both ways:** the same place when it is dry, else the nearest dry and level ground under the open sky, asked of the terrain's own formula before any land is made, then checked on the land itself. Each portal keeps its partner; a partner that was broken is built again near where it stood, not at the place that matches this side.
3. **Any size:** lit as today, 2x3 to 21x21; the trip keeps the player within the opening at both ends.

As in vanilla, only players make a portal on the other side: a mob or a thrown item goes through once there is one. Riding players don't travel.

**His to choose:**
- **No dry land within reach** (6,000 blocks; not met in 918 searches, but a copy designed as a water world could): (a) a small island of the ground around there, with the portal on it (Claude's pick); (b) a platform of the frame's block on the water, as vanilla builds one over nothing in the Nether; (c) the trip doesn't happen.
- **The size on the other side:** (a) always the smallest, as the nether portal's (Claude's pick); (b) the same as the one walked into; (c) the same, as far as the ground there is level enough.
- **Our own portal in the library's place:** yes, or mend the library.

## The checklist (`/build`), as far as it goes before building
1. **Whose is it:** the copies' portals are `divine_worldgen`'s (D-040). With a portal of our own no code for another mod is left (`compat/customportalapi` goes to history).
2. **Turned up by a playtest** (2026-12-13) and by these tests: put to the owner first.
3. **Less than code:** the library has no setting for any of it, and its newer builds don't mend it.
4. **Any mod:** the land is asked of the dimension's own generator, so of any mod's terrain; oceans and rivers are skipped by the game's biome tags, and what has no tag is judged by its ground.
5. **Decided early:** the other side is chosen and made while the player stands in the portal.
6. **The player notices nothing;** nothing of vanilla changes, and a change the library made to it goes.
7. **Cost:** measured above.
8. **Another mod's code:** none.
9. **Tests:** written, and seen failing on today's build.
