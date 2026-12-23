# Modpack principles: how a professional modpack engineer works, for our pack

> **Status:** current, a reference always taken into account and weighed below the code principles (D-071) · **Updated:** 2026-12-18
> **Scope:** the principles a professional modpack builder works by, drawn from every video and short of Lucas Willuweit's YouTube channel "Modpack Engineer" (28 videos and 3 shorts, read in full on 2026-12-18), organized for our pack: performance and memory, crashes and diagnosis, choosing mods, settings, world generation, balance and progression, servers and players, measuring, and keeping a pack healthy through updates. Each principle has the rule, why (his video and the moment, linked), how to check it on our pack, and how it meets what we already have. Then the tools he uses, the mods he praises or warns against, and where his advice agrees with, adds to or conflicts with ours.
> **Read when:** choosing or evaluating a mod (with `mod-intake.md`), planning or measuring performance (roadmap P2 to P4), designing the progression (P5), preparing a release or an update (P6).
> **Decisions:** D-071 (how this guide is used), D-072 to D-075 and D-077 (the owner's answers to its questions), D-076 (its proposals approved, in the backlog); section 16. **Related:** `vision.md` (what the pack must be), the S-, E-, T-, R- rules (`workflow.md`, "Where each rule lives"), `code-principles.md` (C-##: how our own code is written), `mod-intake.md`; the notes video by video, with every timestamp: `docs/archive/2026-12-18-modpack-principles.md`.

## 1. In short
In everyday words, what the principles below say:

1. **Find the real cost; don't guess.** A heavy pack is usually slow because of a handful of mods, not because of how many mods it has. He finds them by watching the running game with measuring tools, then fixes or removes exactly those.
2. **Every mod costs one of three things:** memory and loading time (every block, item, model and recipe it adds is built at each start and kept in memory), the server's time (the world must update 20 times a second), or the screen's time (every frame). Decoration and "variant" mods are the usual heaviest in memory; world generation mods the usual slowest on the server.
3. **The frame counter lies.** Smooth play is the world keeping up (the server's ticks), even frame times, and how it feels when you move, not the highest number on the counter.
4. **Optimization mods are mods too.** They can clash with each other and break content; sometimes the fix is removing one.
5. **When something breaks, the name at the top of the crash report is often a witness, not the culprit.** Reproduce it yourself, try the simple causes first, separate the client from the server and the pack from the world, and test a prediction before believing an explanation.
6. **Don't stop at the main menu.** Test what a player does: a new world, the inventory, the recipe viewer, the other dimensions, leaving and joining again.
7. **Choose mods by what they do for the player, against what they cost.** Big mods with their own add-ons are safer than many small unknown ones; community add-ons of big mods are the usual trouble; one mod per job.
8. **World generation is usually the slowest part.** More processor threads don't fix it; doing less work does, as long as the world that comes out is the same.
9. **Progression:** every stage should change what the player can do; nothing should force a detour into a system the player doesn't care about; what was built early should stay useful; no early power spike; where mods repeat the same material, decide which belongs (for us case by case, D-075). A progression is proven only by playing it.
10. **Heavy packs belong on a dedicated server,** and the hardware that matters is the players', not the developer's.
11. **Updates are risky:** newer isn't always compatible, libraries hide inside other mods' files, and a world remembers what was in it.
12. **Say honestly what works and what doesn't,** with the conditions of every number.

## 2. How to use this guide
- **How it is used (D-071):** always taken into account, weighed below the code principles, since it comes from one person's experience and is more subjective. Consult it whenever its topics come up (a mod's intake, a performance pass, the progression design, a release or an update), and say in the report which principles were used; where it disagrees with a decision, a rule of `workflow.md` or the code principles, those win (section 15); nothing is blocked by it.
- Each principle has a stable number (`MP-01`...), so intake reports, plans and reviews can name it, and four parts: **Rule** (one or two lines), **Why** (his video and the moment: `v15 6:47` is video 15 at 6:47, linked; the list of videos is in section 3), **Check** (how to check it on our pack; a check that needs a tool or a step we don't have yet is marked *(to build)*: all were approved by the owner and are in the backlog with their phase, D-076), **Meets ours** (agrees, adds or conflicts, naming our rule or decision).
- **The source's limits.** This is one practitioner's experience of commissioned repairs and builds. His numbers are observations in one pack on his own laptop, often while recording, and he says so ("not a controlled benchmark", "no magic percentage"); his later videos are scripted and edited with an AI's help; he sells modpack services and hosting, which some advice touches. Where he gives an opinion without a measurement, the guide says so. His mod verdicts are leads for our intake, never verdicts (S-04: we read a mod's code ourselves).
- His packs are mostly large kitchen-sink and tech packs on Forge, NeoForge and Fabric, built for clients who play together on servers. Ours is an adventure pack on Forge 1.20.1 whose gating is done by our own mods: what he says about gating and progression is adapted, not copied.

## 3. The source
The channel `https://www.youtube.com/@lucaswme`, read 2026-12-18 in the owner's Chrome: every video's transcript in full, its description, the pictures where he points at something on screen, and his pinned comments and replies. He has built commissioned modpacks since 2020 (by his account over 1,000, through Fiverr and Contra). No public written guide of his exists; his website is a sales page, and his course is in a paid community, out of scope.

| # | Video | Main topics |
|---|---|---|
| [v1](https://www.youtube.com/watch?v=2msGw-1vVZE) | Can I Make 500 Minecraft Mods Work for 10 Players? (2025-11-24) | building from a client's list; a world-generation benchmark; recording overhead |
| [v2](https://www.youtube.com/watch?v=7aOufA2zwcs) | I Saved a Client's 15-Year-Old Minecraft World (2025-11-24) | pack apart from world; Distant Horizons and Dynmap; pre-generation; memory set aside versus used |
| [v3](https://www.youtube.com/watch?v=CTmzTckhjzU) | Can I Fix a 396-Mod Minecraft Pack in 2 Hours? (2025-12-10) | known troublemakers; a feature profile with a flight recording; Every Compat's memory |
| [v4](https://www.youtube.com/watch?v=-3uwU8YgLKk) | I Charged $150 for a 700-Mod Minecraft Nightmare (2025-12-12) | connection failures; halving; rebuilding around what the client wants |
| [v5](https://www.youtube.com/watch?v=t-gsWJu4Qek) | 526 Mods, 50% Less RAM (2025-12-22) | mob caps; memory from registrations; overpowered items removed by script |
| [v6](https://www.youtube.com/watch?v=vlaf8F-og38) | Minecraft Loaded. The Content Was Missing. (2026-02-01) | Fabric or Forge for big packs; datapacks with assets |
| [v7](https://www.youtube.com/watch?v=12IXpogukl8) | I Built a Pirate Minecraft Modpack for a Client (2026-02-14) | choosing world generation by measuring; a visual feature cut; quests that teach |
| [v8](https://www.youtube.com/watch?v=E3dwhLoxcuU) | A Client Paid Me $750 to Fix His Minecraft Modpack (2026-10-06) | dependencies first; client and server apart; shaders against Distant Horizons; startup time; priced features; quest books |
| [v9](https://www.youtube.com/watch?v=quT-AtaoKTE) | 462 Mods. One Minecraft Pack That Wouldn't Load. (2026-10-14) | version pins; Distant Horizons' threads; honest results |
| [v10](https://www.youtube.com/watch?v=JsM5KG_oWSc) | I Saved a 30GB Minecraft World From Lag (2026-10-17) | before and after on one machine; an optimization mod that broke the game |
| [v11](https://www.youtube.com/watch?v=8IwPWbBmI50) | Were Minecraft Modpacks Actually Better Before? (2026-10-21) | **progression design:** detours, power too early, chores, stages that change what you can do |
| [v12](https://www.youtube.com/watch?v=5-bQBEHs3bU) | I Was Paid $250 to Fix This RAM-Hungry Minecraft Modpack (2026-10-24) | a startup report of models per mod; server and client are two tests; choosing what stays |
| [v13](https://www.youtube.com/watch?v=SulHpRsi5LE) | I Was Hired to Fix a Minecraft Modpack That Kept Crashing (2026-10-30) | a launch is not a test; frames that lie; limits documented |
| [v14](https://www.youtube.com/watch?v=OXFksIRnTMw) | 90 Minutes of Fixing Broken Minecraft Modpacks (2026-10-31) | a compilation of v2, v3, v4, v5, v8, v9, v10; nothing new |
| [v15](https://www.youtube.com/watch?v=RuAO7OPamgs) | I Was Paid $200 to Fix This Unplayable Minecraft Modpack (2026-11-04) | **his method:** follow the wait, test a prediction, an A/B test, less work with the same result |
| [v16](https://www.youtube.com/watch?v=RBKoDZ094xw) | Why Great Minecraft Mods Can Make Bad Modpacks (2026-11-07) | **progression design:** one source per material, eras, shortcuts, quest books, testing by playing |
| [v17](https://www.youtube.com/watch?v=XhYR6RcGAko) | Minecraft 1.7.10 Got Modern While I Wasn't Looking (2026-11-10) | old versions; frames against latency |
| [v18](https://www.youtube.com/watch?v=azy9LeFO25k) | I Was Paid to Build a Minecraft 1.7.10 Modpack (2026-11-11) | don't stop at the main menu; two optimizations that clash; a client mod that broke a server |
| [v19](https://www.youtube.com/watch?v=qlguvaeWhTU) | I Was Paid $450 to Fix This Unplayable Minecraft Modpack (2026-11-14) | **a pack's own slow world generation fixed without changing what it makes;** chunks a second against ticks a second |
| [v20](https://www.youtube.com/watch?v=ug1GW4BbkRQ) | I Was Paid to Fix This My Little Pony Minecraft Modpack (2026-11-20) | where it crashes is not why; a registry entry found with a small tool; quests as a place to start |
| [v21](https://www.youtube.com/watch?v=Nj-cYmEVZig) | The Best Minecraft Mods That Never Came Back (2026-11-23) | licences; a base mod's add-ons stop with it |
| [v22](https://www.youtube.com/watch?v=o3dPebBMkwk) | I Was Paid $250 to Save a 500-Hour Minecraft World (2026-11-24) | see the bug yourself first; a backup; updates in an old world |
| [v23](https://www.youtube.com/watch?v=895B8wAP_Ls) | I Was Paid to Fix a Create Modpack That Ate 17 GB of RAM (2026-12-01) | **a heavy pack on a 2019 laptop like the owner's;** a pretty world or a fast one; frame-time percentiles |
| [v24](https://www.youtube.com/watch?v=_lxOsT-h7Mo) | Minecraft Can Finally Render Forever (2026-12-02) | a far view computed from the seed; server and client must compute the same world |
| [v25](https://www.youtube.com/watch?v=UyFHIdPa9Ls) | Recording Minecraft Was Killing My FPS (2026-12-05) | the measuring tool must not distort the measure |
| [v26](https://www.youtube.com/watch?v=eFW660YkvfA) | I Was Paid to Fix a 600-Mod Server That Ate 23 GB of RAM (2026-12-08) | a pack he built and maintains, grown by its owner; a memory rule; testing versions; background threads |
| [v27](https://www.youtube.com/watch?v=uWNbYfi9RLU) | I Was Paid to Fix a Modpack Even an RTX 5090 Couldn't Run (2026-12-10) | models; numbers that lie; an update that cost 100 frames |
| [v28](https://www.youtube.com/watch?v=AJjKnv0rbtY) | The Most Disgusting Mods I Find in Every Modpack (2026-12-17) | **his summary:** the mods he finds first in a broken pack, what each costs, how he keeps them |
| S1 to S3 | three shorts (2026-12-11 to 13) | clips of v10, v13, v21 |

Sources he cites himself (in v28's description): Every Compat's own page (not recommended for packs over 300 mods), DecoCraft's page (4 GB for it alone), Handcrafted 3.0.2's changelog (furniture as ordinary block models), C2ME's world-generation benchmark with Tectonic and Terralith.

## 4. Performance and memory

### MP-01 · Find the cost by measuring the running pack; never guess, never remove at random
**Rule.** Before removing or changing anything for performance, watch the running game with measuring tools (what uses the CPU, which thread waits, what fills memory, where each start spends its time) and act on the exact mods they show; a mod isn't blamed because it sounds expensive or once caused trouble.

**Why.** He finds the exact mods instead of guessing [v1 6:38](https://www.youtube.com/watch?v=2msGw-1vVZE&t=398s); he looks at what the game spends time on "instead of just changing things because they sounded expensive" [v18 2:57](https://www.youtube.com/watch?v=azy9LeFO25k&t=177s); a mod he remembered as a past culprit still had to be proved [v13 5:19](https://www.youtube.com/watch?v=SulHpRsi5LE&t=319s); removing mods at random wasn't an option where a world depended on them [v10 0:33](https://www.youtube.com/watch?v=JsM5KG_oWSc&t=33s).

**Check.** P2's baseline is taken with tools that name mods (section 13): a sampling profiler, a flight recording (`/jfr`) and a startup report; every removal or patch cites the measurement that justified it.

**Meets ours.** Agrees with S-02 (understand before testing), C-24 and T-02 (measure, on the large pack), E-06 (treat the cause). Adds: our measuring so far is of our own code (our cost commands); this applies it to the whole pack.

### MP-02 · Every mod costs memory and loading, the server's tick, or the client's frame: know which, and how much
**Rule.** For each mod, establish which of the three budgets it spends: what it registers and loads (blocks, items, models, textures, recipes: memory and start time), what it does on the server (the world has 50 ms per tick, 20 ticks a second), and what it does every frame on the client.

**Why.** His "kitchen": even single player is two programs; the server must finish each tick in 50 ms or the world slows while the frame rate stays high [v28 1:36](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=96s); everything registered is built before play and kept in memory [v28 2:20](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=140s); garbage collection pauses are the stutter [v28 2:35](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=155s); every mod costs one of the three [v28 2:43](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=163s).

**Check.** Every intake report has a cost line in three parts (`mod-intake.md`, since D-076). *(to build)* Its numbers: registrations from the atlas and a startup report; server time from a profiler or a flight recording on the test server; client time from the client test's frame times.

**Meets ours.** Adds to S-04 ("performance first: what it does every tick, per chunk, per spawn"), which doesn't yet name what a mod registers as a cost of its own; agrees with C-23.

### MP-03 · What mods register is the memory: weigh variant and decoration mods by their models
**Rule.** Count what each mod registers (blocks, items, models, recipes) and read a startup report's models per mod before admitting it. Mods that multiply what is already there (a variant of every wood for every mod, block palettes, furniture sets) are the usual heaviest; settings that build models only when they're seen don't remove their cost, since the blocks, textures and recipes stay.

**Why.** Every Compat in one pack: 19,089 blocks, 36% of a 300-mod pack, each modelled and its recipes built at every start; its own page advises against packs over 300 mods; ModernFix's dynamic resources don't help [v28 2:57](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=177s), [v28 4:14](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=254s); hundreds of thousands of recipes and 2 to 4 GB more [v3 13:25](https://www.youtube.com/watch?v=CTmzTckhjzU&t=805s). Handcrafted on top of the model report in three paid cases; DecoCraft's page asks 4 GB for it alone; Chipped adds 11,000 blocks [v28 5:07](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=307s), [v28 6:04](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=364s). 551,908 models down to about 122,000 by removing three mods of 380 [v27 5:54](https://www.youtube.com/watch?v=uWNbYfi9RLU&t=354s); 15 GB down to 5 [v12 3:54](https://www.youtube.com/watch?v=5-bQBEHs3bU&t=234s). Check the version before blaming: Handcrafted 3.0 rebuilt its furniture as ordinary block models [v28 6:46](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=406s).

**Check.** *(to build)* The atlas (`tools\scan.ps1`) extended to count each jar's block states, models and recipes; the Loading Profiler (dev-only, section 13) on the large pack names the jars that fill the model stage.

**Meets ours.** Agrees with "No bloat" (`vision.md`, part 1: "excessive blocks, biomes, items" that add "noise without adding substance"); adds a number to judge it by.

### MP-04 · Set a memory budget; read the memory the game uses, not what it was given; more memory is not a cure
**Rule.** A pack has a memory target, measured as the Java heap in use after a collection, with headroom for loading; when a pack runs out, find what fills the memory instead of raising the limit.

**Why.** His targets: under 6 GB for most packs, 6 to 7 for 600 to 700 mods [v5 1:42](https://www.youtube.com/watch?v=t-gsWJu4Qek&t=102s); 6 to 8 GB at most for multiplayer and about 10 for single player, since memory also costs bandwidth, storage and loading [v12 9:39](https://www.youtube.com/watch?v=5-bQBEHs3bU&t=579s); "If it's not using less than 12 gigs, it's not playable" [v26 10:09](https://www.youtube.com/watch?v=eFW660YkvfA&t=609s). Headroom for loading and for caches growing as players explore: 10 GB rather than 8 [v12 15:21](https://www.youtube.com/watch?v=5-bQBEHs3bU&t=921s). More memory "can make your game runs slower" [v27 1:32](https://www.youtube.com/watch?v=uWNbYfi9RLU&t=92s): a bigger warehouse doesn't make the cleaners faster [v28 19:22](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=1162s). Memory set aside isn't memory used: a host showed 27 GB, the game used about 7 [v2 24:24](https://www.youtube.com/watch?v=7aOufA2zwcs&t=1464s). Windows and other programs need memory too [v27 3:54](https://www.youtube.com/watch?v=uWNbYfi9RLU&t=234s).

**Check.** P2 measures the heap after collection at start, after joining and after an hour of play on the large pack, on the owner's PC (16 GB in all).

**Meets ours.** Adds a budget, set by the owner (D-073, D-077): single player on his own PC, given about 8 GB of memory and running comfortably within it.

### MP-05 · The garbage collector and Java's options are rarely where the gain is
**Rule.** Keep Java's default collector and options unless a measured stutter is traced to collection; reduce the garbage instead (what mods allocate and register).

**Why.** Asked about collectors, he uses the default and finds that changing Java's options "almost never" makes a big difference (his reply under v12); a popular tip, Shenandoah for Distant Horizons, measured worse: seconds longer to load, some things slower [v26 14:48](https://www.youtube.com/watch?v=eFW660YkvfA&t=888s); stutter is collection pauses, more mess means more stops [v28 2:35](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=155s). Two things disagree: his v5 credits "the right flags" for part of a gain [v5 2:12](https://www.youtube.com/watch?v=t-gsWJu4Qek&t=132s), and Distant Horizons recommends a concurrent collector in its own warnings [v9 6:23](https://www.youtube.com/watch?v=quT-AtaoKTE&t=383s).

**Check.** P2: another collector is tried only when a flight recording shows collection pauses behind a stutter, and measured both ways.

**Meets ours.** Agrees with C-25 (nothing allocated per call on hot paths) and our tools' default (G1 on Java 17).

### MP-06 · Frames are not the world, and counters lie
**Rule.** Judge the server by its ticks (20 a second keeps up; the time each tick takes), the client by frame times (average, 95th and 99th percentile, worst frame) and by how moving and turning feel; distrust a counter that frame generation, an upscaler, or a shader that quietly switched itself off can inflate.

**Why.** A good frame rate "doesn't prove that the world is actually running" [v15 5:04](https://www.youtube.com/watch?v=RuAO7OPamgs&t=304s); generation at 120 chunks a second while the server ran 14 ticks a second [v19 9:20](https://www.youtube.com/watch?v=qlguvaeWhTU&t=560s); frame generation showed 100 frames that felt like 20 [v13 5:41](https://www.youtube.com/watch?v=SulHpRsi5LE&t=341s), [v13 7:26](https://www.youtube.com/watch?v=SulHpRsi5LE&t=446s), [S2 0:17](https://www.youtube.com/watch?v=NkQX1Trkf6I&t=17s); 445 frames because the shader had switched itself off [v27 9:03](https://www.youtube.com/watch?v=uWNbYfi9RLU&t=543s); "this says 80 FPS, but it's like 40" [v27 15:26](https://www.youtube.com/watch?v=uWNbYfi9RLU&t=926s); the counter rises while the game still pauses when you move [v18 3:39](https://www.youtube.com/watch?v=azy9LeFO25k&t=219s). His own frame tool reports percentiles and the worst frame [v23 23:49](https://www.youtube.com/watch?v=895B8wAP_Ls&t=1429s).

**Check.** *(to build)* Our client tests already set a limit on the longest frame (T-05); they would add the 95th and 99th percentiles; server tests report ticks a second and milliseconds per tick under a set load.

**Meets ours.** Agrees with T-04 and T-05; adds the percentiles and the server's tick. The owner's target is an average of 60 frames a second at the least, with the dips measured and reported beside it (D-073, D-077).

### MP-07 · An optimization mod is still a mod: through the full intake, with a measured benefit
**Rule.** Every performance mod goes through the same intake as content, is checked against the other performance mods for changing the same code, and stays only if a measurement shows it pays.

**Why.** "An optimization mod is still a mod": when two rewrite the same line of the game, one wins or neither does [v28 8:27](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=507s); Smooth Chunk Save cut trees in half in pack after pack [v12 11:45](https://www.youtube.com/watch?v=5-bQBEHs3bU&t=705s), [v28 7:22](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=442s); a Create "FPS optimizer" broke item registration [v10 4:20](https://www.youtube.com/watch?v=JsM5KG_oWSc&t=260s); two performance mods changing the same renderer crashed [v18 4:24](https://www.youtube.com/watch?v=azy9LeFO25k&t=264s); ImmediatelyFast and a chunk-saving mod "usually" cause issues in his experience [v23 5:14](https://www.youtube.com/watch?v=895B8wAP_Ls&t=314s); extra rendering mods made little difference [v3 16:24](https://www.youtube.com/watch?v=CTmzTckhjzU&t=984s); "optimization mods don't do miracles" [v19 3:10](https://www.youtube.com/watch?v=qlguvaeWhTU&t=190s); "removing the optimization is the optimization" [v12 12:40](https://www.youtube.com/watch?v=5-bQBEHs3bU&t=760s).

**Check.** *(to build)* P2: an intake report for each performance mod; the overlap scan (`tools\hook-scan.ps1`) run over the performance mods together, not only against ours; each one's benefit measured with and without it on the large pack.

**Meets ours.** Agrees with S-04, C-17 and C-19 (hooks that clash), and C-26's "a cache that doesn't save time is removed", applied to a whole mod; adds the scan among the performance mods themselves.

### MP-08 · Price every visual extra; expensive ones off by default
**Rule.** Far view (Distant Horizons), shaders, animation, particle and physics mods are measured on the target hardware, set to their light settings, and either kept with their cost written down or left optional and off.

**Why.** Distant Horizons is "a second world generation running next to yours on the same CPU", part of the problem in 12 of his 16 videos with it [v28 13:31](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=811s); with it, normal render distance about 8 [v8 2:04](https://www.youtube.com/watch?v=E3dwhLoxcuU&t=124s), fewer threads and a lower runtime ratio [v9 5:54](https://www.youtube.com/watch?v=quT-AtaoKTE&t=354s), always low impact [v23 18:50](https://www.youtube.com/watch?v=895B8wAP_Ls&t=1130s), fewer workers [v27 10:48](https://www.youtube.com/watch?v=uWNbYfi9RLU&t=648s); its background threads kept running with the game paused [v26 16:31](https://www.youtube.com/watch?v=eFW660YkvfA&t=991s). A physics mod cut for its frames [v7 4:15](https://www.youtube.com/watch?v=12IXpogukl8&t=255s); Fresh Animations kept only as the client's priced choice [v8 7:43](https://www.youtube.com/watch?v=E3dwhLoxcuU&t=463s); Particle Rain and an animations mod removed after measuring [v20 8:22](https://www.youtube.com/watch?v=ug1GW4BbkRQ&t=502s), [v19 15:16](https://www.youtube.com/watch?v=qlguvaeWhTU&t=916s); shaders off by default, a lighter visual mod instead [v18 6:56](https://www.youtube.com/watch?v=azy9LeFO25k&t=416s); light shaders on a weak GPU [v23 25:06](https://www.youtube.com/watch?v=895B8wAP_Ls&t=1506s); on an older quad-core he wouldn't use Distant Horizons at all (his reply under v26).

**Check.** P4: each visual mod measured against P2's baseline on the target PC (frame percentiles, CPU), its light preset recorded in the pack.

**Meets ours.** Agrees with the roadmap's P4 ("on a weak PC these cost the most") and D-069 (optimization first, on low-end PCs). Distant Horizons and shaders probably won't be used; the owner may try whether they're worth it (backlog, P4).

## 5. Crashes and diagnosis

### MP-09 · See it break on your own machine first, on a copy, with a baseline
**Rule.** Before changing anything, reproduce the problem on our machine, take a baseline (start time, memory, ticks, frames), and work on a copy of any world.

**Why.** "Before fixing anything, I need to see the bug on my own PC" [v22 1:24](https://www.youtube.com/watch?v=o3dPebBMkwk&t=84s); "never touch anything before you see it break with your own eyes" [v23 0:54](https://www.youtube.com/watch?v=895B8wAP_Ls&t=54s); his own update mistake was caught because he worked on a backup [v22 3:16](https://www.youtube.com/watch?v=o3dPebBMkwk&t=196s).

**Check.** Already our way (the test tools); a world the owner plays is copied before any test on it (P6, an update tried on a world being played).

**Meets ours.** Agrees with T-07 (a baseline), T-08 (the test first), T-15.

### MP-10 · The simple causes first, one change at a time; default settings are a test
**Rule.** Try the obvious first (settings, defaults, a fresh world, restarting a misbehaving machine), change one thing at a time, and use a return to default settings to tell a settings problem from a deeper one.

**Why.** "Always try to be dumb first" [v2 10:37](https://www.youtube.com/watch?v=7aOufA2zwcs&t=637s); the obvious settings first, and when they change nothing, stop blaming them [v8 4:11](https://www.youtube.com/watch?v=E3dwhLoxcuU&t=251s); a problem that survives default settings is a different problem [v13 3:50](https://www.youtube.com/watch?v=SulHpRsi5LE&t=230s); suspects tested one at a time [v22 4:51](https://www.youtube.com/watch?v=o3dPebBMkwk&t=291s); a misbehaving PC restarted before judging [v3 12:47](https://www.youtube.com/watch?v=CTmzTckhjzU&t=767s).

**Check.** Our reports: each change tested alone, its result stated.

**Meets ours.** Agrees with E-06; adds the default-settings test.

### MP-11 · The name in a crash report is a witness, not always the culprit
**Rule.** A crash names the code that was running, often a library, a threading mod or vanilla code. Find the first incompatible part (what broke before the mod that complained); when the report says where but not what, inspect the game's state just before the crash.

**Why.** The name on top of a crash report is "usually a witness and not always the killer" [v28 19:15](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=1155s); C2ME blamed for other mods' crashes [v2 18:56](https://www.youtube.com/watch?v=7aOufA2zwcs&t=1136s), [v26 4:13](https://www.youtube.com/watch?v=eFW660YkvfA&t=253s); is the name in the log the cause, "or is just the first thing complaining?" [v15 1:35](https://www.youtube.com/watch?v=RuAO7OPamgs&t=95s); a crash in vanilla's math library caused by one invalid registry entry from another mod, found with a small diagnostic tool [v20 3:38](https://www.youtube.com/watch?v=ug1GW4BbkRQ&t=218s), [v20 5:05](https://www.youtube.com/watch?v=ug1GW4BbkRQ&t=305s); removing a library to stop an error removes everything that depends on it: "you've removed the patient" [v15 2:14](https://www.youtube.com/watch?v=RuAO7OPamgs&t=134s).

**Check.** Our report on a crash names the first incompatible part and how it was found, not only the top of the stack.

**Meets ours.** Agrees with E-06 and S-02.

### MP-12 · Follow the wait, and test a prediction; a convincing story is not a fix
**Rule.** When the game stalls, find what the stopped work was waiting for (which chunk, which structure, which search), say what a test should show if the explanation is right, and keep going until the measurement moves, not only until the story is plausible.

**Why.** A waiting thread says progress stopped, not why: follow the work [v15 6:47](https://www.youtube.com/watch?v=RuAO7OPamgs&t=407s); "what test would change if this explanation were actually right?" [v15 13:58](https://www.youtube.com/watch?v=RuAO7OPamgs&t=838s); give an AI agent a concrete event (which chunk, which structure) rather than the biggest number [v15 14:20](https://www.youtube.com/watch?v=RuAO7OPamgs&t=860s); searches gone, slowdown still there: keep investigating [v15 18:19](https://www.youtube.com/watch?v=RuAO7OPamgs&t=1099s); "now I have a mechanism, a test, and a result" [v15 21:25](https://www.youtube.com/watch?v=RuAO7OPamgs&t=1285s).

**Check.** Our reports state the prediction and the measurement that confirmed it.

**Meets ours.** Agrees with T-15 (see a test fail before trusting its pass), T-18, R-04; adds the prediction as a step of diagnosis.

### MP-13 · Separate the problems before solving them: client from server, pack from world
**Rule.** Run the server apart from the client (a dedicated server beside the game) and the pack on a fresh world before the real one, so each problem is seen alone.

**Why.** A fresh world first, so what remains is the world's own [v2 11:09](https://www.youtube.com/watch?v=7aOufA2zwcs&t=669s), [v10 0:41](https://www.youtube.com/watch?v=JsM5KG_oWSc&t=41s); client and server apart, not "the same soup of problems" [v19 3:43](https://www.youtube.com/watch?v=qlguvaeWhTU&t=223s); the server work moved off his laptop: 140 frames instead of a saturated CPU [v8 3:02](https://www.youtube.com/watch?v=E3dwhLoxcuU&t=182s); a server that starts proves nothing about the client, and the reverse [v12 7:49](https://www.youtube.com/watch?v=5-bQBEHs3bU&t=469s); a crash with nothing in the logs isolated on a separate server [v20 5:55](https://www.youtube.com/watch?v=ug1GW4BbkRQ&t=355s).

**Check.** *(to build)* P2 measures the same pack in single player and as a dedicated server with a client joining; our server and client test tools already run apart.

**Meets ours.** Agrees with T-07 and T-29 (controls); adds the client and server split as a standard step.

### MP-14 · Don't stop at the main menu: test what a player does
**Rule.** A pack is tested by playing it: a new world, the inventory and the recipe viewer, each dimension, leaving and joining again, a client on a dedicated server.

**Why.** "This is why I don't stop at the main menu" [v18 1:46](https://www.youtube.com/watch?v=azy9LeFO25k&t=106s); a launch is not a test: open the menus, travel between dimensions, leave, come back, relog [v13 1:15](https://www.youtube.com/watch?v=SulHpRsi5LE&t=75s); leaving and joining again crashed every time [v13 4:48](https://www.youtube.com/watch?v=SulHpRsi5LE&t=288s); he always visits the Nether and the End [v4 17:30](https://www.youtube.com/watch?v=-3uwU8YgLKk&t=1050s); the recipe viewer opened to check it doesn't crash [v4 15:45](https://www.youtube.com/watch?v=-3uwU8YgLKk&t=945s).

**Check.** *(to build)* Our client tests already script such steps; rejoining and each dimension become part of the standard client test at intake (step 7).

**Meets ours.** Agrees with T-04 and T-31 (the game itself, not only the plan).

### MP-15 · A mod whose errors say nothing is a risk; halving the mod list is the last resort
**Rule.** Prefer mods whose failures name their source; when one doesn't, the culprit is found by halving the list (libraries kept), which is slow on a big pack.

**Why.** A mod that swallows an exception leaves only guessing; a well-written one crashes or reports, and Forge's packet debugging then names it [v4 9:06](https://www.youtube.com/watch?v=-3uwU8YgLKk&t=546s), [v4 11:24](https://www.youtube.com/watch?v=-3uwU8YgLKk&t=684s); Fabric's errors often name only obfuscated classes, one reason he prefers Forge for big packs: "you don't want silence" [v6 2:40](https://www.youtube.com/watch?v=vlaf8F-og38&t=160s), [v6 4:14](https://www.youtube.com/watch?v=vlaf8F-og38&t=254s); halving 40 mods at a time finds a culprit in 10 to 15 starts with 300 mods, not with 700 slow-loading ones [v4 10:08](https://www.youtube.com/watch?v=-3uwU8YgLKk&t=608s).

**Check.** Intake's code checklist: exceptions caught and dropped without a word are a red flag, as C-32 is for our code.

**Meets ours.** Agrees with C-32 applied to other mods' code. Fabric mods through Sinytra Connector stay part of the pack ("Every kind of mod is covered", `vision.md` part 2) and are judged one by one; given a choice of similar value, the Forge-native mod is preferred (D-074).

## 6. Choosing mods

### MP-16 · The selection matters more than the count
**Rule.** Judge each mod by what it does for the player against what it costs (MP-02). A mod count says little: most of a modern pack's files are libraries and fixes, and one mod can cost more than a hundred others.

**Why.** More mods isn't by itself less performance [v1 6:08](https://www.youtube.com/watch?v=2msGw-1vVZE&t=368s); "the selection of mods you have matter more than the amount" [v26 19:43](https://www.youtube.com/watch?v=eFW660YkvfA&t=1183s); three mods of 380 held most of the models: "mod counts were never the issue" [v27 6:37](https://www.youtube.com/watch?v=uWNbYfi9RLU&t=397s); a modern pack's files are mostly libraries, APIs, fixes, performance mods and tools [v16 7:50](https://www.youtube.com/watch?v=RBKoDZ094xw&t=470s); ten decoration mods add thousands of blocks and no feature [v16 8:45](https://www.youtube.com/watch?v=RBKoDZ094xw&t=525s).

**Check.** Each intake report states the mod's job for the player and its cost.

**Meets ours.** Agrees with "Every mod earns its place" and "No bloat" (`vision.md`).

### MP-17 · Big mods with their own add-ons; be wary of add-on swarms and of many small unknown mods
**Rule.** Prefer core mods with their own add-ons over many unrelated small mods; treat community add-ons of a big mod (combat systems, spell systems) as the usual source of trouble; know that when a base mod stops being updated, every add-on built on it stops too.

**Why.** "Core mods and their add-ons instead of throwing random garbage", so everything feels connected [v4 14:38](https://www.youtube.com/watch?v=-3uwU8YgLKk&t=878s); small mods from small developers "never work together that well" [v1 8:29](https://www.youtube.com/watch?v=2msGw-1vVZE&t=509s); Epic Fight's add-ons and patches make the combination fail (20 to 30 hours for him to boot one and run it on a server); Iron's Spells is heading the same way; mostly community add-ons by people who don't know how to make proper add-ons [v28 15:03](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=903s), [v26 2:33](https://www.youtube.com/watch?v=eFW660YkvfA&t=153s); when BuildCraft stopped, its add-ons stopped, as Create's would [v21 8:28](https://www.youtube.com/watch?v=Nj-cYmEVZig&t=508s).

**Check.** Intake: whether the mod is an add-on, of what, by whom, and how well the base is kept up.

**Meets ours.** Not a rule against small mods: S-01 still searches them out and "A mod the owner likes is made to fit" stands; each mod is judged on its own, and given a choice of similar value the better-kept one is preferred (D-074).

### MP-18 · Check the side, and boot a dedicated server
**Rule.** For every mod: which side it belongs on, and whether a dedicated server boots and a client joins it with the mod installed; a client-only mod on a server, or a server mod loading client code, is removed or fixed.

**Why.** A dinosaur mod that never worked on a server [v1 1:28](https://www.youtube.com/watch?v=2msGw-1vVZE&t=88s); a client-side mod crashed the server [v3 7:30](https://www.youtube.com/watch?v=CTmzTckhjzU&t=450s); many mods crash on a server, "even mods that were supposed to work" [v5 3:36](https://www.youtube.com/watch?v=t-gsWJu4Qek&t=216s); a particles and sounds mod loaded on the server and crashed Create [v26 3:01](https://www.youtube.com/watch?v=eFW660YkvfA&t=181s); a raw-mouse mod broke the mouse on a server [v18 6:26](https://www.youtube.com/watch?v=azy9LeFO25k&t=386s); add-ons that work only on the client stop a server booting [v26 2:49](https://www.youtube.com/watch?v=eFW660YkvfA&t=169s).

**Check.** Already in our intake: `java tools/Sides.java` and the server boot test (step 5); *(to build)* step 7 adds a client joining a dedicated server.

**Meets ours.** Agrees (intake steps 5 and 7; C-01 for our own code).

### MP-19 · Know who made it and what its licence allows
**Rule.** Take a mod from its author; an unofficial port is a different mod with its own review; the licence says whether we may patch it, and whether a fixed version could ever be shipped.

**Why.** "Official and unofficial are not the same mod"; "check who actually made it" [v28 11:07](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=667s); an unofficial Alex's Caves port made 68,921 biome queries per call [v15 19:30](https://www.youtube.com/watch?v=RuAO7OPamgs&t=1170s); whether a dead mod comes back depends on its licence and its author, not on its quality [v21 10:49](https://www.youtube.com/watch?v=Nj-cYmEVZig&t=649s); a public pack can't easily carry private patches (they need CurseForge's review) [v23 7:48](https://www.youtube.com/watch?v=895B8wAP_Ls&t=468s); optimized versions of popular packs can't be published, for licence reasons (his reply under v26).

**Check.** Intake, part 1 (upkeep and source): the author, official or port, whose add-on it is, the licence and what it permits (since D-076).

**Meets ours.** Agrees with intake part 1, D-046 (a licence that forbids patches stops our fixes), `CLAUDE.md` ("What can't be taken back").

### MP-20 · One mod per job; resolve overlaps when a mod comes in
**Rule.** When two mods do the same job (furniture, block palettes, recipe viewers, tool and armour lines, machines), give each a distinct job, or keep one; don't invent recipes to justify keeping a mod.

**Why.** With two other furniture mods already in, the heaviest two went [v12 10:19](https://www.youtube.com/watch?v=5-bQBEHs3bU&t=619s); Chipped and Rechiseled: one kept [v23 12:15](https://www.youtube.com/watch?v=895B8wAP_Ls&t=735s); two recipe viewers broke the start [v13 1:06](https://www.youtube.com/watch?v=SulHpRsi5LE&t=66s); FastLoad removed because other mods did the same [v3 8:45](https://www.youtube.com/watch?v=CTmzTckhjzU&t=525s); Mekanism beside Create makes Create pointless, so balance them or order them [v11 10:13](https://www.youtube.com/watch?v=8IwPWbBmI50&t=613s), [v16 24:34](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1474s); he won't "invent another 20 recipes just to justify keeping up a mod" [v16 25:39](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1539s); many tool and armour lines reduced to Tinkers' Construct [v16 25:46](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1546s).

**Check.** Intake's "overlaps and conflicts" (already a section of the report) judged when the mod comes in, with the owner's choice.

**Meets ours.** Agrees with the roadmap's prompt 19 (overlaps) and "Integration over addition"; adds: judged at intake, not only over the whole pack in P6.

### MP-21 · What the owner wants is fixed or its limit declared, never dropped quietly; costs are written down for him to decide
**Rule.** A wanted feature that breaks gets a fix or an honest limit, not a silent removal; an optional feature's cost is documented, so the trade-off is the owner's.

**Why.** "Don't use shaders" isn't a professional fix when shaders are in the brief: fix it or give "an honest technical limitation" [v8 3:37](https://www.youtube.com/watch?v=E3dwhLoxcuU&t=217s); document the cost and let the client decide, not "pretend that every optional feature is actually free" [v8 7:43](https://www.youtube.com/watch?v=E3dwhLoxcuU&t=463s); the client's slow mod was his design, so its code was fixed instead [v19 5:28](https://www.youtube.com/watch?v=qlguvaeWhTU&t=328s); he advised cutting 30 mods, the owner cut 13: "it's his server and his community" [v26 13:18](https://www.youtube.com/watch?v=eFW660YkvfA&t=798s); removing the pretty world would be "deleting the reason people actually download the pack" [v23 15:10](https://www.youtube.com/watch?v=895B8wAP_Ls&t=910s).

**Check.** Our reports say what was kept, at what cost, and what is the owner's choice.

**Meets ours.** Agrees with "A mod the owner likes is made to fit" (D-069), "Design belongs to the owner" (D-013) and R-02.

### MP-22 · Patch what carries weight, remove what doesn't, and count what a patch costs to keep
**Rule.** A mod the pack is built around gets a patch; a decorative or optional one that breaks is removed; every patch is a commitment to keep it working across the mod's versions.

**Why.** He patched Vampirism, an Apotheosis and EMI freeze, a GeckoLib crash, Eldritch End, a 3D-armour add-on and Tectonic's generation [v26 3:17](https://www.youtube.com/watch?v=eFW660YkvfA&t=197s), [v26 8:05](https://www.youtube.com/watch?v=eFW660YkvfA&t=485s), [v26 9:28](https://www.youtube.com/watch?v=eFW660YkvfA&t=568s), [v12 5:47](https://www.youtube.com/watch?v=5-bQBEHs3bU&t=347s), [v23 25:22](https://www.youtube.com/watch?v=895B8wAP_Ls&t=1522s); cosmetic mods that crash go [v23 7:44](https://www.youtube.com/watch?v=895B8wAP_Ls&t=464s); a fixed version of a broken mod would have been his to keep working: "I wasn't really looking for a secondary job" [v9 2:24](https://www.youtube.com/watch?v=quT-AtaoKTE&t=144s).

**Check.** Each fix in `divine_patches` names the mod version it was checked against (E-08, C-20) and has its row in `systems/README.md`; the intake report weighs a mod's needed patches against its value.

**Meets ours.** Agrees with D-046 (fixes in `divine_patches`, one switch each) and "A mod the owner likes is made to fit"; adds the count of what each patch costs to keep.

## 7. Settings

### MP-23 · Settings before removal: know each heavy mod's knobs
**Rule.** Before removing a mod for its cost, try its settings (threads, distances, presets, what it generates), and keep the light settings in the pack.

**Why.** Distant Horizons' threads, runtime ratio and low-impact preset [v9 5:54](https://www.youtube.com/watch?v=quT-AtaoKTE&t=354s), [v23 18:50](https://www.youtube.com/watch?v=895B8wAP_Ls&t=1130s); 8 chunks of normal render distance with a far view [v8 2:04](https://www.youtube.com/watch?v=E3dwhLoxcuU&t=124s), [v22 6:40](https://www.youtube.com/watch?v=o3dPebBMkwk&t=400s); a cave mod's setting that hid the far view [v9 5:38](https://www.youtube.com/watch?v=quT-AtaoKTE&t=338s); island spacing in a generator's settings [v7 2:08](https://www.youtube.com/watch?v=12IXpogukl8&t=128s); datapacks' textures loaded only with the pack loader's right setting [v6 5:26](https://www.youtube.com/watch?v=vlaf8F-og38&t=326s).

**Check.** Intake, part 8 (data and settings): the settings that change the mod's cost are listed; P2 measures them.

**Meets ours.** Agrees with "Least code first" (`CLAUDE.md`: a mod's config first).

### MP-24 · Tools only when used; dev-only mods never ship
**Rule.** Scripting mods with no scripts, editing tools, profilers and crash helpers stay out of the release; a scripting mod costs start time even when unused.

**Why.** CraftTweaker and KubeJS removed from a pack with no scripts, since they slow loading by registering everything [v23 11:57](https://www.youtube.com/watch?v=895B8wAP_Ls&t=717s), [v23 13:13](https://www.youtube.com/watch?v=895B8wAP_Ls&t=793s); WorldEdit has no place in a modpack [v23 13:29](https://www.youtube.com/watch?v=895B8wAP_Ls&t=809s); Crash Assistant slows his work and he removes it [v3 4:03](https://www.youtube.com/watch?v=CTmzTckhjzU&t=243s), [v28 8:53](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=533s) (a viewer keeps it while building and removes it at release: comments under v28); his loading profiler crashed games [v23 20:19](https://www.youtube.com/watch?v=895B8wAP_Ls&t=1219s), [v26 6:16](https://www.youtube.com/watch?v=eFW660YkvfA&t=376s).

**Check.** `modlist.md` keeps a list of testing-only tools, never in `pack/` (since D-076); KubeJS's start cost is measured in P2 once scripts exist.

**Meets ours.** Agrees with `divine_tools` (dev-only, never shipped); KubeJS stays our script tool by convention, with its cost measured.

## 8. World generation

### MP-25 · World generation is usually the slow part: benchmark it, fly it, profile it
**Rule.** Measure chunks generated per second on a server with a pre-generator, fly fast in spectator mode to see whether chunks keep up, and profile which features and structures take the time.

**Why.** In packs with terrain mods, "world generation is usually the slow part" [v28 11:15](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=675s); Chunky as a benchmark: 26 to 30 chunks a second is "terrible", 60 his floor with C2ME on that hardware [v1 11:06](https://www.youtube.com/watch?v=2msGw-1vVZE&t=666s); typical packs make 25 to 40, and 58 is fast enough to fly [v3 11:59](https://www.youtube.com/watch?v=CTmzTckhjzU&t=719s); flying in spectator shows whether something is well optimized [v9 3:05](https://www.youtube.com/watch?v=quT-AtaoKTE&t=185s); a flight recording with feature-placement events named the two worst mods [v3 10:59](https://www.youtube.com/watch?v=CTmzTckhjzU&t=659s).

**Check.** *(to build)* P2's baseline: chunks a second on the large pack (the overworld, the Nether, the End and each copy), and a feature profile (section 13).

**Meets ours.** Adds a benchmark to P2 (the backlog: "world generation speed: still unmeasured"); agrees with our world-generation tests, which time our own checks.

### MP-26 · More threads don't fix slow generation; doing less work does
**Rule.** Parallel generation doesn't cure code that repeats expensive work; the fix is to remember what repeats, skip what can't succeed, and stop work nobody sees.

**Why.** Terralith with Tectonic: about 40 chunks a second on 16 threads and still about 40 on 96 (C2ME's own benchmark) [v28 12:26](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=746s), [v28 13:16](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=796s); a structure check computed for every neighbour, then cached: 82.5 s of worker time down to 2.5 [v19 7:43](https://www.youtube.com/watch?v=qlguvaeWhTU&t=463s), [v19 12:37](https://www.youtube.com/watch?v=qlguvaeWhTU&t=757s); 11,000 grass placements that could never succeed avoided [v19 13:26](https://www.youtube.com/watch?v=qlguvaeWhTU&t=806s); features with empty target lists still making 114 attempts a chunk [v15 21:42](https://www.youtube.com/watch?v=RuAO7OPamgs&t=1302s); fake grass planted 4 km away [v27 10:57](https://www.youtube.com/watch?v=uWNbYfi9RLU&t=657s); "not always giving more threads equals more speed" [v28 14:49](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=889s); his server-side patch caching terrain noise: 9.5 times faster by his tests [v23 17:09](https://www.youtube.com/watch?v=895B8wAP_Ls&t=1029s).

**Check.** When P2 finds a slow world-generation mod: what its time goes on (a profile), and a fix in `divine_patches` (D-046) considered before removal.

**Meets ours.** Agrees with E-03 (work things out once and remember them), C-23 and C-25.

### MP-27 · A faster world must be the same world
**Rule.** An optimization of world generation is kept only if what generates is unchanged, checked against the original over many cases; a change in density, placement or shape is rejected.

**Why.** A faster fix that changed how densely structures appeared "changed the experience we were supposed to preserve", and was dropped [v19 10:56](https://www.youtube.com/watch?v=qlguvaeWhTU&t=656s); faster by stacking buildings or cutting them in half is no improvement [v19 8:18](https://www.youtube.com/watch?v=qlguvaeWhTU&t=498s); an optimized calculation compared with the original over millions of cases, no difference, so kept [v15 22:53](https://www.youtube.com/watch?v=RuAO7OPamgs&t=1373s); Smooth Chunk Save's trees cut in half [v28 7:22](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=442s).

**Check.** `tools\worldgen-1to1.ps1` compares worlds block for block on the same seed (with `-ExtraConfig`, the same world with one of our fixes switched off): every world-generation fix in `divine_patches` goes through it.

**Meets ours.** Agrees with T-16, T-25, T-36, T-38 and our block-for-block tool.

### MP-28 · Structure searches and maps are a hidden server cost
**Rule.** Whatever searches for structures on the server (map trades, treasure maps in loot, `/locate`, eyes of ender, and recipe-viewer add-ons that display such trades) is found and measured; a map has two costs, finding the place and drawing the biome preview around it.

**Why.** An add-on of JEI (not JEI itself) made real structure searches through its display of trades: 65 searches to 0 without it, in an A/B test on a restored world [v15 17:38](https://www.youtube.com/watch?v=RuAO7OPamgs&t=1058s); an async locator moved the search off the main thread but not the drawing of the map's preview; his patch skips the first preview, the marker stays [v15 9:13](https://www.youtube.com/watch?v=RuAO7OPamgs&t=553s), [v15 9:57](https://www.youtube.com/watch?v=RuAO7OPamgs&t=597s).

**Check.** P2's open problem, the structure search (backlog): include the map's drawing, and the recipe viewer's add-ons that show villager trades (JER, among the add-ons our gates must hold for, `vision.md` part 2, shows trades: to check whether its display makes the maps).

**Meets ours.** Matches T-12 (treasure maps search the world on every roll) and the open P2 problem; adds two causes.

### MP-29 · Pre-generate the world before players arrive
**Rule.** He pre-generates the world on the server before handing it over (10,000 blocks around spawn in the overworld), and on a busy server limits the far view to chunks that already exist.

**Why.** [v2 21:56](https://www.youtube.com/watch?v=7aOufA2zwcs&t=1316s), [v2 25:02](https://www.youtube.com/watch?v=7aOufA2zwcs&t=1502s); 15 players with an untargeted far view: "a recipe for disaster" [v23 17:50](https://www.youtube.com/watch?v=895B8wAP_Ls&t=1070s).

**Check.** Only a small area around spawn (D-072); its size set with P2's measurements.

**Meets ours.** It conflicted with "Things appear in new land" (`vision.md`, part 2) and the chunk eras (D-024): land generated in advance carries the stages open when it was made, so structures and ores of later stages would appear only beyond it. **Decided (D-072):** only a small area around spawn is pre-generated, early land anyway.

## 9. Balance and progression
From his two design videos (v11, v16) and his quest work (v7, v8, v20). His own taste is tech packs; the reasoning is general.

### MP-30 · Every stage changes what the player can do, and makes the next one wanted
**Rule.** A new stage brings new possibilities and a reason to use them; a stronger copy of what exists, or the same recipe with more ingredients, is not a stage; fewer choices early help only if those choices are worth exploring.

**Why.** "The new stage needs to change what you can actually do" [v11 11:01](https://www.youtube.com/watch?v=8IwPWbBmI50&t=661s); "new possibilities and the reason to use them" [v16 22:33](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1353s); locking everything away becomes frustrating [v11 11:07](https://www.youtube.com/watch?v=8IwPWbBmI50&t=667s); the aim is a player who looks at the next stage and wants it [v11 11:25](https://www.youtube.com/watch?v=8IwPWbBmI50&t=685s).

**Check.** P5 design sessions: for each stage, what the player can do that they couldn't before.

**Meets ours.** Agrees with the pitch ("intentional, exciting, and novel"; rarity "without becoming frustrating") and D-039 (later stages bring new, stronger items).

### MP-31 · No forced detours
**Rule.** The road to the next goal doesn't make the player finish a system they don't care about, or go through a mod once for one item and leave it; a link between systems is good when the system linked keeps being useful.

**Why.** When the next chapter forces another kind of play, "I stop looking forward to the reward" [v11 5:50](https://www.youtube.com/watch?v=8IwPWbBmI50&t=350s); demanding is fine, being sent to do what you don't want is not [v16 10:37](https://www.youtube.com/watch?v=RBKoDZ094xw&t=637s); one ingredient from another mod is good integration if that line keeps supplying, bad if you go once and leave [v16 18:42](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1122s), [v16 19:02](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1142s); the connection "has to make sense for the kind of game you're trying to build" [v11 8:20](https://www.youtube.com/watch?v=8IwPWbBmI50&t=500s).

**Check.** P5: for each link between questlines, what the player keeps using afterwards.

**Meets ours.** Agrees with "Adventure only" (no detour into magic or tech systems) and "Integration over addition"; a caution for the owner's linked questlines (section 15).

### MP-32 · What was built stays useful; rewards arrive when they're needed
**Rule.** A new stage doesn't make the player's earlier work worthless; what is built or earned early keeps a use; a convenience comes while its need is felt, not after.

**Why.** "Everything you build has to be used for something" [v16 12:52](https://www.youtube.com/watch?v=RBKoDZ094xw&t=772s); a new era mustn't make the old factory worthless [v16 22:46](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1366s); storage while the factory grows, not after the inventory pain [v11 9:44](https://www.youtube.com/watch?v=8IwPWbBmI50&t=584s).

**Check.** P5: for each stage, what of the earlier stages it still uses.

**Meets ours.** Agrees with D-039 (an existing item never changes; later stages bring new ones); adds the "still useful" test.

### MP-33 · No early power spike, no chores at the end
**Rule.** Strong gear and fast travel don't come early enough to make danger irrelevant; late goals pose new problems rather than grinding; an expensive recipe is judged by what the player does while paying for it.

**Why.** Flight from an early jetpack makes mobs irrelevant for the rest of the game [v11 6:41](https://www.youtube.com/watch?v=8IwPWbBmI50&t=401s); late goals as long lists of tasks that aren't challenging, and a million items isn't a million times more fun [v11 7:25](https://www.youtube.com/watch?v=8IwPWbBmI50&t=445s); "Minecraft is not an idle game" [v16 17:42](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1062s); overpowered gear removed by recipe at the client's request [v5 8:07](https://www.youtube.com/watch?v=t-gsWJu4Qek&t=487s).

**Check.** P5 and `divine_scaling`: the power curve by stage; prompt 17's list of items packs commonly gate.

**Meets ours.** Agrees with "Smooth, consistent difficulty" (`vision.md`, part 1: no sudden mid-game power spike) and D-039.

### MP-34 · One source per key material; shortcuts closed
**Rule.** Decide where each key material and each tool line comes from, and make the pack respect it: another mod's independent route is removed or given a different job. People take the easier route, so a bypass makes a system pointless.

**Why.** "I'm deciding where that material comes from", then the rest of the pack follows [v16 15:21](https://www.youtube.com/watch?v=RBKoDZ094xw&t=921s); a second source with no purpose goes [v16 14:52](https://www.youtube.com/watch?v=RBKoDZ094xw&t=892s); "people usually always take the easier route" [v16 24:58](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1498s); shortcuts make work pointless, so they're blocked or locked [v16 24:21](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1461s).

**Check.** P5, and P6's exploits and overlaps (prompt 19).

**Meets ours.** Agrees with D-033 (prevent, before the pick) for locks, and prompt 19 for shortcuts. **Not adopted as a rule (D-075):** his case is mostly tech packs; in ours, materials of the same name can belong to different tiers and rarities, so each repeat is judged case by case in the overlap check (prompt 19) and at intake, and making duplicates interchangeable is decided case by case.

### MP-35 · Hints give a place to start and one choice at a time
**Rule.** Guidance shows where to begin, presents the next step with its options and what each is good for, teaches the mods, and never demands that everything be finished; grouped by interest, not one bloated list.

**Why.** A quest book where everything looks equally important is "a book full of problems"; the research on choice overload is mixed, but choosing gets hard when options are complicated; offer two ways and what each is for, then the next thing [v16 19:49](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1189s), [v16 20:21](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1221s), [v16 20:54](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1254s); nobody should feel they must finish every quest first [v20 10:09](https://www.youtube.com/watch?v=ug1GW4BbkRQ&t=609s); quests that teach a mod [v7 5:52](https://www.youtube.com/watch?v=12IXpogukl8&t=352s); sections that say clearly what the player is supposed to do [v8 8:28](https://www.youtube.com/watch?v=E3dwhLoxcuU&t=508s).

**Check.** P1 and P5: the hint mod's content (roadmap, prompts 8a and 10).

**Meets ours.** Agrees with the intent of "Hints, not quests" and "The pack speaks for itself"; **conflicts** in form: he builds FTB Quests books, a separate quest screen the owner rejects (section 15).

### MP-36 · A progression is proven by playing it, and keeps the promise the pack makes
**Rule.** Recipes that load and dependencies that resolve don't prove a progression; a playthrough shows how long it takes, where players get stuck, and whether each unlock is worth it. A pack that promises one experience and pushes into another needs a reason the player understands.

**Why.** "A recipe loading correctly doesn't tell me which experience I've created" [v16 17:13](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1033s); his checks passed, but weren't a survival playthrough [v16 16:42](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1002s); a progression can "look brilliant on paper and feel very badly" [v11 12:21](https://www.youtube.com/watch?v=8IwPWbBmI50&t=741s); balancing big packs takes years [v16 26:25](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1585s); where did the direction change, was it intended, did the players understand it was coming [v16 27:21](https://www.youtube.com/watch?v=RBKoDZ094xw&t=1641s)?

**Check.** P5 and P6: playtests by the owner and his friends, with notes on time taken and where they got stuck.

**Meets ours.** Agrees with T-01 (the owner playtests for look and feel) and the roadmap's P5 and P6.

## 10. Servers and players

### MP-37 · Heavy packs belong on a dedicated server
**Rule.** A heavy pack is played on a dedicated server; single player, and single-player hosting for friends (Essential, E4MC), run the world inside one player's game, which a heavy pack overloads.

**Why.** Big packs are "not meant to be played on single player" [v5 3:06](https://www.youtube.com/watch?v=t-gsWJu4Qek&t=186s); single player runs its server in the same Java process as the game [v23 2:11](https://www.youtube.com/watch?v=895B8wAP_Ls&t=131s); fine for vanilla or a light pack, not past 200 mods [v28 18:07](https://www.youtube.com/watch?v=AJjKnv0rbtY&t=1087s).

**Check.** Both are measured (MP-13): the dedicated server the friends will play on, and single player on the owner's PC; P6 already lists a server with several players.

**Meets ours.** **Decided (D-073):** the friends play on a dedicated server the owner hosts (a machine with 32 GB and a powerful CPU, to be bought); single player on his current PC must still run well, as the proof that the pack is optimized.

### MP-38 · The hardware that counts is the players': cores and single-thread speed
**Rule.** Test on the target hardware's class; a developer's fast machine proves nothing for an old laptop; a laptop GPU is slower than the desktop one of the same name; world generation and a far view need cores and fast single-thread speed.

**Why.** "If it runs great on my machine, that means nothing for him"; single-thread speed matters most [v23 22:29](https://www.youtube.com/watch?v=895B8wAP_Ls&t=1349s); he optimized until it ran much better on his own machine, to leave room on the client's [v23 22:53](https://www.youtube.com/watch?v=895B8wAP_Ls&t=1373s); laptop GPUs about 30% slower [v23 24:48](https://www.youtube.com/watch?v=895B8wAP_Ls&t=1488s); hosts cap cores [v2 2:36](https://www.youtube.com/watch?v=7aOufA2zwcs&t=156s); six cores or more and a recent CPU for world-generation mods with a far view (his reply under v26).

**Check.** P2: single player on the owner's i7-8750H, the yardstick (D-073; the same class as the client's laptop in v23); the weakest PC among his friends for their own frames.

**Meets ours.** Agrees with D-069 (measured against the weakest PC the pack targets).

### MP-39 · Release in steps: a testing version, players, then support
**Rule.** A release reaches players as a testing version first; problems that only many players reveal are expected and fixed; on a wipe, what players own is kept where possible.

**Why.** He sends testing versions because "my tests can only go so far"; with 141 players the problems appeared the next day [v26 10:25](https://www.youtube.com/watch?v=eFW660YkvfA&t=625s); a wipe kept inventories, ender chests and backpacks [v26 13:36](https://www.youtube.com/watch?v=eFW660YkvfA&t=816s); the client gets days to test before delivery [v2 21:56](https://www.youtube.com/watch?v=7aOufA2zwcs&t=1316s).

**Check.** P6: the release plan.

**Meets ours.** Adds to P6.

## 11. Measuring

### MP-40 · Before and after on the same machine, world and steps; the measuring tool out of the measure
**Rule.** Compare like with like (machine, world, seed, place, steps), and make sure the measuring set-up (a recorder, a profiler, a recipe viewer still building its cache, the wrong GPU, a 60 Hz screen) doesn't distort what is measured.

**Why.** "Same laptop, same CPU" [v10 2:22](https://www.youtube.com/watch?v=JsM5KG_oWSc&t=142s), [S1 0:05](https://www.youtube.com/watch?v=UFYqk_w261I&t=5s); the same chunk, seed and mods, the worst case and not an average [v19 12:07](https://www.youtube.com/watch?v=qlguvaeWhTU&t=727s); benchmarks on a reliable machine [v2 12:52](https://www.youtube.com/watch?v=7aOufA2zwcs&t=772s); different worlds are "not exactly a lab test" [v24 1:38](https://www.youtube.com/watch?v=_lxOsT-h7Mo&t=98s); OBS halved his frames [v1 14:16](https://www.youtube.com/watch?v=2msGw-1vVZE&t=856s), [v25 0:40](https://www.youtube.com/watch?v=UyFHIdPa9Ls&t=40s); wait for EMI's cache before sampling [v20 7:21](https://www.youtube.com/watch?v=ug1GW4BbkRQ&t=441s); the game started on the integrated GPU [v12 13:11](https://www.youtube.com/watch?v=5-bQBEHs3bU&t=791s), [v17 4:49](https://www.youtube.com/watch?v=XhYR6RcGAko&t=289s); a 60 Hz screen [v3 16:16](https://www.youtube.com/watch?v=CTmzTckhjzU&t=976s); his own loading profiler caused a crash [v23 20:19](https://www.youtube.com/watch?v=895B8wAP_Ls&t=1219s).

**Check.** Our tools already fix the place (T-14), use controls (T-29) and keep the test's own work out of the measure (T-06); *(to build)* P2 adds the GPU check and waits for the recipe viewer.

**Meets ours.** Agrees with T-06, T-14, T-29.

### MP-41 · Read the code with help; decide by test
**Rule.** Reading other mods' source (by hand or with an AI agent) finds candidates; a test decides; give the reader a concrete event to inspect.

**Why.** An AI agent compared two mods' source and the update history and found the changed method, and the test still decided [v15 2:52](https://www.youtube.com/watch?v=RuAO7OPamgs&t=172s), [v15 3:25](https://www.youtube.com/watch?v=RuAO7OPamgs&t=205s); an agent blames whatever the calls pass through, so give it the chunk and the structure [v15 14:20](https://www.youtube.com/watch?v=RuAO7OPamgs&t=860s); he points the AI, collects the data, runs the benchmarks [v19 7:14](https://www.youtube.com/watch?v=qlguvaeWhTU&t=434s).

**Check.** Already our way (S-02, `tools\decompile.ps1`).

**Meets ours.** Agrees with S-02 and S-04.

## 12. Keeping a pack healthy through updates

### MP-42 · Newer isn't better: pin versions, update one at a time, on a copy
**Rule.** Every version is pinned; an update is one mod at a time, tested, with a way back; add-ons get the base version they need; a library updated the same day can break the start.

**Why.** "Newer does not actually mean better nor compatible"; "never update packs if you don't know what you're doing" [v15 3:33](https://www.youtube.com/watch?v=RuAO7OPamgs&t=213s), [v15 3:52](https://www.youtube.com/watch?v=RuAO7OPamgs&t=232s); an add-on needed an older version than the newest [v9 0:17](https://www.youtube.com/watch?v=quT-AtaoKTE&t=17s); a library's same-day update broke both sides [v3 6:01](https://www.youtube.com/watch?v=CTmzTckhjzU&t=361s); in a version-sensitive pack, "updating everything to the latest version is not a good idea" [v27 10:36](https://www.youtube.com/watch?v=uWNbYfi9RLU&t=636s); in an old world, updates shifted the block ids [v22 3:21](https://www.youtube.com/watch?v=o3dPebBMkwk&t=201s). (On a broken pack he still updates everything as a first step, then pins what breaks [v2 6:13](https://www.youtube.com/watch?v=7aOufA2zwcs&t=373s).)

**Check.** packwiz pins every version (D-003); P6 tries an update on a world being played.

**Meets ours.** Agrees with D-003 and C-38 (versions pinned and real).

### MP-43 · Know which copy of a library is really loaded
**Rule.** List the libraries mods carry inside their own jars; a removed mod can live on inside another, and an old bundled copy can break things until a newer standalone copy overrides it.

**Why.** A removed mod kept appearing in crash reports: another mod carried it inside its jar [v20 2:09](https://www.youtube.com/watch?v=ug1GW4BbkRQ&t=129s); an old bundled copy of an API broke the network packets, and a newer standalone copy fixed it [v15 4:09](https://www.youtube.com/watch?v=RuAO7OPamgs&t=249s), [v23 9:17](https://www.youtube.com/watch?v=895B8wAP_Ls&t=557s).

**Check.** The intake report lists the libraries packed in the jar, with their versions (`mod-intake.md`, part 1, since D-076); *(to build)* a pack-wide list shows every packed copy of each library.

**Meets ours.** Adds (D-052: our own mods bundle MixinExtras the same way).

### MP-44 · A world remembers: removing or renaming content breaks it
**Rule.** Before removing or replacing a content mod in a world being played, know what of it the world holds (blocks in builds, items in chests, datapacks the world expects, recipes naming items an update renamed); a removal is a migration, not a deletion.

**Why.** Removing a mod whose blocks are in builds loses them [v2 16:04](https://www.youtube.com/watch?v=7aOufA2zwcs&t=964s), [v22 1:05](https://www.youtube.com/watch?v=o3dPebBMkwk&t=65s); a world expects its datapacks [v2 7:47](https://www.youtube.com/watch?v=7aOufA2zwcs&t=467s); an item renamed by an update broke another mod's recipes [v26 2:17](https://www.youtube.com/watch?v=eFW660YkvfA&t=137s); a wipe kept players' inventories [v26 13:36](https://www.youtube.com/watch?v=eFW660YkvfA&t=816s).

**Check.** P6: the update test on a played world reports missing blocks, items and datapacks.

**Meets ours.** **A tension** with "Progression is always open to change" in a world being played (D-069): our tools take mods coming and going; a world doesn't (section 15).

### MP-45 · Limits and numbers come with their conditions
**Rule.** A report says what a number measured, where and how, what remains a limit, and what the reader should do about it; nothing is promised beyond the measurement.

**Why.** His descriptions qualify their numbers (v10, v12, v13, v19: "not a controlled benchmark", "not a universal FPS multiplier"); "no magic percentage, just what really happened" [v9 7:35](https://www.youtube.com/watch?v=quT-AtaoKTE&t=455s); a limit documented with its workaround [v13 11:22](https://www.youtube.com/watch?v=SulHpRsi5LE&t=682s); "there's no miracles" [v23 25:48](https://www.youtube.com/watch?v=895B8wAP_Ls&t=1548s); "this wasn't a promise of endless FPS" [v9 10:02](https://www.youtube.com/watch?v=quT-AtaoKTE&t=602s).

**Check.** Our reports (R-01, R-02; costs given as times before and after, not bare percentages).

**Meets ours.** Agrees with R-01, R-02 and R-04.

## 13. The tools he uses
| Tool | What it does | When he uses it | Cost and limits | Do we have it |
|---|---|---|---|---|
| **Chunky** | pre-generates chunks; its rate (chunks a second) is his world-generation benchmark | every pack, on a server (v1, v2, v3, v10, v23) | minutes of a server's CPU; generates real land | no; a dev-only test tool (MP-25; but see MP-29 for players' worlds) |
| **Flight recording (`/jfr`) and JDK Mission Control** | the game's own event recorder (chunk generation, ticks, packets), read in the JDK project's free viewer | world-generation profiles (v3), two nights of automated runs (v19) | small overhead; JDK Mission Control is a separate download | `/jfr` is in 1.20.1; JDK Mission Control not installed |
| **Worldgen profiling** (misode) | adds a "feature placement" event to `/jfr`: which feature, how many times, how long | v3 | Fabric only; archived, merged into misode's worldgen-devtools | no; a Forge equivalent in `divine_tools` is a proposal (worklog) |
| **Loading Profiler** | a startup report (`logs/profiler/loading-<time>.txt`): each stage's time, each mod's construction time, models per jar | v12, v23, v26 | per-mod times are thread time; hooks and Fabric mods not counted; it crashed games twice in his videos | no |
| **VisualVM** | a sampler attached to the running game: CPU by thread and method, memory | stalls (v15, v19, v26) | free; attaches to any Java program | no |
| **spark** | a sampling profiler inside the game | named on screen once (v26) | free | planned for P2 (backlog), not yet used |
| **FrameWatch** (his own, private) | reads flight recordings of the render thread: frame-time percentiles and worst frame, time by mod and by method | v12, v19, v20, v23, v26 | not available | no; our client tests measure frames; public tools of the kind exist (Systrace, Task Manager, Lightning Profiler, Frame Profiler: not checked) |
| **A stall catcher** (his own, private) | records what started each server stall, where the work went, whether the thread computed or waited, on real time | v15 | not available | no |
| **A caching mod** (his own, private) | caches textures, recipes and world-generation results across starts | v27 | not available; the first start is slower | no |
| **AllTheLeaks** | patches known memory leaks in mods, Forge and Minecraft; reports leaks (`/atl force_refresh`) | v2 | a 1.20.1 Forge build exists | no |
| **Carpet** | shows mob caps on screen | v5 | a Fabric mod | no; our test kit can count mobs |
| **MSI Afterburner** | CPU and GPU overlay | v2, v26 | Windows | no |
| **NBT Explorer** | reads and edits world files (`level.dat`) | v2 | free | no |
| **Forge's packet debugging** | launch options that name the mod behind a broken packet | v4 | none | our tools pass Java options (`-JvmArgs`) |
| **The official Minecraft Launcher** | shows exceptions better than the CurseForge app | v4 | none | yes: our dev client (D-017) |
| **Launchers** | the CurseForge app is slow but the only reliable source for mods that forbid other downloaders; the Modrinth app and Prism are fast (his reply under v12) | throughout | | packwiz (D-003) |
| **AI agents** | read and compare mods' source and versions; write patches and tools | v15, v19, v25 | the test still decides (MP-41) | yes (this project) |

## 14. Mods he praises or warns against
**Leads for intake, never verdicts:** every mod still goes through our own intake (S-03, S-04), and his reasons are his experience in other packs and versions. Video numbers as in section 3.

| Mod | His view | His reason | Where |
|---|---|---|---|
| Every Compat | warns | multiplies variants: the largest single cost in memory and loading; its own page advises against packs over 300 mods (a viewer: configure it to the woods you want) | v2, v3, v5, v12, v23, v27, v28 |
| Handcrafted, Chipped, Rechiseled, DecoCraft, Butchery | warns | models and memory; Chipped and Rechiseled do the same job; check Handcrafted's version (3.0 is lighter) | v5, v12, v23, v26, v28 |
| Distant Horizons | uses, with care | a second world generation on the same CPU; version bugs (threads running while paused, a clash with shaders, fake grass far away); low impact, fewer threads; not on a quad-core | v2, v8, v9, v13, v23, v26, v27, v28 |
| Voxy | prefers Distant Horizons | his "never use it" was a joke; bad experiences; Distant Horizons "just works" for him (viewers say Voxy runs on NeoForge through a layer) | v27, v28, comments |
| Farsight | praises | lighter far view, limited to 32 chunks | v2 |
| Distant Horizons SeedGen | used twice | far view computed from the seed, fast; client side; the client must have the server's datapacks; no mods with their own terrain generator; CPU heavy | v24 |
| Essential, E4MC | warns | single-player hosting puts the world in one player's game; not past 200 mods | v5, v23, v28 |
| Dynmap | warns | rendering a big world's map, with Distant Horizons, "a big no-no" | v2 |
| ModernFix | uses | in his base set; "dynamic resources" saves memory, but not for Every Compat | v1, v6, v23, v26, v28 |
| C2ME | uses | parallel world generation; named in crashes it doesn't cause; doesn't speed up slow terrain code | v1, v2, v26, v28 |
| Smooth Chunk Save | warns | trees cut at chunk borders in several packs (with C2ME) | v12, v28 |
| ImmediatelyFast, a chunk-saving mod | warns (experience) | "usually cause issues" | v23 |
| a Create "FPS optimizer" | warns | broke Create's item registration | v10 |
| Crash Assistant | removes | slows his work | v3, v23, v28 |
| Continuity | removes | slows the start; crashes | v3, v19, v26 |
| FastLoad | removes | other mods do the same | v3 |
| EMI | prefers | builds its cache in the game, so loading and joining are faster than with JEI; wait for its cache before measuring | v2, v20, v23 |
| REI | warns (one pack) | opening the inventory dropped to 10 to 20 frames | v13 |
| a JEI add-on showing villager trades | warns | real structure searches through its trade display | v15 |
| Enhanced Celestials | warns | blood-moon mobs past the mob cap that don't despawn | v5, v28 |
| Dynamic Trees | warns | unstable: crashes, corrupted worlds since 1.12 | v26, v28 |
| Epic Fight and its add-ons; Iron's Spells' add-ons | warns | the combination of community add-ons fails; days of work | v4, v26, v28 |
| Vampirism | patches | crashes once many mods hook into it | v26 |
| Eldritch End | patches | clashes with multithreaded chunk generation and Blueprint | v12 |
| Alex's Caves | uses the official one | an unofficial NeoForge port's portal hook made 68,921 biome queries per call; the official one needs a setting for Distant Horizons' far view | v9, v15, v28 |
| Tectonic, Terralith, Lithosphere, William Wyther's Overhauled Overworld | keeps, patches | slow terrain; he patches Tectonic ("no alternative"); 9.5 times faster with his server-side patch | v23, v28, comments |
| Infinity Cave, Stony Cliffs | removed | the slowest features in one profile | v3 |
| BCLib with BetterEnd or BetterNether through Connector | warns | crash on Forge "quite a lot"; Stellarity used for the End instead | v3 |
| Fresh Animations, Particle Rain, physics and animation mods | prices | frame cost; kept only as a priced choice | v7, v8, v19, v20 |
| Brute Force Rendering Culling | warns | a crash on leaving and joining again (1.20.1) | v13 |
| frame generation and upscaler mods | warns | counters lie; flicker | v13, S2 |
| WorldEdit | warns | no place in a modpack | v23 |
| The Dawn Era | warns | no server side in his experience | v1 |
| Dragon Loot | warns | "will crash" | v3 |
| Global Packs | prefers (over Paxi) | loads datapacks and their resources for every world | v6 |
| Tinkers' Construct | praises | one tool line from day one to most of the game; a tool you feel losing | v16 |
| Async Locator | partial | moves structure searches off the main thread; a map's drawing remains | v15 |
| AllTheLeaks | uses | memory leaks | v2 |
| Sinytra Connector | uses when needed | runs Fabric mods on Forge; errors through it are harder to trace | v1, v3, v6 |

## 15. Where his advice meets ours
**Agrees** (already ours; his experience supports it): understanding before testing and measuring on the large pack (S-02, S-04, T-02, C-24); treating the cause (E-06); working things out once (E-03); testing what a player does and limiting the worst frame (T-04, T-05); baselines, controls and a fixed place (T-06, T-07, T-14, T-29); a test seen failing (T-15); honest reports (R-01, R-02, R-04); pinned versions (D-003, C-38); fixes in `divine_patches` (D-046); optimization first on low-end PCs and a mod the owner likes made to fit (D-069); no early power spike and new items by stage (D-039; "Smooth, consistent difficulty"); "No bloat", "Every mod earns its place", "Integration over addition"; the block-for-block check of world generation (`tools\worldgen-1to1.ps1`).

**Adds** (new for us; the proposals in the worklog follow from these): what a mod registers as a cost of its own, counted at intake (MP-02, MP-03); a memory budget (MP-04); frame-time percentiles and the server's tick in our tests (MP-06); performance mods scanned against each other and kept only if they pay (MP-07); client and server measured apart (MP-13); a world-generation benchmark and feature profile (MP-25); two more causes of the slow structure search (MP-28); tests for the progression design (MP-30 to MP-36); a release in steps (MP-39); updates, bundled libraries and played worlds (MP-42 to MP-44).

**Conflicts and tensions** (ours stands; the owner's answers of 2026-12-18 noted):
1. **Pre-generation (MP-29) against "Things appear in new land"** (`vision.md`, part 2) and the chunk eras (D-024). Pre-generated land is made with the stages open at that moment, so the content of later stages would appear only beyond it. He pre-generates as a matter of course. **Decided (D-072):** only a small area around spawn.
2. **The form of hints (MP-35):** he builds FTB Quests books, a separate quest screen; the owner rejects one ("Hints, not quests", D-069). His advice on content (a place to start, one choice at a time, nothing that must all be finished) carries over to our hint mod.
3. **Dedicated server or single player (MP-37):** he says heavy packs aren't for single player; the owner plays single player and our tests run single player (backlog, P6). **Decided (D-073):** both: the friends play on a dedicated server the owner hosts; single player on his current PC must run well, as the proof of optimization.
4. **Fabric mods through Connector, and little-known mods (MP-15, MP-17):** he treats both as risks (errors that name nothing; small mods that don't work together); ours says every kind of mod is covered, Connector included (`vision.md`, part 2), and S-01 seeks out little-known mods. **Decided (D-074):** judged mod by mod ("some mods work well through connector"); given a choice of similar value, the Forge-native and the better-kept mod.
5. **Linked questlines (MP-31):** the owner wants questlines that depend on each other (a key from one theme for a boss of another); his warning is against detours into systems the player doesn't care about, or a visit made once for one item. Compatible when the linked place keeps its meaning; a caution for the design.
6. **Changes in a played world (MP-44):** "Progression is always open to change", settings changed in a world being played (D-069); his experience is that removing or renaming content breaks a world. Our tools handle mods coming and going; worlds need a migration step.
7. **Patches as upkeep (MP-22):** he avoids keeping private versions of other mods; we keep every fix in `divine_patches` (D-046). Not a conflict: a reason to count what each fix costs to keep alive across versions.
8. **Java options (MP-05):** his own videos disagree with each other (v5 against his reply under v12); our default stands.

## 16. Decided with the owner
The owner's answers of 2026-12-18 to the guide's questions; the full wording is in `decisions.md`.
- **D-071. How the guide is used:** always taken into account, weighed below the code principles, since it comes from one person's experience and is more subjective; consulted from time to time (section 2).
- **D-072. Pre-generation:** only a small area around spawn (MP-29); its size set in P2.
- **D-073. Where the pack runs and what it must reach:** the owner hosts a dedicated server for his friends (a machine with 32 GB and a powerful CPU, to be bought); single player on his current PC (i7-8750H, 16 GB) must run well, as the proof of optimization; there, about 8 GB of memory and 60 frames a second at the least (MP-04, MP-06, MP-37, MP-38).
- **D-074. Connector and little-known mods:** judged mod by mod; given a choice of similar value, the Forge-native and the better-kept mod (MP-15, MP-17).
- **D-075. One source per material (MP-34):** not adopted as a rule; repeats across mods are judged case by case, since materials of the same name can belong to different tiers and rarities.
- **D-076. The fourteen proposals:** all approved; the form changes of mod intake and the testing-only list done the same day, the rest in the backlog with its phase (the checks marked *(to build)* above).
- **D-077. How the budget is read:** 8 GB is the memory given to the game, which runs comfortably within it; 60 frames a second is the average in normal play, the dips measured and reported beside it (MP-04, MP-06).
- **Not decided:** Distant Horizons and shaders, probably not used, to be tried in P4 (MP-08).

## 17. Review checklists
**A mod at intake** (with `mod-intake.md`):
- [ ] Its job for the player, and the mods it overlaps with (MP-16, MP-20).
- [ ] Its cost in three parts: what it registers (blocks, items, models, recipes), its server time, its frame time (MP-02, MP-03).
- [ ] Official source, author, licence; an add-on of what, and how well kept (MP-17, MP-19).
- [ ] Its side; a dedicated server boots and a client joins (MP-18).
- [ ] The libraries it bundles, and their versions (MP-43).
- [ ] Its errors name their source; nothing swallowed (MP-15).
- [ ] Its settings that lower its cost (MP-23).
- [ ] For a performance mod: its benefit measured, and its hooks scanned against the other performance mods (MP-07).
- [ ] For a visual mod: its cost on the target PC, and its light preset (MP-08).

**A performance pass** (P2 to P4):
- [ ] Reproduced on our machine, a baseline first, one change at a time (MP-09, MP-10).
- [ ] Client and server measured apart; the pack on a fresh world (MP-13).
- [ ] Memory as heap after collection, against the budget (MP-04).
- [ ] Ticks and frame-time percentiles, not the average counter (MP-06).
- [ ] World generation: chunks a second, flying, a feature profile; fixes checked block for block (MP-25 to MP-27).
- [ ] Structure searches and maps (MP-28).
- [ ] Same machine, world and steps before and after; the measuring set-up out of the measure (MP-40).

**A progression review** (P5):
- [ ] Each stage changes what the player can do (MP-30); no forced detour (MP-31); earlier work stays useful (MP-32).
- [ ] No early power spike; no chores (MP-33); one source per key material, shortcuts closed (MP-34).
- [ ] Hints: a place to start, one choice at a time (MP-35); proven by a playthrough (MP-36).
