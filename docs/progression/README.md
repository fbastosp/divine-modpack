# The game's progression design

> **Status:** current · **Updated:** 2026-12-05
> **Scope:** the files that describe the pack's progression (which stage opens what, and how), and their format.
> **Read when:** designing or changing the progression, or writing a test design.
> **Decisions:** D-014 (the format), D-019 (the previous board is a starting point, not the plan), D-015 and D-040 (`divine_stage` reads it; values by stage go to the mod that applies them).
> **Related:** how stages work in the game: `docs/systems/stage.md`; which of our mods owns what: `docs/systems/README.md`.

**The real progression is not designed yet.** It will be `progression.yaml` in this folder, drafted from the previous
board with the owner (see `docs/backlog.md`). Miro is retired (D-012): the design lives here, in git.

## Files
| File | What | State |
|---|---|---|
| `progression.yaml` | the pack's progression: the only place a rule is written | not written yet |
| `previous-board.md` | transcription of the owner's old Miro board (597 items), imported 2026-11-28 | input, not a decision (D-019) |
| `previous-board-stages.yaml` | the previous board as stages for the balance toolkit (`tools\balance.ps1 -Stages`), to measure its difficulty curve against the old instance's mods | input for `analysis/balance/` only |
| `test-design.yaml`, `test-design-map.md` | a small test design: Alex's Mobs behind a zombie kill, plus trigger examples; and its generated map | used by the tests |
| `test-design-everything.yaml` | a stress-test design: 65 content mods of the old instance behind one zombie kill | used by `tests/client/big-all*.json` |

## How it is used
1. The owner says what he wants in chat ("move the Aether after the Nether"), or edits the YAML.
2. `tools\progression.ps1 -Design <yaml> -Out <dir>` checks the design and writes `<Out>\config\divine_stage.json` (what `divine_stage` reads) and `<Out>\map.md` (a Mermaid picture, never edited by hand). It writes nothing on an error.
3. Boot test, then the test player and the client tests (`docs/guides/test-tools.md`).

## Format
One stage per entry. The full reference is the header of `tools\Progression.java`.

```yaml
stages:
  - id: first_blood              # the stage's name
    name: "First blood"          # for the map
    requires: [other_stage]      # stages that must be open first (optional)
    unlock: { kill: minecraft:zombie }   # what opens it
    opens: [alexsmobs, "othermod:some_item", "othermod:*_egg", "#forge:ores/silver"]
    commands: ["say hello"]      # run once when it opens (optional)
always: ["alexsmobs:banana"]     # never locked, whatever their mod's stage
```

- **`unlock`:** `kill`, `enter_dimension`, `enter_biome`, `enter_structure`, `obtain`, `advancement`, raw `criteria`, combined with `any` / `all`.
- **`opens`:** a whole mod, one id, a pattern with `*`, or a `#tag`; the most specific rule wins.
- Planned, not in the format yet: values by stage (mob attributes, spawn weights, structure spacing, loot), and what `divine_worldgen` reads (its `config/divine_worldgen.json` is still written by hand).
