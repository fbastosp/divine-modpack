# Mod list

> **Status:** current (no mod in `pack/` yet: the foundation list is to be reconciled, see `docs/backlog.md`, M1; one approved; one library is bundled inside our own mods; testing-only tools have their own list) · **Updated:** 2026-12-21
> **Scope:** every mod in `pack/`, with why it earns its place. Evaluations of mods under consideration: `docs/mods/`; of rejected ones: `docs/archive/mods/`.

Every mod in `pack/` has a row here. If a mod can't justify itself against `docs/vision.md`, it doesn't ship.
**Status:** candidate → approved → in pack. **Side:** both / client / server.

## Foundation (M1)

### Performance & fixes
| Mod | Side | Why it earns its place | Status | Notes |
|---|---|---|---|---|
| [Async Locator](https://modrinth.com/mod/async-locator) 1.3.0 (`asynclocator`, MIT) | both (server-side code; in single player the game runs its own server) | Map searches (cartographers' trades, treasure maps in chests, dolphins, `/locate`) run on a thread of their own, so the game keeps going while they search instead of freezing (a far search froze the server 2 s on vanilla, minutes in the old instance). Serves "Everything optimized" and the searches the progression relies on (D-081) | approved 2026-12-21 (D-082); enters `pack/` with the foundation list (P2) | Needs `divine_patches`' fixes, built with it (`docs/systems/patches.md`: names from loot, stand-in maps, the structure tables' lock, searches that stop with the server). Its settings, as the pack sets them, in `tests/background-search/asynclocator-server.toml`, to go to `pack/defaultconfigs/`: a map trade whose structure can't be found is taken away (vanilla never offers it), eyes of ender search as vanilla does. Not updated since 2023. Intake: `docs/mods/async-locator.md` |

### Utility & quality of life
| Mod | Side | Why it earns its place | Status | Notes |
|---|---|---|---|---|

### Libraries
| Mod | Side | Required by | Status | Notes |
|---|---|---|---|---|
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
