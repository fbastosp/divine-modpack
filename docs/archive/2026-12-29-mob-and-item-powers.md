# Worklog: what mobs and items do beyond their stats (step 5, before any code; 2026-12-29)

> **Archive, not current.** What it means for the mod, and what waits on the owner: `docs/systems/scaling.md`, sections 4 and 5. The lists themselves: `analysis/balance/eyes-of-divine/powers.md`.

## What was asked
The owner, for step 5 (D-106): before any code, go through the old modpack's mobs, bosses and items, list their special powers and how each kind works, and say with examples what one general system can change, what needs work mod by mod, and what can't be done. Then options for his choices.

## How it was done
Reading a sample of bosses would have said little about "any mod", so every creature and item was read by a program, and a sample by eye.
- **The program** (`tools\powers.ps1`, `tools/PowerScan.java`): from the class behind each creature and item (known from the stats measured in November), it follows the code: its own methods, goals, helpers, the projectiles it makes. It notes each call that hurts, gives an effect, heals, explodes, calls a creature, throws something, burns, pushes, teleports or starts a cooldown, where the amount comes from, and whether a hit or an effect says who did it. 40 seconds for the whole pack. It is kept as a tool: the same question comes back with every content mod.
- **By eye,** in the decompiled code: the Wither, the Ender Dragon, the Hydra, the Lich, the Gorgon, dragon breath, Frostmaw, Ignis, the Leviathan, the Starlit Crusher, Cataclysm's common boss class, two of Born in Chaos' procedures, dragonsteel and alchemy swords, The Incinerator; and the game's own hit, effect, healing, difficulty and spawning code.

## What it got wrong on the way
1. **Copied values were lost.** Java's compiler makes a copy of every new object before filling it; the first version stopped there, so effects had no name and 73 hits were "unclear". Found because the effect names came out blank. After the fix one hit is unclear (Ignis' own explosion).
2. **Helpers counted as starting points,** which blurred "in the item's own turn". What the game itself calls is followed first now.
3. **Bites weren't seen when a mob uses the game's own attack code.** Found by comparing with the arena's measurements of November (below).
4. A test of the tool's failure exit, run under the old instance's name, overwrote its good report; it was made again.

## Is the list to be believed?
Compared with the hits the arena measured on 93 creatures (`mobs.csv`), which knows nothing of the code:

| | First | After the fix |
|---|---:|---:|
| a number the list has | 15 | 15 |
| its damage stat, 0.4 to 2 times | 47 | 60 |
| a kind it names without a number (a setting, an arrow, an explosion) | 15 | 14 |
| **not explained** | **16** | **4** |

The four: Biome Makeover's Adjudicator (it holds a weapon), two bosses made of datapack commands (Ultris, Incendium), and the Giant, which has no attack of its own in the game: another mod gives it one through a hook. All are of the kinds the tool says it can't see. With no jars it stops with exit code 1 and lists all 4,618 it can't find.

Eleven measured creatures hit for exactly 1.2 times their stat (Minoshroom 13.2 of 11, the Snow Queen 8.4 of 7, the game's own Warden 36 of 30), so something in that pack multiplies mobs' hits. Not looked into: it only says that our change must come after others'.

## The numbers
**Hits on others, 589 places in the code:** 483 say who did it; 63 don't, and happen in the mob's or its projectile's turn; 21 pass a body part's own pain on to the body; 21 are sea creatures of Unearthed Journey drying out on land, on themselves; 1 unknown. So 547 are attacks, and 546 can be traced. Their amount: the damage stat 196, a number in the code 190, worked out while playing 106, a setting 57, a share of the target's health 20 (Cataclysm: the Leviathan's bite takes a tenth of it on top).

**Effects given to others, 375 places:** 38 say who, 337 don't. Where the silent ones start: the mob being struck 64 (55 of them Born in Chaos, mostly resistance for itself), its goals 53, its turn about 90, its birth 31 (on itself), a ranged attack 16, a bite 15, being touched 9, being clicked 8.

**Lowering health without a hit:** no creature does it to a player. Setting its own health: at birth or when tamed, mostly; as healing, Prehistoric Fauna's 66 dinosaurs, Ribbits, scarecrows and a few resets between fights.

**Who else touches the game's "whose turn" code:** of the old instance's jars, only Citadel, one step outside the place we would use (it can hold a creature's turn back).

**Items, 576 with a power:** 515 in their own turn, 18 arrows, 29 elsewhere, 11 by a key (Cataclysm's armour), 3 worn as trinkets. A cooldown: 171 items of 27 mods; for 141 of them a number in the code.

## Not looked at
- Nothing was run: "reached" is from reading.
- What mods change through their own hooks into the game; what datapack functions do beyond counting their commands (Ultris: 947 functions, 885 `summon`, 137 `effect give`, 45 `damage`; Incendium: 2,466, 303, 68 and 1).
- How often each power is used in a fight.
