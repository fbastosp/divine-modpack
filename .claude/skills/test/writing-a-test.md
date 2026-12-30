# Writing a test, or a tool that measures

For a new check, a new test tool, a script for the test client. Each line is a way a test of ours has lied. The stories: `docs/archive/2026-12-23-rules-with-their-stories.md`, by number.

## Before the code
- **Write the test first:** what the test player does, and what counts as a failure (T-08).
- **It must be able to fail.** Plan its control with it: a design that claims what didn't happen, the fix switched off, the build before (T-15).

## What it expects
- **From the design, never from the run it judges.** A claim read out of the run's own record holds for any design, so its control passes too and proves nothing (T-34).
- **From vanilla only when its moment came:** what a tag holds and which trade a villager picks change with the mods. Otherwise "not judged" (T-40).
- **Read the yardstick with the same facts** as what is compared to it: one dumped before the rules load lacks what only the rules ask for (T-17).
- **"Enough" is how many the data should hold,** not a share alone: 9% of 500 rolls is 44 (T-18).
- **Two samples can agree by chance:** some mods toss a coin for a creature's stats (an elephant with tusks or without). What may be random is read many times before it is called fixed (2026-12-30).
- **What a person sees is asked of what draws it,** not only of the number behind it: every sword's uses were right, and the bar under it was drawn from another number (2026-12-30).
- **What comes out at the end, not only each step:** an effect that brings another was changed twice, each time by the right number: right at every step, and four times as long instead of twice (2026-12-30).
- **A victim that reacts:** the villager of the fights has no totem, no armour and no thorns, so nobody saw that what those do counted as the striker's doing (2026-12-30).
- **Whoever writes the code and its checker misreads the design once for both.** What the checker expects is for the second reader too (D-107): both took a hit that names nobody for nobody's (2026-12-30).

## The moment
- **Bring the moment about; don't wait for luck.** If the check needs a search still running when the server stops, hold the thread that runs it (`testkit holdsearches`, `holdworkers`) (T-42).
- **Wait for your own result,** by name or id, never for "something ended"; start once the queue is idle (T-40).
- **What the game changes back by itself is counted over time,** never read once (T-47).
- **Let what you just placed settle** a few ticks before calling the state clean: a comparator still has work to do (T-47).
- **Delete the old result file first,** or the last run's answer is read as this one's (T-30).
- **A slow thing gets a time budget,** and what hit it is reported: a treasure map can search for minutes (T-12).

## The setup
- **Check your own setup before judging by it:** the chunk still loaded, the test player alive and in the right dimension, the block still there (T-43). Known traps:
  - a `forceload add` of a chunk already forced makes the game forget to save the list: force each chunk once;
  - a dead player isn't ticked: give it resistance, water breathing and fire resistance;
  - an instance's own scripts can send the player back out of a dimension: read where it is after each move;
  - in the old instance TerraBlender fills any dimension of the overworld's type, and mods switch off vanilla kinds of structure: bring your own kinds.
- **The same spot in every world,** on a floor of its own: drops and loot follow the biome under the player, and the spawn moves with the mods (T-14).
- **Not only at the world's start:** the land around it is never put away, so nothing there has to be loaded again, and two worlds' coordinates lie close together. What makes or fetches land is also tried far off (T-50).
- **Don't do what opens the stage under test:** leave its trigger mob, item or place out (T-11).
- **A step put in the middle leaves things as it found them:** the player's place, its hands, the settings (T-48).
- **A stand-in for a person takes every step the game takes for one:** a player removed without being marked as gone kept its search running (T-48).
- **A client "without our mods" still needs the test driver:** `-NoOwnMods -ExtraMods <the divine_tools jar>` (T-10).

## Reading what came out
- **A reading that isn't there fails,** it is never skipped: after a restart nobody had brought the test player back, and four phases passed without them, silently (2026-12-30).
- **Keep the test's own work out of the measure:** put a mark before it inspects anything (T-06).
- **A freeze is counted from one tick's start to the next one's, and asked whom it waits for** (`testkit ticks`): a watch that timed only the inside of each tick missed what came between two, and only the kept stack told that a wait of up to 20 s was the game's own, not ours (T-49).
- **Two pieces of land are compared part by part:** one biome, one height band, against the rock there. Totals differ by more than the effect (T-16).
- **A climate map is read at the ground too:** from the sky, ties between biomes never show (T-32).
- **Look for our loggers and our messages in a log,** not for our name: the project's folder is called Divine, so every path has it (T-41).
- **The remote console** cuts a long answer into packets: read all of them, as `Invoke-Rcon` in `tools\server.ps1` does (T-46). It hangs up on a question longer than about 1,400 letters: 65 mods asked about one by one didn't fit.
- **Two things can share a name:** Ice and Fire and Minecraft each have an advancement called "Suit Up". Tell them apart by what the game holds, not by the text a player reads.
- **A tool that measures shows its control in every run:** a fault made on purpose that it must see, and a rest it must show as nothing (T-44).

Then: `.claude/rules/tools-and-tests.md`, "A tool of ours", for where the new tool is written down.
