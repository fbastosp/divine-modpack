# Copies of the Nether: the worklog

> **Status:** worklog, finished · **Updated:** 2026-12-31
> **Scope:** how copies of the Nether (D-102) were tried and built: the checklist, what was run, what came out.
> **Read when:** you want to know why a copy of the Nether works as it does. How it works now: `docs/systems/worldgen.md`.

## The checklist, before the code
1. **Whose:** `divine_worldgen`, which owns the copies.
2. **Asked for by the owner** (D-102, and his order of 2026-12-31: a trial, a study of the mods, his choices, then the build).
3. **Less than code?** A datapack can add a second Nether, but not its own seed, its own mods, or stages in it: the copies' code does those.
4. **Any mod:** by how a mod adds things, never by its name. What needs work mod by mod is listed for him.
5. **Early:** a copy's land files are written before the world loads, as for the overworld copies; nothing new is asked during play.
6. **Vanilla:** the Nether and the overworld copies must not change; compared before and after.
7. **Cost:** at the world's start, and per chunk in the copy; both measured.
8. **Another mod's code:** none in the trial.
9. **Tests:** the copy against the real Nether, same seed, block for block; the Nether against itself as the yardstick; a wrong copy as the check that the test can fail.
10. **Written down:** here, `docs/systems/worldgen.md`, a decision once he has chosen.
11. **Principles:** the review card on the diff.

## Read in the game's code before the trial
- The Nether's biome map uses three noises the game seeds by their exact name (`temperature`, `vegetation`, `offset`: `RandomState`, only with the old kind of randomness, which the Nether uses). Our copies rename every noise; renamed, these three would give another biome map. A copy keeps their names; the game doesn't read what their files say in that case.
- The rest of what makes the Nether (its ceiling, heat, no beds, 1 block for 8, its fog) is in its dimension type, which a copy takes along.
- By the name of the Nether alone the game decides: where a nether portal leads and where it can be lit, and the advancement for entering it.

## How the old modpack's mods add to the Nether (read, not run)
All 173 jars: their data files, and every class searched for the Nether's names (33 jars name it; most only for a map, a clock or a screen).

| How | Mods | In a copy |
|---|---|---|
| Spawns, features and structures by biome, through the game's own files | Alex's Mobs, Enderman Overhaul, Species, Legendary Monsters, Majrusz's Difficulty, Born in Chaos | expected to work as in the overworld copies: the biomes keep their names |
| The same, and the feature asks "is this the Nether?" in code while it runs | Stalwart Dungeons | expected: a copy of the Nether answers "the Nether" to an allowed mod's code (`ModScope`) |
| Rewrites the Nether's own files (terrain, biomes, layout) | Incendium | expected: the copy's files are read from vanilla plus its allowed mods. Its commands that ask for the Nether by name (three found) don't reach a copy |
| Replaces the whole biome map through BCLib | BetterNether | needs work in BCLib's folder, once for every mod that uses BCLib (below) |
| Biomes through TerraBlender's Nether half | none of the old modpack's (Biomes We've Gone and Galosphere use the overworld half) | needs a small general piece: the copy put in TerraBlender's Nether list |
| A generator run through a library that asks for the dimension | Quark, through Zeta (obsidian spikes, stone clusters) | handled for overworld copies; to be tried |
| A timer or a creature's own code that names the Nether, outside world generation | Goblin Traders (the vein goblin's visits), Alex's Mobs (four creatures that ask whether they are in the Nether), Cataclysm (what its bosses note in the Nether's record) | mod by mod, each judged when the mod is (D-093); the creatures themselves can still spawn |

**BetterNether, closely.** Its biomes, plants, structures and mobs are ordinary entries of the game's lists. What isn't ordinary is where its biomes lie: BCLib gives the Nether a map of its own.
- Any dimension's file may ask for that map by name, so a copy can.
- The map takes its seed from the level, which for a copy is the copy's own.
- It draws from every Nether biome installed: a copy has to leave out those of mods it doesn't allow.
- The ground of each biome (its surface rules) is laid into every dimension that uses BCLib's generator, but only for the dimension named the Nether does it go in under the bedrock rule. For a copy it would go in above it: its floor and roof of bedrock would be at risk. This has to be put right.
- A few of its changes to vanilla's own Nether biomes are made in code, for the Nether by name. The biomes are shared by all dimensions, so a copy's own definitions have to be checked for them.

