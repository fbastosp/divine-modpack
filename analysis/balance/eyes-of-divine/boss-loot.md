# Boss loot and what it crafts into

Drops come from two measurements: **loot table** = the boss's loot table rolled 400.0 times as a player kill without looting (chance = share of kills that drop it, avg = mean count per kill); **kill test** = one real kill by a fake player, counting everything dropped in the next 20 s (code drops, death animations, chests placed on death).
"Crafts into" follows the recipe graph from each drop: direct results, then one more step for weapons, armor and progression items (eyes, keys, summons).


## Aether: Lost Content

### Aerwhale King `lost_aether_content:aerwhale_king`
500 HP · kill test: killed (die()), ~37 xp · survived a 5000 damage player hit (health 495.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Blue Aercloud | 100%, avg 3.04 | 3 | Violet Aercloud; Wind Blower (+ 8x Cold Aercloud) |
| Platinum Key _(progression)_ | 100%, avg 1 | 1 | - |

## Alex's Mobs

### Void Worm `alexsmobs:void_worm`
160 HP · kill test: killed (hurt), ~37 xp

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Void Worm Eye _(progression)_ | 100%, avg 1 | 1 | Dimensional Carver (+ 2x Void Worm Mandible, 2x Netherite Ingot) |
| Void Worm Mandible | 100%, avg 2 | 2 | Dimensional Carver (+ Void Worm Eye, 2x Netherite Ingot); Void Worm Beak |

## Ancient Aether

### Mutated Aechor Plant `ancient_aether:mutated_aechor_plant`
500 HP · kill test: killed (hurt), ~37 xp

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Laboratory Key _(progression)_ | 100%, avg 1 | 1 | - |

## Beneath the Wetlands

### Elder Gear Golem `wetlands:elder_gear_golem`
200 HP · kill test: killed (hurt)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Copper Ingot | 100%, avg 2.98 | 2 | common material (73 recipes) |
| Elder Gear Golem Heart | 100%, avg 1 | 1 | Oxidizer (+ 6x Copper Ingot, Dispenser, Redstone Dust, ...) |
| Copper Gear | 48%, avg 0.48 | - | Animated Copper Gear (+ Bottled Will-o'-the-Wisp) |

## Biome Makeover

### Adjudicator `biomemakeover:adjudicator`
255 HP · kill test: killed (die()), ~37 xp · survived a 2550 damage player hit (health 255.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Adjudicator Tapestry | 100%, avg 1 | 1 | - |
| Enchanted Totem of Undying | 100%, avg 1 | 1 | - |

## Blue Skies

### Alchemist `blue_skies:alchemist`
500 HP · kill test: killed (die()), ~17 xp · survived a 5000 damage player hit (health 479.0)

Reward table named after it: `blue_skies:gameplay/hero_of_the_village/alchemist_gift`: Blaze Powder, Gold Ingot, Gold Nugget

Reward table named after it: `blue_skies:loot_bags/alchemist/common`: Alchemy Table, Aquite, blue_skies:blinding_rage, Dusk Arc, Moonstone Shard, Spike Shield, Star Flare, Smithing Template, Ventium Ingot, Book, Emerald

Reward table named after it: `blue_skies:loot_bags/alchemist/rare`: Alchemy Scroll, Alchemy Table, Aquite, blue_skies:blinding_rage, Dusk Arc, Horizonite Ingot, Moonstone Shard, Spike Shield, Star Flare, Smithing Template, Ventium Ingot, Book, +1

Reward table named after it: `blue_skies:loot_bags/alchemist/uncommon`: Alchemy Scroll, Alchemy Table, Aquite, blue_skies:blinding_rage, Dusk Arc, Horizonite Ingot, Moonstone Shard, Spike Shield, Star Flare, Smithing Template, Ventium Ingot, Book, +1

_No drops measured._

### Arachnarch `blue_skies:arachnarch`
500 HP · kill test: killed (die()), ~54 xp · survived a 5000 damage player hit (health 485.0992)

Reward table named after it: `blue_skies:loot_bags/arachnarch/common`: Aquite, Horizonite Ingot, Poisonous Arc, Spider Webbing, Smithing Template, blue_skies:venomous_encounter, Book, Spider Eye, Splash Potion, String

Reward table named after it: `blue_skies:loot_bags/arachnarch/rare`: Aquite, Different Sword, Diopside Gemstone, Horizonite Ingot, Poisonous Arc, Spider Webbing, Smithing Template, Venom Sac, blue_skies:venomous_encounter, Book, Spider Eye, Splash Potion, +1

Reward table named after it: `blue_skies:loot_bags/arachnarch/uncommon`: Aquite, Different Sword, Diopside Gemstone, Horizonite Ingot, Poisonous Arc, Spider Webbing, Smithing Template, Venom Sac, blue_skies:venomous_encounter, Book, Spider Eye, Splash Potion, +1

_No drops measured._

### Starlit Crusher `blue_skies:starlit_crusher`
500 HP · kill test: killed (die()), ~91 xp · survived a 5000 damage player hit (health 499.9)

Reward table named after it: `blue_skies:loot_bags/starlit_crusher/common`: Aquite, Comet Sapling, Cryo Root, blue_skies:defying_starlight, Falsite Ingot, Nature Arc, Smithing Template, Starlit Log, Winter Leaves, Book

Reward table named after it: `blue_skies:loot_bags/starlit_crusher/rare`: Aquite, Comet Sapling, Crushing Hammer, Cryo Root, blue_skies:defying_starlight, Diopside Gemstone, Falsite Ingot, Nature Arc, Smithing Template, Starlit Log, Winter Leaves, Book, +1

Reward table named after it: `blue_skies:loot_bags/starlit_crusher/uncommon`: Aquite, Comet Sapling, Crushing Hammer, Cryo Root, blue_skies:defying_starlight, Diopside Gemstone, Falsite Ingot, Nature Arc, Smithing Template, Starlit Log, Winter Leaves, Book, +1

_No drops measured._

### Summoner `blue_skies:summoner`
350 HP · kill test: killed (die()), ~17 xp · survived a 3500 damage player hit (health 334.0)

Reward table named after it: `blue_skies:gameplay/hero_of_the_village/summoner_gift`: Soul Fragment, Book

Reward table named after it: `blue_skies:loot_bags/summoner/common`: Aquite, Smithing Template, blue_skies:blinding_rage, Ethereal Arc, Moonstone Shard, Soul Fragment, Soulbound Spear, Star Flare, Summoning Table, Book, Emerald

Reward table named after it: `blue_skies:loot_bags/summoner/rare`: Aquite, Smithing Template, blue_skies:blinding_rage, Ethereal Arc, Falsite Ingot, Moonstone Shard, Soul Fragment, Soulbound Spear, Star Flare, Summoning Table, Summoning Tome, Book, +1

Reward table named after it: `blue_skies:loot_bags/summoner/uncommon`: Aquite, Smithing Template, blue_skies:blinding_rage, Ethereal Arc, Falsite Ingot, Moonstone Shard, Soul Fragment, Soulbound Spear, Star Flare, Summoning Table, Summoning Tome, Book, +1

_No drops measured._

## Born in Chaos 

### Lord Pumpkinhead `born_in_chaos_v1:lord_pumpkinhead`
600 HP · kill test: killed (hurt), spawned on death: Lord Pumpkinhead x1, Lord's Felsteed x1

_No drops measured._

### Lord Pumpkinhead `born_in_chaos_v1:lord_pumpkinhead_head`
160 HP · kill test: killed (hurt), ~2477 xp

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Bag of Candy | 100%, avg 3 | 3 | - |
| Magical Holiday Candy | 100%, avg 37.3 | 37 | - |
| Pumpkin Bullet | 100%, avg 25.0 | 26 | - |
| Pumpkin Pistol | 100%, avg 1 | 1 | - |
| Smoldering Infernal Ember | 100%, avg 22.8 | 22 | Fel Soil; Infernal Evil Pumpkin (+ Evil Carved Pumpkin, Candle or similar) |
| Soulbane _(weapon)_ | 100%, avg 1 | 1 | - |
| Lord Pumpkinhead's Lamp | 44%, avg 0.44 | - | - |
| Lord Pumpkinhead's Hat _(armor)_ | 16%, avg 0.16 | 1 | - |

### Lord Pumpkinhead `born_in_chaos_v1:lord_pumpkinhead_withouta_horse`
200 HP · kill test: killed (hurt), spawned on death: Lord Pumpkinhead x1, Lord The Headless x1

_No drops measured._

## Brass-Amber BattleTowers

### Bahryn'muul, Entombed Watcher `ba_bt:land_golem`
250 HP · kill test: killed (die()), ~307 xp · survived a 2500 damage player hit (health 250.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Eye of Bahryn'muul _(progression)_ | 100%, avg 1 | 1 | Bahryn'muul's Chest (+ 8x Land Chest Shard) |

### Infuur'niir, Blaze King Tyrant `ba_bt:nether_golem`
550 HP · kill test: killed (die()), ~2477 xp · survived a 5500 damage player hit (health 550.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Eye of Infuur'niir _(progression)_ | 100%, avg 1 | 1 | Infuur'niir's Chest (+ 8x Nether Chest Shard) |

### Moraizu'un, Idol of the Drowned `ba_bt:ocean_golem`
300 HP · kill test: killed (die()), ~617 xp · survived a 3000 damage player hit (health 300.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Eye of Moraizu'un _(progression)_ | 100%, avg 1 | 1 | Moraizu'un's Chest (+ 8x Ocean Chest Shard) |

### Obthu'ryn, God of the Core `ba_bt:core_golem`
500 HP · kill test: killed (die()), ~1237 xp · survived a 5000 damage player hit (health 500.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Eye of Obthu'uryn _(progression)_ | 100%, avg 1 | 1 | Obthu'uryn's Chest (+ 8x Core Chest Shard) |

### Shul'losniir, Warped Guardian `ba_bt:end_golem`
600 HP · kill test: killed (die()), ~2477 xp · survived a 6000 damage player hit (health 600.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Eye of Shul'losniir _(progression)_ | 100%, avg 1 | 1 | Shul'losniir's Chest (+ 8x End Chest Shard) |

### Veyhz'kriin, Sky Goddess `ba_bt:sky_golem`
650 HP · kill test: killed (die()), ~2477 xp · survived a 6500 damage player hit (health 650.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Eye of Veyhz'kriin _(progression)_ | 100%, avg 1 | 1 | Veyhz'kriin's Chest (+ 8x Sky Chest Shard) |

## Datapack bosses (1_splatus)

### Blaze King `datapack:1_splatus:ultris/kingblaze/summon`
500 HP · kill test: killed (die()), ~7 xp · survived a 6500 damage player hit (health 500.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Blaze Rod | not in table | 1 | common material (15 recipes) |

### Corrupted Enderman `datapack:1_splatus:ultris/corrupted_ender/summon`
220 HP · kill test: killed (die()) · survived a 2860 damage player hit (health 1.0)

_No drops measured._

### Sanctum Keeper `datapack:1_splatus:ultris/sanctum/sanctum_keeper/setup`
240 HP · kill test: killed (hurt), ~7 xp

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Frost Tipped Arrow | not in table | 1 | - |
| Arrow | not in table | 2 | Spectral Arrow (+ 8x Glow Goop); Enchanted Book (+ Book, Enchanted Petal, 4x Lapis Lazuli, ...); Blunt Arrow (+ Spinel); Torch Arrow (+ Torch); Frost Tipped Arrow (+ Icicle); Purple Arrow (+ Phantom Membrane) |
| Bone | not in table | 2 | common material (13 recipes) |
| Tipped Arrow | not in table | 1 | - |

### Shulker Stone `datapack:1_splatus:ultris/shulker_stone/setup`
500 HP · kill test: killed (hurt), ~3 xp

_No drops measured._

### main `datapack:1_splatus:ultris/giant/events/main`
400 HP · kill test: not killed · gone before the kill (despawned, fell out of the world or removed itself)

_No drops measured._

### poof `datapack:1_splatus:ultris/illusioner/pig/poof`
140 HP · kill test: killed (hurt)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Enchanted Book | not in table | 1 | - |

## Datapack bosses (incendium)

### incendium.admin.menu.inferno `datapack:incendium:hovering_inferno/summon`
700 HP · kill test: killed (die()), ~7 xp · survived a 9100 damage player hit (health 1.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Shield | not in table | 2 | Scute Shield (+ 4x Thick Scute); Ricoshield (+ 5x Broken Links, Kinetic Core); Enchanted Book (+ Book, Enchanted Petal, 4x Lapis Lazuli, ...); Frostbitten Shield (+ Frozen Rune, 2x Primal Ice Shard); Bulwark of the Flame (+ 4x Nether Brick, 2x Ignitium Ingot, 2x Blaze Rod, ...) → Gauntlet of Bulwark _(weapon)_; Spiky Shield (+ Ancient Spike, Molten Metal Ingot, Chiseled Ancient Dripstone Shard, ...) |

## Deep Aether

### Eye of the Storm `deep_aether:eots_controller`
220.1 HP · kill test: killed (die()), ~37 xp, spawned on death: Eye of the Storm x18 · survived a 1801 damage player hit (health 180.1)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Cold Aercloud | 100%, avg 7.98 | 7 | Blue Aercloud; Golden Aercloud; Cold Parachute; Wind Blower (+ Blue Aercloud or similar) |
| Brass Key _(progression)_ | 100%, avg 1 | 1 | - |

### Eye of the Storm `deep_aether:eots_segment`
10 HP · kill test: killed (hurt)

_No drops measured._

## Dungeon Now Loading

### Chaos Spawner `dungeonnowloading:chaos_spawner`
300 HP · kill test: killed (die()), ~307 xp · survived a 3000 damage player hit (health 300.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Chaotic Hexahedron | 100%, avg 1 | - | Scepter of Sealed Chaos (+ 2x Spawner Blade, 2x Stick) |
| Durite | 100%, avg 12.0 | - | Mendstone Pickaxe _(weapon)_ (+ Mendstone, 2x Stick); Mendstone (+ 2x Lapis Lazuli) → Mendstone Pickaxe _(weapon)_ |
| Great Bottle o' Enchanting | 100%, avg 5 | - | - |
| Mendstone | 100%, avg 5.98 | - | Mendstone Chalk (+ 4x Calcite); Mendstone Pickaxe _(weapon)_ (+ 2x Durite, 2x Stick); Mending Table (+ Obsidian, Block of Iron, 3x Iron Ingot, ...) |
| Spawner Fragment | 100%, avg 12.1 | - | Spawner Frame → Spawner Chestplate _(armor)_, Spawner Leggings _(armor)_, Spawner Boots _(armor)_, Spawner Helmet _(armor)_ |
| Diamond | 100%, avg 11.9 | - | common material (113 recipes) |
| Spawner Frame | 50%, avg 3.00 | - | Skull of Chaos (+ Chain, Spawner Blade); Spawner Blade (+ 2x Amethyst Shard) → Spawner Sword _(weapon)_, Life Stealer _(weapon)_; Spawner Chestplate _(armor)_; Spawner Leggings _(armor)_; Spawner Boots _(armor)_; Spawner Helmet _(armor)_ (+ Soul Silk) |
| Spawner Blade | 26%, avg 0.75 | - | Skull of Chaos (+ Chain, 5x Spawner Frame); Spawner Sword _(weapon)_ (+ Stick); Life Stealer _(weapon)_ (+ Soul Silk, 2x Stick); Scepter of Sealed Chaos (+ Chaotic Hexahedron, 2x Stick) |

### Fairkeeper Boros `dungeonnowloading:fairkeeper_boros`
500 HP · kill test: killed (die()) · survived a 5000 damage player hit (health 500.0)

_No drops measured._

### Fairkeeper Ouros `dungeonnowloading:fairkeeper_ouros`
500 HP · kill test: killed (hurt)

_No drops measured._

## Illager Invasion

### Invoker `illagerinvasion:invoker`
250 HP · kill test: killed (hurt), ~73 xp

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Primal Essence | 100%, avg 1 | 1 | Imbuing Table (+ 4x Block of Copper, Paper, 2x Dark Oak Log, ...) |
| Emerald | 100%, avg 3.97 | 4 | common material (47 recipes) |

## LegendaryMonsters

### Cumulonimbus `legendary_monsters:cloud_golem`
350 HP · kill test: killed (die()), ~73 xp · survived a 3500 damage player hit (health 346.9128)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Air Rune | 100%, avg 1 | 1 | Wand Of Clouds _(weapon)_ (+ Cloud Rod, Iron Ingot); Axe Of Lightning _(weapon)_ (+ 3x Iron Ingot, 2x Stick); Atmospheric Boots _(armor)_ (+ 2x Diamond, 2x Cloud Rod) |
| Atmospheric Boots _(armor)_ | 100%, avg 1 | 1 | - |

## Minecraft

### Ender Dragon `minecraft:ender_dragon`
500 HP · kill test: killed (hurt), ~148 xp

_No drops measured._

### Wither `minecraft:wither`
300 HP · kill test: killed (hurt), ~37 xp

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Nether Star | not in table | 1 | Transmutation Table (+ 2x Farseer Arm, 3x Obsidian); Beacon (+ 5x Glass or similar, 3x Obsidian); Nether Reactor Core (+ 6x Iron Ingot or similar, 2x Diamond) |

## Mowzie's Mobs

### Ferrous Wroughtnaut `mowziesmobs:ferrous_wroughtnaut`
40 HP · kill test: killed (die()), ~17 xp · survived a 1000 damage player hit (health 52.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Axe of a Thousand Metals _(weapon)_ | 100%, avg 1 | 1 | - |
| Wrought Helm _(armor)_ | 100%, avg 1 | 1 | - |

### Frostmaw `mowziesmobs:frostmaw`
250 HP · kill test: killed (die()), ~37 xp · survived a 3250 damage player hit (health 324.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Ice Crystal | 100%, avg 1 | 1 | - |

### Tongbi, the Sculptor `mowziesmobs:sculptor`
140 HP · kill test: killed (hurt)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Geomancer Robe _(armor)_ | 22%, avg 0.22 | - | - |
| Geomancer Sandals _(armor)_ | 20%, avg 0.20 | - | - |
| Geomancer Belt _(armor)_ | 20%, avg 0.20 | - | - |
| Geomancer Beads _(armor)_ | 19%, avg 0.19 | - | - |
| Geomancer Staff _(weapon)_ | 19%, avg 0.19 | 1 | - |

### Umvuthi, the Sunbird `mowziesmobs:umvuthi`
150 HP · kill test: killed (hurt), ~37 xp

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Sol Visage _(armor)_ | 100%, avg 1 | 1 | - |
| Feather | 80%, avg 2.01 | - | common material (17 recipes) |

## Prehistoric Fauna

### Corrupted Theropod `prehistoricfauna:corrupted_theropod`
300 HP · kill test: killed (hurt), ~1 xp

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Cretaceous Key Fragment _(progression)_ | 100%, avg 1 | 1 | - |

### Henos `prehistoricfauna:henos`
300 HP · kill test: killed (hurt), ~1 xp

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Time Gem | 100%, avg 1 | 1 | Totem of the Cretaceous (+ Cretaceous Fossil); Totem of the Jurassic (+ Jurassic Fossil); Totem of the Triassic (+ Triassic Fossil) |
| Henostone | 91%, avg 4.03 | 3 | Henostone Stairs; Henostone Brick Stairs; Henostone Pillar; Henostone Brick Vertical Slab; Henostone Wall; Carved Henostone; Time Machine Frame _(progression)_ (+ Clock); Henostone Vertical Slab; +7 more |

## Rediscovered

### Red Dragon `rediscovered:red_dragon`
300 HP · kill test: killed (hurt), ~1100 xp

_No drops measured._

## Species

### Cruncher `species:cruncher`
500 HP · kill test: killed (hurt), ~3 xp

_No drops measured._

## Stalwart Dungeons

### Awful Ghast `stalwart_dungeons:awful_ghast`
200 HP · kill test: killed (hurt), ~2477 xp

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Ghast Tear | 100%, avg 1.96 | 4 | Living Flesh (+ 3x Rotten Flesh, 2x Silver Ingot or similar) → Sanguine Chestplate _(armor)_, Iron Chestplate _(armor)_, Sanguine Boots _(armor)_, Sanguine Helmet _(armor)_, Sanguine Leggings _(armor)_; End Crystal (+ 7x Glass or similar, Eye of Ender); Carminite (+ 4x Borer Essence, 4x Redstone Dust) → Iron Chestplate _(armor)_ |
| Awful Crystal | 100%, avg 4 | 4 | Awful Dagger _(weapon)_ (+ Stick) |
| Awful Gun | 100%, avg 1 | 1 | - |

### Nether Keeper `stalwart_dungeons:nether_keeper`
150 HP · kill test: killed (hurt), ~1 xp

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Nether Brick | 100%, avg 2.34 | 3 | common material (15 recipes) |
| Ancient Fire | 100%, avg 1 | 1 | Igniter (+ Soul Bricks); Transient Block (+ Nether Bricks); Nether Hammer _(weapon)_ (+ 7x Nether Bricks, Stone Hammer) |

### Shelterer `stalwart_dungeons:shelterer`
500 HP · kill test: killed (die()), spawned on death: Shelterer x1 · survived a 6500 damage player hit (health 649.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Void Crystal | 100%, avg 3.48 | 4 | Chorundum Chestplate _(armor)_ (+ 8x Chorundum); Teleporter (+ 8x Purpur Bricks); Teleporter Core (+ Ender Pearl); Chorundum Helmet _(armor)_ (+ 5x Chorundum); Chorundum Boots _(armor)_ (+ 4x Chorundum); Chorundum Leggings _(armor)_ (+ 7x Chorundum); Chorundum Shield (+ 6x Chorundum) |

## The Aether

### Slider `aether:slider`
400 HP · kill test: killed (die()), ~37 xp · survived a 4000 damage player hit (health 400.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Bronze Key _(progression)_ | 100%, avg 1 | 1 | - |
| Carved Stone | 100%, avg 8.05 | 7 | Carved Wall; Carved Stairs; Sentry Vase (+ 4x Valkyrie Brick); Carved Tile Stairs; Carved Slab; Carved Tiles; Carved Stone Mosaic; Carved Tile Wall; +2 more |

### Sun Spirit `aether:sun_spirit`
500 HP · kill test: killed (die()), ~37 xp · survived a 5000 damage player hit (health 500.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Gold Key _(progression)_ | 100%, avg 1 | 1 | - |
| Sun Altar _(progression)_ | 100%, avg 1 | 1 | - |

### Valkyrie Queen `aether:valkyrie_queen`
500 HP · kill test: killed (die()), ~37 xp · survived a 5000 damage player hit (health 500.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Silver Key _(progression)_ | 100%, avg 1 | 1 | - |
| Golden Sword _(weapon)_ | 100%, avg 1 | 1 | Gold Nugget → Blastproof Helmet _(armor)_; Enchanted Book (+ Book, Enchanted Petal, 4x Lapis Lazuli, ...) |

## The Twilight Forest

### Alpha Yeti `twilightforest:alpha_yeti`
200 HP · kill test: killed (hurt), ~307 xp, placed twilightforest:canopy_chest

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Alpha Yeti Fur | 100%, avg 6 | 6 | Yeti Horned Helm _(armor)_; Yeti Boots _(armor)_; Yeti Jacket _(armor)_; Yeti Leggings _(armor)_ |
| Alpha Yeti Trophy _(progression)_ | 100%, avg 1 | 2 | Banner Pattern (+ Paper) |
| Ice Bomb | 100%, avg 6 | 6 | - |

### Hydra `twilightforest:hydra`
360 HP · kill test: killed (die()), ~614 xp, placed twilightforest:mangrove_chest · survived a 3600 damage player hit (health 360.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Fiery Blood | 100%, avg 8.47 | 9 | Fiery Pickaxe _(weapon)_ (+ Iron Pickaxe, 2x Blaze Rod); Fiery Helmet _(armor)_ (+ Iron Helmet); Fiery Leggings _(armor)_ (+ Iron Leggings); Fiery Sword _(weapon)_ (+ Iron Sword, Blaze Rod); Fiery Boots _(armor)_ (+ Iron Boots); Fiery Chestplate _(armor)_ (+ Iron Chestplate); Fiery Ingot (+ Iron Ingot or similar) → 7 gear/progression items |
| Hydra Chop | 100%, avg 19.5 | 30 | - |
| Hydra Trophy _(progression)_ | 100%, avg 1 | 1 | Banner Pattern (+ Paper) |

### Knight Phantom `twilightforest:knight_phantom`
35 HP · kill test: killed (hurt), ~73 xp, placed minecraft:chest (loot table twilightforest:chests/stronghold_boss)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Knight Phantom Trophy _(progression)_ | not in table | 1 | Banner Pattern (+ Paper) |
| Knightmetal Axe _(weapon)_ | not in table | 3 | - |
| Knightmetal Pickaxe _(weapon)_ | not in table | 1 | - |
| Phantom Chestplate _(armor)_ | not in table | 1 | Iron Chestplate _(armor)_ (+ Iron Ingot or similar, Smithing Template) |
| Phantom Helmet _(armor)_ | not in table | 3 | Iron Chestplate _(armor)_ (+ Iron Ingot or similar, Smithing Template) |

### Lich `twilightforest:lich`
100 HP · kill test: killed (die()), ~149 xp, placed twilightforest:canopy_chest · survived a 1300 damage player hit (health 130.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Bone | 100%, avg 6.91 | 9 | common material (13 recipes) |
| Ender Pearl | 100%, avg 2.47 | 2 | common material (39 recipes) |
| Lich Trophy _(progression)_ | 100%, avg 1 | 1 | Banner Pattern (+ Paper) |
| Golden Chestplate _(armor)_ | 50%, avg 0.62 | - | common material (39 recipes) |
| Golden Helmet _(armor)_ | 49%, avg 0.62 | 1 | common material (39 recipes) |
| Golden Boots _(armor)_ | 49%, avg 0.61 | 2 | common material (39 recipes) |
| Golden Sword _(weapon)_ | 47%, avg 0.60 | - | Gold Nugget → Blastproof Helmet _(armor)_; Enchanted Book (+ Book, Enchanted Petal, 4x Lapis Lazuli, ...) |
| Golden Leggings _(armor)_ | 44%, avg 0.54 | - | common material (39 recipes) |
| Scepter of Twilight | 27%, avg 0.27 | 1 | - |
| Scepter of Fortification | 26%, avg 0.26 | - | - |
| Zombie Scepter | 25%, avg 0.25 | - | - |
| Scepter of Life Draining | 22%, avg 0.22 | - | - |

### Minoshroom `twilightforest:minoshroom`
120 HP · kill test: killed (hurt), ~73 xp, placed twilightforest:mangrove_chest

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Diamond Minotaur Axe _(weapon)_ | 100%, avg 1 | 1 | - |
| Meef Stroganoff | 100%, avg 3.54 | 2 | - |
| Minoshroom Trophy _(progression)_ | 100%, avg 1 | 1 | Banner Pattern (+ Paper) |

### Naga `twilightforest:naga`
200 HP · kill test: killed (hurt)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Naga Scale | 100%, avg 8.61 | - | common material (41 recipes) |
| Naga Trophy _(progression)_ | 100%, avg 1 | - | Banner Pattern (+ Paper) |

### Snow Queen `twilightforest:snow_queen`
200 HP · kill test: killed (hurt), ~307 xp, placed twilightforest:twilight_oak_chest

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Packed Ice | 100%, avg 17.3 | 21 | common material (9 recipes) |
| Snowball | 100%, avg 56.6 | 64 | Snow Block → Eye of Frost _(progression)_; Mint Ice Cream (+ 2x Sugar, River Mint); Eye Of Frost _(progression)_ (+ Ender Pearl) |
| Snow Queen Trophy _(progression)_ | 100%, avg 1 | 1 | Banner Pattern (+ Paper) |
| Seeker Bow _(ranged)_ | 50%, avg 0.50 | 1 | - |
| Tri-Bow _(ranged)_ | 50%, avg 0.50 | - | - |

### Ur-Ghast `twilightforest:ur_ghast`
250 HP · kill test: killed (hurt), ~307 xp

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Carminite | 100%, avg 7.95 | - | common material (44 recipes) |
| Fiery Tears | 100%, avg 5.96 | - | Fiery Pickaxe _(weapon)_ (+ Iron Pickaxe, 2x Blaze Rod); Fiery Helmet _(armor)_ (+ Iron Helmet); Fiery Leggings _(armor)_ (+ Iron Leggings); Fiery Sword _(weapon)_ (+ Iron Sword, Blaze Rod); Fiery Boots _(armor)_ (+ Iron Boots); Fiery Chestplate _(armor)_ (+ Iron Chestplate); Fiery Ingot (+ Iron Ingot or similar) → 7 gear/progression items |
| Ur-Ghast Trophy _(progression)_ | 100%, avg 1 | - | Banner Pattern (+ Paper) |

### twilightforest:plateau_boss `twilightforest:plateau_boss`
20 HP · kill test: not killed, ~617 xp · error: kill failed: java.lang.NullPointerException: Cannot invoke "net.minecraft.network.syncher.SynchedEntityData$DataItem.m_135403_()" because the return value of "net.minecraft.network.syncher.SynchedEntityData.m_135379_(net.minecraft.network.syncher.EntityDataAccessor)" is null

_No drops measured._

## The Undergarden

### Forgotten Guardian `undergarden:forgotten_guardian`
80 HP · kill test: killed (hurt), ~17 xp

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Forgotten Nugget | 100%, avg 9.88 | 10 | Forgotten Ingot → Forgotten Shovel _(weapon)_, Iron Chestplate _(armor)_, Forgotten Battleaxe _(weapon)_, Forgotten Pickaxe _(weapon)_, Forgotten Sword _(weapon)_, Forgotten Axe _(weapon)_ |

## Unearthed Journey

### Methuselah `unearthed_journey:methuselah_boss`
500 HP · kill test: killed (hurt), ~14 xp

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Eye Of Methuselah _(progression)_ | not in table | 1 | - |

## cataclysm

### Ancient Ancient Remnant `cataclysm:ancient_ancient_remnant`
400 HP · kill test: killed (die()), ~307 xp · survived a 4000 damage player hit (health 380.06)

_No drops measured._

### Ancient Remnant `cataclysm:ancient_remnant`
450 HP · kill test: killed (die()), ~307 xp · survived a 4500 damage player hit (health 432.6667)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Block of Ancient Metal | 100%, avg 1 | 1 | Ancient Metal Ingot → Ancient Spear _(weapon)_, Iron Chestplate _(armor)_, Bone Reptile Chestplate _(armor)_, Bone Reptile Helmet _(armor)_ |
| Remnant's Skull | 100%, avg 1 | 1 | - |
| Sandstorm in a Bottle | 100%, avg 1 | 1 | Wrath of the Desert (+ Cursed Bow); Gauntlet of Maelstrom _(weapon)_ (+ Gauntlet of Guard) |
| Music Disc | 9.3%, avg 0.09 | - | - |

### Ender Guardian `cataclysm:ender_guardian`
333 HP · kill test: killed (die()), ~149 xp · survived a 3330 damage player hit (health 318.7)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Gauntlet of Guard _(weapon)_ | 100%, avg 1 | 1 | Gauntlet of Maelstrom _(weapon)_ (+ Sandstorm in a Bottle); Gauntlet of Bulwark _(weapon)_ (+ Bulwark of the Flame) |
| Music Disc | 9.3%, avg 0.09 | - | - |

### Ignis `cataclysm:ignis`
450 HP · kill test: killed (die()), ~307 xp · survived a 4500 damage player hit (health 430.98)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Ignitium Ingot | 100%, avg 3 | 3 | common material (48 recipes) |
| Music Disc | 9.8%, avg 0.10 | - | - |

### Maledictus `cataclysm:maledictus`
420 HP · kill test: killed (die()), ~307 xp, placed cataclysm:cursed_tombstone · survived a 4200 damage player hit (health 400.98)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Cursium Ingot | 100%, avg 3.53 | 4 | common material (47 recipes) |
| Music Disc | 8.8%, avg 0.09 | - | - |

### Netherite Monstrosity `cataclysm:netherite_monstrosity`
600 HP · kill test: killed (die()), ~307 xp · survived a 6000 damage player hit (health 582.6031)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Infernal Forge _(weapon)_ | 100%, avg 1 | 1 | Void Forge _(weapon)_ (+ Void Core) |
| Lava Power Cell | 100%, avg 19.9 | 22 | - |
| Monstrous Horn | 100%, avg 1 | 1 | Monstrous Helm _(armor)_ (+ Smithing Template, Netherite Helmet) |
| Music Disc | 10%, avg 0.10 | 1 | - |

### Old Netherite Monstrosity `cataclysm:old_netherite_monstrosity`
500 HP · kill test: killed (die()), ~149 xp · survived a 5000 damage player hit (health 479.14)

_No drops measured._

### Scylla `cataclysm:scylla`
390 HP · kill test: killed (die()), ~307 xp · survived a 3900 damage player hit (health 369.572)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Essence of the Storm | 100%, avg 3.49 | 3 | Ceraunus _(weapon)_ (+ 3x Lacrima); Astrape _(weapon)_ (+ 3x Lacrima) |
| Lacrima | 100%, avg 12.0 | 15 | Ceraunus _(weapon)_ (+ 2x Essence of the Storm); Azure Sea Shield (+ 4x Gold Nugget, Gold Ingot); Astrape _(weapon)_ (+ 2x Essence of the Storm); Azure Seastone (+ 8x Stone) |
| Music Disc | 8.0%, avg 0.08 | - | - |

### The Harbinger `cataclysm:the_harbinger`
390 HP · kill test: killed (die()), ~149 xp · survived a 3900 damage player hit (health 370.112)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Block of Witherite | 100%, avg 1 | 1 | Witherite Ingot → Iron Chestplate _(armor)_, Meat Shredder _(weapon)_ |
| Music Disc | 12%, avg 0.12 | - | - |

### The Leviathan `cataclysm:the_leviathan`
400 HP · kill test: killed (die()), ~307 xp · survived a 4000 damage player hit (health 400.0)

| Drop | Loot table | Kill test | Crafts into |
|---|---|---:|---|
| Abyssal Egg | 100%, avg 1 | 1 | - |
| Tidal Claws _(weapon)_ | 100%, avg 1 | 1 | - |
| Music Disc | 12%, avg 0.12 | - | - |
