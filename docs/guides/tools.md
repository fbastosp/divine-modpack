# Our tools

> **Status:** current · **Updated:** 2026-12-31
> **Scope:** every tool of ours: what it is for, when to run it, how long it takes; then each one's options.
> **Read when:** you need a tool's options, or wonder whether one exists. Which test covers which change: the `test` skill (`.claude/skills/test/SKILL.md`), the only place that table is kept.
> **Related:** `test-tools.md` (what each test checks, the test player's commands, the client test's script), `balance-toolkit.md`, `.claude/rules/tools-and-tests.md` (writing a tool, the traps). What is planned: `docs/roadmap.md`, "What each phase brings to our tools and rules".

Run them from PowerShell in the repo's root. Each script's own header holds its examples. Working files go to `.cache\`, reports to `analysis\`. Times come from past runs on this PC; "not timed" means nobody wrote it down: add it after a run.

## At a glance
**Setting up, and the pack**

| Tool | For | Run it when | Takes |
|---|---|---|---|
| `setup.ps1` | the toolchain in `.cache\` | a new PC, or `.cache` is gone | not timed (long the first time) |
| `pw.ps1` | every change to `pack/` | a mod comes in, goes, or changes version | seconds |
| `progression.ps1` | the design file into each mod's settings, and its map | the design changed | seconds |
| `build-mod.ps1` | build one of our mods, or several side by side, unit tests included | after any change in `mods-src/` | 15 s, all six 1 min (4 min in a fresh cache); nothing changed since: under a second |
| `sync-client.ps1` | the pack into the owner's game | before he plays (the `playtest` skill) | not timed |

**Getting to know a mod**

| Tool | For | Run it when | Takes |
|---|---|---|---|
| `intake.ps1` | fetch, map, decompile and boot a candidate; says when it adds content | the owner names a mod (the `intake` skill) | about 2 min |
| `content-tests.ps1` | the four tests of a mod that adds content, on the files the intake fetched: how strong it is, whether it is gone from the land, the items and the advancements before its stage | step 6b of the `intake` skill, in the background | about 20 min a mod (Born in Chaos, 352 items and blocks: 3, 11 and 8) |
| `scan.ps1` | what a folder of jars holds: bosses, mobs, dimensions, structures, gear, what each mod explains itself with, licences | a quick look at a set of mods | 5 s on 180 jars |
| `powers.ps1` | what its creatures and items do beyond their stats: hits, effects, healing, explosions, helpers, cooldowns; what `divine_scaling`'s general way reaches of it | after `balance.ps1` measured the same mods | 40 s for the old instance's mods |
| `decompile.ps1`, `Deobf.java` | a mod's code with readable names | its source isn't public. Otherwise clone it into `.cache\src\repos\` | not timed |
| `Sides.java` | which jars are for the client only | a server is built from a folder of jars | not timed |

**Checking our code**

| Tool | For | Run it when | Takes |
|---|---|---|---|
| `OverworldScan.java` | which classes and data of a folder of jars name the overworld: where to look for what a mod ties to it (D-093); not its settings | a mod is judged | 4 s on 173 jars |
| `names-check.ps1` | our general code names no other mod | any change in `mods-src/` | 4 s |
| `PortalTexture.java` | draws the picture of the copies' portals, in greys the copy's colour is laid over | their look is to change; then build `divine_worldgen` | 1 s |
| `hook-scan.ps1` | which mods hook the same places as ours | a hook of ours changes; a mod is judged; the mod list changes | 4 s on 173 jars |
| `hooked-boot.ps1` | our hooks into other mods still apply | such a hook changes; a mod we hook enters or is updated | 2 min |

**Running the game**

| Tool | For | Run it when | Takes |
|---|---|---|---|
| `server.ps1` | a test server: boot, commands, report | any check on a server | 1 min small, 4 min with the old instance's mods |
| `client-test.ps1` | the real game, driven by a script | what a person sees or feels | 1 to 2 min small, 4 to 8 min large |

**Testing a feature, measuring:** `absence-test`, `advancements-test`, `datapack-mod-test`, `loot-test`, `strength-test`, `rates-test`, `worldgen-test`, `copy-life-test`, `nether-copies-test`, `nether-copies-stages`, `nether-copies-keepout`, `nether-copies-playtest`, `nether-copies-lock`, `nether-copies-broken`, `Floating.java`, `worldgen-1to1`, `worldgen-compat`, `pairs-test`, `search-test`, `background-search-test`, `finders-test`, `finders-measure`, `balance`, and for biome values (parked, D-066) `biome-test`, `biome-client`, `BiomeCompare.java`. When and how long: the `test` skill's table.

**What runs by itself, and what looks after the setup**

| Piece | Does | Set in |
|---|---|---|
| `git-hooks\pre-commit` | refuses a commit with a mod jar, a secret or an invite link (D-085) | `git config core.hooksPath tools/git-hooks`, done by `setup.ps1` |
| `git-hooks\commit-msg` | reminds when a commit that changes `mods-src/` names no principle (D-068), or doesn't say what it departs from | the same |
| `hooks\after-compact.sh` | after a long conversation is summarized, tells Claude what is gone and where it is (D-087) | `.claude/settings.json` |
| `run-warnings.ps1` | the warnings `server.ps1` and `client-test.ps1` start with: the owner's game open, low memory, a full disk | called by them |
| `session-stats.pl` | counts how sessions used our rules, skills and documents | by hand: the `tidy` skill |
| `skill-trial.sh` | opens a short trial conversation with a sentence as the owner would write it, and shows which skill and rules it picks up | by hand, when a skill is new or its description changed (half a minute, a little of his usage) |

The other Java files in `tools\` are the insides of these scripts.

## Each tool and its options

### Setting up, and the pack

#### setup.ps1

`tools\setup.ps1 [-WithPackwiz]`

(re)build the toolchain in `.cache\`; idempotent, checksum-verified.

#### pw.ps1

`tools\pw.ps1 [-Pack <dir>] <packwiz args>`

**every** pack operation (add/remove/update/refresh/export); cache stays in `.cache\packwiz\`. Prefer links/slugs over search terms.

#### progression.ps1

`tools\progression.ps1 [-Design <yaml>] [-Out <dir>]`

Turn the progression design file into what the game reads (D-014, D-015): `<Out>\config\divine_stage.json` (the stages, what opens and what belongs to each, read by `divine_stage`), `<Out>\config\divine_unlocks.json` (loot by stage, D-043), `<Out>\config\divine_worldgen.json` (rates by stage: spawns, structures, features, step 6; biome values, the `biomes:` part at the top of the design: never, times, land, only, heirs and patch sizes, D-058, D-061 to D-063) and `<Out>\map.md` (a Mermaid picture, what each rate reaches once each stage is open, the biome values). Checks the design first and writes nothing on an error. Format: header of `tools\Progression.java`. Test design: `docs\progression\test-design.yaml`.

#### build-mod.ps1

`tools\build-mod.ps1 <project>[,<project>...] [-AtOnce 3] [-Force]`

Several: `divine_stage` first (the others compile against its jar), then the rest side by side, three at a time (each takes about 1 GB of memory while it builds). The jars come out in the order asked. Gradle runs a mod's unit tests when something of that mod changed since they last passed. A mod whose files are the same as at its last good build isn't built at all (its fingerprint is in `.cache\mods-build\<mod>-built.txt`; `-Force` builds it all the same): every test tool builds our mods first, and that took half a minute each time.

Build a Forge mod in `mods-src\` with the portable Gradle 8.8; every Gradle cache stays in `.cache\gradle-home`. First build of a fresh cache ~4 min (ForgeGradle sets up Minecraft), later builds seconds. Every build runs the mod's unit tests (`src\test\java`, D-054): a failing test fails the build.

#### sync-client.ps1

`tools\sync-client.ps1 [-Pack <dir>] [-ProfileOnly] [-ExtraMods <jar>...] [-ConfigFrom <instance>] [-ExtraConfig <file>...]`

Sync the pack (client side, incremental) into the owner's dev client; creates or repairs the launcher profile. Refuses while the game is running. `-ExtraMods`: dev-only jars (prototypes) on top of the pack, removed again by the next sync without them; `-ConfigFrom`: an instance's `config\` and `defaultconfigs\` copied in (a playtest of that instance's mods, as passed to `-ExtraMods`, with its settings); `-ExtraConfig`: dev-only config files.

#### The GitHub CLI

`.cache\toolchain\gh\bin\gh.exe`

GitHub CLI (portable). Remote `origin` = public repo `divine-modpack` (D-018)

### Getting to know a mod

#### intake.ps1

`tools\intake.ps1 <link|cf:slug|mr:slug>... [-Batch <name>] [-SafetyChecked "passed, <date>"] [-Commands ...]`

Mod intake (`docs/guides/mod-intake.md`): fetch with dependencies into a scratch pack, atlas, decompile, report skeleton in `docs\mods\<slug>.md`; the boot test, the pack and our four mods with the new one, only once it is told that the malware check passed (S-03, D-085: the first run lists each file's page to check). A mod that adds creatures, places, worlds or ten or more items and blocks is named as content (D-088): the intake skill's `content-mods.md` applies to it. What it fetched stays in `.cache\eval\<Batch>\` for the content tests, with the word on the malware check (`intake.json`).

#### content-tests.ps1

`tools\content-tests.ps1 -Batch <the intake's batch> [-Mod <mod id>] [-Only strength,land,items,advancements] [-Memory 4G]`

