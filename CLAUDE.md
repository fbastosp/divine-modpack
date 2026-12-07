# Divine — Minecraft modpack project

> Codename **Divine**; the final name is open ("Eyes of Divine", "Divine", "Fantasia", ...).
> A Forge **1.20.1** adventure-RPG modpack. Owner and creative director: Francisco ("Kico").
> Claude is the lead developer: research, implementation, testing, documentation.

Before starting work, read `docs/README.md` (the index: every current document, and where each kind of information goes), `docs/workflow.md` (how we work, and the rules for building, testing and reporting) and `docs/backlog.md` (what's next).
Read `docs/vision.md` (the owner's pitch, and every principle of the pack in one place) before any design-related task, and, before working on one of our mods, `docs/systems/README.md` (our six mods and who owns what, D-040) and that mod's document (`docs/systems/stage.md`, `unlocks.md`, `worldgen.md`, `scaling.md`). Ask the owner which mod a new feature belongs to, unless it's obvious (E-11).
`docs/archive/` and `docs/reference/` are not current: read them only for why something was decided or what was already tried.

## Hard rules
1. **`pack/` is the only source of truth for what ships.** Game instances and servers are disposable outputs built from it.
2. **The owner's originals are read-only:** `../Eyes of Divine (Copy)/`, `../Plans and Documents/`, `../Divine Planning/`, `../*.txt`. Reference copies live in `docs/reference/`.
3. Write only inside this folder, plus: the dev game folder `../Divine Dev/` (via `tools\sync-client.ps1`), and in `%APPDATA%\.minecraft` only the Forge client install and the "Divine (Dev)" launcher profile (back up `launcher_profiles.json` first; never touch other profiles).
4. **Design belongs to the owner.** Progression, theme and mod choices come from the owner (Miro board + docs). Propose with trade-offs; never settle a design question silently. Record decisions in `docs/decisions.md`.
5. **Every mod earns its place.** No mod enters `pack/` without a row in `docs/modlist.md` (purpose, principle it serves, side, notes).
6. **Verify before saying "done"** (see Definition of Done). Never report untested work as working.
7. Small, atomic changes. Content mods arrive in batches of at most 10, each boot-tested.
8. Least code first: config → datapack → KubeJS → custom Java mod, unless performance or capability demands otherwise.
9. The existing "Eyes of Divine" instance is a reference, not the plan (D-006). Don't over-invest in analysing it.
10. **The repo may be public (D-010): never commit mod jars, decompiled code, secrets, tokens or invite links.** Most mods are All Rights Reserved; decompiled code stays in `.cache/` for local reading only.
11. Commit and push freely (D-009), one logical change per commit, and end each message with the Co-Authored-By line. Write the message to `.cache\commit-msg.txt` and use `git commit -F`: PowerShell 5.1 mangles double quotes inside `-m` arguments.

## Platform
Minecraft 1.20.1 · Forge 47.4.28 (Forge "recommended", D-001) · Java 17 (Temurin 17.0.18, on PATH).
Dev playtests: official Minecraft Launcher profile **"Divine (Dev)"**, game folder `../Divine Dev/` (D-017). Distribution: CurseForge zips exported by packwiz.

## Layout
| Path | What |
|---|---|
| `pack/` | the modpack (packwiz format, pending D-003): `pack.toml`, `mods/*.pw.toml`, `config/`, `kubejs/`, `defaultconfigs/` |
| `mods-src/` | our own Forge mods (MDK / Gradle projects; who owns what: `docs/systems/README.md`, D-040): `divine_stage` (the stages and what belongs to each; build it first: the others compile against it), `divine_unlocks` (recipes, the recipe viewer, loot, trades, enchantments follow the stages), `divine_worldgen` (generation and spawns follow the stages; overworld copies); `divine_tools` (the test kit: test player and client driver, `docs/guides/test-tools.md`; and the balance probe) is dev-only and never shipped. Planned: `divine_scaling`, `divine_patches` |
| `docs/` | `README` (the index), `vision` (the pitch and the principles), `workflow`, `decisions`, `backlog`, `modlist`; `systems/<name>.md` (one current document per system of ours: `core`, `worldgen`); `progression/` (the game's progression design); `guides/` (how to use our tools); `mods/` (evaluations of mods under consideration); `archive/` (not current: superseded designs, rejected options and mods, worklogs); `reference/` (the owner's old material) |
| `tools/` | scripts, see below |
| `analysis/` | generated reports (regenerable) |
| `.cache/` | gitignored: toolchain, downloads, servers, decompiled sources |
| `.secrets/` | gitignored: API tokens (never print them) |

## Tools
| Command | Does |
|---|---|
| `tools\setup.ps1 [-WithPackwiz]` | (re)build the toolchain in `.cache\`; idempotent, checksum-verified |
| `tools\scan.ps1 -Mods <dir> [-Out <dir>]` | static content atlas of a mods folder (bosses, mobs, dimensions, structures + spacing, gear, licenses) |
| `tools\decompile.ps1 <jar>` | decompile a mod with readable Mojang names into `.cache\src\decompiled\<jar>\` |
| `tools\Deobf.java` | SRG → official name table (`build-map`) and source rewriting (`apply`) |
| `tools\pw.ps1 [-Pack <dir>] <packwiz args>` | **every** pack operation (add/remove/update/refresh/export); cache stays in `.cache\packwiz\`. Prefer links/slugs over search terms |
| `tools\server.ps1 [-Pack <dir> \| -ModsFrom <dir> [-ExcludeJars ...]] [-ConfigFrom <instance>] [-ExtraMods <jar>...] [-ExtraConfig <file>...] [-Commands ...] [-KeepRunning] [-Rcon <cmd> [-RconTimeoutSec <s>]] [-Stop] [-Name <id>] [-Difficulty normal]` | headless Forge test server synced from a pack with packwiz-installer (server side, incremental, stray jars removed), or from a raw jar folder plus an instance's configs (config, defaultconfigs, server half of kubejs, its world's serverconfig); dev-only jars on top, and test config files placed in `config\` before the world first generates; boot, RCON commands, stop, report (exit 0 = PASS). Fixed seed `divine`; ports 25566 / RCON 25576 |
| `tools\balance.ps1 -Name <id> [-Instance <dir> \| -Pack <dir>] [-Stages <yaml>] [-AnalyzeOnly] [-Resume] [-Skip <ids>]` | **balance toolkit** (`docs/guides/balance-toolkit.md`): leaves client-only mods out, boots with the configs and the probe (of `divine_tools`), dumps every mob's and item's stats, loot (simulated and real boss kills), recipes, spawns and arena-measured boss hits, then writes `analysis\balance\<id>\` (stats, boss loot and what it crafts into, difficulty curve). Survives mod crashes and server hangs (skips the culprit, resumes; `-Skip <ids>` up front). Raw dump in `.cache\balance\` |
| `java tools/Sides.java <modsDir> <outDir>` | which jars are client-only: curated `tools\sides-rules.txt`, Fabric metadata, Modrinth side flags by hash, class heuristic |
| `tools\worldgen-test.ps1 [-Instance <dir> \| -Pack <dir>] [-Lock <mods>] [-Radius 16] [-Compare [-Biome <id>] [-Distance <n>] [-Fresh]] [-SpawnArea] [-Structures <ids>] [-Copies [-Allow <mods>] [-BiomeMod <mods>]] [-Terrain [-TerrainMods <mods>]] [-Dimension <id>]` | test `divine_worldgen` (D-022): locks the mods, surveys fresh land, unlocks, surveys again, then a no-rules baseline; counts structures, blocks and mobs by mod, the ids refused, and the time the checks cost. Summary in `analysis\worldgen\<name>.md`. `-Compare` tests spawns: the same land in four fresh worlds (no rules, check after the pick, filter before the pick, mods uninstalled), with the exact spawn list of every biome; finished worlds are saved and reused. Summary in `analysis\worldgen\<name>-spawn-compare.md`. `-SpawnArea` checks a brand-new world's spawn area (generated while the server starts): the locks in place from the first boot vs no rules. Summary in `analysis\worldgen\<name>-spawn-area.md`. `-Structures <ids>`: hidden from `/locate` while locked, refused at their spot, found and generated in new land after the unlock. Summary in `analysis\worldgen\<name>-structures.md`. `-Copies`: three overworld copies (allowing nothing, `-Allow`, and the TerraBlender biome mod `-BiomeMod`) surveyed against the overworld on the same land, plus structures and biomes located in them. Summary in `analysis\worldgen\<name>-copies.md`. `-Terrain`: a copy per worldgen mod in `-TerrainMods` (default Terralith, Tectonic, Environmental, Galosphere), a vanilla copy, and the main overworld blacklisting them; checks what each dimension's terrain mentions and which biomes it can have, finds each mod's biomes in its copy, and checks the vanilla structures YUNG's mods switch off and Tectonic's monument depth (the instance's Structurify overrides are emptied for it). Summary in `analysis\worldgen\<name>-terrain.md` |
| `tools\worldgen-1to1.ps1 -Instance <dir> -Mod <id> -Jars <patterns>` | is a copy allowing one worldgen mod the same world, block for block, as that mod's own overworld on the same seed? Three fresh worlds with only that mod: its own overworld (snapshots), the same again (how much the game differs from itself), and the copy. Summary in `analysis\worldgen\onetoone-<mod>.md` |
| `tools\progression.ps1 [-Design <yaml>] [-Out <dir>]` | turn the progression design file into what the game reads (D-014, D-015): `<Out>\config\divine_stage.json` (the stages, what opens and what belongs to each, read by `divine_stage`), `<Out>\config\divine_unlocks.json` (loot by stage, D-043), `<Out>\config\divine_worldgen.json` (rates by stage: spawns, structures, features, step 6) and `<Out>\map.md` (a Mermaid picture, and what each rate reaches once each stage is open). Checks the design first and writes nothing on an error. Format: header of `tools\Progression.java`. Test design: `docs\progression\test-design.yaml` |
| `tools\rates-test.ps1 [-Design <yaml>] [-Name <id>] [-Instance <dir>] [-LandRadius 8] [-NetherRadius 5] [-StartsRadius 128] [-CheckOnly]` | **rates by stage test** (`divine_worldgen`, step 6; `docs/guides/test-tools.md`): a design's `spawns:`, `structures:` and `features:` on a vanilla server with our mods only (or an instance's mods and settings, `-Instance`); in each phase (no rates, every stage open with no rates, the rates with no stage, each stage, all locked again, all reopened in the reverse order, after `/reload`) a dump of what is in force and fresh land surveyed (the overworld and the Nether in full, structure starts in a large square); `tools/RatesTest.java` works every rate out again from the design and checks the spawn lists exactly, the rates the mod reports, what the rates did, what came out in the land, and the log. Default design `docs\progression\test-design-rates.yaml`; report `analysis\worldgen\rates-<Name>.md`. `-CheckOnly`: the last run against another design (the negative control `test-design-rates-wrong.yaml` must fail). Exit 0 = PASS |
| `tools\build-mod.ps1 <project>` | build a Forge mod in `mods-src\` with the portable Gradle 8.8; every Gradle cache stays in `.cache\gradle-home`. First build of a fresh cache ~4 min (ForgeGradle sets up Minecraft), later builds seconds |
| `tools\intake.ps1 <link\|cf:slug\|mr:slug>... [-Batch <name>] [-Commands ...]` | mod intake (`docs/guides/mod-intake.md`): fetch with dependencies into a scratch pack, atlas, decompile, boot test, report skeleton in `docs\mods\<slug>.md` |
| `tools\client-test.ps1 -Name <id> [-ModsFrom <dir>] [-ExtraMods <jar>...] [-ExtraConfig <file>...] -Script <json> [-Timeout 600] [-LaunchOnly]` | **automated client test** (`docs/guides/test-tools.md`): starts the installed Forge client by itself (offline player "DivineTest", its own game folder `.cache\client\<id>\`, never the owner's dev client), and the dev-only mod `divine_tools` (its test kit) drives it from a script: new world, server commands, JEI contents, screenshots, frame times, expectations. Opens a game window on this PC. Exit 0 = every expectation held. Scripts live in `tests\client\` |
| `tools\absence-test.ps1 -Instance <dir> (-Design <yaml> \| -Lock <mods>) [-Name <id>] [-Label <id>] [-Stage <id>] [-Worlds rules,yardstick,norules] [-Merchants <mobs>] [-Reload] [-BeforeOnly] [-MapLevels] [-StageJar <jar>] [-UnlocksJar <jar>] [-WorldgenJar <jar>]` | **step 4 test** (`docs/guides/test-tools.md`): the test player rolls every loot table, kills every mob, raises villagers, meets merchants and asks the enchanting table, in a world with the rules (before and after the stage opens), one without the locked mods installed and one with no rules; `tools/Absence.java` compares them (nothing locked before the stage; as much and the same things as without the mods; after the stage, as with no rules) and writes `analysis\core\<Name>-<Label>.md`. Exit 0 = PASS |
| `tools\loot-test.ps1 [-Design <yaml>] [-Name <id>] [-Instance <dir>] [-Rolls 500] [-Kills 30] [-CheckOnly]` | **loot by stage test** (`docs/guides/test-tools.md`): a design's `loot:` sections on a vanilla server with our mods only (or an instance's mods and settings, `-Instance`); the test player rolls the tables and kills the mobs they change with no rules, with no stage open, after each stage opens, with every stage locked again, reopened in the reverse order and after `/reload`, and every rule is checked against what came out (the stage opened last wins, D-044). Default design `docs\progression\test-design-loot.yaml`; report `analysis\core\loot-<Name>.md`. `-CheckOnly`: the last run's rolls against another design (the negative control `test-design-loot-wrong.yaml` must fail). Exit 0 = PASS |
| `tools\sync-client.ps1 [-Pack <dir>] [-ProfileOnly] [-ExtraMods <jar>...] [-ConfigFrom <instance>] [-ExtraConfig <file>...]` | sync the pack (client side, incremental) into the owner's dev client; creates or repairs the launcher profile. Refuses while the game is running. `-ExtraMods`: dev-only jars (prototypes) on top of the pack, removed again by the next sync without them; `-ConfigFrom`: an instance's `config\` and `defaultconfigs\` copied in (a playtest of that instance's mods, as passed to `-ExtraMods`, with its settings); `-ExtraConfig`: dev-only config files |
| `.cache\toolchain\gh\bin\gh.exe` | GitHub CLI (portable). Remote `origin` = public repo `divine-modpack` (D-018) |

Key docs beyond the basics: `docs/systems/README.md` (our mods: who owns what, the settings each offers, values by stage) and each mod's document, `docs/systems/stage.md`, `unlocks.md`, `worldgen.md`, `scaling.md` (how it works, what is measured, limited and next), `docs/guides/test-tools.md` (the test player and the automated client test: use them before asking the owner for a run), `docs/guides/mod-intake.md` (how mods get evaluated), `docs/progression/` (the design), `docs/guides/balance-toolkit.md` (balance data: how it's measured, the stage file format, limits).
Java single-file tools run on Java 17, which reads source as Windows-1252: keep them pure ASCII (escape anything else as `\uXXXX`).

Reading a mod's code: prefer its public repo (clone into `.cache\src\repos\`), otherwise `tools\decompile.ps1`.
Java tools print status to stdout and errors to stderr (PowerShell 5.1 treats redirected stderr as errors).

## Definition of Done
- The change lives in `pack/` or `mods-src/`, never only in an instance.
- Server boot test passes: reaches "Done", with no new ERROR lines attributable to the change.
- Client-affecting changes are verified by the automated client test (`tools\client-test.ps1`, `docs/guides/test-tools.md`) for what has a yes or no answer, and by the owner in the dev instance for how it looks and feels.
- What a player does on the server (kills, pickups, travel, advancements) is verified with the test player (`/testkit`, same document).
- Docs are updated as `docs/README.md` says ("Rules for keeping the docs"): the system's document updated in place, `backlog` (open work only; finished items go to a worklog in `docs/archive/`), `decisions`, `vision` part 2 when the owner states a principle, `workflow` part 2 when a mistake or playtest teaches a rule, `modlist`.
- The report says what changed, how it was verified, and what the owner should playtest.

## Conventions
- KubeJS: one concern per file, `kubejs/server_scripts/<area>/<topic>.js`, with a header comment stating the intent and the decision id.
- Our mod ids: `divine_<name>` (e.g. `divine_stage`).
- Dates are ISO (YYYY-MM-DD). Decision ids are `D-###`.

## Working with the owner
- He writes in English and Portuguese (pt-PT); reply in the language he uses. He isn't a programmer: give exact steps whenever something needs him.
- **Do it yourself whenever possible.** Only sign-ins, approvals and design decisions need him.
- Sessions run in auto mode. If the safety check blocks an action, **don't retry blindly** (3 blocks in a row pause auto mode). Tell him: `/permissions` → **Recently blocked** → approve, then retry the exact same command.
- Don't suggest `--dangerously-skip-permissions` on this PC: the project constantly reads third-party mod text and code, a prompt-injection surface.
- At the start of a session, check `docs/backlog.md` for "next session first" items.
- One current document per topic: extend it, don't add a new one. What is no longer how things are moves to `docs/archive/` with a banner; nothing is deleted. When a document moves, fix every reference to it (docs, code comments, tools, tests).
