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

## Steps 1 and 2 with the old modpack's mods
151 mod files on a server (the client-only ones and the structure spacing left out), with its settings: 1,048 kinds of living creature.

**605,584 checks, 605,579 held** (25 minutes, most of it the server starting and every kind being spawned eight times). The five:
- two hits of the fights, below;
- a husk that saw 55 blocks far where about 52 were expected: vanilla gives each zombie a little more or less by chance. The test asks that very husk now;
- an ice dragon's attack, chance as well (below);
- the nine creatures that stay weren't found right after their portal, the Nether's land there still being made. The next reading has all nine in the Nether, as strong as before. The test waits for them now.

More of it:
- **The stats:** chance in three readings: Alex's Mobs gives an elephant tusks, and with them 110 health instead of 85, by the toss of a coin, and Ice and Fire's dragons come at an age of their own; two readings without rules had happened to agree. The test kit takes eight more samples of each kind now.
- **Ten creatures hunt from a distance of their own** whatever they see (`sight` makes them follow longer, not notice from farther): Alex's Mobs' bison, grizzly bear, rattlesnake, rhinoceros and tiger, the five golems of Brass-Amber BattleTowers. The checker lists them.
- **The damage,** with everything at twice: 3,622 hits by 532 kinds, in one round of ten seconds each against a still villager. By whom, as the game says: 3,359 name a creature, 13 a thing, **45 nobody**; 205 are effects at work on the villager, left alone. Of the 3,417 that should be doubled, 3,415 were. Among the 45 that name nobody: the Lich's bolts, Umvuthi's sunbeam, the Invoker's burst, the Awful Ghast's explosions, Quark's foxhound. The two missed (Born in Chaos' thornshell crab, Unearthed Journey's diodon) strike back at whoever hits them, from inside their own "I was hurt" step, and name nobody (read in their code): in no turn of their own, the kind the survey said it wouldn't reach. When a mob hits them in its own turn, what comes back isn't counted as that mob's doing to itself.
- **Cost, with every one of its 1,047 kinds named by the design:** finding who is named, 22 ms when the world loads; a stage opening, 8 to 21 ms; a mob given its strength, 8 to 9 millionths of a second as it spawns; one that isn't named, under one.

## Step 3: items' own stats, and the player's power (both small, tested together)
**The checklist, where it differs:**
- **Hooks (points 3 and 8):** two on the game's item stack, where it is asked for its stats and its uses. For the first Forge has an event, but it hands the stats back in no fixed order, and a sword's tooltip could then show its speed above its damage. So the answer is changed after the event.
- **The two sides (C-02, C-13, C-14, C-15):** the first part of this mod that a player's own game needs: tooltips, uses, how fast a sword is ready. The server tells the design's lines on items with the stages; a game on another PC works out its own answers; the message starts with its format's number and is limited in size. In single player there is one table and only the server writes it.
- **Items take no stage and no dimension** (D-039): the generator refuses both, saying why.

**Decided while building (small, all in the document):**
- numbers are on what the tooltip shows. "Twice" on the hidden -2.4 of a sword's speed would make it slower;
- only a line with the item's own id gives it what it doesn't have. Without that rule, `cataclysm: { armor: +1 }` gave armour to every block of the mod held in the hand;
- the player's number for a hit is the one in force as it lands; their hearts are saved with them, because the game reads a player's health before any mod acts and would cut it to 20.

**Tests first:** the item numbers, 7 tests, 5 failing on empty code. The player's part was written together with its tests, so two mistakes were planted in it to see them caught: both were.

**Found on rereading, before any run:** a hit written as the largest number there is (certain death, in several mods) doubled would have become "infinite", which the game's sums can't take. Capped, and a hit of nothing stays nothing; three tests, seen failing first.

