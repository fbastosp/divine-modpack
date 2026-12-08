# ProbeJS

> **Note for the future, 2026-12-08:** not an intake (no boot test of its own, no verdict). It is in the old instance (`probejs-6.0.1-forge.jar`), not in `pack/` or the mod list. The owner: "we probably won't be using probejs though its still open, just document this so we can have this in mind in the future". Whether it joins the pack is his decision.
> **Read:** its classes in the jar (`ProbeJSEvents`, `ProbeCommands`, `ProbeConfig`), with `javap`; and what it did in the large client test (`tests/client/big-all.json`), caught by the test kit's reload watch (`docs/guides/test-tools.md`, "Who asked for a reload").

## What it is
A tool for people writing KubeJS scripts. It dumps the game's contents (items, blocks, recipes, events, classes) as type files a code editor (VS Code) reads, so script names are completed and checked as they are typed. It needs KubeJS. It is a developer's tool: a player gets nothing from it.

## What it does that matters
- **A full data reload at joining, once per game folder.** When a player with cheats on joins a single-player world, while its "aggressive" dump is on (its default), it compares a fingerprint of the mod list with its last dump; the first time, or after the mod list changes, it tells the player in chat ("This is the first time you are running ProbeJS..." or "Mod list has changed, dumping new docs..."), dumps, and the dump runs `/reload` through KubeJS. A reload re-reads every recipe, tag and loot table, and makes JEI rebuild itself: with the old instance's mods, about 2.5 s for the reload and about 5 s more for JEI. After that first dump ProbeJS switches the setting off itself (`kubejs\config\probejs.json`, "Disable Aggressive Mode for ProbeJS Dumps": true), so it doesn't happen again in that game folder. On a dedicated server, and for players without cheats, it doesn't happen.
- **Files in the game folder:** a `.vscode` folder and its dumps under `kubejs\probe\`.
- **An optional web socket** for the code editor (off unless set in its settings).

Seen 2026-12-08 in the large client test, which starts in a fresh game folder each time: one reload, asked by `ProbeJSEvents.playerJoined` → `ProbeCommands.triggerDump` → `/reload`, and JEI started twice. The same test with the game folder kept: no reload, JEI started once.

## If it is ever used
- For us, while writing KubeJS scripts: in the dev client only (`tools\sync-client.ps1 -ExtraMods`), never in `pack/`.
- If it ever ships: with its aggressive dump off in the pack's settings ("Disable Aggressive Mode for ProbeJS Dumps": true), so no player's first join reloads the data or gets its chat messages.
