# Step 5, built: how strong mobs, items and the player are (`divine_scaling`)

> **Worklog,** started 2026-12-29. How it works today: `docs/systems/scaling.md`. Before it: the list of special powers (`2026-12-29-mob-and-item-powers.md`).
> **Asked by the owner:** "to make any mob, boss or item stronger or weaker from the design file. Not only base stats [...] but also what they do beyond them". In small steps, each tested before the next: mobs' base stats, the damage of everything a mob does, items' base stats, the powers they pick, the player's own power.

## Step 1: mobs' base stats

### The checklist, before any code
1. **Whose is it?** `divine_scaling`, new (D-040, D-043). It asks `divine_stage` which stages are open and in what order; nobody else changes.
2. **Did a test turn it up?** No, the owner's request. Decided: D-108 (a number for each thing), D-109 (vanilla's better gear by stage). Not decided, and not needed yet: which powers.
3. **Can less than code do it?** A few mods have settings for their own creatures (8 of the old modpack's), none by stage. No datapack changes a creature's stats. The mods that do were compared (D-043). So ours, as little as possible: the game's own way of raising a stat (a modifier), added at Forge's event for a creature joining the world. No hook for the stats themselves.
4. **Does it work for any mod?** By what a mob is called: its id, a pattern, a #tag, its mod. Any stat the game knows, a mod's own included, by its id. It doesn't reach: creatures that keep their health in a number of their own, creatures moved by their own code and not by the speed stat, and "bosses" that aren't living creatures to the game. The test on the old modpack lists them.
5. **Decided early?** Which lines name which mob is worked out when the settings or the tags load; what each named mob gets, again when a stage opens. At a spawn: one lookup.
6. **Will the player notice nothing, and vanilla stay?** Only what the design names changes. A mob keeps what it spawned with.
7. **Cost?** Paid once, as a mob spawns; nothing each tick. To measure: time per spawn for a mob not named and for a named one, and what a stage opening adds. Before and after, on the old modpack.
8. **Another mod's code?** No.
9. **Tests.** First, each seen to fail:
   - unit tests: which line wins, each number on its own, the last stage wins, dimensions, `*:*`, wrong values, what current health becomes, what the game's limit cuts;
   - the generator: a design with mistakes is refused, each with its reason;
   - the game: every living creature spawned with no rules, with the rules from the start, and at each stage; its stats read and worked out again by a checker that shares no code with the mod. Also: a mob spawned before a stage keeps its strength after it, after a restart and through a portal; the Wither built from blocks; a raid's bar;
   - on vanilla first, then with the old modpack's mods.
10. **Written down:** `docs/systems/scaling.md`, the design file's format (`docs/progression/README.md`), the tools (`docs/guides/tools.md`, `test-tools.md`), this page.
11. **Code principles it meets:** C-02 (nothing on the client), C-04 (finished tables, swapped in one write), C-07 (the event, last among its listeners), C-08 (cleared when the server stops), C-12 (bad settings refused, the last good ones kept), C-17 to C-22 (three small accessors), C-23 and C-24 (a lookup, measured), C-26, C-31, C-34, C-35, C-38 to C-40.

### What the game's code says, and what follows
- **A modifier multiplies whatever the stat becomes later** (the game applies "times" last). 60 mobs of the old modpack get their stats from their own mod as they spawn, and some later still: ours holds through both. Changing the kind's starting stats instead, once per stage, would be simpler and free, but those mods write over it, and a mob saved before a stage would come back with the new strength.
- **A mob crossing a portal is a new creature to the game,** with everything it had copied. So a named mob carries a small mark, saved with it: it has had its strength.
- **Current health:** a full mob stays full; a wounded one keeps the same share. One exception, vanilla's: the Wither is summoned at a third of its health and gains 220 while it charges. With double health and the same share it would start its fight at 70%, so there the same *amount* is missing. No mod read so far is born that way.
- **How far a mob notices** is copied by the game into its hunting behaviour as the mob is made, before its stats are changed: raising the stat alone would only make it follow longer. For a mob given `sight`, the behaviour is told the new distance.
- **A raid's bar** counts its raiders' health before they join the world: with more health it would stay full too long. The raid is told.
- **`*:*`** means the same as for spawns and structures: mobs in the three vanilla dimensions and the overworld copies, unless the line names dimensions (D-079).

### How it went
- **Unit tests first:** 15, of which 14 failed on empty code (the fifteenth, "no settings are no lines", is true of empty code). All pass on the real one. The matching of names is written again here, four lines, though `divine_stage` has it: unit tests can't call the game from `divine_stage`'s finished jar (its names for the game's methods are the shipped ones). The reading of a name is shared.
- **The generator** refuses each of ten mistakes with its own reason and writes nothing.
- **On vanilla,** 80 kinds of living creature in three dimensions. First full run: every stat right (27,995 readings), the Wither from blocks full when done charging (600 of 600 at twice its health, 900 of 900 at three times), a raid's count right (144, 144), a husk noticing a player at 55 blocks with `sight: 2` and not without. 219 checks failed, all by faults of the test, not of the mod:
  - llamas hunt from a quarter and polar bears from half of what their stat says, by the game's own rule: the checker expected the whole;
  - the checker took a random stat (how far a creature sees) for a fixed one in the Nether and the End, read only once without rules;
  - the creatures that stay weren't found after the restart: their land wasn't loaded. Asking the game twice to keep a place loaded makes it forget to save that it should (`ServerLevel.setChunkForced`): the test kit asked every time, and the script asked for a spot of the Nether the kit had used. My first fix covered only the first of the two, and the next run missed them again. Loaded by hand, all nine were there with their strength.
- **A slip of the test script:** the mod's summary held curly brackets, which PowerShell's formatting took for its own. The script and the wording changed.

## Step 1b: vanilla's mobs' better gear by stage (D-109)
Two hooks on the game's own sum (`Level.getCurrentDifficultyAt`, and `WorldGenRegion`'s while land is made), each giving it other days and hours. Unit tests first: 6, of which 5 failed on empty code. In the game, with the test's world set to day 104: vanilla by itself 77, 86, 76 and 71 of 2,000 zombies in armour where its own sum says 75; `world_age: 0` none; `1` 292 and 293 where 300 should.

**It showed one more mistake of the checker:** at `1` some zombies are born leaders, with up to five times the health and only 20 of it. Twice or three times that is right as a share, and the checker wanted them full.

**Final run on vanilla: 45,365 checks, all held** (4 minutes). **The negative control** (`test-design-strength-lies.yaml`): 13 false claims, each caught, 735 checks failing.

## Step 2: the damage of everything a mob does
**The checklist, where it differs from step 1:** what it hooks is the busiest place there is, every creature's and thing's turn (point 7), so that was measured first: 11.6 ns more a turn on vanilla (16.9 against 5.3 for a thing that does nothing), 0.23 ms in every second for 1,000 of them. The change itself is at Forge's event for a hit, last (point 3: no hook into the hit).

**Where in a hit:** at the event, not at the hit's very start. There the game has already compared it with the last hit of the same half second and worn the shield, both by what the mods gave. So a hit is always "the mod's hit, times the number", and which of two hits counts is what it was without us. At the start it would be exact for two mobs of different strengths hitting at once, for one more hook into the method every combat mod hooks.

**Tests first:** two unit tests, failing on empty code. In the game, every kind against a still villager, each hit read just before and just after our change: 501 hits by 43 kinds, all right. An arrow whose skeleton was taken away still counted for it (4 became 8). Vanilla has no hit that names nobody, so the third way of finding who dealt one, whose turn it is, isn't proved by this run: that is for the old modpack's.

**Two faults of the test kit:** the fights cleared away two of the creatures that stay, and the status line gave the wrong message. Fixed after the run (five checks failed by the first; run again with step 3).
