# Notes on the old gating scripts (reviewed 2026-11-28)

These are kept for intent only. M2 rebuilds gating as a reusable framework.

**gated_frostmaw.js**: meant to block damage to a boss until the Eye of Wrought is crafted or used.
- In the `EntityEvents.hurt` handler, `server` is undefined (it should be `event.server`), so the handler throws on the first blocked hit.
- The tellraw JSON is malformed: `{"text":You must craft...` is missing a quote.
- The message names the Ferrous Wroughtnaut, but `BOSS_ID` is `mowziesmobs:frostmaw`.
- The unlock is server-wide (`server.persistentData`), not per player or team.

**gated_nether.js**: sends players back to the Overworld until a Forgotten Guardian (Undergarden) dies.
- It compares `player.level.dimension` (a ResourceLocation) to plain strings with `===`. Under Rhino that may never match, so the lock may silently not work. It needs an in-game test; `String(dim) === '...'` is safe.
- It writes `lastOverworldPos` into the player's NBT every tick for every player. That's unnecessary churn and should be throttled or done on dimension change.
- The unlock is server-wide.

**Intent to keep:** boss kills unlock dimensions and challenges, and locator "eyes" lead to boss lairs.
