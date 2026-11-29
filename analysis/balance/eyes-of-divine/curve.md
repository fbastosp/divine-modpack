# Difficulty curve

Stage file: `previous-board-stages.yaml` · difficulty **normal** · player health 20

Each cell is **hits to kill / hits to die**: how many full-strength hits the player needs, and how many of the boss's melee hits the player survives. `?` = the boss has no melee stat (its damage comes from projectiles, spells or scripted attacks and isn't measured yet).

Flags: **WALL** = dies in 2 hits or fewer, or needs more than 150 hits; **HARD** = dies in 4 or fewer, or needs more than 80; **EASY** = 10 hits or fewer to kill while surviving 10+ hits. The fight ratio is hits to kill ÷ hits to die: below 1 the player wins a straight trade; well above 1 the fight needs dodging, healing or better gear. A **SPIKE** is a stage whose median ratio is more than 2x the previous stage's; a **DIP** is the reverse (the player outgrows the content).

## The curve

| Stage | Bosses | Median hits to kill | Median hits to die | Median ratio | WALL | HARD | EASY |
|---|---:|---:|---:|---:|---:|---:|---:|
| Early Game (before the Nether) | 47 | 13 | 12 | 0.78 | 9 | 17 | 0 |
| Early Game, Nether bosses (after the Forgotten Guardian) | 4 | 10 | 7.50 | 1.99 | 1 | 1 | 1 |
| Mid Game (End Remastered and Cataclysm eyes) | 26 | 7 | 10 | 0.70 | 1 | 1 | 9 |
| Late Game (the Cataclysm gate) | 14 | 14.5 | 7.50 | 1.35 | 1 | 2 | 3 |

- **SPIKE** Early Game (before the Nether) → Early Game, Nether bosses (after the Forgotten Guardian): median ratio ×2.53
- **DIP** Early Game, Nether bosses (after the Forgotten Guardian) → Mid Game (End Remastered and Cataclysm eyes): median ratio ×0.35 (the player outgrows the content)
- Mid Game (End Remastered and Cataclysm eyes) → Late Game (the Cataclysm gate): median ratio ×1.93 (smooth)

## Early Game (before the Nether) `early`

