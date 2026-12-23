# Long runs (over about ten minutes)

Each of these cost hours before it was known. The stories: `docs/archive/2026-12-23-rules-with-their-stories.md`, by number.

- **Start it as a background task,** so that you are told when it ends, however it ends. Never detached with a "finished" file that only a clean end writes: a run died in its second start and nobody noticed for two hours (T-27).
- **Watch it:** each phase, any failure, no Java running, nothing written for ten minutes. Point the watch at that run's own folder and its own server's log, and check its first event: one that took "the newest log" was set off by an old server (T-27, T-33).
- **"Nothing written" means look now,** not at the next result. The PC may have slept: the tools keep it awake while they run, but not on battery. `Get-WinEvent` with Kernel-Power and Power-Troubleshooter tells (T-35).
- **Memory.** Claude Code stops a run when the PC runs low. Numbers that have worked here: a server on a small set 3 GB; on the old instance 4.5 to 5 GB; a client on a small set 3 GB; the client with the old instance's mods 6 GB, with nothing else open (T-09, T-35).
- **Disk.** A test server keeps its own copy of the mods and its world: 0.3 GB on a small set, 1.3 GB on the old instance, up to 5.6 GB after a rates test. Remove those of finished runs from `.cache\servers\`, except the ones whose world a tool reuses (`worldgen-test.ps1 -Compare`) (T-39).
- **To keep working meanwhile,** run it from the second checkout: every tool builds our mods from the folder it sits in, so a chain started in the folder being edited picks up half-written code at its next test. It is a git worktree in `.cache\wt` (`git worktree add --detach .cache\wt <commit>`) with links (`mklink /J`) to `.cache\toolchain`, `gradle-home`, `servers`, `packwiz` and `client`. Its run folders are under `.cache\wt\.cache\`; copy the reports back and commit them from the main checkout. Take a link away with `rmdir` on the link, never by deleting the folder that holds it: that would empty the shared one (T-21).
- **A chain of runs** catches a set that stops, and stops its server. Every server is stopped when its test ends: one left behind holds the ports, and the next seven boots once looked hung because of it (T-19).
- **Tell the owner** what is running and for about how long, and again when that changes.
