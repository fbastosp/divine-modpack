# Worklog: the copies' portals: the swirl, the sea, any size (2026-12-28)

> **Archive, not current.** How things are today: `docs/systems/worldgen.md`, section 10; the portal library's review: `docs/archive/mods/custom-portal-api-reforged.md`; the tests: `docs/guides/test-tools.md`, "The copies' portals". The decisions behind it: D-023, D-091, D-092 (what was chosen and built).
> **State:** built and tested the same day, after the owner's yes, and set up in his dev game; his own playtest is to come (`docs/backlog.md`, "Next session first", item 1).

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

## Proposed to the owner (2026-12-28), before anything was built
**A portal of our own in `divine_worldgen`, in place of the library's.** Kept: the design (D-023: a frame of the copy's block, its item, its colour; lit anywhere; back to the overworld from inside its copy). Gone: the library, which patches eleven of the game's classes. The game's own functions do the rest, so nothing hooks into the game: standing in our block tells the player's game "you are in a portal", as the nether portal's block does, and vanilla's own code draws the swirl, plays the sounds and closes a screen in the way; the colour is laid on through Forge's event for that overlay. (Alternative: keep the library and mend it. About as much code, since the trip, the place and the sizes would be ours either way, and all of it as hooks into another mod's insides.)

1. **The swirl and stepping out:** as vanilla's, tick for tick, in the copy's colour, with the specks and the hum. The other side is got ready while the player stands there, in the background: the game doesn't stand still, and stepping out stops the trip at any moment, also when the land takes longer than the 4 seconds (the swirl stays full until it is ready).
2. **Dry land, both ways:** the same place when it is dry, else the nearest dry and level ground under the open sky, asked of the terrain's own formula before any land is made, then checked on the land itself. Each portal keeps its partner; a partner that was broken is built again near where it stood, not at the place that matches this side.
3. **Any size:** lit as today, 2x3 to 21x21; the trip keeps the player within the opening at both ends.

As in vanilla, only players make a portal on the other side: a mob or a thrown item goes through once there is one. Riding players don't travel.

**His to choose:**
- **No dry land within reach** (6,000 blocks; not met in 918 searches, but a copy designed as a water world could): (a) a small island of the ground around there, with the portal on it (Claude's pick); (b) a platform of the frame's block on the water, as vanilla builds one over nothing in the Nether; (c) the trip doesn't happen.
- **The size on the other side:** (a) always the smallest, as the nether portal's (Claude's pick); (b) the same as the one walked into; (c) the same, as far as the ground there is level enough.
- **Our own portal in the library's place:** yes, or mend the library.

## The checklist (`/build`)
1. **Whose is it:** the copies' portals are `divine_worldgen`'s (D-040). With a portal of our own no code for another mod is left (`compat/customportalapi` goes to history).
2. **Turned up by a playtest** (2026-12-13) and by these tests: put to the owner first.
3. **Less than code:** the library has no setting for any of it, and its newer builds don't mend it.
4. **Any mod:** the land is asked of the dimension's own generator, so of any mod's terrain; oceans and rivers are skipped by the game's biome tags, and what has no tag is judged by its ground.
5. **Decided early:** the other side is chosen and made while the player stands in the portal.
6. **The player notices nothing;** nothing of vanilla changes, and a change the library made to it goes.
7. **Cost:** measured above.
8. **Another mod's code:** none.
9. **Tests:** written, and seen failing on today's build.
10. **Written down:** `docs/systems/worldgen.md`, section 10; D-092; the tests in `docs/guides/test-tools.md`.
11. **The code principles:** named in the commit; what departs from them: nothing.

## What the owner chose
"great! sounds good!": a portal of our own ("i dont mind dropping the library completletly"); with no dry land in reach, "the portal would appear as usual in the ocean with no platform", as vanilla; the size "what vanilla usual does". Vanilla does put a ledge of one block on each side of such a portal: said to him before building, and built that way (D-092).

## What was built
How it works: `docs/systems/worldgen.md`, section 10. Choices made while building, none of them his to make but worth knowing:
- **A portal built anew takes the old one's place** (within 16 blocks, whatever its size). Without it, making your portal bigger would have left a second one standing on the other side: the first thing somebody who tries sizes does.
- **Back to where you came from, whatever the dimension.** A copy's portal lit in the Nether used to lead back to the overworld; the remembered partner decides now.
- **Natural ground before anything built:** the tag of what caves are carved through (vanilla's, and mods add their ground to it) keeps an arrival off roofs and giant mushrooms.
- **Our own picture,** drawn by `tools\PortalTexture.java` in greys and coloured by the game: the library's was made from the game's own.
- **A game without `divine_worldgen` can't join a server with it any more:** the portal is a block of ours. The library's block had the same effect.

## What the tests found on the way
- **The first build counted "in the air" as ready before its land was there:** the freeze would have come back for that case. Found by reading the code again before running it.
- **A partner broken in the Nether would have been built again on its bedrock roof:** "the surface" is no place under a roof. Found on the review of the diff; the test of it was first set up above the roof, where it proves nothing.
- **The land was ready too soon to test stepping out during the wait:** the test kit now holds the game's workers back, so that moment really comes.
- **A test that passed for the wrong reason:** the sizes, on the library, "came back" into a second portal. It asks for the portal itself now.
- **A freeze after the trip, and it isn't ours.** In thirty trips there and back the server stood still for more than a quarter of a second 24 times, up to 2 seconds, just after an arrival; with Terralith and Tectonic on both sides, up to 20 seconds. The watch of the server's ticks was taught to keep who asks for what the server waits for, and it named the game itself: it remembers the block a player stands on, doesn't forget it when they change dimension, and right after the arrival looks it up at the old coordinates, making that land while everything waits. Our trip clears it first: the same thirty trips then had one such moment left in three minutes, the game's own too (water running on land just made). In the real game our trips had never shown it: in single player the player's game answers before the next tick, which clears the memory (by the code; a player far from their server would have met it). The nether portal's trip does it in the tick of the trip itself: 0.9 of the 2.3 seconds it stands still, 6,000 blocks from the start. That one is vanilla's and is left as it is (`docs/backlog.md`, P2).
- **A way back that hadn't come after two minutes,** with Terralith and Tectonic on both sides. It asked for 5 by 5 chunks around the portal it leads to, which only the widest portals need, and the test had made 3 by 3 there. A player who looks in and turns back at once could have met the same. It asks for 3 by 3 now, and for more only when what stands there reaches further; the same trip came back within seconds.
- **The client's watch of a trip timed only the inside of each server tick,** so a wait between two ticks went unseen. It counts from one tick's start to the next one's now, and to the watch's end after the last.
- **Most of the scripts' portals stood near the world's start,** whose land is never put away, so a way back never had to load any. A new one goes 6,000 blocks out (`copy-portals-far.json`).

## Results
The three that failed in the morning and four new ones, in the real game with our mods only (`tests\client\copy-portals-*.json`): all pass on the final build, Mixin's count on (the seventh, `look`, is for the eye and ran before the last change, which it doesn't touch).

| | On the library, that morning | Ours |
|---|---|---|
| the swirl | never | from the 2nd tick, as the nether portal's |
| first trip over new land | 5.8 to 6.5 s, the game standing still for 1.6 to 2.3 of them | 4.2 s; from one server tick to the next 0.10 to 0.26 s at the arrival (0.05 is on time), the game's own work there |
| stepping out past the 4 seconds, the land not there yet | the trip happened | no trip |
| staying in until the land is there | | arrived after 7.6 s (the workers held for 7), the swirl full, no standstill |
| the farthest place from land (730 blocks) | in the air over the sea | in a clearing in the woods, 666 blocks away |
| the widest, from its last column, and back | a second portal | the same portal |
| far from the start, the widest across three chunks, its land put away meanwhile | not asked | there and back at the same portal, 4.2 s each |
| the nether portal's arrival | black | purple, as without any mod (69, 20, 123 against 66, 18, 121) |
| with a renderer that replaces the game's own | nearly black | its colour |

**Many trips, by a test player on a server** (`testkit trips`: places at random over 20,000 blocks, a portal built and lit there, in and back out again; in creative, so nobody waits the 4 seconds and the times are the land's own):

| | The library that morning, as vanilla | Ours, as vanilla | Ours, Terralith and Tectonic in the copy |
|---|---|---|---|
| trips | 30, one way | 30, there and back | 12, there and back |
| came out on dry land under the sky | 15 | 30 | 12 |
| over water, or in a cave under the sea | 15 | 0 | 0 |
| back at the very portal used | not asked | 30 | 12 |
| from the matching place | within 16 blocks, whatever is there | 21 blocks half the time, 440 the farthest | 19 blocks half the time, 629 the farthest |
| the other side made in | 0.8 s half the time, 12.1 the first, the game standing still | 1.4 s half the time, 3.0 the longest, the game going on | nine took 3 to 7 s, three 22, 28 and 38, the game going on |
| the way back got ready in | not asked | 0.9 s half the time, 1.5 the longest | 1.2 s half the time, 2.0 the longest |
| the longest the server stood still, in the whole run | those same times | 1.0 s, once (the game's own: water running on land just made); else 0.1 s | 0.18 s |

With Terralith and Tectonic on both sides, on the final build: 6 of 6 on dry land and back at the portal used; there in 5 to 6 s, two of them in 27 and 39; back within 0.8 s; the server never more than 0.04 s late.

The slow ones are places where the terrain itself is slow to make (structures asking for the height of the ground: `docs/backlog.md`, P2, "What a search still costs"); walking there would wait for it the same way. **It is longer than what the owner was told before building** (about 19 seconds at the worst, from 12 places).

**With the old instance's mods (R-03), in two halves.** The whole set in the game window was stopped for low memory as its world opened (6 GB for the game, 10.8 free before it), and wasn't tried again.

- **All its mods on a server,** with its settings (172 of the 173; Structurify is always left out, T-20), trips by a test player: 7 of 7 finished ones on dry land and back at the very portal used; there in 0.1 to 8.9 s, back within 0.3 s. Two through a copy that allows no mod, in a frame of Quark's polished jasper, which the copy leaves out; five through one shaped by Terralith and Tectonic. Six more were asked for and not reached: making the land at home for each took that pack up to minutes. The server stood still for 25, 90 and 39 s meanwhile, never in a trip (the first before any portal was used, the others while land at home was being made): the game's own checks for where a mob may appear, waiting for land not made yet (`docs/backlog.md`, P2).
- **In the game window, the mods that could get in the way,** with what they need (43 jars, 4 GB for the game). Of the 173, five hook into what the portal relies on, found by searching their hooks for the game's methods behind the swirl, the layer over the view and the change of dimension: the Aether, ModernFix, Nether Portal Fix, Structure Gel, and Better End, which needs a large compatibility layer and was only in the server half. To the other four came most mods with portals of their own (Blue Skies, the Twilight Forest, the Undergarden, Rediscovered, Unearthed Journey) and those that change the rendering or draw on the screen (Xenon, ImmediatelyFast, Jade and others). It passes: the swirl in each portal's colour, out after 3 seconds, there and back through both copies' portals (4.2 s; 6.5 the first time into the land of Terralith and Tectonic), the nether portal's trip and its purple arrival. From one server tick to the next 0.26 to 0.46 s at an arrival, where the nether portal's took 1.6. The first run failed on the test's own script: it moved the player from inside one portal straight into the next, and neither vanilla's portal nor ours takes somebody who hasn't stepped out.

## The owner's playtest
The dev client: the pack's mods with our four, the copy `divine_worldgen:copy` with its portal (mossy cobblestone, flint and steel, light brown). Steps 2 to 7 were walked first by the automated client, on the final build, with the same mods, settings and seed (`.cache\portals\playtest\walk.json`): all as described. The nether portal, step 8, was tested in the other runs. About 15 minutes; he can stop anywhere.

1. Launcher, profile **Divine (Dev)**. **A new world:** Creative, cheats on, seed `divine`. (Not "New World" from before: a fresh one starts clean.)
2. `/give @s mossy_cobblestone 64` and `/give @s flint_and_steel`. Near where you start, build a frame like a nether portal's, 4 wide and 5 tall, and light it with the flint and steel.
3. **The swirl.** `/gamemode survival`, then stand in it. A light brown swirl grows, with specks and the hum. Step out at about 3 seconds: it fades and nothing happens.
4. Step in again and stay: after 4 seconds you are through.
5. **Dry land.** Your spot is open sea in the copy. You come out on a sandy shore about 360 blocks away, the portal on the ground, the sea beside it. Step out, step back in and wait: you are at your own portal again.
6. **The other way.** `/gamemode creative`, then `/execute in divine_worldgen:copy run tp @s -2651 150 -4913`, and let yourself drop. That place is land in the copy and open sea in the overworld. Build and light a portal there and walk in (in creative you go through at once, as with a nether portal): dry land in the overworld, a few hundred blocks away.
7. **Any size.** `/execute in minecraft:overworld run tp @s 16 90 24`. Break your first portal's frame and build a bigger one in its place, any opening from 2x3 to 21x21, and light it. For the largest at once: stand on open ground beside the old one, `/fill ~-1 ~-1 ~-4 ~21 ~21 ~-4 mossy_cobblestone`, and without moving `/fill ~ ~ ~-4 ~20 ~20 ~-4 air`. Go in anywhere, at the edges too: the same portal on the shore, and back to the big one.
8. **The nether portal.** `/give @s obsidian 14`, build and light one beside it, `/gamemode survival`, go through: the purple swirl as always, and purple too in the first moment in the Nether.

**To judge, only by him:** whether the brown swirl is strong enough, and whether the portal's own picture (the whirls) is right beside the nether portal's.
