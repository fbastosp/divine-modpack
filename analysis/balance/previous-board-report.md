# Balance report: the previous progression board (first pass)

> **What this is.** The previous Miro board (`docs/progression/previous-board.md`) checked against the real numbers of the old "Eyes of Divine" mods. They were measured on the test server with the balance toolkit (`docs/guides/balance-toolkit.md`) on 2026-11-29: 150 server jars, the old configs, **Normal** difficulty (the old world's). The board is input, not the plan (D-019), and the old instance is a reference (D-006). Read this as "what the numbers say about that design", not as a verdict on the final pack.
> Stage file: `docs/progression/previous-board-stages.yaml`. Generated tables: `analysis/balance/eyes-of-divine/`: `curve.md` has every boss and fight; `boss-loot.md` has drops and what they craft into; `progression-items.md` has how each eye and key is obtained.

## The short answer
**With early gear, the Early Game bosses can be beaten, but they are not "simple and forgiving".**
- **Iron gear** (iron sword and a full iron set): of 47 Early Game bosses, **9 are walls** (they kill you in 1 or 2 hits) and **17 are hard**. None is easy.
- **Diamond gear** leaves **3 walls**. The **Cyclops** (Ice and Fire) one-shots through diamond. The other two are less certain: the **Ultris Giant** (judged on vanilla's 50-damage giant stat, because its real attacks are datapack scripts the arena didn't capture) and the **Sea Serpent** (its strength depends on its size; this one spawned with 238 health).
- **Long fights:** the 500-health early bosses (three of the four Blue Skies bosses, four Aether bosses, Methuselah, the Fairkeeper) need **84 iron-sword hits: about 53 seconds of perfect swings**, with diamond 72.
- **The curve** with the best gear available at each point:

  | Stage | Fight ratio | Change |
  |---|---:|---|
  | Early Game | 0.78 | |
  | Nether bosses | 1.99 | **spike** ×2.5, mostly the Nether Keeper |
  | Mid Game | 0.70 | **dip** ×0.35: Ice and Fire dragonsteel (30 damage per axe hit) arrives with the Nether and outgrows most Mid bosses |
  | Late Game (Cataclysm) | 1.35 | ×1.9 |

  The dip is the mid-game power spike the vision warns about.
- **The board's arrows aren't backed by the old instance.** Every eye and compass on the board is crafted from vanilla materials or found in chests. None needs a drop from the bosses the board puts before it.

## How to read the numbers
- Each fight is **hits to kill / hits to die**:
  - **Hits to kill**: full-strength hits the player needs, after the boss's armor.
  - **Hits to die**: how many of the boss's typical hits the player survives (20 health, after armor, at Normal).
- The boss's hit is **measured**. In an arena trial every boss fought a target dummy with a player's 20 health for 15 seconds, and every hit it landed was recorded, spells and projectiles included. Where a boss never attacked the dummy, its melee stat is used instead, marked "(melee stat)". When there's neither, it shows `?`.
- **WALL** = dies in 2 hits or fewer, or the biggest hit kills outright. **HARD** = dies in 4 or fewer, or needs more than 80 hits.
- **Fight ratio** = hits to kill ÷ hits to die. Below 1 the player wins a straight trade; well above 1 the fight needs dodging, healing or better gear.
- Arena readings vary a little between runs. Bosses don't always attack, dragons and sea serpents spawn at random ages and sizes, and some bosses only fight inside their own arena.

## Early Game (before the Nether)
Walls and hard fights with **iron**, and what diamond changes. Cells are hits to kill / hits to die.

| Board group | Boss | HP | Typical hit | Iron | Diamond | Verdict with iron |
|---|---|---:|---:|---:|---:|---|
| Blue Skies → Forgotten Guardian | Alchemist, Starlit Crusher | 500 | 2-3 | 84 / 15-23 | 72 / 29-46 | HARD: 84 hits |
| Blue Skies → Forgotten Guardian | Arachnarch | 500 | 14 | 95 / 3 | 80 / 5 | HARD: dies in 3, 95 hits |
| Blue Skies → Forgotten Guardian | **Forgotten Guardian** (opens the Nether) | 80 | 12 | 20 / 3 | 17 / 6 | HARD: dies in 3 |
| Aether → Explorer's Compass | Valkyrie Queen | 500 | 13.5 | 84 / 3 | 72 / 5 | HARD |
| Aether → Explorer's Compass | Sun Spirit, Mutated Aechor Plant | 500 | ? / 6 | 84 / ?-7 | 72 / ?-13 | HARD: 84 hits |
| Aether → Explorer's Compass | **Aerwhale King** | 500 | 15 (melee stat) | 84 / 2 | 72 / 4 | **WALL** |
| Twilight → Frost Eye | Minoshroom | 120 | 13 | 20 / 3 | 18 / 5 | HARD |
| Twilight → Frost Eye | **Knight Phantom** (fought as a group) | 35 each | 17 | 6 / 2 | 5 / 4 | **WALL** |
| → Sculptor Eye | **Elder Gear Golem** | 200 | 17 (big 25) | 34 / 2 | 29 / 4 | **WALL**: its big hit one-shots |
| → Cloud Golem Eye | the Battle Towers land and ocean golems | 250 / 300 | 10 / 12 (melee stat) | 44-53 / 3-4 | 37-45 / 6-7 | HARD |
| → Possessed Paladin Eye | **Chaos Spawner** | 300 | 20 (melee stat) | 50 / 2 | 43 / 3 | **WALL** |
| → Dune Warden Eye | **Cyclops** | 150 | 40 | 79 / 1 | 64 / 1 | **WALL even in diamond**; armor 20 also halves weak weapons |
| → Overgrown Colossus Eye | **Giant (Ultris)**: 100 health + 300 absorption | 400 | 50 (melee stat) | 67 / 1 | 58 / 1 | **WALL** (uncertain, see above) |
| → Ancient Guardian Eye | Adjudicator, Invoker (and its minions) | 255 / 250 | 10-11 | 42-43 / 3-4 | 36-37 / 6-7 | HARD |
| → Rediscovered Eye | Corrupted Theropod, Methuselah | 300 / 500 | 9 / 2 | 50 / 4, 84 / 23 | 43 / 8, 72 / 46 | HARD (Methuselah by length only) |
| → Nature's Compass | **Amethyst Crab**, **Sea Serpent** | 200 / 238 | 16 / 48 | 47 / 2, 41 / 1 | 39 / 4, 35 / 1 | **WALL** |
| → Nature's Compass | Myrmex Queen (armor 15) | 120 | 10.5 | 39 / 4 | 32 / 7 | HARD |
| No arrows on the board | Krampus, Missionary | 250 / 150 | 14 | 58 / 3, 35 / 3 | 49 / 5, 29 / 5 | HARD |
| No arrows on the board | **Fairkeeper** | 500 | 20 (melee stat) | 84 / 2 | 72 / 3 | **WALL** |

Fine with iron: the Summoner (its golems do the hitting), the Naga, Lich, Alpha Yeti, Snow Queen, Berserker, Conjurer, Frostologer, Gorgon, Ice and Fire's Hydra, Supreme Bonescaller, Henos, Sir Pumpkinhead, Lifestealer, and Ultris's Sanctum Keeper, Corrupted Enderman and Illusioner. Unknown damage (they never attacked the dummy): Slider, Eye of the Storm, the Twilight Hydra and Ur-Ghast. In an earlier run the Ur-Ghast did attack, hitting for 16, which would make it a wall.

**What it means.** The Early Game mixes bosses that are fine in iron (the Twilight Forest's first bosses, the Berserker, the Conjurer) with bosses balanced for much stronger gear: the Cyclops, Chaos Spawner, Fairkeeper, Elder Gear Golem and Aerwhale King. The board's Early Game is mostly parallel branches, so a player can walk into a wall as their second or third boss. And the 500-health bosses are slow even when they're safe.

## The rest of the curve
| Stage | Bosses | Median hits to kill | Median hits to die | Ratio | Walls with the best gear available |
|---|---:|---:|---:|---:|---|
| Early Game | 47 | 13 | 12 | 0.78 | verdicts judged with iron: 9 (above) |
| Early Game, Nether bosses | 4 | 10 | 7.5 | 1.99 | **Nether Keeper** (36 per hit, armor 15); the Awful Ghast is hard; the Ultris Blaze King and Warped Mosco are fine |
| Mid Game | 26 | 7 | 10 | 0.70 | **Warden** (36 per hit); the Ferrous Wroughtnaut is hard (30 per hit, and only hittable from behind). 9 Mid bosses are EASY |
| Late Game (the Cataclysm gate) | 14 | 14.5 | 7.5 | 1.35 | **Ancient Remnant** (35 per hit); the Netherite Monstrosity and Ignis are hard |

"Best gear" is the strongest gear the player can obtain at that point, given which bosses are beaten and which dimensions are open. The toolkit follows the recipe graph and lists each pick's source in `curve.md`:
- **Early Game:** Born in Chaos's Dark Warblade (20 per hit, from Dark Metal Deposits), Aether Gravitite armor and Myrmex Chitin.
- **Mid Game:** Ice and Fire's Fire Dragonsteel Axe (30 per hit). The dragon forge, dragon blood and Witherbone are all reachable once the Nether opens.

## Do the board's arrows hold in the old instance?
The board's core pattern is "these bosses → an eye → the next lair". The old recipes don't enforce it:

| Board says | What the old instance actually needs |
|---|---|
| Twilight bosses → Frost Eye (Mowzie's Cataclysm) | 4 packed ice + 4 snow blocks + an Eye of Ender |
| Berserker → Wroughtnaut Eye | 4 iron ingots + 3 stone bricks + redstone + an Eye of Ender |
| Conjurer → Sunbird Eye | gold, feathers, acacia planks + an Eye of Ender |
| Elder Gear Golem → Sculptor Eye | feathers, an emerald, dark oak, terracotta + an Eye of Ender |
| Legendary Monsters' boss eyes (Frostbitten, Cloud Golem, Paladin, Dune...) | 4 of a vanilla block or item (snowballs, feathers, sand, moss...) + an ender pearl |
| Aether bosses → Explorer's Compass; Amethyst Crab group → Nature's Compass | crafted from cobwebs or saplings and a compass |
| Boss rows → End Remastered's eyes (Mid Game) | no recipe or drop: End Remastered places its eyes in structure chests through code |
| Bosses → Cataclysm eyes | vanilla materials (for example the Eye of Flame: blaze powder, ancient scrap, soul sand) |

Only the Eyes of Ice and Fire are tied to their bosses: they need dragon blood.

The old pack relied on KubeJS gates instead (`gated_nether.js`, and `gated_frostmaw.js`, which made Frostmaw immune until a Wrought Eye was crafted). **Building the board as drawn means every arrow needs a custom recipe or loot change**, for example an eye that needs its bosses' drops. The drops exist and are easy to use:
- Naga Scales: about 9 per kill, already used for Naga armor.
- The Twilight bosses' trophies.
- The Twilight Hydra's Fiery Blood, which makes Fiery gear (partly with blaze rods).
- The Forgotten Guardian's 10 Forgotten Nuggets, which make the Forgotten weapon tier.
- The Aether dungeon keys.
- Blue Skies' boss loot bags.

## Loot that needed extra reading
- **Blue Skies bosses** hand their loot to the players in the fight as a loot bag, and their own loot tables are empty. The toolkit attributes loot tables named after a boss to that boss, so `boss-loot.md` shows the bags. The Arachnarch's rare bag holds a Different Sword, Horizonite ingots and Diopside; the Alchemist's holds Dusk Arcs, Spike Shields and Horizonite.
- **Aether bosses** drop their key, and the real rewards sit in the dungeon's reward chest (`aether:chests/dungeon/*/..._reward`). Neither the Aether bosses nor the Battle Towers golems attacked the dummy: they wait for a player in their arena.
- **A mod problem found on the way:** Biome Makeover's Adjudicator froze the test server once, in an endless loop when it changed phase outside its mansion room. The toolkit now recovers from that on its own. If Biome Makeover is considered for the pack, check this in its real arena (noted in the backlog).

## Options for you to decide (D-019)
1. **Make the Early Game match early gear.** Two ways:
   - Lower the 500-health early bosses to about 250.
   - Tone down or move later the walls: Cyclops, Chaos Spawner, Fairkeeper, Elder Gear Golem, Aerwhale King, Amethyst Crab, Sea Serpent, Knight Phantom.

   Trade-off: config multipliers are cheap and reversible (most of these mods expose health and damage settings), while moving bosses changes the board's shape.
2. **Give the Early Game a spine.** Order the parallel branches so each boss's gear carries into the next fight. The toolkit can check every step, because a stage's gear includes what earlier bosses' drops craft into.
3. **Gate the power spike.** Dragonsteel and netherite upgrades arrive together with the Nether and flatten the Mid Game. Options: gate the dragon forge or dragon blood behind a Mid boss, or lower dragonsteel's damage.
4. **Implement the arrows with recipes** that consume the bosses' drops, so the order is real without KubeJS damage gates.

## What this doesn't cover yet
- **Mods on the board that the old instance didn't have**, which is most of the Late Game: BOMD, AdventureZ / VoidZ, Mutant Monsters, Deep Void, Graveyard, Illage and Spillage, Yucatan, Aquamirae, Alex's Caves, Deeper and Darker, Unusual End, Eldritch End, Mofus, BumbleZone, JITL, DivineRPG, Terramity, Marium, EEAB, Voidscape, Macabre, Crackers Wither Storm. They can be measured once installed.
- **Bosses the probe can't trial:**
  - Ultris's Ultra Wither and Phantom Swarm: scripts transform them after they spawn, and the swarm's phantoms carry 100,000 absorption.
  - Ice and Fire dragons: measured at the young age they spawn with, so grown dragons are much stronger.
- **What the model ignores:**
  - dodging, healing and potions
  - enchantments other than Sharpness and Protection
  - armor set bonuses
  - bosses' damage caps and immunity phases
- **"Best" gear is an upper bound** from the recipe graph. Each pick lists its source in `curve.md`, worth a glance.