**On vanilla: 49,347 checks, all held** (4 minutes; steps 1 and 2 asked again with them). All 1,255 items read before, after, and with every stage open after a `/reload`: 59 with other stats, 66 with other uses, each as the design says and in the tooltip's order. In the test player's hands a diamond sword hits for 10.5 and is ready 1.92 times a second; the villager lost 9.45, the player's own `damage: 0.9` on top. A wooden sword with a hundredth of its uses broke at the first. The player: one, two and no hearts more, by stage; full stays full (24 of 24 after dying), hurt stays hurt (22.5 of 24 after leaving and joining).

**The negative control:** 27 false claims on mobs, items, the player and the world's age, each caught (1,493 checks failing); a claim that was only another way to say the same (six times 1.5 is six and three) held.

**What the first run turned up:**
- **Items count for mobs too.** Four creatures were born in the golden helmet, to which the design gives two hearts, and had them. The game's own way, and worth knowing for a design (`scaling.md`, 4.4). The checker had taken it for ours on the mob; an item's stat says by its name now that it is the item's.
- **The test skipped what it didn't find:** after the restart nobody had brought the test player back, and the phases after it had no reading of them, without a word. Now a missing reading fails.

**Found by reading, not by a test:** a game that joins a server elsewhere is told the lines on items before that server's `#tags` arrive, so a line on a `#tag` would have found no item there. Worked out once more when they come. In single player it can't happen. A real second game was never tried (backlog, P6). And a settings file wrong only in its last part had already replaced the first ones, where our rule is that a bad file changes nothing (C-12): every part's shape is checked first now, with a unit test seen failing.

**Cost:** asking a stack for its uses, 35 billionths of a second without a design and 49 with one that names every item; for what it gives in the hand, 94 and 593. Most items give nothing and can't be given anything: they are let through at once now, and the average of all is 350 to 420. The game asks when something is put on or taken in hand and while its tooltip shows, not every tick.

### With the old modpack's items, and two mistakes the numbers alone didn't show
**All 12,384 items of the old modpack are as the design says** (51,905 checks, all held; items and the player only, 7 minutes): 897 with other stats, from 35 mods, and 1,033 with other uses. The Incinerator from 14 to 16.8, a fire dragonsteel sword from 25 to 31.25 with 24,000 uses, Ignitium's helmet from 6 to 7 armour. The player as on vanilla.

**Two faults, both found by reading the game's code again while that ran, neither by a test:**
1. **The bar under a worn thing.** The survey said that the game asks for an item's uses in one place. There is a second: the bar's length and colour are reckoned from the item's own number, without asking the stack. A sword with twice the uses would have shown an empty bar at half its life, and past it a bar drawn backwards. The test compared numbers and never looked at the bar. It does now: every item half worn, the length of its bar; seen failing on 65 of vanilla's (6 short of nothing), then a second small hook.
2. **A stick made into a weapon** hit for 5 as asked, and its tooltip said "+4 Attack Damage" in blue. The game knows a weapon's own damage by one very object, not by its value; ours was an equal one.

### In the game window
`tests\client\strength.json`, our mods only: seven tooltips as a player's game draws them, the hearts, the armour bar and the attack speed as the stages open, then screenshots with the mouse over the sword and the chestplate, looked at. First with the stick's fault still in, to see the check catch it: the only one of its expectations that failed. Then with it mended: all of them hold. The pictures show twelve hearts once `strong_one` opens, ten armour, "10.5 Attack Damage" over "1.92 Attack Speed", and half a bar under a diamond sword with half of its doubled uses gone.

**With the old modpack's 172 mods** (`big-strength.json`, 6 GB, 6 minutes): the hearts, the armour and the speed follow the stages as on vanilla. The longest frame after `strong_one` opened took 26 thousandths of a second, after `strong_two`, which changes every creature, 55, and that one came three seconds later. Standing still, 101 frames a second before the stages and 115 after. As the world loaded, 122 thousandths of a second for its 12,384 items and 44 for its 1,047 creatures.

