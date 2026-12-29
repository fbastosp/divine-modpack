# `divine_stage`: the stages

> **Status:** current, the one document for this system · **Updated:** 2026-12-29
> **Scope:** what `divine_stage` is, how it works as built, how the other mods follow it, its settings, commands, limits and what is next.
> **Read when:** working on stages, what opens them, what belongs to them, or on any mod that follows the stages.
> **Code:** `mods-src/divine_stage` · **Decisions:** D-015, D-031, D-033, D-040, D-051 to D-054 (how its code is written, hooked and tested), D-105 · **Principles:** `docs/vision.md` · **Our mods and who owns what:** `docs/systems/README.md`
> **Not here:** what a player can make, find, trade and look up (`docs/systems/unlocks.md`), world generation (`docs/systems/worldgen.md`), open work (`docs/backlog.md`). Until 2026-12-06 this mod was `divine_core`, which also held what is now `divine_unlocks` (`docs/archive/2026-12-06-core.md`).

## 1. What it is
The mod that knows the stages: which stages the world has opened, what opens each one, and what belongs to each. **It changes nothing in the game itself** (D-040). The mods that follow it (`divine_unlocks`, `divine_worldgen`, later `divine_scaling`) ask it "is this open?" and "which stage does this belong to?", and are told when something changes, in a fixed order. No other mod keeps a list of stages or of what belongs to them.

Three rules shape every mod that follows it (full wording in `docs/vision.md`):
- **The player never notices a lock (D-031).** Nothing blocks an action, shows an icon or prints a message. Locked things are absent.
- **Prevent, don't block (D-033).** Where the game chooses from a set of possibilities, a locked thing is taken out of the set before the choice.
- **Vanilla stays as players know it (D-032).** Nothing of vanilla's changes unless the design file names it.

## 2. State
| Step | What | State |
|---|---|---|
| 1 | Stages: the list, saving, commands, sending them to players | done 2026-12-02 |
| 2 | What opens a stage: hidden advancements; the generator `tools\progression.ps1` | done 2026-12-02 |
| | Split from `divine_core` (D-040): only the stages here; the followers ask it and are told in order | done 2026-12-06; every test passed again (`docs/archive/2026-12-06-mod-split.md`) |

The steps after these belong to other mods: 3, 4 and 8 to `divine_unlocks`, 5 to `divine_scaling`, 6 to `divine_worldgen`, 7 (the checker) to `divine_tools` and the generator.

## 3. Stages
- A stage is a name (`after_guardian`). The world has one set of open stages, saved with the world, the same for every player. A player who joins later sees the world as it is.
- A stage opens once and stays open. Only an admin command closes it (for testing).
- A stage may require other stages. Its trigger is remembered if it fires early, and applied once those are open.
- When the set changes, each mod that follows recomputes what it needs once. Nothing is checked per tick.
- Saved in the overworld's data as `divine_stage`. A world from before the split carries its stages over from `divine_core_stages` (or, older still, `divine_worldgen_stages`) the first time it loads.
- The order the stages opened in is kept and saved with them (`Stages.order()`; a stage locked and opened again goes last; worlds saved before 2026-12-06 kept them sorted by name). The values by stage use it: where two open stages set the same thing, the stage opened last wins (D-044). Tested 2026-12-07 on a test server with this mod alone: three stages opened out of name order, the server stopped and started, `/divine stage list` gave the same order; one of them locked and opened again went last. The rates and loot tests check the order in every phase.

## 4. What opens a stage
A stage opens when **any player earns a hidden advancement** tied to it. Minecraft already detects kills, places entered, items obtained and more at no extra cost. The mod writes one advancement per stage (`divine_stage:stage/<id>`, no display: no toast, no chat line, no place in the advancement screen) into a datapack of its own at `<gamedir>/divine_stage/trigger-pack`.

Triggers the design file can use: `kill`, `enter_dimension`, `enter_biome`, `enter_structure`, `obtain`, an existing `advancement`, any vanilla `criteria`, combined with `any` and `all`. Also a command (`/divine stage unlock <id>`, `/divine stage fire <id>`), for quests, scripts and admins.

At the unlock nothing is shown. The stage can run commands listed for it, which is where a future guidance system plugs in.

## 5. What belongs to a stage
The design gives each stage what it opens (`opens:`), as rules:

| Rule | Matches | Weight |
|---|---|---:|
| `alexsmobs` | everything of a mod: what carries its id in front (`alexsmobs:...`), and what its file brings under another name (below) | 1 |
| `#forge:ores/silver` | a tag | 2 |
| `alexsmobs:*_egg` | a pattern | 3 |
| `alexsmobs:banana` | one id | 4 |

