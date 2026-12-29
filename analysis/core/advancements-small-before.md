# A locked mod in the advancements: small-before

Made by `tools\advancements-test.ps1` on 2026-12-29 17:06 (what each moment is and what is expected: its header). 3 whole mods locked, in 1 stage(s). **Another build of divine_unlocks: divine_unlocks-1.1.0.jar.** Result: **NOT as expected**.

| Moment | Tabs | Minecraft's own | |
|---|---|---|---|
| joined | 2 tabs | Minecraft's own: 0 of 110 shown, 0 not as in the game's files, 0 whose goals a mod changed; all 24 it knows taken anew in 0.85 ms | WRONG: shown.iceandfire is 19, expected 0; shown.unearthed_journey is 3, expected 0; chat.iceandfire is 1, expected 0; chat.unearthed_journey is 1, expected 0
 |
| earned | 7 tabs | Minecraft's own: 110 of 110 shown, 2 not as in the game's files ["minecraft:adventure/lightning_rod_with_villager_no_fire: hangs from caverns_and_chasms:adventure/smelt_copper instead of minecraft:adventure/root","minecraft:adventure/spyglass_at_parrot: hangs from caverns_and_chasms:adventure/smelt_copper instead of minecraft:adventure/root"], 7 whose goals a mod changed; all 167 it knows taken anew in 0.85 ms | WRONG: shown.caverns_and_chasms is 8, expected 0; shown.iceandfire is 38, expected 0; shown.unearthed_journey is 9, expected 0; popups.caverns_and_chasms is 8, expected 0; chat.caverns_and_chasms is 8, expected 0; popups.iceandfire is 37, expected 0; chat.iceandfire is 38, expected 0; popups.unearthed_journey is 8, expected 0; chat.unearthed_journey is 8, expected 0; vanilla.wrong is 2, expected 0
 |
| rejoined | 7 tabs | Minecraft's own: 110 of 110 shown, 2 not as in the game's files ["minecraft:adventure/lightning_rod_with_villager_no_fire: hangs from caverns_and_chasms:adventure/smelt_copper instead of minecraft:adventure/root","minecraft:adventure/spyglass_at_parrot: hangs from caverns_and_chasms:adventure/smelt_copper instead of minecraft:adventure/root"], 7 whose goals a mod changed; all 167 it knows taken anew in 0.86 ms | WRONG: shown.caverns_and_chasms is 8, expected 0; shown.iceandfire is 38, expected 0; shown.unearthed_journey is 9, expected 0; vanilla.wrong is 2, expected 0
 |
| reloaded | 7 tabs | Minecraft's own: 110 of 110 shown, 2 not as in the game's files ["minecraft:adventure/lightning_rod_with_villager_no_fire: hangs from caverns_and_chasms:adventure/smelt_copper instead of minecraft:adventure/root","minecraft:adventure/spyglass_at_parrot: hangs from caverns_and_chasms:adventure/smelt_copper instead of minecraft:adventure/root"], 7 whose goals a mod changed; all 167 it knows taken anew in 1.07 ms | WRONG: shown.caverns_and_chasms is 8, expected 0; shown.iceandfire is 38, expected 0; shown.unearthed_journey is 9, expected 0; vanilla.wrong is 2, expected 0
 |
| open | 7 tabs | Minecraft's own: 110 of 110 shown, 2 not as in the game's files ["minecraft:adventure/lightning_rod_with_villager_no_fire: hangs from caverns_and_chasms:adventure/smelt_copper instead of minecraft:adventure/root","minecraft:adventure/spyglass_at_parrot: hangs from caverns_and_chasms:adventure/smelt_copper instead of minecraft:adventure/root"], 7 whose goals a mod changed; all 168 it knows taken anew in 1.07 ms | as expected |
| rejoined-open | 7 tabs | Minecraft's own: 110 of 110 shown, 2 not as in the game's files ["minecraft:adventure/lightning_rod_with_villager_no_fire: hangs from caverns_and_chasms:adventure/smelt_copper instead of minecraft:adventure/root","minecraft:adventure/spyglass_at_parrot: hangs from caverns_and_chasms:adventure/smelt_copper instead of minecraft:adventure/root"], 7 whose goals a mod changed; all 168 it knows taken anew in 0.69 ms | as expected |
| closed | 7 tabs | Minecraft's own: 110 of 110 shown, 2 not as in the game's files ["minecraft:adventure/lightning_rod_with_villager_no_fire: hangs from caverns_and_chasms:adventure/smelt_copper instead of minecraft:adventure/root","minecraft:adventure/spyglass_at_parrot: hangs from caverns_and_chasms:adventure/smelt_copper instead of minecraft:adventure/root"], 7 whose goals a mod changed; all 167 it knows taken anew in 0.69 ms | WRONG: shown.caverns_and_chasms is 8, expected 0; shown.iceandfire is 38, expected 0; shown.unearthed_journey is 9, expected 0; vanilla.wrong is 2, expected 0
 |

## What it cost
- the world opening: Incorrect argument for command
divine advancements<--[HERE]

- /reload: Incorrect argument for command
divine advancements<--[HERE]

- the stage test opening: Incorrect argument for command
divine advancements<--[HERE]

