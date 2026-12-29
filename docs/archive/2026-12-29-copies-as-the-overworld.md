# Worklog: what a copy has of the overworld beyond its land (2026-12-29)

> **Archive, not current.** How things are today: `docs/systems/worldgen.md`, section 8; the test: `docs/guides/test-tools.md`, "What a copy has of the overworld beyond its land". The decisions behind it: D-093 (mods' behaviours), D-094 (vanilla's).

## Where it came from
The owner, after trying the copies' portals ("its perfect"): the nether portal can't be lit in a copy, a rule he is "a bit indifferent" to; "my owrry is that some other mods might add behaviours tied to the overworld in wich i want to happen in th copies instead". The brainstorm ended in two decisions: a mod's behaviours happen where the mod lives, each looked at by itself when the mod is judged (D-093); vanilla's own happen in every copy by default, a setting each (D-094).

## What the game gives the overworld alone
Read in its code (every place that names the overworld), then seen:
- **Five spawners** (`MinecraftServer.createLevels`): phantoms, patrols, village cats, zombie sieges, the wandering trader. Every other dimension gets an empty list.
- **The clock and the weather:** the others show the overworld's and can't set them (`DerivedLevelData`), so a night slept through in a copy went on. Seen in the real game: asleep, awake, the same night.
- **Lighting a nether portal** (`BaseFireBlock.inPortalDimension`).
- Left alone: the way back from the Nether and the End to the overworld (the owner's choice for the Nether's), and world data the game keeps there (maps, scoreboards), which is one for all.
- Working in copies already, by the code, since a copy has an overworld's kind of dimension: raids, beds and respawning, compasses, lightning, villagers' days.

## What was built
`AsOverworld` and `TraderClock` in `divine_worldgen`, with two small joints into the game: an accessor for a level's list of spawners, and the answer to "can a nether portal be lit here". Sleep needs none: Forge has an event for it.
- **The game's own classes in the game's own list,** not a loop of ours beside it: they run at the same point of the tick, and a later mend of one of them (the cat spawner's freeze) reaches the copies too.
- **The trader's clock is saved:** the game throws it away for every dimension but the overworld, so in a copy the trader would have waited a full day again after every start of the game.
- **Not `/time`:** passing every "set the clock" on from a copy would have made `/time add` count once for each copy. Only the end of a night is passed on.

## Results
**On a server** (`tools\copy-life-test.ps1`; the same small village on the same floor in each world, only the waiting cut; how many came in ten seconds with every spawner due at every tick):

| | Phantoms | Cats | Siege zombies | Traders | Patrol | Night slept through, rain over | Nether portal lit |
|---|---:|---:|---:|---:|---:|---|---|
| the overworld | 234 | 12 | 19 | 9 | 102 | yes | yes |
| a copy | 200 | 13 | 16 | 17 | 58 | yes | yes |
| a copy with it all off | 0 | 0 | 0 | 0 | 0 | no | no |
| *with the old instance's mods:* the overworld | 182 | 14 | 18 | 10 | 63 | yes | yes |
| a copy | 179 | 13 | 20 | 12 | 40 | yes | yes |
| a copy with it all off | 0 | 0 | 0 | 0 | 0 | see below | no |

- Settings switched off and on while the world runs: the spawners go and come back. The trader's clock after a restart: as before it (22,800 ticks to go, 75%).
- Cost: about 0.0003 ms a tick for each copy, nobody there; the overworld's own is the same.
- With the old instance's mods, Illager Invasion's marauders came with the copy's patrols as with the overworld's.

**In the game window** (`tests\client\copy-life.json`): asleep in a copy at night, morning in the copy and in the overworld; a nether portal lit in a copy, through it, and back out in the overworld; in the copy with it off, neither. On the build before: the same night after waking, and no portal.

## Found on the way
- **The first server test failed in the overworld too,** so it was the test: it used villages where the land happened to have them, and around the player no land was loaded. The overworld as the yardstick showed it at once. Now one floor and one village of its own in each world, and it stops when its setting up didn't work.
- **Prehistoric Fauna (old instance) ends every night by itself:** its own handler sets the clock to day 0, hour 1000, whoever slept in whichever world, and the count of days starts again (patrols come from day 5 on; the difficulty and the moon go by it too). In the overworld as in a copy. For its intake, if it is ever a candidate.

## The owner's look
In the dev client, about 5 minutes; any world that has the copy (a copy's settings are read at every start). What comes by chance (phantoms, patrols, cats, sieges, the trader) can't be called up by a command, and was counted by the test above.

1. Launcher, profile **Divine (Dev)**, his world.
2. `/gamemode creative` first, then `/execute in divine_worldgen:copy run tp @s ~ 200 ~`, and down to dry ground.
3. `/give @s red_bed`, `/time set night`, place the bed and sleep in it: morning comes.
4. `/give @s obsidian 14` and `/give @s flint_and_steel`: build a nether portal in the copy and light it. Through it to the Nether; the way back leads to the overworld.
5. If he likes, `/divineworldgen copies`: what each copy has, and when its trader is next due.

## What the owner said (2026-12-29)
"just played testes it also, its working however the morning looks weird, its like it jumps to day ... the f3 always told me it was day 1 even though i slept plenty of times, is this normal?"
- **Day 1 every time:** his log has `/time set night` before each sleep (our own steps asked for it), and that command sets the clock to the night of day 0. For the next steps written: `/time add`, which keeps the count.
- **The jump:** timed on the screen with his mods, four nights in the overworld and four in a copy, the clock never set back. The same in both: 100 ticks in bed (99 once), then 3 to 20 ticks of night after waking (the game tells players the time once a second), then morning in one step (3 to 16 in the overworld, 8 to 20 in the copy). The days counted on, 0 to 8.