Locked dimensions (their mobs' drops are out of reach): `minecraft:the_nether`, `minecraft:the_end`. Locked items: `minecraft:netherite_*`, `minecraft:ancient_debris`, `minecraft:blaze_*`, `minecraft:ghast_tear`, `minecraft:magma_cream`, `minecraft:nether_wart`, `minecraft:quartz`, `minecraft:glowstone*`, `minecraft:nether_star`, `minecraft:wither_skeleton_skull`, `minecraft:crimson_*`, `minecraft:warped_*`, `minecraft:soul_*`, `minecraft:shulker_shell`, `minecraft:elytra`, `minecraft:chorus_*`, `minecraft:dragon_*`, `minecraft:end_*`, `minecraft:popped_chorus_fruit`, `betternether:*`, `betterend:*`, `iceandfire:*dragon_blood`, `iceandfire:dragonsteel_*`, `iceandfire:dragonbone*`, `iceandfire:dragonscales_*`, `iceandfire:*_dragon_heart`. Locked loot tables: `*nether*`, `*bastion*`, `*fortress*`, `*end_city*`, `*the_end*`, `betterend:*`, `betternether:*`, `betterfortresses:*`, `betterendisland:*`, `incendium:*`. Gear pool: `*`.

**Loadouts**
- **iron**: Iron Sword (6 dmg, 1.60/s); Iron Helmet, Iron Chestplate, Iron Leggings, Iron Boots (15 armor, 0 toughness)
- **diamond**: Diamond Sword (7 dmg, 1.60/s); Diamond Helmet, Diamond Chestplate, Diamond Leggings, Diamond Boots (20 armor, 8 toughness)
- **best**: Dark Warblade (20 dmg, 0.80/s); Gravitite Helmet, Gravitite Chestplate, Desert Myrmex Chitin Leggings, Desert Myrmex Chitin Boots (23 armor, 4 toughness)
  - weapon source: crafted (crafting: 2x Dark Metal Block + Bone Handle)
  - Gravitite Helmet: crafted (crafting: 5x Enchanted Gravitite)
  - Gravitite Chestplate: crafted (crafting: 8x Enchanted Gravitite)
  - Desert Myrmex Chitin Leggings: crafted (crafting: 7x Desert Myrmex Chitin)
  - Desert Myrmex Chitin Boots: crafted (crafting: 4x Desert Myrmex Chitin)

| Boss | HP | Armor | Hit: typical / biggest | iron | diamond | best | Verdict (iron) |
|---|---:|---:|---:|---:|---:|---:|---|
| Summoner `blue_skies:summoner` — Blue Skies group, to the Forgotten Guardian | 350 | 0 | 1.50 / 1.50 | 59 / 32 | 50 / 63 | 18 / 67 | ok: its minions also hit, up to 5 |
| Alchemist `blue_skies:alchemist` — Blue Skies group | 500 | 0 | 2 / 2 (melee stat) | 84 / 23 | 72 / 46 | 25 / 51 | HARD: 84 hits ≈ 52.5 s of perfect swings |
| Starlit Crusher `blue_skies:starlit_crusher` — Blue Skies group | 500 | 0 | 3 / 3 | 84 / 15 | 72 / 29 | 25 / 34 | HARD: 84 hits ≈ 52.5 s of perfect swings; summons blue_skies:ent_wall x4 |
| Arachnarch `blue_skies:arachnarch` — Blue Skies group | 500 | 6 | 14 / 14 | 95 / 3 | 80 / 5 | 27 / 6 | HARD: dies in 3 hits (9.52 per hit); 95 hits ≈ 59.4 s of perfect swings |
| Forgotten Guardian `undergarden:forgotten_guardian` — opens the Nether | 80 | 10 | 12 / 12 | 20 / 3 | 17 / 6 | 5 / 7 | HARD: dies in 3 hits (7.68 per hit) |
| Slider `aether:slider` — Aether group, to Explorer's Compass | 400 | 0 | ? | 67 / ? | 58 / ? | 20 / ? | ok (damage ?) |
| Valkyrie Queen `aether:valkyrie_queen` — Aether group | 500 | 0 | 13.5 / 13.5 | 84 / 3 | 72 / 5 | 25 / 6 | HARD: dies in 3 hits (9.04 per hit); 84 hits ≈ 52.5 s of perfect swings |
| Sun Spirit `aether:sun_spirit` — Aether group | 500 | 0 | ? | 84 / ? | 72 / ? | 25 / ? | HARD: 84 hits ≈ 52.5 s of perfect swings (damage ?) |
| Aerwhale King `lost_aether_content:aerwhale_king` — Aether group | 500 | 0 | 15 / 15 (melee stat) | 84 / 2 | 72 / 4 | 25 / 5 | **WALL**: dies in 2 hits (10.5 per hit); 84 hits ≈ 52.5 s of perfect swings |
| Mutated Aechor Plant `ancient_aether:mutated_aechor_plant` — Aether group | 500 | 0 | 6 / 7 | 84 / 7 | 72 / 13 | 25 / 17 | HARD: 84 hits ≈ 52.5 s of perfect swings |
| Eye of the Storm `deep_aether:eots_controller` — Aether group | 220.1 | 0 | ? | 37 / ? | 32 / ? | 12 / ? | ok (damage ?) |
| Naga `twilightforest:naga` — Twilight group, to Frost Eye | 200 | 0 | 2 / 6 | 34 / 23 | 29 / 46 | 10 / 51 | ok |
| Lich `twilightforest:lich` — Twilight group | 100 | 0 | 3 / 3 (melee stat) | 17 / 15 | 15 / 29 | 5 / 34 | ok: summons twilightforest:lich x2 |
| Minoshroom `twilightforest:minoshroom` — Twilight group | 120 | 0 | 13.2 / 13.2 | 20 / 3 | 18 / 5 | 6 / 6 | HARD: dies in 3 hits (8.76 per hit) |
| Hydra `twilightforest:hydra` — Twilight group | 360 | 0 | ? | 60 / ? | 52 / ? | 18 / ? | ok (damage ?) |
| Knight Phantom `twilightforest:knight_phantom` — Twilight group (fought as a group of phantoms) | 35 | 0 | 16.8 / 16.8 | 6 / 2 | 5 / 4 | 2 / 4 | **WALL**: dies in 2 hits (12.4 per hit) |
| Ur-Ghast `twilightforest:ur_ghast` — Twilight group | 250 | 0 | ? | 42 / ? | 36 / ? | 13 / ? | ok (damage ?) |
| Alpha Yeti `twilightforest:alpha_yeti` — Twilight group | 200 | 0 | 5 / 5 | 34 / 8 | 29 / 16 | 10 / 21 | ok |
| Snow Queen `twilightforest:snow_queen` — Twilight group | 200 | 0 | 8.40 / 8.40 | 34 / 5 | 29 / 9 | 10 / 12 | ok: its minions also hit, up to 6 |
| Berserker `galosphere:berserker` — to Wroughtnaut Eye | 155 | 0 | 5.40 / 10 | 26 / 8 | 23 / 15 | 8 / 19 | ok |
| Conjurer `conjurer_illager:conjurer` — to Sunbird Eye | 120 | 0 | 7 / 7 | 20 / 6 | 18 / 11 | 6 / 15 | ok: its minions also hit, up to 3 |
| Elder Gear Golem `wetlands:elder_gear_golem` — to Sculptor Eye | 200 | 0 | 17 / 25 | 34 / 2 | 29 / 4 | 10 / 4 | **WALL**: biggest hit 22 one-shots; dies in 2 hits (12.6 per hit) |
| Frostologer `frostiful:frostologer` — to Frostbitten Eye | 150 | 0 | 4 / 7 | 25 / 11 | 22 / 21 | 8 / 26 | ok: its minions also hit, up to 4 |
| Bahryn'muul, Entombed Watcher `ba_bt:land_golem` — the board's Stone Golem; to Cloud Golem Eye | 250 | 4 | 10 / 10 (melee stat) | 44 / 4 | 37 / 7 | 13 / 10 | HARD: dies in 4 hits (6 per hit) |
| Moraizu'un, Idol of the Drowned `ba_bt:ocean_golem` — to Cloud Golem Eye | 300 | 4 | 12 / 12 (melee stat) | 53 / 3 | 45 / 6 | 16 / 7 | HARD: dies in 3 hits (7.68 per hit) |
| Chaos Spawner `dungeonnowloading:chaos_spawner` — to Possessed Paladin Eye | 300 | 0 | 20 / 20 (melee stat) | 50 / 2 | 43 / 3 | 15 / 3 | **WALL**: dies in 2 hits (16 per hit) |
| Sanctum Keeper `datapack:1_splatus:ultris/sanctum/sanctum_keeper/setup` — Ultris; to Possessed Paladin Eye | 240 | 0 | 2 / 2 (melee stat) | 40 / 23 | 35 / 46 | 12 / 51 | ok |
| Corrupted Enderman `datapack:1_splatus:ultris/corrupted_ender/summon` — Ultris; to Possessed Paladin Eye | 220 | 0 | 7 / 7 (melee stat) | 37 / 6 | 32 / 11 | 11 / 15 | ok |
| Gorgon `iceandfire:gorgon` — to Dune Warden Eye | 100 | 1 | 3 / 3 (melee stat) | 17 / 15 | 15 / 29 | 6 / 34 | ok: summons iceandfire:stone_statue x2 |
| Cyclops `iceandfire:cyclops` — to Dune Warden Eye | 150 | 20 | 40 / 40 | 79 / 1 | 64 / 1 | 13 / 1 | **WALL**: biggest hit 35.2 one-shots; dies in 1 hits (35.2 per hit); armor 20 halves weak weapons |
| Giant (Ultris) `datapack:1_splatus:ultris/giant/events/main` — 100 health + 300 absorption; to Overgrown Colossus Eye | 400 | 0 | 50 / 50 (melee stat) | 67 / 1 | 58 / 1 | 20 / 1 | **WALL**: biggest hit 44 one-shots; dies in 1 hits (44 per hit) |
| Hydra `iceandfire:hydra` — to Overgrown Colossus Eye | 250 | 1 | 2 / 3 | 43 / 23 | 37 / 46 | 13 / 51 | ok |
| Adjudicator `biomemakeover:adjudicator` — to Ancient Guardian Eye | 255 | 0 | 11 / 11 | 43 / 3 | 37 / 6 | 13 / 9 | HARD: dies in 3 hits (6.82 per hit); summons biomemakeover:stone_golem x1 |
| Invoker `illagerinvasion:invoker` — to Ancient Guardian Eye | 250 | 0 | 10 / 10 | 42 / 4 | 36 / 7 | 13 / 10 | HARD: dies in 4 hits (6 per hit); its minions also hit, up to 5 |
| Supreme Bonescaller `born_in_chaos_v1:supreme_bonescaller` — to Lava Eater Eye | 65 | 5 | 5 / 5 (melee stat) | 12 / 8 | 10 / 16 | 4 / 21 | ok |
| Henos `prehistoricfauna:henos` — to Rediscovered Eye | 300 | 0 | 2 / 2 | 50 / 23 | 43 / 46 | 15 / 51 | ok |
| Corrupted Theropod `prehistoricfauna:corrupted_theropod` — to Rediscovered Eye | 300 | 0 | 9 / 9 | 50 / 4 | 43 / 8 | 15 / 12 | HARD: dies in 4 hits (5.22 per hit) |
| Methuselah `unearthed_journey:methuselah_boss` — to Rediscovered Eye | 500 | 0 | 2 / 2 | 84 / 23 | 72 / 46 | 25 / 51 | HARD: 84 hits ≈ 52.5 s of perfect swings |
| Amethyst Crab `cataclysm:amethyst_crab` — to Nature's Compass | 200 | 10 | 16.3 / 16.3 | 47 / 2 | 39 / 4 | 11 / 5 | **WALL**: dies in 2 hits (11.8 per hit) |
| Myrmex Queen `iceandfire:myrmex_queen` — to Nature's Compass | 120 | 15 | 10.5 / 10.5 (melee stat) | 39 / 4 | 32 / 7 | 8 / 9 | HARD: dies in 4 hits (6.41 per hit); armor 15 halves weak weapons; summons iceandfire:myrmex_worker x3 |
| Sea Serpent `iceandfire:sea_serpent` — to Nature's Compass (size varies; as spawned) | 238.1 | 3 | 47.6 / 47.6 (melee stat) | 41 / 1 | 35 / 1 | 13 / 1 | **WALL**: biggest hit 41.9 one-shots; dies in 1 hits (41.9 per hit) |
| Illusioner (Ultris) `datapack:1_splatus:ultris/illusioner/pig/poof` — no arrows on the board | 140 | 0 | 8 / 8 | 24 / 5 | 20 / 9 | 7 / 13 | ok: summons minecraft:illusioner x2, minecraft:skeleton x3 |
| Sir Pumpkinhead `born_in_chaos_v1:sir_pumpkinhead` — no arrows on the board | 160 | 9 | 6 / 6 (melee stat) | 36 / 7 | 30 / 13 | 9 / 17 | ok: summons born_in_chaos_v1:mr_pumpkin x2 |
| Krampus `born_in_chaos_v1:krampus` — no arrows on the board | 250 | 10 | 14 / 14 | 58 / 3 | 49 / 5 | 14 / 6 | HARD: dies in 3 hits (9.52 per hit) |
| Lifestealer `born_in_chaos_v1:lifestealer` — no arrows on the board | 100 | 16 | 7 / 7 (melee stat) | 35 / 6 | 29 / 11 | 7 / 15 | ok: armor 16 halves weak weapons; summons born_in_chaos_v1:lifestealer_true_form x1 |
| Missionary `born_in_chaos_v1:missioner` — no arrows on the board | 150 | 10 | 14 / 14 | 35 / 3 | 29 / 5 | 9 / 6 | HARD: dies in 3 hits (9.52 per hit); its minions also hit, up to 3 |
| Fairkeeper Ouros `dungeonnowloading:fairkeeper_ouros` — the board's Fairkeeper (no arrows) | 500 | 0 | 20 / 20 (melee stat) | 84 / 2 | 72 / 3 | 25 / 3 | **WALL**: dies in 2 hits (16 per hit); 84 hits ≈ 52.5 s of perfect swings |

Stage summary: 47 bosses · verdicts with **iron**: 9 WALL, 17 HARD, 0 EASY, 5 with unmeasured damage (walls: Aerwhale King, Knight Phantom, Elder Gear Golem, Chaos Spawner, Cyclops, Giant (Ultris), Amethyst Crab, Sea Serpent, Fairkeeper Ouros) · curve (with **best**): median 13 hits to kill, 12 hits to die, ratio 0.78

## Early Game, Nether bosses (after the Forgotten Guardian) `early-nether`

Bosses already beaten: 47 (from early). Locked dimensions (their mobs' drops are out of reach): `minecraft:the_end`. Locked items: `minecraft:shulker_shell`, `minecraft:elytra`, `minecraft:chorus_*`, `minecraft:dragon_*`, `minecraft:end_*`, `minecraft:popped_chorus_fruit`, `betterend:*`, `iceandfire:*dragon_blood`, `iceandfire:dragonsteel_*`, `iceandfire:dragonbone*`, `iceandfire:dragonscales_*`, `iceandfire:*_dragon_heart`. Locked loot tables: `*end_city*`, `*the_end*`, `betterend:*`, `betterendisland:*`. Gear pool: `*`.

**Loadouts**
- **iron**: Iron Sword (6 dmg, 1.60/s); Iron Helmet, Iron Chestplate, Iron Leggings, Iron Boots (15 armor, 0 toughness)
- **diamond**: Diamond Sword (7 dmg, 1.60/s); Diamond Helmet, Diamond Chestplate, Diamond Leggings, Diamond Boots (20 armor, 8 toughness)
- **best**: Dark Warblade (20 dmg, 0.80/s); Gravitite Helmet, Dark Metal Chestplate, Dark Metal Leggings, Dark Metal Boots (23 armor, 17 toughness)
  - weapon source: crafted (crafting: 2x Dark Metal Block + Bone Handle)
  - Gravitite Helmet: crafted (crafting: 5x Enchanted Gravitite)
  - Dark Metal Chestplate: crafted (smithing: Smithing Template + Netherite Chestplate + Dark Metal Armor Plate)
  - Dark Metal Leggings: crafted (smithing: Smithing Template + Netherite Leggings + Dark Metal Armor Plate)
  - Dark Metal Boots: crafted (smithing: Smithing Template + Netherite Boots + Dark Metal Armor Plate)

| Boss | HP | Armor | Hit: typical / biggest | iron | diamond | best | Verdict (best) |
|---|---:|---:|---:|---:|---:|---:|---|
| Blaze King `datapack:1_splatus:ultris/kingblaze/summon` — Ultris Blaze King, to the Nether Keeper | 500 | 0 | 6 / 6 (melee stat) | 84 / 7 | 72 / 13 | 25 / 17 | ok |
| Nether Keeper `stalwart_dungeons:nether_keeper` — to Skeletosaurus Eye | 150 | 15 | 36 / 36 | 49 / 1 | 40 / 1 | 10 / 2 | **WALL**: dies in 2 hits (11.2 per hit); armor 15 halves weak weapons |
| Warped Mosco `alexsmobs:warped_mosco` — to the Awful Ghast | 100 | 10 | 10 / 15.7 | 24 / 4 | 21 / 7 | 6 / 11 | EASY |
| Awful Ghast `stalwart_dungeons:awful_ghast` — to Withered Abomination Eye | 200 | 0 | 25 / 25 (melee stat) | 34 / 1 | 29 / 2 | 10 / 4 | HARD: dies in 4 hits (6 per hit) |

Stage summary: 4 bosses · verdicts with **best**: 1 WALL, 1 HARD, 1 EASY, 0 with unmeasured damage (walls: Nether Keeper) · curve (with **best**): median 10 hits to kill, 7.50 hits to die, ratio 1.99

## Mid Game (End Remastered and Cataclysm eyes) `mid`

Bosses already beaten: 51 (from early-nether). Locked dimensions (their mobs' drops are out of reach): `minecraft:the_end`. Locked items: `minecraft:shulker_shell`, `minecraft:elytra`, `minecraft:chorus_*`, `minecraft:dragon_*`, `minecraft:popped_chorus_fruit`, `betterend:*`. Locked loot tables: `*end_city*`, `*the_end*`, `betterend:*`, `betterendisland:*`. Gear pool: `*`.

**Loadouts**
- **diamond**: Diamond Sword (7 dmg, 1.60/s); Diamond Helmet, Diamond Chestplate, Diamond Leggings, Diamond Boots (20 armor, 8 toughness)
- **netherite**: Netherite Sword (8 dmg, 1.60/s); Netherite Helmet, Netherite Chestplate, Netherite Leggings, Netherite Boots (20 armor, 12 toughness)
- **best**: Fire Dragonsteel Axe (30 dmg, 1/s); Gravitite Helmet, Gravitite Chestplate, Gravitite Leggings, Fire Dragonsteel Boots (23 armor, 12 toughness)
  - weapon source: crafted (crafting: 3x Fire Dragonsteel Ingot + 2x Witherbone)
  - Gravitite Helmet: crafted (crafting: 5x Enchanted Gravitite)
  - Gravitite Chestplate: crafted (crafting: 8x Enchanted Gravitite)
  - Gravitite Leggings: crafted (crafting: 7x Enchanted Gravitite)
  - Fire Dragonsteel Boots: crafted (crafting: 4x Fire Dragonsteel Ingot)

| Boss | HP | Armor | Hit: typical / biggest | diamond | netherite | best | Verdict (best) |
|---|---:|---:|---:|---:|---:|---:|---|
| Umvuthi, the Sunbird `mowziesmobs:umvuthi` — the board's Sunbird; Old Eye | 150 | 0 | 2 / 2 | 22 / 46 | 19 / 47 | 5 / 51 | EASY |
| Dune Sentinel `legendary_monsters:dune_sentinel` — the board's Dune Warden; Old Eye | 170 | 16 | 8 / 8 | 49 / 9 | 41 / 10 | 7 / 13 | EASY: armor 16 halves weak weapons |
| Ancient Guardian `legendary_monsters:ancient_guardian` — Corrupted Eye | 170 | 13 | 15 / 17 | 40 / 4 | 34 / 5 | 7 / 7 | ok |
| Lava Eater `legendary_monsters:lava_eater` — Nether Eye | 170 | 15 | 11 / 12 | 45 / 6 | 38 / 7 | 7 / 10 | EASY: armor 15 halves weak weapons |
| Cumulonimbus `legendary_monsters:cloud_golem` — Wither Eye | 350 | 10 | 5.39 / 26 | 68 / 15 | 58 / 16 | 13 / 19 | ok |
| Withered Abomination `legendary_monsters:withered_abomination` — Wither Eye | 190 | 12 | 16.5 / 21 | 42 / 4 | 35 / 4 | 8 / 6 | ok |
| Skeletosaurus `legendary_monsters:skeletosaurus` — Corrupted Eye | 150 | 15 | 14 / 17 | 40 / 5 | 34 / 5 | 6 / 8 | ok: armor 15 halves weak weapons |
| Lord Pumpkinhead `born_in_chaos_v1:lord_pumpkinhead` — Undead Eye | 600 | 12 | 12 / 12 (melee stat) | 130 / 6 | 111 / 6 | 23 / 9 | ok: summons born_in_chaos_v1:pumpkin_bomb x1 |
| Tongbi, the Sculptor `mowziesmobs:sculptor` — Lost Eye | 140 | 0 | 10 / 18 | 20 / 7 | 18 / 8 | 5 / 11 | EASY |
| Ferrous Wroughtnaut `mowziesmobs:ferrous_wroughtnaut` — Lost Eye (only vulnerable from behind) | 40 | 0 | 30 / 30 (melee stat) | 6 / 2 | 5 / 2 | 2 / 3 | HARD: dies in 3 hits (9.60 per hit) |
| Possessed Paladin `legendary_monsters:posessed_paladin` — Lost Eye | 170 | 15 | 13 / 17 | 45 / 5 | 38 / 6 | 7 / 8 | ok: armor 15 halves weak weapons |
| Frostbitten Golem `legendary_monsters:frostbitten_golem` — Cold Eye | 220 | 10 | 12 / 13 | 43 / 6 | 37 / 6 | 8 / 9 | ok |
| Frostmaw `mowziesmobs:frostmaw` — Cold Eye | 250 | 0 | 12 / 12 | 36 / 6 | 32 / 6 | 9 / 9 | ok |
| Overgrown Colossus `legendary_monsters:overgrown_colossus` — Rogue Eye | 170 | 10 | 16 / 16 | 33 / 4 | 28 / 4 | 7 / 7 | ok |
| Fire Dragon `iceandfire:fire_dragon` — Netherite Monstrosity Eye (as spawned: a young dragon) | 39 | 2.76 | 2 / 2 (melee stat) | 6 / 46 | 5 / 47 | 2 / 51 | EASY |
| Red Dragon `rediscovered:red_dragon` — Ancient Remnant Eye | 300 | 0 | 5 / 5 | 43 / 16 | 38 / 17 | 10 / 21 | EASY |
| Lightning Dragon `iceandfire:lightning_dragon` — Harbinger Eye (as spawned: a young dragon) | 81 | 4.43 | 3 / 3 (melee stat) | 13 / 29 | 11 / 30 | 3 / 34 | EASY |
| Warden `minecraft:warden` — Leviathan Eye | 500 | 0 | 36 / 36 | 72 / 1 | 63 / 2 | 17 / 2 | **WALL**: dies in 2 hits (13.2 per hit) |
| Wither `minecraft:wither` — Ignis Eye | 300 | 4 | 7 / 8 | 45 / 11 | 39 / 12 | 11 / 15 | ok |
| Hovering Inferno (Incendium) `datapack:incendium:hovering_inferno/summon` — a datapack boss; Ignis Eye | 700 | 20 | 5 / 5 | 391 / 16 | 332 / 17 | 54 / 21 | ok: armor 20 halves weak weapons |
| Endersent `legendary_monsters:endersent` — Ender Guardian Eye | 200 | 10 | 12 / 15 | 39 / 6 | 33 / 6 | 8 / 9 | ok |
| Shulker Mimic `legendary_monsters:shulker_mimic` — Ender Guardian Eye | 150 | 15 | 12 / 12 | 40 / 6 | 34 / 6 | 6 / 9 | ok: armor 15 halves weak weapons |
| Ice Dragon `iceandfire:ice_dragon` — Maledictus Eye (as spawned: a young dragon) | 58 | 3.52 | 2 / 2 (melee stat) | 9 / 46 | 8 / 47 | 2 / 51 | EASY |
| Shulker Stone `datapack:1_splatus:ultris/shulker_stone/setup` — Ultris Shulker Stone | 500 | 0 | ? | 72 / ? | 63 / ? | 17 / ? | ok (damage ?) |
| Shelterer `stalwart_dungeons:shelterer` — Legendary Monsters End eyes cluster | 500 | 0 | 3 / 3 (melee stat) | 72 / 29 | 63 / 30 | 17 / 34 | ok |
| Void Worm `alexsmobs:void_worm` — Legendary Monsters End eyes cluster | 160 | 4 | 4 / 4 | 24 / 21 | 21 / 22 | 6 / 26 | EASY |

Stage summary: 26 bosses · verdicts with **best**: 1 WALL, 1 HARD, 9 EASY, 1 with unmeasured damage (walls: Warden) · curve (with **best**): median 7 hits to kill, 10 hits to die, ratio 0.70

## Late Game (the Cataclysm gate) `late`

Bosses already beaten: 77 (from mid). Gear pool: `*`.

**Loadouts**
- **diamond**: Diamond Sword (7 dmg, 1.60/s); Diamond Helmet, Diamond Chestplate, Diamond Leggings, Diamond Boots (20 armor, 8 toughness)
- **netherite**: Netherite Sword (8 dmg, 1.60/s); Netherite Helmet, Netherite Chestplate, Netherite Leggings, Netherite Boots (20 armor, 12 toughness)
- **best**: Fire Dragonsteel Axe (30 dmg, 1/s); Gravitite Helmet, Gravitite Chestplate, Gravitite Leggings, Fire Dragonsteel Boots (23 armor, 12 toughness)
  - weapon source: crafted (crafting: 3x Fire Dragonsteel Ingot + 2x Witherbone)
  - Gravitite Helmet: crafted (crafting: 5x Enchanted Gravitite)
  - Gravitite Chestplate: crafted (crafting: 8x Enchanted Gravitite)
  - Gravitite Leggings: crafted (crafting: 7x Enchanted Gravitite)
  - Fire Dragonsteel Boots: crafted (crafting: 4x Fire Dragonsteel Ingot)

| Boss | HP | Armor | Hit: typical / biggest | diamond | netherite | best | Verdict (best) |
|---|---:|---:|---:|---:|---:|---:|---|
| Ender Golem `cataclysm:ender_golem` | 150 | 12 | 13 / 15 | 33 / 5 | 28 / 6 | 6 / 8 | ok |
| Ender Guardian `cataclysm:ender_guardian` | 333 | 20 | 16 / 24.4 | 140 / 4 | 116 / 4 | 14 / 7 | ok: armor 20 halves weak weapons |
| Netherite Monstrosity `cataclysm:netherite_monstrosity` | 600 | 12 | 26.6 / 26.6 | 142 / 2 | 122 / 2 | 23 / 3 | HARD: dies in 3 hits (7.79 per hit) |
| The Harbinger `cataclysm:the_harbinger` | 390 | 12 | 8 / 8 | 85 / 9 | 72 / 10 | 15 / 13 | ok |
| Ignited Revenant `cataclysm:ignited_revenant` | 80 | 12 | 6 / 6 (melee stat) | 18 / 13 | 15 / 14 | 3 / 17 | EASY |
| Ignis `cataclysm:ignis` | 450 | 10 | 24 / 24 | 87 / 2 | 75 / 3 | 17 / 4 | HARD: dies in 4 hits (6.53 per hit) |
| Coralssus `cataclysm:coralssus` | 160 | 5 | 11 / 11 | 25 / 6 | 21 / 7 | 6 / 10 | EASY |
| The Leviathan `cataclysm:the_leviathan` | 400 | 10 | 10.0 / 15.6 | 78 / 7 | 66 / 8 | 15 / 10 | ok |
| Wadjet `cataclysm:wadjet` | 150 | 5 | 11 / 11 | 23 / 6 | 20 / 7 | 6 / 10 | EASY |
| Ancient Remnant `cataclysm:ancient_remnant` | 450 | 12 | 34.8 / 34.8 | 105 / 2 | 90 / 2 | 17 / 2 | **WALL**: dies in 2 hits (12.4 per hit) |
| Kobolediator `cataclysm:kobolediator` | 180 | 10 | 14 / 17.5 | 35 / 5 | 30 / 5 | 7 / 8 | ok |
| Aptrgangr `cataclysm:aptrgangr` | 160 | 10 | 18 / 18 | 31 / 3 | 27 / 4 | 6 / 5 | ok |
| Maledictus `cataclysm:maledictus` | 420 | 10 | 16.6 / 25.8 | 82 / 4 | 70 / 4 | 16 / 6 | ok |
| Scylla `cataclysm:scylla` | 390 | 12 | 16 / 20.8 | 85 / 4 | 72 / 4 | 15 / 7 | ok |

Stage summary: 14 bosses · verdicts with **best**: 1 WALL, 2 HARD, 3 EASY, 0 with unmeasured damage (walls: Ancient Remnant) · curve (with **best**): median 14.5 hits to kill, 7.50 hits to die, ratio 1.35