## The trial: yes, a plain copy of the Nether works
- **What was added:** a copy's entry may say `"of": "minecraft:the_nether"`; without it, it is a copy of the overworld as before. A copy of the Nether gets none of what only the overworld has (sleep, phantoms and the rest).
- **Block for block** (`tools\worldgen-1to1.ps1 -Of minecraft:the_nether -Name nether`, 294 chunks at six places, 19.3 million blocks; `analysis/worldgen/nether-vanilla.md`): the same biome in every column; 0.323% of blocks differ from the real Nether, which differs from itself by 0.313% between two runs. The copy on another seed was told apart (989,672 of 3,211,264 blocks at the first place), so the check can fail.
- **In the game window** (`tests\client\nether-copies.json`, 136 s, no error in the log): the real Nether and the copy on its seed look the same, the fog included; the copy on its own seed is another land. Pictures: `analysis/worldgen/nether-trial-*.png`. The first of the two places was a view into a wall and shows little.
- **After these runs** only the reading of `"of"` was rewritten (so that a unit test can reach it); the land's code is the one that ran.
- **Not tested yet:** mobs and structures counted in a copy, any mod in one, stages and amounts, a way in, its cost; the overworld copies compared with before. The jar from before the change is kept for that: `.cache/nether-copies/before/`.

## What the portal's code must learn (read)
- It goes back from a copy to the overworld, always, and can be lit anywhere: both depend on the owner's choice.
- It looks for dry land by the height of the ground under the open sky. Under the Nether's roof that is the top of the bedrock: a search for a floor inside is needed.
- 1 block for 8 comes from the dimension type, which the trips already ask.

## Step 1: the land and the behaviours (D-112)
- `as_nether` in a copy's entry: `one_for_eight`, `heat` (water dries, lava runs: one switch in the game), `beds_explode`, `respawn_anchors`, `piglins_safe`, `nether_portals`; all on unless it says false. The game's own switches in the dimension's type, written before the world loads; they change at a restart.
- `tools\nether-copies-test.ps1` (two server starts, about two minutes; `analysis/worldgen/nether-behaviour.md`), 25 of 25: a copy answers as the Nether does (what spawns, the nearest fortress and bastion, lava, a piglin, a bed, an anchor, a nether portal), and with everything off each behaviour is gone.
- **The rest unchanged,** against the build from before all this: an overworld copy and the normal Nether, at two places each: no column of another biome, at most 0.032% of blocks. Our mods only; the old modpack still to come.

## Step 2: the portal (D-112)
- Under a roof, dry land is a floor inside: the one nearest to the height the portal comes from, over the lava, under the roof, with room for a portal (`DryLand.floor`); the look at the real land no longer takes the top of the roof for a floor either (`Room`).
- In the game window (`tests\client\nether-copies-portal.json`, 135 s, every expectation held, no error in the log): from the overworld and back, 1 block for 8; from an overworld copy and back up to it; one lit anew inside, out in the overworld; a nether portal lit inside, to the normal Nether; from the normal Nether, 1 for 1. Longest frame 114 ms, at an arrival.
- The overworld copies' own trip test again (`copy-portals-trip.json`, 130 s): held.

## Step 3: the mods
A copy against the mod's own Nether, same seed, block by block, four places of 49 chunks (`tools\worldgen-1to1.ps1 -Of minecraft:the_nether`):

| Mod | How it adds | Copy: other biomes | Copy: blocks that differ | Its own Nether twice |
|---|---|---:|---:|---:|
| Incendium | rewrites the Nether's files | 0 | 0.123% | 0.126% |
| Biomes O' Plenty (not of the old modpack) | TerraBlender's Nether half | 0 | 0.231% | 0.169% |
| BetterNether, first run | BCLib's own map | 2,745 of 50,176 columns, all at one place | 2.757% | 1.844% |

BetterNether's first run failed, for two reasons: the ground rules went in before the bedrock's (BCLib does otherwise only for the dimension named the Nether: a copy is now treated as it, `BclibSurfaceMixin`), and the biomes of one place.
- **The bedrock, after the fix:** the copy differs in 2.045% of blocks, BetterNether's own Nether from itself in 1.942%; no bedrock among the common differences any more.
- **The biomes of that one place** are still other ones than in the comparison's first world. Three copies on one seed, visited in three ways, have the same biomes there, and so has the real Nether when it is gone to straight away.

## Step 4: stages and amounts
`tools\nether-copies-stages.ps1`, 32 of 32 (`analysis/worldgen/nether-stages.md`): before the stage, with it open and closed again, the Nether and the copy answer alike: a mob that waits, a ghast's share of its list, a fortress found or not, quartz in new land (389.8 and 389.5 blocks a chunk at three times the pack's), a piglin's health. No code was needed. Its first run called six checks wrong, in the Nether and in the copy alike: the test read a weight without its scale and asked for a piglin before its land was active.
- **A flaw of BCLib's own,** seen in the real Nether without a copy in play: BetterNether's biomes at a place depend on what was visited before it. The real Nether, gone to straight away, has the biomes of the copies there; after two other places, other ones in the very 2,745 columns. By its code: a tall biome is written into every layer of the map except the one asked first (`HexBiomeMap.getChunk` puts the layer it is making over the corrected one). A fix would be `divine_patches`' and is the owner's to decide.