The check of the tooltips failed there on every item, vanilla's too, by a fault of its own: Quark takes the numbers' text out and draws them as pictures. The screenshots, looked at one by one, show them right: 10.5 and 1.92 on the diamond sword, 16.8 and 1.43 on The Incinerator, 7 armour and 8 toughness on Ignitium's helmet. The step asks this game for the same numbers now, as Quark does; not run again with the old modpack since.

### What it costs while playing
The same crowded fight twice in the window with the old modpack's 172 mods (`big-strength-cost.json`; 128 zombies, 128 skeletons, a player who can't be hurt), without `divine_scaling` and with it, every creature and item named by 1.0001, so that all of its work is done and nothing plays differently:

| | Without | With |
|---|---:|---:|
| Frames a second, standing still for 20 s | 117 | 117 |
| Frames a second in the fight, three times 20 s | 110, 111, 112 | 112, 116, 115 |
| The server's tick standing still, ms (it has 50) | 13.7 | 11.2 |
| The server's tick in the fight, ms, three times | 26.5, 30.4, 22.1 | 27.6, 23.4, 22.1 |
| The longest frame in the fight, ms | 28 | 45 |

**No difference that can be measured:** two runs differ more by chance (how the fight goes) than by the mod. What it adds, measured by itself: 12 to 15 billionths of a second at each turn of each creature, so about five millionths of a second a tick for this crowd. A small window (1280 by 720, a view of 8 chunks), one run each. To be asked again once the powers are in.

## Step 4: the powers (D-110)
Mobs: `effects`, `healing`, `explosion`. Items: `power`, `cooldown`, `effects`, `healing`. The owner's concern: "the logic behind them and what would it costs since its a checker right?"

