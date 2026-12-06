> **ARCHIVED 2026-12-05. Not current.** A worklog: what was tried and measured. The result is in `docs/archive/2026-12-06-core.md`.

# Worklog: the stage-opening performance round (2026-12-04 to 2026-12-05)

System: `divine_core`, step 3 (recipes and the recipe viewer). Decision that came out of it: D-034.
Rules it taught: E-01 to E-08, T-01 to T-10, R-01 to R-04 in `docs/workflow.md`.
The options compared, with their measurements: `docs/archive/core-recipe-viewer-options.md`.

## What the owner asked for
- The pause when a stage opens should not be felt, and the approach must be "effective and dynamic": decided from the beginning, not checked as the game goes.
- Nothing locked may be visible, not even for a moment (D-031).
- It must hold in a heavily modded pack, with JER, JEP, JEED, Just Enough Breeding, and Fabric mods through Sinytra Connector.
- He then tried it himself in the old instance with one zombie kill opening every content mod.

## What was tried, in order, and what happened
| # | Tried | Result | Kept? |
|---|---|---|---|
| 1 | Send the new recipe list when a stage opens; JEI restarts (the usual way) | 0.56 s freeze in the small set, 4.2 s in the old instance | no |
| 2 | EMI as the viewer (option F) | 0.24 s small set; added 1.2 s in the old instance | no |
| 3 | The quiet viewer (option D): JEI gets every recipe once, hides what doesn't exist, reveals on opening | 0.05 to 0.08 s small set; 0.25 s, then 0.11 s after tuning, in the old instance | **yes** (D-034) |
| 4 | Information pages (mob drops, anvil, fuel) checked in the background over 30 s | locked pages could be opened in that window | no |
| 5 | The whole page check at once when JEI starts ("choice 2") | estimated 2 s, measured 4.2 s, and JEI starts twice at joining | no |
| 6 | Page check in the background, finished the moment an inventory-like screen opens | nothing locked ever seen; worst case 4.3 s on the first opening | yes, with 7 |
| 7 | JEI's own pages (anvil, fuel, composting, brewing, information) judged from what they say they hold | whole check 4.5 s → 0.57 s; worst case 0.35 s | yes |
| 8 | A recipe or page named after a locked mob, item or effect counts as not existing | 55 Just Enough Breeding pages hidden | yes |
| 9 | One stage with 61, then 65 mods (the owner's trial) | found everything below | test kept |
| 10 | Locked items that JEI's list never had (kept out of creative tabs) hidden from tag slots | 450 items; 74 crafting pages no longer show them | yes |
| 11 | Leave those items hidden after the stage | a mob-drops page with an empty slot | no: they are made visible in slots again without entering the list |
| 12 | Pages brought back in batches of 48 | 4.8 s of work, slices up to 0.18 s | no |
| 13 | Pages brought back one call per category, as a list | 3.9 s in JEI's `removeAll`, one 3.7 s frame | no |
| 14 | The same, handed over as a set by identity | 0.25 s of work, slices of a few ms | yes |
| 15 | Finishing the "bring back" work when a screen opens | the owner's 2.9 s freeze | no: only work that may hide something is hurried |
| 16 | Entries brought back 400 per tick | fine with the inventory closed; 1.2 s per group with it open (the owner's 3.7 s freeze) | no |
| 17 | Entries taken off JEI's hidden record directly, all but one, so its list refreshes once | 3.4 s → 0.18 s | yes |
| 18 | The stage each item and id belongs to remembered across openings | with 17 and 19, the kill frame went from 0.85 s to about 0.3 s | yes |
| 19 | Each recipe's stages worked out once | nothing at first (the memory was cleared whenever the same rules arrived); then server 0.15-0.27 s → 0.02 s, client 0.26 s → 0.10 s | yes |

## Where it ended (the old instance, 65 mods behind one kill)
| Moment | Longest frame |
|---|---:|
| The kill | about 0.3 s |
| Inventory opened one second after | 0.2 s |
| Stage opens with the inventory open | 0.19 s |
| Inventory right after a `/reload` | 0.11 s |
| Inventory right after joining | about 0.65 s once (0.41 s without our mods) |

The owner tried the final build on 2026-12-05: "it's perfect".

## Found on the way
- Fabric mods through Sinytra Connector (BetterEnd, BetterNether, Frostiful, Wetlands) are locked and opened like any other mod with no change to ours: rules go by mod id. Their world generation was locked in the same runs and never surveyed.
- JEI 15.20, read from its code: adding an entry back tells its on-screen list once per entry, and the list sorts everything each time; `unhideRecipes` removes with `removeAll`, which searches the collection it is given.
- A player in their own world is sent the rules their game already holds, at joining and at every stage change.
- PowerShell 5.1 damaged the arrows in `backlog.md` when it rewrote the file; repaired.

## Left open
In `docs/backlog.md`: the 0.3 s at the kill for a very wide stage, the guide book given at joining, the JEI version the patch is tied to, a dedicated server untested.
