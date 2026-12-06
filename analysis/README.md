# analysis/

Generated reports; safe to delete and regenerate.

- `atlas.md` / `atlas.json`: static content snapshot (`tools\scan.ps1`) of the **old "Eyes of Divine" instance** (last played 2025-11-15; 180 jars, 421 including nested). Reference only; the final pack will differ (D-006).
  Headline numbers: about 60 bosses and 13 dimensions, 1,029 living-entity classes, 4,028 items, 417 biomes, 385 structures.
- `balance/<id>/`: balance toolkit output (`tools\balance.ps1`, `docs/guides/balance-toolkit.md`): mob and gear stats, boss loot and what it crafts into, the difficulty curve. `balance/eyes-of-divine/` is the old instance.
- `balance/previous-board-report.md`: the first balance report, written by Claude from that data, on the previous progression board (`docs/progression/previous-board.md`).
- `core/<name>-<label>.md`: absence tests of step 4 (`divine_unlocks`; `divine_core` until 2026-12-06) (`tools\absence-test.ps1`, `docs/guides/test-tools.md`): what the test player got from loot tables, mob drops, villagers, merchants and the enchanting table in a world with the rules, a world without the locked mods installed, and a world with no rules, compared. `all65-*` locks 65 mods of the old instance behind one stage (`docs/progression/test-design-everything.yaml`); `quark-*` locks Quark alone; `maps-*` is a small set of the four mods whose villager trades make maps (Quark, Blue Skies, Illager Invasion, Prehistoric Fauna), with villagers raised through every level (`-MapLevels`). The `baseline` reports are the build before step 4 (what leaked then).
- `core/loot-<name>.md`: loot by stage tests (`divine_unlocks`, D-043; `tools\loot-test.ps1`, `docs/guides/test-tools.md`): a design's `loot:` sections on vanilla with our mods only, every rule checked in each phase (no rules, no stage open, each stage opened, all locked again, after `/reload`). `loot-test` is the test design `docs/progression/test-design-loot.yaml`.
