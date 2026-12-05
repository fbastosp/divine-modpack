# Systems: what we build

One folder per system of ours. Each has a `README.md` (its **status page**: what it is, its documents, what is
built, what is measured, its limits, what is next) and the documents that belong to it. The status page is the
first thing to read and the first thing to update when a step ends.

| System | What | Code | State (2026-12-05) |
|---|---|---|---|
| [`core/`](core/README.md) | the stage core: stages, what opens them, content absent until its stage | `mods-src/divine_core` | steps 1 to 3 of 8 done; step 4 (loot, trades, enchantments) next, plan first |
| [`worldgen/`](worldgen/README.md) | progressive generation and overworld copies | `mods-src/divine_worldgen` | built and tested against the old instance's worldgen mods; follow-ups postponed by the owner |

Not systems of the pack, but tools of ours (their guides are in `docs/guides/`): the balance toolkit
(`mods-src/divine_probe`), the test tools (`mods-src/divine_testkit`), mod intake.

## Adding a system
Create `docs/systems/<name>/` with:
- `README.md`: the status page, with the same headings as the existing ones (Documents, What is built or Build steps, What is measured, Known limits and open items, Next);
- `design.md`: the proposal the owner approves before anything is built, then kept up to date as the design of record;
- further documents as they come (option comparisons, surveys, plans for a step: `step-N-plan.md`).

Then add its row to the table above and to `docs/README.md`.