The most specific rule wins. A top-level `always:` list names things that are never locked, whatever their mod's stage. **By default a whole mod; single things where the design needs them** (the owner, 2026-12-02).

`Content` answers for every mod that follows, with no mod named in its code (D-040: one answer for all):
- **An id** (item, mob, effect, enchantment, recipe, structure, feature, block): by the rules above. A rule on a tag means a tag of that thing's own kind (an item tag for an item, a structure tag for a structure).
- **A stack:** its item, or anything its data names by id. A potion, tipped arrow or enchanted book of a locked mod is locked though the item is vanilla's; so are trims, paintings, goat horns, a mod's spell scrolls or tool materials.
- **Fabric mods through Sinytra Connector** are covered like any other: rules go by mod id.
- **A mod whose things carry another name** (`ModNames`, D-105). Modrinth offers a datapack as a mod by wrapping it in a file with an id of its own (`ultris_mr`); everything in it keeps the datapack's name (`1_splatus:...`). A rule on the mod reaches those too, by itself: the design writes the mod's id, nothing else. A name counts as the mod's own when no installed mod has it as its id and only this mod's file brings something under it, tags aside. In the old instance two of 172 mods have such names: Ultris, and Towns and Towers (`t_and_t`: `kaisyn`, `towns_and_towers`). Read once from the mod files (30 ms for the old instance's 250, 1 ms for a small set), said in the log, sent to players' games with the other rules. What the design writes itself about such a name wins. A plain datapack, in no mod file, is named by its own name: `opens: [1_splatus]`.

What each follower does with the answer: recipes, loot, trades and enchantments in `docs/systems/unlocks.md`; structures, features and mobs in `docs/systems/worldgen.md`.

## 6. How the other mods follow the stages (D-040)
The bridge between this mod and the mods that act on the stages:

| They | Through |
|---|---|
| ask whether a stage is open | `Stages.isOpen(id)`, `Stages.open()`; on a player's computer `Stages.clientOpen()` |
| ask the order the open stages opened in (the values by stage: the stage opened last wins, D-044) | `Stages.order()` |
| ask which stage a thing belongs to, and whether it is locked | `Content` (`stageOf`, `locked`, `stagesOf`, ...) |
| hear of a change before players' games are told | `Stages.beforeTelling(change -> ...)`: what players' games ask for as soon as they hear (the recipe list) is ready by then |
| hear of a change after players' games were told | `Stages.onChange(change -> ...)`: also when the world's stages are read at start and after `/divine reload`; `change.why()` says which |
| hear of a datapack reload | `Stages.onDatapackReload(server -> ...)`: the tags are new, and what belongs to each stage follows them |
| send their own data to players' games with the stages | `StageNetwork.addPart(id, part)`: it rides on the same message, so on the player's computer it follows the stages and rules in the same moment, in the order the parts were added |
| (scripts and other mods) | Forge's `StagesChangedEvent`, posted after every change |

**A stage opening, in order:** the new set is saved; `Content` follows (what belongs to an open stage exists now); `beforeTelling` followers (`divine_unlocks`: potion and recipe lists); players' games are told, with the followers' parts (`divine_unlocks`: how the recipe viewer keeps up); `onChange` followers (`divine_unlocks`: recipe books, loot, trades, enchantments, advancements; `divine_worldgen`: its answers and spawn lists); `StagesChangedEvent`; then the stage's commands and the stages that were waiting for it.

**The two sides in single player** (C-02). In single player the server and the player's game are one program, and `Content`, like every list the game keeps in one place (potion recipes), is one object for both. Only the server thread writes it. The player's game writes `Content` from the stages message only when the server is elsewhere (a real connection); when the message came from this game's own server (a connection in memory: single player, or the host of a game opened to others) it keeps its own copy of the open stages (`Stages.clientOpen()`) and writes nothing else, and each part is told so (`Part.read(data, ownServer)`). `Content` counts any write that reaches it from another thread while this game's own server runs (`/divine stage sides`), and the client test `tests/client/sides.json` expects none (found by the code audit, S-1: before 2026-12-10 the client wrote it at every message, and when two stages opened in one call the second counted as closed until the second message was handled).

**A value that changes with a stage** lives in the settings of the mod that applies it, and names its stage (D-040). Example: under `first_blood`, zombies spawn 1.5 times as often. The design file says it once; the generator files it into `divine_worldgen`'s settings ("from `first_blood`: zombie weight ×1.5") and refuses a stage name that doesn't exist; in the game, `divine_worldgen` asks whether `first_blood` is open when the world loads and rebuilds its spawn lists once when it opens.

## 7. The design file, the generator, the settings
- **Design file:** YAML, one stage per entry: `id`, `name`, `requires`, `unlock`, `opens`, `commands`; top-level `always`. Format: the header of `tools\Progression.java`. The real one will be `docs/progression/progression.yaml` (D-014); today there are test designs in `docs/progression/`.
- **Generator:** `tools\progression.ps1 -Design <yaml> -Out <dir>` checks the design and writes `<Out>\config\divine_stage.json` and `<Out>\map.md` (a Mermaid picture); it writes nothing on an error. Everything the owner tunes is written in the design file (D-041): as they are built, the generator also writes each follower's settings, the values by stage and the settings that don't change with stages (the overworld copies, item stats); nobody edits a mod's settings file by hand. A worked example, one stage from the design file to the game: `docs/progression/README.md`.
- **Settings the mod reads:** `config/divine_stage.json` (generated, never edited by hand): `stages` (each with `id`, `requires`, `unlock`, `advancements`, `commands`, `content`) and `always`. Read when the server builds its datapack list (starting, `/reload`) and by `/divine reload`.

```yaml
stages:
  - id: first_blood
    unlock: { kill: minecraft:zombie }
    opens: [alexsmobs]
always: [alexsmobs:banana]
```

## 8. Commands (admins only)
| Command | Does |
|---|---|
| `/divine stage list` | the open stages (and, with two or more, the order they opened in) |
| `/divine stage info <id>` | open or not, what it requires, whether its trigger is loaded |
| `/divine stage sides` | the two sides kept apart in single player (C-02): the server's open stages, the stages "locked" is judged by, and how many times what belongs to each stage was written from outside the server thread while this game's own server ran (a test expects none: `docs/guides/test-tools.md`) |
| `/divine stage unlock <id>`, `lock <id>`, `reset` | change the stages |
| `/divine stage fire <id>` | as if its trigger fired: opens it if what it requires is open, otherwise it waits |
| `/divine stage simulate kill <mob>` | as if a player killed that mob: which stages open, wait, or need more |
| `/divine reload` | read `divine_stage.json` again; the followers follow (`divine_unlocks` also reads its own settings again) |

`divine_unlocks` adds its own under `/divine` (`recipes`, `loot`, `trades`, `brewing`, `nets`, `why`).

## 9. Where the code is
| File (`mods-src/divine_stage/src/main/java/divine/stage/`) | What |
|---|---|
| `DivineStage` | set-up, events, commands |
| `Stages`, `StageData`, `StagesChangedEvent` | the stage set; the order the followers are told in |
| `StageConfig` | reads `divine_stage.json`, writes the trigger datapack |
| `Triggers` | advancements earned, early firings, a stage's commands, `simulate` |
| `Content` | the rules: which stage a thing belongs to |
| `StageNetwork`, `client/StageLink` | what the server sends each player, and the followers' parts of it |

No code patches (mixins) of its own: those live in the mods that follow it. Its channel to players' games carries a version: two sides that both have the mod must have the same one, and a side without the mod still connects (C-14). Version 1.1.0 since 2026-12-11 (a follower's part is told whether the message came from this game's own server). Unit tests (`src/test/java`, run by every build): `ContentTest`, what belongs to a stage and what counts as locked.

## 10. Limits, and what is next
- Single player is what is tested; a dedicated server with several players is not.
- A stage's trigger change needs `/reload` (the advancements are a datapack).
- **Next:** the stage rules can be read by a hint mod (Questlog is the candidate, in place of FTB Quests: D-069) through a small link here, once that mod is picked (`docs/roadmap.md`, phase 3). The checker (step 7) lives with the generator and `divine_tools`.

## 11. Superseded material (in `docs/archive/`, not current)
| File | What it was |
|---|---|
| `2026-12-06-core.md` | the document of `divine_core` (stages and what exists yet in one mod) just before the split |
| `core-design-2026-12-02.md` | the design as approved, with the dated notes of steps 1 to 3 as they were built |
| `core-requirements-and-options.md` | the requirements with History Stages and AStages scored against them |
| `core-stage-mods-survey.md`, `core-tech-options.md` | the surveys of existing stage mods and tech options that led to D-015 (none of those mods is used) |
| `2026-12-06-mod-split.md` | worklog of the split (D-040) |
