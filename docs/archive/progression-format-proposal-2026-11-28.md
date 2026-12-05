> **ARCHIVED 2026-12-05. Not current.** The format proposal as written (D-014, approved). It names History Stages as the generator target, which D-015 replaced with our own core. Current: `docs/progression/README.md`.

# Progression design: format (proposal, D-014)

> **Update 2026-12-05.** This folder holds the game's progression design. The format below was approved (D-014). Since it was written, the core became our own mod (D-015): the generator `toolsprogression.ps1` turns a design file into `config/divine_core.json` and a map, not into History Stages files. The test designs here (`test-design.yaml`, `test-design-everything.yaml`) are in that format. The requirements and the survey of stage mods that used to be in this folder are now in `docs/archive/` (`core-requirements-and-options.md`, `core-stage-mods-survey.md`).

Miro is retired (D-012). The progression design lives here, locally, in git, and cheap for Claude to read.

## Recommended
1. **`progression.yaml`, the spec.** Acts → stages, and for each stage: how it unlocks (boss, advancement, quest) and what it opens (dimensions, structures, mobs, items, recipes). One line per fact. The whole pack's progression fits in a few thousand tokens; one read of a Miro board costs tens of thousands.
2. **`map.md`, the picture.** Generated from the YAML as a Mermaid flowchart; you never edit it. It renders in IntelliJ's Markdown preview (already installed), on GitHub, and in Obsidian.
3. **The same spec drives the pack.** A generator turns `progression.yaml` into History Stages stage files, and later into FTB Quests skeletons. The design you read is exactly what's implemented (see `../systems/core/tech-options.md`).

How you use it: tell me changes in chat ("move the Aether after the Nether"), or edit the YAML yourself. I regenerate the map and the stage files, then boot-test.

## Optional
- **Obsidian** (free, local): open the `Divine/` folder as a vault to read and edit all the docs in a Notion-like app. It renders the Mermaid map, and its **Canvas** is there for freeform sketching when you want to think visually. Canvases are small JSON files that I can read cheaply and fold into the YAML.

## Spec sketch
Illustrative only. The real content comes from the old Miro board plus your direction.

```yaml
acts:
  - id: act1
    name: Early game
    stages:
      - id: undergarden_cleared
        unlock: { kill: undergarden:forgotten_guardian }
        opens:
          dimensions: [minecraft:the_nether]
```

## Files
- `previous-board.md`: transcription of the old Miro board. One-time import, next session.
- `progression.yaml` and `map.md`: created once you approve this format.