## Step 5: with the whole old modpack, on a server (5 GB)
| | Older build, one overworld copy | Today, two copies of the Nether beside it |
|---|---:|---:|
| The start, with the land around the spawn | 185.2 s | 185.7 s |
| New land in the normal Nether, a chunk | 203.6 ms | 194.0 ms |
| New land in the crazy nether (three mods), a chunk | | 72.5 ms |
| New land in the copy with no mod, a chunk | | 43.9 ms |
| The whole server's tick, right after | 9.2 ms | 9.4 ms |

One run each: small differences mean nothing. Just before each reading a square of the measured dimensions had been made.
- **The overworld copy** against the older build: the same biomes, 0.043% of blocks (the older build twice: 0.026%).
- **The normal Nether:** the same biomes, 4.4% of blocks, where the older build twice gave 2.0%: ores in other spots. Not ours: with BetterNether alone, the older build with two overworld copies added moves 1.94% of the blocks, today's with a copy of the Nether 2.13%, the same kinds (the older build twice: 0.99%). What BetterNether's Nether places follows an order that isn't the same in every setup. Without BetterNether the normal Nether equals the older build's (0.003%).
- The first try at 6 GB was stopped when the PC ran low on memory; at 5 GB both parts ran.

## What the check of "left out" found
`tools\nether-copies-keepout.ps1` (BetterNether; the normal Nether leaving it out, a copy allowing nothing, a copy allowing it) was the first run with a mod installed and *not* allowed, and it failed:
- **The copy that allows nothing had BetterNether's biomes.** Fabric's biome library adds them to vanilla's Nether layout in code, and BCLib only as a world loads, after the copy's files were written. A copy of the Nether has its layout written out in full now, always. After: none of its blocks in 75 chunks, none of its biomes; in the copy that allows it 84,388 blocks and 22 biomes. The old modpack's server run above was made before this fix, so its "copy with no mod" did hold BetterNether's biomes then, without their plants: its 43.9 ms may be off.
- **The normal Nether that leaves it out** kept a few of its biomes (drawn by BCLib inside vanilla's): gone now. Its three ores still get in: BetterNether adds them to vanilla's biomes in code, as features without a name. A known gap (`docs/backlog.md`).
- Repeated with the final code: the plain copy (0.340% of blocks, the Nether twice 0.388%, no other biome) and Biomes O' Plenty (0.174% and 0.233%, no other biome).

## Step 5, in the game window: the whole old modpack
`tests\client\nether-copies-big.json`, 172 mods, 5 GB, 10 minutes, every expectation held: from the overworld to the crazy nether (BetterNether, Born in Chaos, Alex's Mobs) and back, from an overworld copy and back up to it, a nether portal inside to the normal Nether, the copy with no mod and back. Each way in took 3 to 6 seconds, the land being made. In the crazy nether about 116 frames a second, the longest frame 40 to 89 ms; the longest of the whole run, 712 ms, came once around the trip to the copy with no mod. The game's log had 287 errors; the same set gave 286 on 2026-12-30, before copies of the Nether existed. Picture: `analysis/worldgen/nether-crazy-old-modpack.png`.
The first try failed by the script's own fault: the player held a mod's guide book, so no portal was lit; the script empties the inventory first now, and asks of every portal whether it is lit.

## The owner's playtest, and a normal Nether that is vanilla only
The owner, 2026-12-31, after the build: "great job!", and for his playtest: "i want the orginal to be vanilla only, i want a second one with the better nether and incendium and third one with biomes o plnety only". The first wasn't possible yet: BetterNether's ores got in, and what Incendium rewrote of the Nether's files was undone only for the overworld.
- **Built:** the overworld's undo made to serve the Nether (`Copies.undoIn`, `Layouts.onlyNetherUses`); BCLib kept from replacing a Nether that wants none of its mods (`BclibEnforceMixin`); features of left-out mods taken off vanilla's biomes by name; TerraBlender's regions left out of the normal Nether. And for the mix: a copy with BCLib's map had none of Incendium's biomes, since BCLib learns of them only where it replaces another map; it is told now.
- **Measured** (`tools\nether-copies-playtest.ps1`): against a world with our mods only, with Incendium and Biomes O' Plenty left out the Nether differs in at most 0.216% of blocks and the overworld in 0.011%, no other biome, the same fortress. With BetterNether's library in as well, decorations land elsewhere (2 to 11% of blocks), in the same amounts (at most 0.27% more of one block than of another), without a block of any mod. "crazy": 22 biomes of BetterNether, 8 of Incendium, 5 of vanilla. "plenty": 5 of Biomes O' Plenty, 5 of vanilla.
- **In the game window** (`tests\client\nether-copies-playtest.json`, 5 minutes): every trip held. The first way into "crazy" took 14 seconds, its land being made.
- **A rule not kept in time:** Biomes O' Plenty and GlitchCore ran on test servers this day before a malware check was found written down for them (S-03). Done afterwards for the nine files new to his game: all "Passed" at Modgrade.
- BetterNether's ores are out of the normal Nether too: no block of any mod at the three places the test above looks at. `tools\nether-copies-keepout.ps1` was run again before it was made to ask for that as well: it held for the biomes and the copies.
- The overworld copies and the normal Nether against the build from before all this, our mods only: 25 of 25 again, at most 0.040% of blocks.

## After his playtest: three questions
The owner, 2026-12-31: "i playtested the three nethers and it went well, congrats!", then: is the floating land of the vanilla Nether vanilla; the portals' shapes (D-113); and "how did you handle exceptions, does the code and implementation goes with our principles? did you review the code?".
- **Floating blocks are vanilla's own** (`tools\Floating.java`, which reads saved land): a game with no mod at all on his world's seed, the 1,257 chunks both worlds have: 1,109 floating pieces of up to 12 blocks (0.88 a chunk), his normal Nether 1,152 (0.92); the same number in 1,143 chunks. The rest is BCLib moving decorations.
- **The review** (the whole diff, against the code principles) found, and it was mended:
  - With BetterNether behind a stage, its ores were in the normal Nether before the stage (3.0 cincinnasite a chunk; seen failing, then none; `tools\nether-copies-lock.ps1`).
  - One copy that couldn't be made took every copy down, or the start with it (a broken test mod: the server didn't start; then it did, without that copy; `tools\nether-copies-broken.ps1`). This was so for the overworld copies too.
  - A mod's file with an unexpected value could have thrown out of a hook while a world loads; a list of biomes kept from one world to the next; two copies of the same settings reader.
- **Portal shapes in the game** (`tests\client\copy-portals-shapes.json`, 116 s): a ring, an L, a door for one, a block in the middle: lit, there and back into the same opening; one not closed stays unlit; a broken frame puts it out. `copy-portals-sizes.json` again: held (its 1x3 frame lights now, on purpose).
- `tools\nether-copies-test.ps1` called a piglin wrong: its question looked in every dimension. Asked in its own place now; watched by hand, four of four turned.
- **The whole old modpack in the game window again,** with the final code (`nether-copies-big.json`, 10 minutes): every expectation held, about 116 frames a second in the crazy nether, 286 errors in the log as before copies of the Nether existed. The build is in his game, his world untouched.

## 2027-01-01: the decorations' places, given back (D-114)
The owner read that BCLib moves decorations ("whwat? its supposed to be vanilla..") and said yes to the fix; he asked for other seeds too.
- **The cause:** BCLib's `ChunkGeneratorMixin` turns the seed of each decoration a little further than the last, in every dimension. **Built:** `BclibSeedMixin`, after it, on the game's own step: where every mod that brings biomes for BCLib is left out, the seed the game worked out itself. One hook, in BCLib's folder; whether a mod is left out is worked out once per chunk.
- **Seen failing first** (`tools\nether-copies-playtest.ps1`, strict about places now, the copies compared too with `-Against` and `-Same`): the build before, 8 places of 8 wrong on each of two seeds, 1.4 to 11.4% of blocks. **After:** 0.000 to 0.016% on the seed `divine`.
- **Other seeds** (the owner's own world's against our mods only, `mountain`, `-77120453`): two places of 20 passed the fixed limit of 1% (1.16%, 1.44%). The same land made twice without BCLib differs as much there (1.13%, 1.28%: basalt deltas, jungle trees), so the test makes the first world twice now and measures against that. With it: passed, and the old build fails all 8.
- **With the whole old modpack** (a server, 152 jars): started, the hook applied in both copies that allow nothing, 549 errors in the log (552 before the fix). Not run again in the game window with that modpack.
- **Cost:** none to be measured. Old and new build by turns, the same land, the owner's playtest mods: 65.2 ms a chunk before, 65.3 after (three rounds of six surveys each). A first reading with the old modpack was 12 to 18% slower in the copies, but as much slower in the normal Nether and at the start, where the fix does nothing: the PC was busier.
- **Not reached:** a dimension that allows a mod built on BCLib keeps BCLib's places, also before that mod's stage.