The four tests a content mod gets at its intake (D-088), one after another: `balance.ps1` (strength), `worldgen-compat.ps1` (land), `absence-test.ps1` (items), `advancements-test.ps1` (advancements), each on the batch's own files. It refuses a batch whose malware check wasn't passed (S-03). One that fails or stops doesn't keep the next from running; the end lists all four with their time. Reports: `analysis\balance\<mod id>\`, the mod's row in `analysis\worldgen\compat-matrix.md`, `analysis\core\<mod id>-intake.md`; what each printed: `.cache\eval\<Batch>\test-<name>.log`. Exit 0 = all ran and found nothing.

#### powers.ps1

`tools\powers.ps1 -Name <the balance run's name> -Mods <dir> [-Memory 3G]`

What the mobs, bosses and items of a set of mods do beyond their stats, read from the bytecode of their jars (`tools\PowerScan.java`; nothing is run). It needs `tools\balance.ps1`'s dump of the same mods, which says which class is behind each creature and item. For every hit and effect: whether the code says who did it, and where its amount comes from; for every item: when its power acts. Report `analysis\balance\<Name>\powers.md`, every place in the code in `.cache\powers\<Name>\*.tsv`. It can't see what a datapack's functions do, nor what a mod changes through its own hooks. Exit 0 = written, 1 = a creature or item whose class is in none of the jars. Compared with the arena's measured hits it explains 89 of 93 creatures (`docs/archive/2026-12-29-mob-and-item-powers.md`).

