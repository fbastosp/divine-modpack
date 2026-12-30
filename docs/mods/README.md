# The mods: reports, and problems found

Where a mod's problems are written down:

| The mod | Where |
|---|---|
| judged (intake) | its own page here, `<mod>.md`: faults, their fix, what it costs |
| a problem we fixed | also `docs/systems/patches.md`, one row per fix |
| **not judged yet** | the list below: whoever finds something while working on something else adds a row; the intake starts from it |

## Problems found in mods we haven't judged
Mostly in the old instance's versions: check again in the version that is a candidate.

| Mod | Problem | How we know | Found |
|---|---|---|---|
| Prehistoric Fauna 2.3.3 | **Ends every night by itself, and starts the count of days again.** Once somebody has slept, in any world, it sets the clock to day 0, hour 1000. Patrols come from day 5 on, and the difficulty and the moon go by the day too, so in a pack where people sleep they never move on | seen in a server test, in the overworld as in a copy (day 6 became day 0 or 1); its class `DimensionSleepEvent` read | 2026-12-29 |
| Unearthed Journey 2.2.3 | **Doesn't say it needs GeckoLib:** without it the game stops at an error screen that names a missing class, not the missing mod | seen: a test client without GeckoLib | 2026-12-28 |
| L_Ender's Cataclysm 3.16 | **Doesn't say it needs Curios:** without it the game stops at an error screen that names a missing class (`ICurioItem`), not the missing mod | seen: a test client with it and Lionfish API only | 2026-12-30 |
| Unearthed Journey, Alex's Mobs | Give their guide book to a new player, before their stage | the owner's playtest of 2026-12-05; the test tools (`docs/backlog.md`, P5) | 2026-12-05 |
