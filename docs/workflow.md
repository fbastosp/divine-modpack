# How we work

## Roles
- **Francisco (owner, creative director):** vision, progression design, the feel of the game, final say on every decision, playtesting.
- **Claude (lead developer, plus some creative direction):** research (mod code, data, configs), implementation (pack, configs, KubeJS, custom mods), automated testing, documentation. Claude also analyses each proposed mod (what it adds, code quality, bugs) and proposes where and how it fits the progression. The owner decides (D-013).

## Where each thing lives (one source of truth each)
| Thing | Lives in | Notes |
|---|---|---|
| What ships: mods, versions, configs, scripts | `pack/` | instances and servers are built from it |
| Our own mods | `mods-src/` | Forge MDK projects |
| The map of all the docs | `docs/README.md` | where each kind of information goes |
| Vision | `docs/vision.md` | the owner's pitch, verbatim |
| Principles | `docs/principles.md` | every philosophy of the pack in one place; the yardstick for every choice |
| How we build and test | `docs/engineering.md` | rules learned, each with what taught it |
| Decisions | `docs/decisions.md` | append-only log, with an index by topic |
| Mod list, and why each mod earns its place | `docs/modlist.md` | |
| Progression design (the spec) | `docs/progression/` | `progression.yaml` plus a generated map (D-014) |
| Each system of ours: status, design, documents | `docs/systems/<name>/` | status page first (`README.md`); `core/`, `worldgen/` |
| Which tool owns which job | `docs/systems/core/tech-options.md` | (D-015) |
| How a new mod gets evaluated | `docs/guides/mod-intake.md` | reports go in `docs/mods/` |
| Work queue | `docs/backlog.md` | open work only |
| Finished work, experiments, measurements | `docs/history/` | a worklog per round |
| How to use our tools | `docs/guides/` | test tools, balance toolkit, mod intake |

## The loop (every piece of work)
1. **Brief.** You say what you want, in chat, on Miro, or as a backlog line. Vague is fine.
2. **Research.** I read the relevant mods' code, data and configs and come back with what's possible and the options.
3. **Decide.** You pick. I log it in `decisions.md`.
4. **Build.** I change `pack/` or `mods-src/` in small steps.
5. **Verify.** Automated server boot test, the test player and the automated client test (`docs/guides/test-tools.md`), on the large pack where cost matters (`docs/engineering.md`), plus targeted checks (`/locate`, spawning the boss, data dumps).
6. **Playtest.** I sync the dev client; you open the Minecraft Launcher, pick **Divine (Dev)** and press Play.
7. **Feedback.** Tell me in chat (or on Miro). I turn it into backlog items.
8. **Snapshot.** A git commit with a clear message; milestones get a tag.
9. **Record.** At the end of a step or round: the system's status page, the worklog in `docs/history/`, new decisions, principles and working rules (`docs/README.md`, "Keeping the docs").

## Milestones
- **M0: Workspace and toolchain** (in progress).
- **M1: Foundation.** Performance, fixes, utility, libraries and dev tooling, with no content mods. Stable on server and client, with a measured FPS/RAM baseline. Tagged `v0.1.0-foundation`.
- **M2: Progression framework.** Import the Miro design; build the gating primitives (stages; dimension, structure, spawn and item gates; quest skeleton) and test them with placeholder content.
- **M3: Act I content.** The first content batch, integrated.
- **M4 onward:** Acts II and III, custom mods (structure progression, alternate dimension), ports, balancing, polish, release.

## Rules of thumb
- Foundation first; content only goes on a stable base.
- Add mods in batches of at most 10, boot-test each batch, one batch per commit.
- Least code first: config → datapack → KubeJS → custom mod.
- Every mod justifies itself against `vision.md`, or it goes.
- I propose; you decide. Design questions are never settled silently.

## Sessions
- Start Claude Code **inside this folder** so it loads `CLAUDE.md` automatically:
  `cd "$HOME\Documents\Minecraft Project\Divine"` then `claude`.
- Say "continue" and I pick up from `docs/backlog.md`, or give the goal for the session.
- At the end I report what changed, how it was verified, and what to playtest.

## Access map (what Claude can reach)
| Source | How | Status |
|---|---|---|
| This folder (docs, pack, tools) | direct | ready |
| Mod jars: content, data, code | `tools\scan.ps1`, `tools\decompile.ps1`, public repos | ready |
| Old notes, Notion export, old instance | `docs/reference/`, `../Eyes of Divine (Copy)` (read-only) | ready |
| Mod downloads (Modrinth, CurseForge) | packwiz, via `tools\pw.ps1` | ready (D-003) |
| Headless test server | `tools\server.ps1`, synced from the pack | ready (D-007) |
| Mod evaluation | `tools\intake.ps1` (`docs/guides/mod-intake.md`) | ready |
| Dev client | Minecraft Launcher profile "Divine (Dev)", synced by `tools\sync-client.ps1` | ready (D-017) |
| Miro board | Miro connector, for a one-time import | loads on the next Claude Code start, then retired (D-012) |
| Notion | n/a | retired (D-011) |
| Claude.ai project chats | not reachable from here | paste or export what matters into `docs/reference/` |
| Backup and remote | GitHub CLI, public repo `divine-modpack` | waiting on your one-time sign-in (D-018) |