### The checklist, before any code (2026-12-30)
1. **Whose is it?** `divine_scaling`, as the rest of how strong things are.
2. **Did a test turn it up?** No: the owner's pick, D-110.
3. **Can less than code do it?** No setting or datapack changes what another mod's creature does. Healing has an event of Forge's, so no hook there. Effects, burning, explosions and cooldowns have none that lets the number be changed: one hook each, on the game's own method.
4. **Does it work for any mod?** By who does it: the creature whose turn it is or that is named, the item whose own code the game is running, and what either brings into the world. Not reached: health set directly (66 dinosaurs, the Ender Dragon's crystals), explosions a mod builds by itself, cooldowns kept in another way, items driven by their mod's own event handlers (43 of 576), an arrow from a dispenser.
5. **Decided early?** A mob's numbers are given at its spawn, an item's when the settings load. As something happens: one number is taken from what is already there. Nothing asks about stages while people play.
6. **Will the player notice nothing, and vanilla stay?** Only what the design names changes.
7. **What does it cost?** Nothing while nothing happens. What could add up: noting that an item's own code runs, for each thing carried, 20 times a second. To be measured for each hook, before and after, and all together in the crowded fight again.
8. **Another mod's code?** No.
9. **Tests, first:** unit tests on the times; the generator refusing a power where it makes no sense. In the game the test kit stands outside our hook and inside it, so each effect, burning, healing, explosion and cooldown is read as the mod asked for it and as it came out, with who did it; the checker works out what it should have become from the design alone. Mobs in the fights there already are; items by a test player who uses every item that has code of its own. Vanilla first, then the old modpack.
10. **Written down:** `scaling.md` 4 and 5, the design's format, the test tools, this page.
11. **Code principles:** C-02 and C-13 (all of it on the server; the client's own guess of a cooldown is corrected by the server's message, as the game does already), C-06 (what is noted is undone on every way out), C-07 (healing: last among the listeners), C-16 to C-19 (hooks that chain, required), C-23 to C-25 (measured; no note at all when the design gives no item a power), C-33, C-34.

### Decided while reading the game's code
- **A bigger blast hits harder too,** by the game's own sum (a charged creeper): `explosion` changes both, `damage` then sets how hard alone.
- **"Plus" is in natural units:** seconds for `effects` and `cooldown`, health for `healing` and `power`, blocks for `explosion`.
- **An effect a creature gives itself stays;** what an item does to its own user counts (a golden apple).
- **The Wither's filling up before its fight isn't healing:** it would start at a third of its health with `healing: 0`.
- **A weapon's plain hit is its `damage`, never its `power`;** its extra hits, its arrows and what it throws are its power. Then the number of whoever uses it.

### How it went
**The test first.** The test kit has hooks of its own now (`divine_tools`, never shipped): one stands outside every other mod's hook on giving an effect, setting on fire, exploding and starting a cooldown, one inside them all, so each is written down as it was asked and as it came out. In the fights of vanilla's 79 creatures that is about 160 things in a round: a cave spider's poison, a stray's slowness, blazes and burning zombies setting on fire, creepers, ghasts, the Wither healing itself. Without our hooks: 132 of 325 checks failing, all of them numbers of the design not applied.

**Mobs, with the hooks:** effects, burning and explosions right at once. Healing wasn't, by the test: a witch healed 4 where 8 should. **The test read too early.** Mods are made side by side on several threads, and of two listeners of the same priority the one that comes first is asked first; the kit's "after" had come in before our mod. For hits the same reading had been right in every run, by luck. The kit's last readings come in once all mods are there now.

**Items:** every item with code of its own (or that gives an effect when eaten) is tried by one of eight test players: worn or held, a villager hit with it, used on the villager, on the floor and in the air, held in use as long as a bow or a drink takes, let go. The kit tells by itself whether what happens is the item's doing: a method of an item's class is among the calls that led there, or it comes from a thing such a call brought into the world. On vanilla: arrows, a thrown trident, what apples, a pufferfish and rotten flesh give, thrown and lingering potions, an ender pearl's fall and its wait. Without our hooks for items: 38 of 405 checks failing.

**With the hooks: 53,150 checks on vanilla, all held,** stats, damage, items and the player asked again with the powers; 49 false claims, each caught. A bow at `power: 2` in the hands of a player who deals a tenth less: an arrow of 7 hits for 12.6. An ender pearl's second becomes three, its fall hurts half as much again; a golden apple's effects last half as long; a spider eye doesn't poison; the Wither fills up before its fight and then heals no more.

**Two more faults, found by thinking the first one through:**
1. **Who is asked last was chance for our mod too.** Its three listeners asked for the last place, and so does one of the old modpack's (a guard of Chaos Persists that limits hits by a share of health): which of the two came first could change from start to start. They come in once all mods are there now, and the test looks at the order itself.
2. **Creatures are made on other threads.** Land is made on several, creatures with it, and some give themselves an effect or are healed as they are made (vanilla's spiders, Ice and Fire's dragons). There our hooks asked whose turn it was, and got whoever was moving on the main thread at that instant. Shown by a test (an effect from another thread came out twice as long), then mended: only the server's own thread counts.

## The second reader (D-107)
An agent that didn't write the code read all of the mod, what it leans on in `divine_stage` and the generator, the design's format, the decisions, the code principles and the game's code behind each hook, for 29 minutes (about 680,000 tokens). It ran nothing. Nine findings, each checked again here before anything was changed; all nine were real. The first eight were seen to happen in the game or in a unit test with the mod as it was, then mended:

| What it found | With the mod as it was | Now |
|---|---|---|
| **A Totem of Undying took the number of whoever struck.** Its effects name nobody and come in the striker's turn. With a mob at `effects: 0` it would have given nothing | with ×2: regeneration 1,800 ticks | 900, as the game gives it; a healing of 4 stays 4 |
| **A number counted twice along a chain:** an effect that brings another, for as long as it lasts itself (Born in Chaos' Lifesteal brings Wither) | 100 asked: the first 200, the second 400 | 200 and 200 |
| **Back from the End, full of health** for whoever has more than ten hearts: the game cuts their health to 20 before ours are there, and 20 of 20 looked full | left with 21.5 of 24, came back with 24 | 21.5 |
| **A hit that names nobody didn't count for the player,** though `damage` says "all they deal" (Ice and Fire's tools hit a second time that way) | 3 became 4.5, by the item alone | 4.05: the item's, then the player's |
| **What strikes back took the item's number:** thorns, as an arrow lands | the archer hurt by 4 | by 2, as the game gives it |
| **Every dimension but the overworld had its table made as its first creature came,** while people play: the stages are read before the game makes the others | ready at the start: 1 of 3 | 3 of 3 |
| **What the game's limits cut was found and written to the log as each kind first spawned** | in play | as the tables are made |
| **A creature older than the design got its strength at its first portal** | a zombie's 20 health became 40 beyond it | 20 |
| After `/divine reload`, a stat from a deleted line stays on whoever holds the thing | while tuning only | said in `scaling.md`, 4.4 |

Smaller ones, mended too: a part "by stage" that isn't one was passed over without a word in two of the three places that read it (one reader for all three now, less code than before); a design with some 3,600 items named one by one would have made a message too long to be let in, and nobody could have joined; a line on items that changes nothing is said in the log, as for mobs.

**Said as limits instead** (`scaling.md`): an effect that a mod renews from what is left of it (two items among twenty mods) grows at each hit; piglins and their kin look 16 blocks far whatever `sight` says; Curios' slots; potions' tooltips; weapons whose special goes by the wielder's attack; F3's own sum.

**What it says of the tests:** each thing done was compared by itself, so a number that counts twice along a chain was right each time; the victim never reacted (a villager without totem, armour or thorns); and one misreading was shared by the mod and its checker. The single cases are there for that now.

**A fault of the mending itself, caught by the test:** once what a player throws was marked as theirs, an ender pearl's fall, which names nobody, counted as the player hitting somebody else: 5 became 6.75 where the pearl's own number makes 7.5. What a thing does to whoever it belongs to is their own doing now, as poison and falls are. The other failure of that run was the test's: a fireball strayed from the next floor and set a camel on fire, for as long as the design says, and the kit took it for the camel's own doing. Such strays aren't read any more.

**The full check on vanilla after all of it:** 52,891 of 52,893, those two; then the powers alone, with both mended. The false claims, 52 now: each caught, and the true one among them holds. The items' tries take sixteen players at a time and only items with code of their own (asked of the class's file; a class that names something of the client's couldn't list its methods, and a quarter of the old modpack's items was tried for that alone).

**The owner's steps, walked in the game window** (`tests\client\strength-playtest.json`, with Cataclysm, which needs Curios too and doesn't say so): the first walk failed at four steps, all of them the script's: spiders don't bite by day, and the pearl's fall had left the player hurt, so that the new hearts came empty. Walked again in an order that a person can follow: a cave spider's poison past 15 seconds, a creeper's hole about twice as wide, Ignis with 112.5 of its 450 health, five more hearts as the first zombie dies and a zombie of 80 health after it, a pearl grey for five seconds, The Incinerator charged, let go and ready again after four seconds instead of twenty. The pictures were looked at.

