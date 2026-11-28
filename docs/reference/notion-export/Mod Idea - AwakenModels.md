# Mod Idea - AwakenModels

## What the Config Files Actually Are

When you buy a boss from MCModels you get roughly:

- **YAML config files** — MythicMobs skill definitions, mob stats, spawn conditions, loot tables
- **Model Engine blueprint files** — bone definitions, animation data, hitbox config
- **A resource pack** — the actual BlockBench model textures and geometry JSON

The YAML and blueprint files are just **data**. They're not code. They describe *what* the mob does and *what it looks like*. The plugins are the engines that read and execute those files. So the question isn't "how do I port the plugins" — it's **"how do I build a mod that reads and executes the same file formats."**

That's a much more achievable problem.

---

## What You'd Actually Need to Build

### 1. A MythicMobs Config Reader

MythicMobs YAML configs define things like:

yaml

`MagmaHedgehog:
  Type: MAGMA_CUBE
  Health: 5000
  Skills:
  - fireball{damage=20} @target ~onTimer:40
  - ignite{ticks=60} @target ~onAttack`

You'd need to write a mod that:

- Parses this YAML structure (libraries like SnakeYAML work on Forge)
- Maps skill names like `fireball` and `ignite` to actual Forge-side implementations
- Handles targeting selectors (`@target`, `@nearby`)
- Handles triggers (`~onTimer`, `~onAttack`)

You don't need to replicate every single MythicMobs skill — just the ones the content you're buying actually uses. A typical RPG boss uses maybe 10-20 unique mechanics.

### 2. A Model Engine Blueprint Reader

Model Engine uses its own blueprint format to define bones, animations, and hitboxes. You'd need to:

- Parse the blueprint format
- Map it to **GeckoLib** animations on the Forge side — GeckoLib already handles BlockBench model animations natively on Forge/Fabric and is widely used and well documented
- Handle the resource pack assets, which are already standard vanilla JSON and would work as-is in a mod's resource pack folder

### 3. A Runtime that Connects Both

Something that spawns the entity, attaches the GeckoLib model, and feeds it the MythicMobs skill logic at runtime.

---

## Is This From Scratch?

Not entirely. Here's what already exists that you can lean on:

| What You Need | Already Exists |
| --- | --- |
| YAML parsing | SnakeYAML (just a library) |
| Animated custom entity models | GeckoLib (mature, Forge/Fabric native) |
| Custom entity AI | Forge's built-in goal system |
| Skill/ability framework | Partially — mods like **Apotheosis** and **Enigmatic Legacy** have skill systems you could study |
| Resource pack model format | Already vanilla-compatible, no conversion needed |

The genuinely hard parts that you'd be writing yourself:

- The skill scripting parser and executor (the `~onTimer:40` trigger system etc.)
- The targeting selector engine (`@target`, `@area` etc.)
- The bridge between blueprint bone data and GeckoLib's animation system

---

## Honest Scope Assessment

If you scoped this tightly — meaning you only implement the subset of MythicMobs mechanics that purchased boss content actually uses, not the full plugin — this becomes a **large but realistic mod project** rather than an impossible one. Something like:

- **Phase 1:** YAML parser + basic entity stats (health, damage, type) — a few weeks
- **Phase 2:** GeckoLib model integration from blueprint files — a few weeks to a month
- **Phase 3:** Skill system with the 15-20 most common mechanics — 1-3 months
- **Phase 4:** Trigger system and targeting — 1-2 months

Realistically a 6-12 month solo project for someone experienced in Forge modding. Shorter with collaborators.

The biggest unknown is how well the Model Engine blueprint format maps to GeckoLib — they're both based on BlockBench but use different runtime representations. That bridge is the most technically risky part and worth prototyping first before committing to the rest.