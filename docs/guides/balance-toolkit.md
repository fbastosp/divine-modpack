# Balance toolkit

> **Status:** current · **Scope:** how `tools\balance.ps1` measures mobs, gear, loot and bosses, its reports, the stage file format, its limits.
> **Read when:** measuring difficulty or loot of a mod set.

Checks balance and progression from a gameplay point of view: what every mob and boss can take and deal, what gear exists, what bosses drop and what that crafts into, and whether the gear available at a stage can beat the bosses there.

**One command:** `tools\balance.ps1 -Name <id> (-Instance <dir> | -Pack <dir>) [-Stages <stage file>]` → reports in `analysis\balance\<id>\`.
It works the same on the old "Eyes of Divine" instance (`-Instance`) and on our pack (`-Pack pack`, the default).

## How the data is measured
| Step | What happens | Where |
|---|---|---|
| 1. Server mod set | `-Instance`: `tools/Sides.java` marks client-only jars (curated `tools/sides-rules.txt` > Fabric `environment` > Modrinth side flags by file hash > class heuristic) and leaves them out. `-Pack`: packwiz's `side` markings decide. The boot test has the last word: a mod that crashes the server by loading client classes is dropped and the boot retried; a dependency dropped by mistake is put back. | `sides.json` in the raw dump |
| 2. Boot | Headless server with the instance's configs (`config/`, `defaultconfigs/`, the server half of `kubejs/`, and its newest world's `serverconfig/` as defaults) plus the dev-only tools mod with its probe, `mods-src/divine_tools`. Difficulty as set (the old world ran on Normal). | `tools\server.ps1` |
| 3. Dump | `/divineprobe dump` on the server thread, a slice per tick. About 10 minutes for 150 mods. **Crash- and hang-safe:** if a mod crashes the server, the entity it was handling is skipped; if the server stops making progress for 3 minutes (a mod looping on the server thread), a thread dump names the mod, that mod's bosses in the running batch are skipped, and the dump resumes after the last finished batch. Skips are listed in the README with the reason; `-Skip <ids>` skips known offenders up front. | `.cache\balance\<id>\raw\` (never committed); thread dumps `hang-*.txt` next to it |
| 4. Reports | `tools/Balance.java` turns the raw dump into tables and the curve. Re-run alone with `-AnalyzeOnly`. | `analysis\balance\<id>\` |

What the probe records:
- **Entities:** registry default attributes, and the stats of a real instance after `finalizeSpawn` and joining the world (so config multipliers and spawn-time changes count): health, absorption, armor, toughness, attack damage, held gear, speed, xp, boss bar, loot table.
- **Items:** durability, attack damage and speed (player totals), armor, toughness, knockback resistance, tier, enchantability, any other attribute modifiers.
- **Loot:** every loot table's item references; each mob's table rolled 100 times (bosses 400) as a player kill without looting, global loot modifiers included.
- **Boss trials** (every mob with a boss bar, the `forge:bosses` tag or 100+ health, plus datapack bosses): on a stone platform in the sky, the boss fights a target dummy for 15 s (a still villager with a player's 20 health, so attacks that scale with the target's health read true). Every hit it lands is recorded (projectiles, spells and explosions included); minions' hits and summons are noted separately. Then a fake player kills it, and everything dropped in the next 20 s is recorded, including code drops, death-animation drops, xp, things spawned on death and chests placed on death.
- **Datapack bosses:** bosses that are vanilla mobs summoned with boss stats by `.mcfunction` files (Ultris and Incendium, for two) are found by scanning every loaded function for boss-like `summon` commands. Boss-like means max health (plus absorption) of 100 or more, and a "boss" tag or a custom name. They are then summoned and trialled like any other boss. Summons with 2,000+ absorption are decoys (invulnerable clones) and are left out.
- **Recipes:** every recipe's result and inputs, tags resolved, smithing templates included. When a mod's recipe class doesn't report its ingredients (Ice and Fire's dragon forge, for one), they're read from the recipe's datapack file.
- **Spawns:** which dimensions each mob spawns in naturally (biome spawn lists after Forge biome modifiers, plus structure spawns).

## The reports
| File | Contents |
|---|---|
| `README.md` | run facts: mods, client-only jars, boot fixes, skipped entities, probe errors |
| `bosses.md` | every boss (a boss bar or the boss tag): health, armor, melee stat, measured hit (typical / biggest), hit types, top drops. Then every other creature with 30 health or more, with its experience, whether it is ever met in the wild, and its top drops: some are bosses in all but name (D-090) |
| `boss-loot.md` | each boss's drops (loot table chance and kill test) and what each drop crafts into |
| `gear.md` | vanilla reference tiers, best weapon and armor set per mod, top weapons |
| `mobs.csv`, `weapons.csv`, `armor.csv` | the full tables, with each item's source (crafted, loot, dropped by, or none: creative or debug) |
| `curve.md` | with a stage file: per stage, loadouts vs that stage's bosses, verdicts, and the curve across stages |
| `powers.md` | what each boss, strong creature and item does beyond its stats, read from the mods' code by `tools\powers.ps1` once the stats above are there: hits, effects, healing, explosions, helpers, cooldowns, and which of them say who did it |

## The combat model (Minecraft 1.20.1)
- Player damage per hit = 1 + weapon modifiers (+ Sharpness 0.5 × level + 0.5). Attack speed = full-charge hits per second, **capped at 2**: a mob is immune for half a second after each hit, so faster weapons gain nothing (DPS and time to kill use the cap).
- Armor: `damage × (1 − clamp(armor − damage ÷ (2 + toughness ÷ 4), armor ÷ 5, 20) ÷ 25)`, both ways. Protection EPF reduces a further 4% per point (cap 20).
- Difficulty scales mob damage to players: easy `min(d/2 + 1, d)`, normal `d`, hard `1.5 d`.
- **Hits to kill** = boss health ÷ the player's damage after the boss's armor. **Hits to die** = 20 ÷ the boss's typical hit after the player's armor. The typical hit is the median measured hit, or the melee stat when the boss never hit the dummy.
- **Verdicts:** WALL = dies in 2 hits or fewer, one-shot by the biggest hit, or more than 150 hits to kill. HARD = dies in 4 or fewer, two-shot by the biggest hit, or more than 80 hits. EASY = 10 hits or fewer to kill while surviving 10+.
- **The curve** compares stages on one basis: the best gear available at each stage. The fight ratio is hits to kill ÷ hits to die. SPIKE = a stage's median ratio more than 2× the previous stage's; DIP = the reverse (the player outgrows the content).

## Stage files
YAML (a subset: block maps and lists, flow `[...]` and `{...}` that may span lines, `#` comments; no anchors). Example: `docs/progression/previous-board-stages.yaml`.
```yaml
difficulty: normal
player: { health: 20 }
loadouts:
  iron: { weapon: minecraft:iron_sword, armor: [minecraft:iron_helmet, ...], sharpness: 0, protection: 0 }
stages:
  - id: early
    name: Early Game
    judge: iron                      # the loadout the verdicts use
    loadouts: [iron, diamond, best]  # "best" = the best gear the player can have at this point
    gear: ["*"]                      # item globs "best" may pick from
    locked: ["minecraft:netherite_*"]                        # items not reachable yet (and anything crafted from them)
    locked_dimensions: [minecraft:the_nether, minecraft:the_end]   # mobs that only spawn there drop nothing for you yet
    locked_loot: ["*nether*", "*bastion*"]                   # chest loot of structures you can't reach yet
    bosses:
      - blue_skies:summoner
      - { id: undergarden:forgotten_guardian, note: "opens the Nether" }
      - { id: minecraft:giant, note: "...", hp: 400 }        # override what the probe saw (marked in the report)
      - { id: "datapack:incendium:hovering_inferno/summon", name: "Hovering Inferno" }   # display name only
  - id: nether
    after: [early]   # those bosses count as beaten: their drops and what they craft into are available
```
Loot tables named after a boss (a path segment equal to the boss's id, like Blue Skies' `loot_bags/arachnarch/rare`) count as that boss's reward, as do tables named like boss rewards (`boss`, `reward`, `trophy`, `loot_bag`). Neither counts as free chest loot. `boss-loot.md` lists them under the boss.

To redo one phase of a dump without repeating the rest, delete that phase's file from `.cache\servers\balance\divine_probe\` (for example `recipes.json`) and run with `-Resume`. A boot plus that phase takes about 3 minutes.

"Best" picks the weapon that needs the fewest hits (damage per hit after the stage's typical boss armor; DPS breaks ties), with real durability (at least 50 uses, or unbreakable), and the armor combination that takes the least damage from the stage's typical hit, among items the player can obtain at that point. Obtainable means: from an unlocked chest table, a reachable mob, a beaten boss, or a recipe whose inputs are all obtainable. Materials with no recipe and no known source count as found in the world; gear needs a real source.

## Known limits
- Bosses that never attack the dummy (Aether bosses outside their dungeon, golems that wait for a player) show `?` or their melee stat.
- Damage caps, immunity phases, healing, armor set bonuses and potions are not modelled. Ice and Fire dragons and sea serpents are measured at the age they spawn with.
- Chest loot isn't tied to structures yet. Dimension gating of loot uses table-name globs; gating of mobs uses their natural spawns.
- Bosses built by scripts after spawning (Ultris's Ultra Wither, its Phantom Swarm) are invisible to the probe: use a stage-file override.