### The powers with the old modpack's mods
A server with 151 of its jars, 33 minutes: 2,204 items with code of their own, each tried by a player (one of them failed by itself), and all 1,047 kinds of creature fighting with every stage open: 3,676 hits, 1,758 effects, 2,367 fires, 509 healings and 75 explosions beside what the items did (3,096 effects, 2,655 hits, 166 waits, 58 healings). **62,583 of 62,659 checks held.** What was behind the other 76:

**Two faults of the mod,** both seen here for the first time:
- **A creature that holds another does what it does there in the held one's turn.** The game sees to where a rider sits in the rider's own turn. Ignis burns its catch and heals off it at that moment, so that its number wasn't used: with `healing: 0` it would have healed all the same. A second hook, on that one step, makes it the holder's turn. Seven creatures of the old modpack hurt what they hold there; Ignis and Alex's Mobs' warped mosco also give effects or heal.
- **A thing without an owner that hits whoever brought it** went by that player's `damage` (Ice and Fire's lightning dragon flesh calls lightning down on who eats it). Everything brought into the world notes who brought it now; the same note tells an item's user from one that strikes back.

**Limits, said in `scaling.md`:** items driven by their mod's own event code (the bandages of Majrusz's Difficulty), a projectile that acts as a player touches it (two of Stalwart Dungeons'), four creatures that strike back from inside "I was hurt" and name nobody.

**The test's own misreadings,** the most of them: a bomb that is gone before what it does is done; an effect made from another, left as asked on purpose; a villager struck by lightning, a witch from then on, healing itself by the witches' line; dragons, a sea serpent and the Void Worm filling up as they are made, which is no healing (as the Wither before its fight); a number of ticks beyond what the game can count. The kit tells each of them apart now.

**A second look after the mending,** the creatures and items concerned with others of the same mods (243 kinds, 408 items, 12 minutes): 56,811 of 56,816. The five left are one item's, Legendary Monsters' Fiery Jaw, and the mod is right: its breath of fire hurts in its caster's name and goes by the jaw's number, then the player's (6.5 became 8.775). It enters the world at the world's centre and jumps to its caster a moment later, so the kit, which went by place, didn't know whose it was. It goes by who is acting now.

### In the game window with the old modpack's mods, the powers in
`big-strength.json`, 6 minutes: every expectation holds, the tooltips' numbers among them this time (asked of the game as Quark draws them), an ender pearl's wait three times as long, and the longest frame after a stage opening 21 and 33 thousandths of a second. The pictures were looked at.

**What it costs while playing,** the crowded fight again (`big-strength-cost.json`), without `divine_scaling` and with it, every creature and item named by 1.0001, now with the powers:

| | Without | With |
|---|---:|---:|
| Frames a second, standing still for 20 s | 117 | 117 |
| Frames a second in the fight, three times 20 s | 108, 116, 116 | 111, 112, 115 |
| The server's tick standing still, ms (it has 50) | 13.9 | 13.3 |
| The server's tick in the fight, ms, three times | 29.1, 23.7, 22.7 | 30.5, 28.7, 23.0 |
| The longest frame in the fight, ms | 37 | 33 |

**No difference that can be measured,** as before the powers: over the two evenings' runs the fight had 111 and 113 frames a second without the mod, 114 and 113 with it, and the tick 26.3 and 25.2 against 24.4 and 27.4. By itself (the small set, a design that names everything): 10 billionths of a second at each creature's turn, 27 to 34 for each thing carried, 0.17 millionths for an effect given instead of 0.05.

## The owner's look, 2026-12-31
"perfect, playtested and went well, congrats! attributefix can be added to the offical mod list then." (D-111)

**"are you sure that with server restart or after rejoining hte world in singleplayer this configs and behaviours persist?"** Asked of our tests first: the server's restart had only been tried with every stage closed. Now tried with a stage open: in the game window, a world left and opened again, then the whole game closed and started (`strength-rejoin.json`, `strength-reopen.json`): the stage, the five hearts, a zombie of 80 health, a new one, the sword's numbers, all as before. The same in a copy of his own world. On a server, `strength-test.ps1` now restarts with every stage open: 52,402 of 52,402 checks held (2026-12-31).

**"the incinerator wasnt working. it had the charging animation but wasnt doing nothinh when release".** In a copy of his world, from where he had left it, in survival: held 22 and 50 ticks (1.1 and 2.5 seconds) nothing comes; held 70 (3.5 seconds), the flames and the wait. The mod asks for 60 ticks; the drawing of the weapon, a bow's, is complete after 20 and then stands still, so it looks ready two seconds early. Ours changes neither. The likely cause, then, not a proven one: his log doesn't say how long he held it.
