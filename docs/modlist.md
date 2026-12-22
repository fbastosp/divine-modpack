# Mod list

> **Status:** current (five mods in `pack/` since 2026-12-21, the search work's, D-083: Async Locator, Structure Layout Optimizer with Resourceful Config, ModernFix with FerriteCore; two candidates wait for the owner, Explorer's Compass and Nature's Compass; the rest of the foundation list is to be reconciled, see `docs/backlog.md`, M1; one library is bundled inside our own mods; testing-only tools have their own list) · **Updated:** 2026-12-22
> **Scope:** every mod in `pack/`, with why it earns its place. Evaluations of mods under consideration: `docs/mods/`; of rejected ones: `docs/archive/mods/`.

Every mod in `pack/` has a row here. If a mod can't justify itself against `docs/vision.md`, it doesn't ship.
**Status:** candidate → approved → in pack. **Side:** both / client / server.

## Foundation (M1)

### Performance & fixes
| Mod | Side | Why it earns its place | Status | Notes |
|---|---|---|---|---|
| [Async Locator](https://modrinth.com/mod/async-locator) 1.3.0 (`asynclocator`, MIT) | both (server-side code; in single player the game runs its own server) | Map searches (cartographers' trades, treasure maps in chests, dolphins, `/locate`) run on a thread of their own, so the game keeps going while they search instead of freezing (a far search froze the server 2 s on vanilla, minutes in the old instance). Serves "Everything optimized" and the searches the progression relies on (D-081) | in pack since 2026-12-21 (D-082, D-083), reviewed again with the performance mods (P2) | Needs `divine_patches`' fixes, built with it (`docs/systems/patches.md`: names from loot, stand-in maps, the structure tables' lock, searches that stop with the server, the land a search asks for, a map's picture). Its settings, as the pack sets them, in `pack/defaultconfigs/asynclocator-server.toml`: a map trade whose structure can't be found is taken away (vanilla never offers it), eyes of ender search as vanilla does. Not updated since 2023. Intake: `docs/mods/async-locator.md` |
| [Structure Layout Optimizer](https://modrinth.com/mod/structure-layout-optimizer) 1.0.12 (`structure_layout_optimizer`, MIT) | both | Lays out jigsaw structures (villages, outposts, bastions, most modded dungeons) faster without changing them: the same structures, piece for piece, with and without it (tested). Meant to make new land cost less, and with it each likely spot a search makes land at; what was measured is in the notes. Serves "Everything optimized" and the searches the progression relies on (D-081, D-083) | in pack since 2026-12-21 (D-083), reviewed again with the performance mods (P2) | Needs Resourceful Config. Its one setting stays off (it changes layouts). Its speed with the old instance's mods, measured in the search work (one run each): fresh land about 2% faster (769 s against 787 s for 9,409 chunks of structure starts, 215 s against 219 s for 289 whole chunks) with the same structures; in the land a search asks for at likely spots, no difference we can see (a map to a village 43.4 s with it, 44.5 s without). So its gain is small there: judged again in P2 with the pack's own mods. Intake: `docs/mods/structure-layout-optimizer.md` |
| [ModernFix](https://modrinth.com/mod/modernfix) 5.28.14 (`modernfix`, LGPL-3.0) | both | Fixes for speed and memory, one switch per patch; among them a faster structure search (it asks a structure's grid before the game's prediction). Serves "Everything optimized" | in pack since 2026-12-21 (D-083), reviewed again with the performance mods (P2) | Works with our mods (read in its code, every test passed). FerriteCore is in beside it; without it ModernFix shows a warning screen at every start. Review: `docs/mods/modernfix.md` |
| [FerriteCore](https://modrinth.com/mod/ferrite-core) 6.0.1 (`ferritecore`, MIT) | both | The game holds less in memory: the same information about blocks, their shapes and their models kept once instead of once per block state, with nothing a player can see or do changed. Serves "Everything optimized" (about 8 GB given to the game, D-077) | in pack since 2026-12-21 (D-083, beside ModernFix), reviewed again with the performance mods (P2), where its saving on the owner's PC is measured | The old instance runs this very file. Its settings stay the mod's own (its smaller thread check, off by default for rare crashes its author couldn't explain, stays off). Intake: `docs/mods/ferrite-core.md` |

### Utility & quality of life
| Mod | Side | Why it earns its place | Status | Notes |
|---|---|---|---|---|
| [Explorer's Compass](https://modrinth.com/mod/explorers-compass) 1.4.0 (`explorerscompass`, CC BY-NC-SA 4.0) | both | The finder for every required structure that has no finder of its own: the player picks a structure from a list and the compass points to the nearest one. Serves "no mindless exploring for a required encounter" (D-083; `docs/roadmap.md`, prompt 14) | **candidate: intake done 2026-12-21, waiting for the owner's approval.** Not in `pack/`; in the dev client as an extra jar for the playtest | Needs our fix and our rules, built and tested with it (`docs/systems/patches.md`: its search off the main thread; `docs/systems/worldgen.md`, section 15: its list follows the stages and the dimension, what can't exist answered at once, the design's reach). For the owner: its settings that are design (coordinates shown, the teleport button, a cost in levels, durability), and one search at a time for the whole server. Intake: `docs/mods/explorers-compass.md` |
| [Nature's Compass](https://modrinth.com/mod/natures-compass) 1.12.0 (`naturescompass`, CC BY-NC-SA 4.0) | both | The finder for every required biome, as Explorer's Compass is for structures (D-083) | **candidate: intake done 2026-12-21, waiting for the owner's approval.** Not in `pack/`; in the dev client as an extra jar for the playtest | Needs our fix and our rules, built and tested with it (the same two documents). The same points for the owner as Explorer's Compass. Intake: `docs/mods/natures-compass.md` |

### Libraries
| Mod | Side | Required by | Status | Notes |
|---|---|---|---|---|
| [Resourceful Config](https://modrinth.com/mod/resourceful-config) 2.1.3 (`resourcefulconfig`, MIT) | both | Structure Layout Optimizer | in pack since 2026-12-21 (D-083), with it | A settings library with no hooks into the game; its web editor for settings is off by default and stays off. Intake: `docs/mods/resourceful-config.md` |
| [MixinExtras](https://github.com/LlamaLad7/MixinExtras) 0.4.1 (`io.github.llamalad7:mixinextras-forge`, MIT) | both | our own mods: `divine_worldgen` since 2026-12-10 (the wrappers around whole methods, C-06); `divine_unlocks` and `divine_patches` as their hooks are made to chain (C-17) | bundled inside our jars (D-052), not a file in `pack/` | A library for hooks ("mixins") that chain with other mods' hooks on the same spot, and that can wrap a whole method. Forge 47.4.28 doesn't ship it; it rides in `META-INF/jarjar/` of each of our jars with the range `[0.4.1,)`, and the game loads the newest copy any mod brings (30 of the old instance's 180 jars bring one, 0.2 to 0.5). 0.4.1: the smallest version with every injector we use (`@WrapMethod` came in 0.4.0), the one ModernFix 5.25.1 ships; 184 KB. Serves "Everything optimized" and compatibility: two mods hooking one spot both apply |

### Dev tooling (progression & scripting)
| Mod | Side | Why it earns its place | Status | Notes |
|---|---|---|---|---|

### Testing only: never in `pack/` (D-076)
Used on our test servers, test clients and the dev client, never shipped: profilers, pre-generators, crash helpers, world editors (MP-24: a profiler can itself crash a game; such tools in a pack cost players loading time for nothing). A scripting mod (KubeJS, CraftTweaker) ships only if the pack has scripts for it. Each one still passes the safety check (S-03) before it runs.

| Tool | Used for | Status | Notes |
|---|---|---|---|
| `divine_tools` (ours) | the test player, the client test's driver, the balance probe | in use | built in `mods-src/divine_tools`; never in `pack/` (`CLAUDE.md`) |

## Content (M3+)
Empty until the progression design is imported from Miro.