#### scan.ps1

`tools\scan.ps1 -Mods <dir> [-Out <dir>]`

Static content atlas of a mods folder (bosses, mobs, dimensions, structures + spacing, gear, licenses). "Explains itself with" lists guide books in the usual folders (Patchouli, Modonomicon, Citadel, GuideME), items whose name says there is something to read, and the advancements a player sees (D-090); a guide drawn by the mod's own code isn't found this way.

#### decompile.ps1

`tools\decompile.ps1 <jar>`

Decompile a mod with readable Mojang names into `.cache\src\decompiled\<jar>\`.

#### Deobf.java

`tools\Deobf.java`

SRG → official name table (`build-map`) and source rewriting (`apply`)

#### PortalTexture.java

`java tools/PortalTexture.java mods-src/divine_worldgen/src/main/resources/assets/divine_worldgen/textures/block/copy_portal.png`

#### Sides.java

`java tools/Sides.java <modsDir> <outDir>`

Which jars are client-only: curated `tools\sides-rules.txt`, Fabric metadata, Modrinth side flags by hash, class heuristic.

### Checking our code

#### names-check.ps1

`tools\names-check.ps1 [-Mods <dir>] [-Out <file>]`

The D-050 search: every mod id in the jars of `-Mods` (and the libraries our code is known to deal with) looked for in our four shipping mods' code outside their `compat\` and `fixes\` folders; what it finds sorted into code (must be none), quoted text and comments, for a person to judge. Report `analysis\names-check.md`. Exit 0 = no code names another mod. Run when a mod's code changes.

#### hook-scan.ps1

`tools\hook-scan.ps1 -Mods <dir or jars> [-Out <file>] [-Targets <file>]`

**the overlap scan** (C-17, C-19; `docs/guides/mod-intake.md`): reads the hooks (mixins) of our four shipping mods and of every jar given, from the jars (`tools\HookScan.java`, each jar's refmap read so that readable and runtime names meet), and lists each game method both sides hook, with every hook's kind, where it sits and whether it can cancel, and what the pair means; also every game method our mods hook. Report `analysis\hook-overlaps.md`. Exit 0 = no pair of a kind that clashes (two hooks owning one call, a mod replacing a method we hook). Run at intake, and for the whole pack when the mod list or one of our hooks changes.

#### copy-life-test.ps1

`tools\copy-life-test.ps1 [-Name <id>] [-Mods <dir> | -Instance <dir>] [-Worldgen <an older jar>] [-Memory 3G] [-NoBuild]`

What an overworld copy has of the overworld beyond its land (D-094; what it asks: `docs/guides/test-tools.md`, "What a copy has of the overworld beyond its land"): the same moments in the overworld, in a copy and in a copy with it all off. Report `analysis\worldgen\copy-life-<Name>.md`; exit 0 = all of it in the first two, none in the third. `-Worldgen` judges another build of `divine_worldgen` (the restart and the settings are then left out): to see it fail.

#### hooked-boot.ps1

`tools\hooked-boot.ps1 -Mods <dir> [-Also <jar patterns or jars>] [-Name <id>] [-Out <file>]`

**the hooked-mods boot** (D-053, D-057; `docs/guides/mod-intake.md`, step 5b): finds the classes of other mods our hooks go into and the jars of `-Mods` holding them (through `tools\hook-scan.ps1 -Targets`), copies those jars, what they need and what `-Also` names to `.cache\hooked-boot\`, and boots them with our mods under Mixin's injection count, every changed class exported. Report `analysis\hooked-boot.md`. Exit 0 = the boot reached "Done", the count stayed on, and every hooked class a server uses was loaded (so our hooks were counted in it); client-only hooks and classes no jar holds are listed as not checked. Run when a mod our code hooks enters the pack or is updated, and when one of our hooks into another mod changes.

### Running the game

#### server.ps1

`tools\server.ps1 [-Pack <dir> | -ModsFrom <dir> [-ExcludeJars ...] [-KeepStructureTuning]] [-ConfigFrom <instance>] [-ExtraMods <jar>...] [-ExtraConfig <file>...] [-Datapacks <dir>...] [-Commands ...] [-KeepRunning] [-Rcon <cmd> [-RconTimeoutSec <s>]] [-Stop] [-Name <id>] [-Difficulty normal] [-JvmArgs <options>] [-NoHookCheck]`

Headless Forge test server synced from a pack with packwiz-installer (server side, incremental, stray jars removed), or from a raw jar folder plus an instance's configs (config, defaultconfigs, server half of kubejs, its world's serverconfig; its Structurify and Sparse Structures left out unless `-KeepStructureTuning`, T-20); dev-only jars on top, and test config files placed in `config\` before the world first generates (a mod's per-world `NAME-server.toml` in `defaultconfigs\`, which Forge copies into a new world), and test datapacks placed in the world's `datapacks\` before its first start (`-Datapacks`: their structures and other world-generation entries exist from then, which a `/reload` can't add); boot, RCON commands, stop, report (exit 0 = PASS). Fixed seed `divine`; ports 25566 / RCON 25576. Starts the game with Mixin's injection count on (D-053: a hook of ours that expected to apply and didn't stops the boot; when another mod's own hook fails the count, as ModernFix's does in the old instance, the tool says so and boots again without it; `-NoHookCheck` leaves it off); `-JvmArgs`: other Java options (`-Dmixin.debug.export=true`)

#### client-test.ps1

`tools\client-test.ps1 -Name <id> [-ModsFrom <dir>] [-ExtraMods <jar>...] [-ExtraConfig <file>...] -Script <json> [-Timeout 600] [-Memory 4G] [-Keep [-NewWorld]] [-LaunchOnly] [-JvmArgs <options>] [-NoHookCheck] [-NoClouds]`

**automated client test** (`docs/guides/test-tools.md`): starts the installed Forge client by itself (offline player "DivineTest", its own game folder `.cache\client\<id>\`, never the owner's dev client), and the dev-only mod `divine_tools` (its test kit) drives it from a script: new world, server commands, JEI contents, screenshots, frame times, expectations. Opens a game window on this PC. Exit 0 = every expectation held. Scripts live in `tests\client\`. Starts the game with Mixin's injection count on, as the test server does (D-053)

### What a player can get

#### absence-test.ps1

`tools\absence-test.ps1 -Instance <dir> (-Design <yaml> | -Lock <mods>) [-Name <id>] [-Label <id>] [-Stage <id>] [-Worlds rules,yardstick,norules] [-Merchants <mobs>] [-Reload] [-BeforeOnly] [-MapLevels] [-StageJar <jar>] [-UnlocksJar <jar>] [-WorldgenJar <jar>]`

**step 4 test** (`docs/guides/test-tools.md`): the test player rolls every loot table, kills every mob, raises villagers, meets merchants and asks the enchanting table, in a world with the rules (before and after the stage opens), one without the locked mods installed and one with no rules; `tools/Absence.java` compares them (nothing locked before the stage; as much and the same things as without the mods; after the stage, as with no rules) and writes `analysis\core\<Name>-<Label>.md`. Exit 0 = PASS.

#### datapack-mod-test.ps1

`tools\datapack-mod-test.ps1 [-Mods <dir>] [-Name <id>] [-NoBuild] [-OurJars <dir>] [-Memory 3G]`

Whether locking a mod locks all it brings, whatever name its things carry, and keeps its commands from running (D-105). It makes a tiny datapack in a mod file of its own, puts it behind a stage and asks the game itself: scores, `/locate`, what the test player's game shows. `-Mods`: real ones beside it (the old instance's Ultris; Towns and Towers with Cristel Lib), which it also asks for their own. `-OurJars`: an older set of our jars, to see it fail. About a minute; exit code 0 = everything as expected.

#### advancements-test.ps1

`tools\advancements-test.ps1 (-Instance <dir> | -Mods <dir>) (-Design <yaml> | -Lock <mods>) [-Name <id>] [-UnlocksJar <jar>] [-NoBuild] [-Memory 5G]`

**a locked mod shows nothing in the advancements** (step 8, D-103; `docs/guides/test-tools.md`): what the test player's game would show on joining, with every advancement of every mod and of Minecraft's own earned while the mods are locked, after leaving and joining, after `/reload`, with every stage open and with all locked again; and what each moment cost. Report `analysis\core\advancements-<Name>.md`. Exit 0 = as expected. `-UnlocksJar`: another build of `divine_unlocks` (an older one must fail).

#### loot-test.ps1

`tools\loot-test.ps1 [-Design <yaml>] [-Name <id>] [-Instance <dir>] [-Rolls 500] [-Kills 30] [-CheckOnly]`

**loot by stage test** (`docs/guides/test-tools.md`): a design's `loot:` sections on a vanilla server with our mods only (or an instance's mods and settings, `-Instance`); the test player rolls the tables and kills the mobs they change with no rules, with no stage open, after each stage opens, with every stage locked again, reopened in the reverse order and after `/reload`, and every rule is checked against what came out (the stage opened last wins, D-044). Default design `docs\progression\test-design-loot.yaml`; report `analysis\core\loot-<Name>.md`. `-CheckOnly`: the last run's rolls against another design (the negative control `test-design-loot-wrong.yaml` must fail). Exit 0 = PASS.

#### strength-test.ps1

`tools\strength-test.ps1 [-Design <yaml>] [-Name <id>] [-Instance <dir>] [-ItemsOnly | -PowersOnly [-Items <pattern>] [-Mobs <pattern>]] [-NoRestart] [-CheckOnly] [-GeneratorOnly]`

**how strong mobs, items and the player are** (`divine_scaling`, step 5; `docs/guides/test-tools.md`): a design's `mobs:`, `items:`, `player:` and `world_age:` on a vanilla server with our mods only (or an instance's mods and settings, `-Instance`: a shorter way through, below); in each phase (no lines, the lines with no stage, each stage, all locked again, after a restart, all reopened in the reverse order, after `/reload`) every kind of living creature is spawned and its stats read as it joins and half a second later; `tools/StrengthTest.java` works out by itself what each should have. Also creatures that stay (through every stage, a portal and the restart), the Wither from blocks, a raid's count, from how far a husk notices a player, every kind fighting a villager for ten seconds, every item's stats and uses, a player who wears and hits with some, dies, joins again and steps out of the End, and single cases that no fight shows (a Totem of Undying, thorns, an effect that brings another). With `-Instance`: the overworld only, no phase with everything locked again, no restart, fights only with every stage open. `-ItemsOnly`: items and the player, without the creatures. `-PowersOnly`: the fights and every item with code of its own tried by a player, without the stats; with `-Items 'iceandfire:.*'` and `-Mobs 'cataclysm:.*'`, only those (some looked at again after a fix: 6 minutes with the old instance). First, a design with a mistake on every line must be refused, each with its reason (`-GeneratorOnly`: that alone, 2 s). Default design `docs\progression\test-design-strength.yaml`; report `analysis\scaling\strength-<Name>.md`. `-CheckOnly`: the last run against another design (the negative control `test-design-strength-lies.yaml` must fail). Exit 0 = PASS.

#### balance.ps1

`tools\balance.ps1 -Name <id> [-Instance <dir> | -Pack <dir>] [-Stages <yaml>] [-AnalyzeOnly] [-Resume] [-Skip <ids>]`

**balance toolkit** (`docs/guides/balance-toolkit.md`): leaves client-only mods out, boots with the configs and the probe (of `divine_tools`), dumps every mob's and item's stats, loot (simulated and real boss kills), recipes, spawns and arena-measured boss hits, then writes `analysis\balance\<id>\` (stats, boss loot and what it crafts into, difficulty curve). Survives mod crashes and server hangs (skips the culprit, resumes; `-Skip <ids>` up front). Raw dump in `.cache\balance\`.

### The land

#### rates-test.ps1

`tools\rates-test.ps1 [-Design <yaml>] [-Name <id>] [-Instance <dir>] [-ExtraMods <jar>...] [-Settle <s>] [-LandRadius 8] [-NetherRadius 5] [-StartsRadius 128] [-Copy <id>] [-StartsIn <dims>] [-WorldgenJar <jar>] [-CheckOnly]`

**rates by stage test** (`divine_worldgen`, step 6; `docs/guides/test-tools.md`): a design's `spawns:`, `structures:` and `features:` on a vanilla server with our mods only (or an instance's mods and settings, `-Instance`); in each phase (no rates, every stage open with no rates, the rates with no stage, each stage, all locked again, all reopened in the reverse order, after `/reload`) a dump of what is in force and fresh land surveyed (the overworld and the Nether in full, structure starts in a large square); `tools/RatesTest.java` works every rate out again from the design and checks the spawn lists exactly, the rates the mod reports, what the rates did, what came out in the land, and the log. Default design `docs\progression\test-design-rates.yaml`; report `analysis\worldgen\rates-<Name>.md`. `-CheckOnly`: the last run against another design (the negative control `test-design-rates-wrong.yaml` must fail). `-ExtraMods`: a mod added to vanilla or the instance (Chaos Persists); `-Settle S`: the land counted S seconds after it is made, once a mod's own generator has decorated it, and the kinds of that generator and every hook into it checked (D-049; design `test-design-chaos-knobs.yaml`). `-Copy <id>`: an overworld copy allowing no mod, its structures checked as the overworld's; `-StartsIn <dims>`: more dimensions checked so (D-079; design `test-design-catchall.yaml`); `-WorldgenJar`: another build of `divine_worldgen` (an older one: the negative control). Every report ends with the sets holding several structures. Exit 0 = PASS.

#### worldgen-test.ps1

`tools\worldgen-test.ps1 [-Instance <dir> | -Pack <dir>] [-Lock <mods>] [-Radius 16] [-Compare [-Biome <id>] [-Distance <n>] [-Fresh]] [-SpawnArea] [-Structures <ids>] [-Copies [-Allow <mods>] [-BiomeMod <mods>]] [-Terrain [-TerrainMods <mods>]] [-Dimension <id>]`

Test `divine_worldgen` (D-022): locks the mods, surveys fresh land, unlocks, surveys again, then a no-rules baseline; counts structures, blocks and mobs by mod, the ids refused, and the time the checks cost. Summary in `analysis\worldgen\<name>.md`. `-Compare` tests spawns: the same land in four fresh worlds (no rules, check after the pick, filter before the pick, mods uninstalled), with the exact spawn list of every biome; finished worlds are saved and reused. Summary in `analysis\worldgen\<name>-spawn-compare.md`. `-SpawnArea` checks a brand-new world's spawn area (generated while the server starts): the locks in place from the first boot vs no rules. Summary in `analysis\worldgen\<name>-spawn-area.md`. `-Structures <ids>`: hidden from `/locate` while locked, refused at their spot, found and generated in new land after the unlock. Summary in `analysis\worldgen\<name>-structures.md`. `-Copies`: three overworld copies (allowing nothing, `-Allow`, and the TerraBlender biome mod `-BiomeMod`) surveyed against the overworld on the same land, plus structures and biomes located in them. Summary in `analysis\worldgen\<name>-copies.md`. `-Terrain`: a copy per worldgen mod in `-TerrainMods` (default Terralith, Tectonic, Environmental, Galosphere), a vanilla copy, and the main overworld blacklisting them; checks what each dimension's terrain mentions and which biomes it can have, finds each mod's biomes in its copy, and checks the vanilla structures YUNG's mods switch off, Tectonic's monument depth and its snow line (also as a structure being built sees it) (the instance's Structurify overrides are emptied for it). Summary in `analysis\worldgen\<name>-terrain.md`.

#### nether-copies-test.ps1, nether-copies-stages.ps1

`tools\nether-copies-test.ps1 [-Before <an older divine_worldgen jar>] [-Memory 4G]` · `tools\nether-copies-stages.ps1 [-Memory 4G]`

Copies of the Nether (D-112), our mods only. The first asks the same of the real Nether, of a copy on the same seed and of a copy with every behaviour off: what spawns, the nearest fortress and bastion, lava, a piglin, a bed, a respawn anchor, a nether portal; with `-Before` it also compares an overworld copy and the normal Nether, block by block, with what the older build made. The second opens and closes a stage of `docs/progression/test-design-nether-copies.yaml` and asks both for a mob that waits, a spawn weight, a fortress, quartz in new land and a piglin's health. Reports `analysis\worldgen\nether-behaviour.md` and `nether-stages.md`; exit 0 = all as expected. `tools\nether-copies-keepout.ps1 -Mod <id> -ModsFrom <a folder with it and what it needs>`: a mod with biomes of its own in the normal Nether that leaves it out, in a copy that allows nothing and in one that allows it. `tools\nether-copies-playtest.ps1 -ModsFrom <dir> [-Settings <json>] [-Seed <seed>] [-Against <dir> -Same copy,plenty] [-KeepFirst] [-Jar <an older build>]`: the normal Nether and overworld, with mods installed that they leave out, against a world without them, block by block; the world without them is made twice, and what differs there is the measure; and what each copy holds. `-Against`: the world to compare with has these mods and the same settings (the set without BCLib and its mods), and the copies named in `-Same` are compared too.

#### worldgen-1to1.ps1

`tools\worldgen-1to1.ps1 [-Of minecraft:the_nether] [-Instance <dir> -Mods <id> -Jars <patterns>] [-ExtraConfig <file>...] [-Name <id>]`

Is a copy allowing one worldgen mod the same world, block for block, as that mod's own overworld on the same seed? Of the overworld, or with `-Of` of the Nether; without `-Mods`, a plain copy. Two fresh worlds with only that mod and our mods (`divine_patches` included): its own world (snapshots); then the same again (how much the game differs from itself), the copy, and a copy on another seed, which must be told apart. `-ExtraConfig`: settings files for both (a fix switched off). Summary in `analysis\worldgen\<Name>-<mod>.md` (`onetoone-<mod>.md` by default)

#### worldgen-compat.ps1

`tools\worldgen-compat.ps1 -Instance <dir> [-Mods <ids> | -Tier <n>] [-Name <id>] [-Settle 30] [-Redo] [-MatrixOnly]`

Does `divine_worldgen` handle a world-generation mod it has no code for? Each mod alone, with what it needs, on the fixed seed, in three fresh worlds: its own overworld; an overworld that leaves it out beside a copy that allows it (the copy against the first world, the overworld against a world without mods); and the mod locked, then unlocked. Results in `.cache\worldgen\<Name>\<mod>.json`, the table in `analysis\worldgen\compat-matrix.md`. `-Redo` runs mods again that have a result, `-MatrixOnly` only rewrites the table. The plan it carries out: `docs/archive/worldgen-compat-test-plan.md`.

#### pairs-test.ps1

`tools\pairs-test.ps1 [-Mods <dir> | -Instance <dir>] [-Name <id>] [-Allow <mods>] [-Lock <mods>] [-Radius 8] [-JvmArgs <options>]`

**paired-hooks test** (`divine_worldgen`, C-06; `docs/guides/test-tools.md`): a jar folder on vanilla or an instance's mods, two overworld copies and a locked mod; fresh land in the overworld and each copy, more after the stage opens; then `/divineworldgen pairs` must show every hook pair's starts equal to its ends and nothing left open on any thread; last, notes planted on purpose must show (the negative control). Report `analysis\worldgen\pairs-<Name>.md`. Exit 0 = PASS.

### Searches, maps and compasses

#### search-test.ps1

`tools\search-test.ps1 [-Name <id>] [-Design <yaml>] [-Jars <folder>] [-ExtraMods <jar>...] [-InstantSec 5]`

**the search test** (D-080, D-081; `docs/guides/test-tools.md`): vanilla with our mods, YUNG's Better Mineshafts and a copy, design `docs\progression\test-design-search.yaml`. Timed searches: a far search through land never made (its place, its time and the empty region files it left, with `divine_patches`' fix on and off); structures that can't exist answered at once (at 0 and never placed; vanilla's mineshaft where Better Mineshafts switches it off); found where they can be (in the copy, what a stage brings in, one placed before a stage set it to 0); the same after a restart. `-Jars`: an older build's jars (the negative control). Report `analysis\worldgen\search-<Name>.md`. Exit 0 = PASS.

#### background-search-test.ps1

`tools\background-search-test.ps1 [-Name <id>] [-Instance <dir>] [-Jars <folder>] [-AsyncLocator <jar>] [-Memory 4G] [-OnOnly] [-Searches 16] [-Land 14]`

**the background search test** (D-081, D-082; `docs/guides/test-tools.md`): vanilla (or `-Instance`'s mods) with our mods, the test kit and Async Locator, design `docs\progression\test-design-search.yaml`, datapack `tests\background-search\divinetest`, the structure tables' witness on. World A (`divine_patches`' fixes on, Async Locator's settings as the pack sets them): a loot table's name kept, an eye of ender kept in the Nether, no map trade for what can't exist, maps copied mid-search (a hopper, `/loot`) filled when met, no two threads inside the structure tables while new land is made, the server stopping in time while searches run and wait (the test kit holds Async Locator's thread, `testkit holdsearches`, so the step's maps are still waiting at the stop), maps left waiting by the stop filled after the restart when a chest is opened or a trade made. World B (the switches off, Async Locator's own settings): each fault must show. World C (every fix on but the stop; a Nether fortress map's search, "nothing" at once in the overworld, held until the server has stopped): its answer, handed back on Async Locator's thread, is left alone, the map saved whole and answered after the restart. Report `analysis\worldgen\background-<Name>.md`. Exit 0 = PASS.

#### finders-test.ps1

`tools\finders-test.ps1 [-Name <id>] [-Instance <dir>] [-With <jars>] [-Jars <folder>] [-StopAfter 20] [-SearchMinutes 20] [-Memory 3G] [-Setup <commands>] [-OnOnly]`

**the finders test** (D-083; `docs/guides/test-tools.md`; on the old instance: `-StopAfter 180 -Memory 4500M` and `-Setup` with the commands that open its own Nether gate, given in that document): vanilla (or `-Instance`'s mods) with our mods, the test kit, Async Locator and both compasses, design `docs\progression\test-design-finders-reach.yaml`, datapacks `tests\finders\divinefinders` and `tests\finders\divinefinderstest` (a structure never placed, a dimension whose biome map lists a biome it never gives) in the world before its first start. World A (the fixes on): each compass's list in three dimensions holds only what that dimension can hold right now; what can't exist answered at once; the reach against its own control (the same searches without the design's `reach:` part, then with it after `divineworldgen reload`); searches that can never succeed ended by the safety stop, said in the log; a stage opening sends the list again and brings the mansion in; "search for next", a second search, the player's own stop and the compass taken away each end a search on its thread (`testkit threads`); the server stopped while a compass searches and a map's picture still waits (the worker threads held, `testkit holdworkers`), the map whole after the restart and the compass searching again; an overworld copy allowing no mod (the compasses' lists and searches, `/locate` and a treasure map there); and since D-084 the compasses' own faults fixed: two players' searches begun in the same tick (a search per compass), a player leaving and joining and compasses made to say "Searching" (a search begun again), the dimension noted in the compass, and the chest Async Locator fills told that it changed (the world saved while the stand-in waits, `testkit holdsearches`, `testkit unsaved X Z watch`). World B (`divine_patches`' eleven switches for this work off): the same answers and the same map pictures, colour for colour (`testkit map`), and each fault shown (the server thread's time; the first player's search ended; a compass left saying "Searching"; the chest's chunk never marked); a compass on the server thread keeps its own limit. What the player sees of a find in another dimension is the client's: `tests\client\compass-dimension.json`. `-Jars`: an older build (the negative control of `divine_worldgen`'s part). Report `analysis\worldgen\finders-test-<Name>.md`. Exit 0 = PASS.

#### finders-measure.ps1

`tools\finders-measure.ps1 [-Name <id>] [-Instance <dir>] [-With <jars>] [-Without <patterns>] -Parts land|finders [-Jars <folder>] [-Memory 3G] [-SearchMinutes 40]`

**the finders, measured** (D-083; `docs/guides/test-tools.md`); it judges nothing. `land`: fresh land far from everything, a square of structure starts only and a square of whole chunks, each timed inside the game's chunk making, every structure start counted by id (with and without a mod: `-With`, `-Without`). `finders` (a run of its own): vanilla or an instance's mods with Async Locator and both compasses, design `docs\progression\test-design-finders.yaml`, datapack `tests\finders\divinefinders`; treasure maps to a near, a middling and a far structure, a cartographer's map trade, each compass's right-click, Explorer's Compass for three structures and one that can't exist, Nature's Compass for three biomes and one the dimension doesn't have; for each its time, where it pointed, and the server's ticks while it ran (the test kit's `testkit ticks`: the longest, those over 55 ms, the server thread's time in each kind of search work). First an idle stretch and a `/locate` on the server thread on purpose, which the watch must show as one long tick, named (its control). `-Jars`: our mods from a folder (the build before a change, the build after). Report `analysis\worldgen\finders-<Name>.md`.

### Biome values (parked, D-066)

#### biome-test.ps1

`tools\biome-test.ps1 [-Name <id>] [-Instance <dir>] [-Jars <patterns or paths>] [-Late <patterns>] [-Design <yaml> [-DesignB <yaml>]] [-Dimensions <ids>] [-Half 16000] [-Step 64] [-FarHalf 32000] [-FarStep 128] [-Land 6 [-LandAt 'x z']] [-PlacesPerKind 2] [-MaxPlaces 24] [-PlaceRadius 2] [-CopiesFrom <json>] [-LocateStructures <dimension=structure>...] [-UnstableMaps <ids>] [-ExtraConfig <file>...] [-CheckOnly]`

**biome values** (`divine_worldgen`, D-058, D-061 to D-063; `docs/guides/test-tools.md`): a design's wishes (never, times, land, only, heirs) edited into the dimensions' lists, TerraBlender's regions, BCLib's chances and Blueprint's slices when a world is made. An instance's mods with its settings, or only `-Jars`. Every phase is a server start: `a` (a new world with `-Design`), `kept` (the same world with `-DesignB` in the pack: nothing may change), `b` (a new world with `-DesignB`), `none` (a new world with every list as the pack makes it: the yardstick and the negative control), `early`/`late` (`-Late`: a world made without some jars, started with them). In each: the record, two map squares (around 0 0 and around 100000 100000), what the edit did (`biomes plan`, with places where the land changed), ties at the ground; in `a` and `none` real land at the places design A changed (`biomes landties`), `/locate` for the biomes the design names and `-LocateStructures`, timed, with the biome the land holds where it points (`biomes at`), whole chunks timed. `tools/BiomeTest.java` judges every claim in the world with the design and again in `none`, where it must fail. Report `analysis\worldgen\biomes-<Name>.md` and a picture per dimension. `-CheckOnly -Design <wrong>`: the negative control. Exit 0 = PASS.

#### biome-client.ps1

`tools\biome-client.ps1 -Run <biome-test run> [-RunsFrom <dir>] [-Phase a|none] [-PerKind 1] [-MaxPlaces 10] [-Portal <copy>] [-Memory 4G]`

**the client test of biome values** (T-31): from a biome-test run's plan, a client script (`tests\client\biome-lists-<Run>-<Phase>.json`) run with that run's mods and the phase's settings: each changed place seen from above and near the ground (spectator, clouds off), the biome at the ground checked, the searches for what the design takes out; `-Portal`: the copy's portal built, lit and walked through both ways. Exit 0 = every expectation held; look at the screenshots.

#### BiomeCompare.java

`java tools/BiomeCompare.java <dimension folder A> <dimension folder B> [examples]`

Do two saved worlds hold the same biomes? Every chunk fully made in both, compared cell by cell (4 x 4 x 4 blocks) by biome name; the most common differences listed. Exit 0 = every cell the same. Made to prove that biome values switched off leave every biome as a world without our mods has it (D-066)
