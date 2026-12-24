# A first look inside eight other modpacks

> **Archive, not current:** a worklog. The study itself, and how it is to be run: `docs/roadmap.md`, prompt 17.
> Date: 2026-12-24. Worth reading before studying a pack: section 5 says how to get one and what to watch for.

## 1. What the owner asked
"we will do some search based on other modpacks that already have strucutre, tweaks and experience when it comes to their own progression. packs like liggango, rlcraft, dawncraft, beyond ascention, bedyond depth, ciscos, restless horizons, nightfallcraft etc. even though they have plenty of different mods and systems, w can have a better grasp of the corresponding challegnes per pplayer power. how should we manage this?"

This look answers one thing: can it be done, and is the balance really in the files? **Yes, for all eight.** Only files were read (settings, scripts, quests, mod lists). No mod of theirs was run and none of their code was read. Nothing of theirs is copied here or into the pack.

## 2. The packs
The old pack had 180 mods. "Not read" means the file is there and wasn't opened yet.

| Pack, version read | Minecraft | Files in its list, mods shared with the old pack | What opens the next step | What makes it harder over time |
|---|---|---|---|---|
| Beyond Depth 12.7.8 | 1.20.1 | 525, **113** | diamond armour is made from rose gold armour (its quests put iron before that); the Nether opens with an ingot made from what the Undergarden's Forgotten Guardian drops | two events, for everyone: a player enters the Nether (all mobs +40% health, +15% damage), the Ender Dragon dies (+75%, +25%) |
| Beyond Ascension 2.9.92 | 1.20.1 | 533, 101 | the Nether with an item from a MineCells boss, the End with a nether star | the same two events |
| Restless Horizons 3.2.5 | 1.20.1 | 441, 90 | the player's levels lock gear and workstations | days played, from the third on; a difficulty the player picks |
| Linggango 6.6.9 | 1.20.1 | 435, 56 | a boss (a "Keeper") opens each step of gear: iron, gold, emerald, diamond with the Nether, netherite, then more of its own | mob levels that rise with the player's kills; a difficulty the player picks (its page) |
| NightfallCraft 2.2.9.8 | 1.20.1 | 217, 56 | quests given by characters, boss after boss (its page; its author's own mods not read) | not read |
| Cisco's Fantasy Medieval RPG [Ultimate] V9D | 1.19.2 | 302, 78 | not read (it has Item Stages, Game Stages and a skill tree) | distance from the start, and depth |
| DawnCraft 2.0.16 | 1.18.2 | 305, 65 | not read (it has Recipe Stages, Game Stages and classes) | not read (it has Majrusz's Progressive Difficulty and Improved Mobs) |
| RLCraft 2.9.3 | 1.12.2 | 187, 14 | levels lock gear: attack 8 for an iron sword, 16 for a diamond one, 24 for dragonbone | not read (it has Scaling Health) |

- **Beyond Depth and Beyond Ascension have the same author** and 358 files in common. The second adds Epic Fight, so the pair shows what a dodging combat system changes.
- **As far as read, those two are the ones that get harder by events,** as our pack will by stages (D-039). Restless Horizons, Linggango and Cisco's use days, kills and distance.
- **Epic Fight** (dodge, parry) is in Beyond Ascension, NightfallCraft and DawnCraft; Linggango has its own parry and dodge (its page). Where a player is meant to dodge, dying in few hits is intended.

## 3. The same bosses, tuned four ways
Four of the five packs on our version have L_Ender's Cataclysm. How much each multiplies a boss's own health and damage (`config/cataclysm-common.toml`):

| Boss | Beyond Depth | NightfallCraft | Restless Horizons | Linggango |
|---|---|---|---|---|
| Ignis | 1.2 / 1.1 | 2.6 / 2.6 | 6 / 4 | **200 / 7.5** |
| Ender Guardian | 1.2 / 1.2 | 3.6 / 1.4 | 5 / 5 | 20 / 4 |
| The Harbinger | 1.2 / 1.1 | 3.1 / 1.4 | 2 / 3 | 30 / 7 |
| The Leviathan | 1.3 / 1.1 | 3 / 1.9 | 2.5 / 3 | 25 / 5 |
| Maledictus | 1.2 / 1 | 2.9 / 1.4 | 4 / 2.5 | 75 / 8 |
| Ancient Remnant | 1.3 / 1 | 1.5 / 1 | 1.3 / 1.3 | 35 / 3.5 |
| Scylla | 1.1 / 1 | 3.1 / 1.4 | 2 / 2 | 7 / 6 |
| Netherite Monstrosity | 1.2 / 1.1 | 2 / 1.6 | 1.3 / 1.3 | 6 / 3 |

**So a boss's numbers say nothing alone.** They only mean something next to what the player hits with at that point. What can be compared is hits: how many the boss takes, how many the player survives. Our strength tool gives exactly those two (`docs/guides/balance-toolkit.md`), and the bosses the packs share are the yardstick. Scripts and other mods may change these numbers again: the real ones are only known by measuring.

## 4. Worth coming back for
- **A ready-made ladder of gear:** Linggango sorts 2,259 items from 74 mods into steps, 149 of them from seven mods of the old pack (Cataclysm, Undergarden, Born in Chaos, Legendary Monsters, Dungeon Now Loading, Mowzie's Mobs, Species). In `kubejs/server_scripts/progression_lock/`.
- **Where a pack places whole mods:** Beyond Depth's quest book has the Undergarden and Mowzie's Mobs early; Bosses of Mass Destruction, Legendary Monsters, Alex's mods and Aquamirae in the middle; Cataclysm, the Wither and the Warden at the end.
- **Single items made weaker or stronger:** `kubejs/startup_scripts/` of Beyond Depth and Beyond Ascension.
- **What players say:** ModDex (moddex.gg) can be read. Beyond Depth has 16 reviews, 15 about balance or progression: its armour order is praised, early gear "NOT worth the effort it takes to obtain". DawnCraft has 12, seven about it: "Boss fights feel impossible until you try a weapon from a different mod".

## 5. How to get and read a pack
- **The file:** `https://www.curseforge.com/api/v1/mods/<project>/files/<file>/download`, what the page's Download button uses; both numbers are on the pack's page. A download cut short can't be resumed there, only from the address it forwards to. All eight are in `.cache\packs-look\<pack>\pack.zip`.
- **Its mod list for our tools:** `packwiz curseforge import <zip>` in an empty folder (Beyond Depth: 28 s, 477 mods). It gives each mod's fingerprint (SHA-1), so Modgrade's verdict can be read before a mod is downloaded (seven tried, seven "Passed").
- **A settings file counts only if its mod is in the pack's list.** Packs keep leftovers: Restless Horizons has settings for Auto Leveling, Champions and Scaling Health, and none of the three.
- **Some of the balance is in a pack's own mods,** not in its files (Linggango, NightfallCraft): those need their code read.

## 6. Not done
No strength measured; whether a pack this size runs on the test server of this PC isn't known (the tool has only run the old pack's 150 server mods and smaller sets). The three older packs were opened only for their lists and a few settings.
