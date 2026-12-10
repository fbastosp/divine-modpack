# Mod list

> **Status:** current (no mod in `pack/` yet: the foundation list is to be reconciled, see `docs/backlog.md`, M1; one library is bundled inside our own mods) · **Updated:** 2026-12-10
> **Scope:** every mod in `pack/`, with why it earns its place. Evaluations of mods under consideration: `docs/mods/`; of rejected ones: `docs/archive/mods/`.

Every mod in `pack/` has a row here. If a mod can't justify itself against `docs/vision.md`, it doesn't ship.
**Status:** candidate → approved → in pack. **Side:** both / client / server.

## Foundation (M1)

### Performance & fixes
| Mod | Side | Why it earns its place | Status | Notes |
|---|---|---|---|---|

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

## Content (M3+)
Empty until the progression design is imported from Miro.
