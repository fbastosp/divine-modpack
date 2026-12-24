# Bosses, encounters and in-game help in the intake

> **Archive, not current:** a worklog. How it works today: `.claude/skills/intake/content-mods.md`, sections 2 and 3, and step 4b of the skill; the decision: D-090.
> Date: 2026-12-24.

## 1. What the owner asked
"w need to spot bosses and encounters in the content mods, idk if this already being into account or not, but almost all bosses should be mandatory, do we have this on the intake? also the book and in game documentation about the mod should be taken into conseidration during the intake, especially for content mods, as i mentioned, the pack should explain it itself."

## 2. What the intake did before
| | Before | Gap |
|---|---|---|
| Bosses | one question of eleven: each boss, how it is met, how strong, what it drops | nothing asked what a boss is for, or whether it is mandatory |
| Spotting them | the strength report: a boss bar, the boss tag, or 100 health | see section 3 |
| Books and help | one line, on a book handed out at joining, as a fault to switch off | nothing looked at what the mod explains, or what a player would need a wiki for |

## 3. How well our tools spot bosses
Compared with the quests of seven other packs (the first look inside eight, the same day: RLCraft's quests are in another format). Their quests name 313 creatures; 83 of them had been measured in the old pack.

| Of those 83 | Before | Now |
|---|---:|---:|
| in our report | 55 | 72 |
| missing, with 30 health or more | 17 | 0 |
| missing, weaker (creepers, zombies, spiders...) | 11 | 11 |

- **The 17:** Ice and Fire's three dragons (39 to 81 health when they spawn), siren, troll and cockatrice; the elder guardian (80); Alex's Mobs' farseer; Mowzie's naga (30); the Twilight Forest's troll; seven of Born in Chaos.
- **The line at 30 health** catches all 17 and adds about seven other names a mod (128 over 18 mods). At 50 it would catch 11 of the 17.
- **"Never in the wild" is the best sign:** 51 of the 55 already listed never spawn by themselves, and 7 of the 17.
- **It found one the old list had missed** in the mod of the rehearsal: Born in Chaos' Pumpkinhead, 65 health, never in the wild, 360 experience, a staff of its own.

## 4. What mods explain themselves with
The new scan over the old pack's 180 jars (5 s): a guide in nine mods (Alex's Mobs, Better End, Better Nether, Blue Skies, Ice and Fire, Legendary Monsters, Prehistoric Fauna, the Aether, Unearthed Journey); 34 others have only advancements. No guide found by its files in Cataclysm, the Twilight Forest, the Undergarden and Born in Chaos: their code wasn't read for one. Names can mislead: two more hits were a hat ("Spiritual Guide Sombrero") and Quark's enchanting book ("Ancient Tome").

## 5. What was changed
- `tools/Balance.java`: the second table of `bosses.md` goes down to 30 health, with experience, where the creature is met in the wild, and its drops. Both saved reports made again from their old data; nothing else in them changed but two lines of text.
- `tools/ModScan.java`: guide books, things to read, visible advancements. The old pack scanned again: every earlier number the same.
- `tools/intake.ps1`: the line "Explains itself with", and the parts "How a player learns it" (every mod) and "Bosses and encounters" (content mods) in the report it starts. Tried on Alex's Mobs and Waystones without starting them; both reports removed after.
- The skill, its page, the report's template, `/brainstorm`.

**Two trial conversations** (fresh, read-only, low effort), each asked only for its plan. Alex's Caves: "Every boss in a table: where it is, how you learn of it, how strong it is, what it drops, and what the road could need from it", and "Can it be played without a wiki?". Waystones: "How a player learns to use it without a wiki", and no boss part.

## 6. Not tested
No mod has gone through the new parts for real. Whether a book's pages can wait for a stage isn't known yet (`docs/roadmap.md`, prompt 10).
