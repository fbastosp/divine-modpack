# The search plan: finishing the searches the progression relies on

> **Archive, not current: this plan was carried out on 2026-12-21 and 22.** The worklog is beside this file, `2026-12-22-search-work-closed.md`. How things are today: `docs/systems/patches.md` (searches and new maps off the main thread), `docs/systems/worldgen.md`, section 15, "Every finder" (the compasses' lists, what can't exist, the reach), `docs/guides/test-tools.md` ("The finders"), D-083.
> **Built differently from what is written below** (section 6, step 3): each compass keeps its own search, moved whole to a thread of ours, where the plan had it go through the game's own search; why is in the worklog. Everything else below is kept as it was written: the owner's decisions of that day, every finder and how it searched before the work, and the work in order.

> **Status:** approved by the owner 2026-12-21 ("go with your picks", D-083) · to build · **Updated:** 2026-12-21
> **Scope:** everything left to close the search work (D-080 to D-083): the finders in the pack, how each searches today, what is missing, the owner's decisions, and the work in order with its tests.
> **Read when:** before the conversation that closes the search work; whenever a search, a map, a compass or any other finder is worked on.
> **Not here:** how what is built works and was tested (`systems/worldgen.md`, section 15, limits: D-080 and D-081's steps 1 and 2; `systems/patches.md`: the fixes in `divine_patches`, Async Locator's among them; `mods/async-locator.md`); the survey of search mods (`mods/search-mods.md`); the notice when a stage adds entries to a compass, the check that every required encounter has a finder, and new finders (`roadmap.md`, prompt 14).
> **Once built:** its content goes into `systems/worldgen.md` and `systems/patches.md`, and this plan moves to `archive/`.

## 1. The goal
The owner's words:
- "search is currently limited by certain distance. so even a rarer biome would not appear, since the progression will kinda depend on the search we should not be limitedd by distance but it needs to be faster" (2026-12-20, D-081);
- "our structures are not fixed. in one stage some might beggin to appear and the search sohuld pick on that" (2026-12-20, D-081);
- "im optimizing seach literally because of nature compass and structure compass mods, they will take a big part on the pack. they will basically have the mechanic to fullfill encouters that dont have ifnding mechanics themselves" (2026-12-21, D-083);
- "the required encounters should be searchable regardless of distance" (2026-12-21, D-083).

**In one line:** every finder the progression relies on finds what the design requires, at any distance, quickly, without freezing the game, and following the stages.

## 2. Where it stands: built and tested
- **D-080** (2026-12-20, `divine_worldgen`): at a spot a structure gives up by its rate, a search answers "not here" before the game's own prediction.
- **D-081, step 1** (`divine_worldgen`): a search leaves out what can't exist in the dimension right now (locked; at rate 0 and never placed; switched off by a mod there). It answers in 0.2 s, where it took 30 to 220 s.
- **D-081, step 2** (`divine_patches`, `minecraft_search_empty_region_files`): no disk read where no land was ever made. A far search took 2.9 s against 17.6 s, and left no empty region files.
- **D-082** (`divine_patches`): Async Locator runs cartographers' maps, treasure maps in chests, dolphins and a player's `/locate` on a thread of its own, with four fixes: loot names kept, stand-in maps never stuck, the game's structure tables locked, searches off the main thread stopping with the server. `tools\background-search-test.ps1`: 25 of 25 checks on vanilla, the fixes off showing every fault; 11 on the old instance, one not judged.
- **Times measured:** a map search on vanilla took a median of 0.61 s (the longest 2.8 s); on the old instance's mods a median of 46 s (the longest 83 s), one at a time.

## 3. The finders, and how each searches today
Read in their code on 2026-12-21 (the game's, Async Locator 1.3.0, Explorer's Compass 1.3.3, Nature's Compass 1.11.2).

| Finder | Finds | Where its search runs | Our search fixes that reach it | Its limit today | What it lists |
|---|---|---|---|---|---|
| Cartographers' map trades | structures, by tag | Async Locator's thread | all (D-080; D-081 steps 1 and 2; the four of D-082) | 100 rings of the structure's grid | |
| Treasure maps in chests (loot) | structures, by tag | Async Locator's thread | all | 50 rings, or the loot table's own | |
| `/locate structure` by a player | structures | Async Locator's thread (from the console or a command block: the main thread) | all | 100 rings | |
| Dolphins | treasure | Async Locator's thread | all | 50 rings | |
| Eyes of ender | strongholds | the main thread (the pack's Async Locator setting) | D-080, steps 1 and 2 | none (the rings are worked out once per world: quick) | |
| `/locate biome` | biomes | the main thread | none | 6,400 blocks | |
| **Explorer's Compass** | structures | **its own loop**, a slice on the main thread every tick (Forge's world workers, at least 10 ms a tick) | the check at each spot (D-080, step 2, the tables' lock); **not** step 1 (it walks out to its limit for what can't exist) nor the background; **it makes the land at a likely spot on the main thread** | 10,000 blocks, 100,000 spots (its settings) | **every structure** but its blacklist: locked ones too |
| **Nature's Compass** | biomes | **its own loop**, a slice on the main thread every tick; it samples the biome map every 64 blocks, at heights 64 apart | **none** | 10,000 blocks, 50,000 samples (its settings) | **every biome** but its blacklist |

Later finders (the hint mod, prompt 8a; quest rewards that point somewhere; a content mod's own maps): none named yet. Each joins the same path when it comes, checked at its intake.

## 4. What is missing
1. **The compasses are outside the search path.** Their searches run on the main thread, don't answer "can't exist" at once, and Nature's Compass gets none of our fixes.
2. **The map's picture freezes the game.** Making a filled map draws its picture (the land and water outline around the target): 16,384 biome lookups (`MapItem.renderBiomePreviewMap`), on the main thread, through every biome mod. On the old instance about 6.5 s each time (seen three times). Async Locator moved the search off the main thread, not the drawing. Any map made by anyone pays it.
3. **The land at likely spots is made on the main thread.** When a search finds a spot where a structure may start, the game makes that chunk's structure starts to be sure; a search off the main thread asks the main thread to, and the main thread waits until it is done (Async Locator's fifth point: on vanilla 0.37 s in a 2.6 s search; more with the pack's mods). Explorer's Compass does the same inside its own slices.
4. **The reach.** Vanilla's limits, and the compasses' own, cap every search; required encounters must be findable at any distance.
5. **The lists.** Both compasses list everything, so a structure locked by a stage shows in Explorer's Compass's list before it can exist (D-031: the player never notices a lock).
6. **Structure Layout Optimizer's speed on the old instance** was measured only without it: the run with it stopped when the PC ran low on memory (2026-12-20).
7. **The search mods aren't in `pack/` yet.**
8. **JER's trade display:** a recipe-viewer add-on that shows villager trades was seen running real searches just to show them (MP-28); JER, in the old instance, is to be checked.
9. **No test covers every finder.**

## 5. The owner's decisions (2026-12-21, D-083)
- **The search work is closed first,** before the next phase's items: "i want to finish this search stuff and close it first".
- **The search mods enter `pack/` now,** an exception to P2, reviewed again with the performance mods there: Async Locator with its settings, Structure Layout Optimizer with Resourceful Config, ModernFix, and FerriteCore beside it (after its intake).
- **Structure Layout Optimizer's speed is measured again:** "run it again if needed dont worry about memory, if it fails try again".
- **The compasses are part of the search work:** their search, their reach and their lists.
- **The reach:** set in the design file for each structure and biome: the finder's own limit until set, a distance, or no limit. Required encounters are searchable whatever their distance.
- **A safety stop:** a search with no limit ends after 10 minutes, answering "not found" (logged). Without it, a structure that can exist but isn't anywhere near would be searched for across the whole world.
- **The map's picture is drawn off the main thread** and the finished map handed over: the same look as vanilla, no freeze, for every map whoever makes it.
- **The land at likely spots is made without the main thread waiting** for it.
- **The compasses' lists show only what can exist right now:** a stage's structures join Explorer's Compass's list when it opens. Biomes aren't locked by stage (D-035), so Nature's Compass lists the biomes the dimension can hold.
- **These stay with prompt 14:** the notice when a stage adds entries to a compass (none, a sign without words, or a message), the check that every required encounter has some finder, and new finders where none exists. Whether the compasses show coordinates stays with prompt 6.

## 6. The work, in order
Code under the code principles (D-051, D-067): the review card on every change, a `Principles:` line in each commit. Before each piece, the checklist (`workflow.md`, part 2), and how each point was met in the report. Every test with the fixes off as its negative control (T-15), its moments made, not waited for (T-42), its own setup checked (T-43); on vanilla first, then on the old instance (T-02). A run that fails or runs out of memory is started again without asking. Anything sizeable this plan doesn't cover goes to the owner first (E-14).

1. **Measure, before new code.** On the old instance's mods (and vanilla for comparison), with and without Structure Layout Optimizer:
   - each finder's search time (a cartographer's map, a chest map, both compasses) at a few distances;
   - what each costs the main thread while it runs: the longest tick, the ticks over 50 ms, and what they were spent on (the land at likely spots, the map's picture);
   - Structure Layout Optimizer's speed on fresh land (the run of 2026-12-20, again).

   Report in `analysis\worldgen\`, the costs as times before and after, with the difference and where it is paid.
2. **The intakes** (`guides/mod-intake.md`, the full one: the safety check first, S-03). FerriteCore (tell the owner the file and its size before downloading), Explorer's Compass and Nature's Compass (their latest 1.20.1 versions; 1.3.3 and 1.11.2 are in the old instance). Their reviews in `docs/mods/`.
3. **One search path for the compasses.**
   - Explorer's Compass searches through the game's own search (`ChunkGenerator.findNearestMapStructure`, for one structure), on a thread off the main thread: Async Locator's (its public `AsyncLocator.locate`, which also takes a set of structures) or one of our own. Then every fix of ours reaches it, step 1 included.
   - Nature's Compass's biome sampling runs on a thread off the main thread (the biome source is read the same way world generation reads it; confirmed in the code when built).
   - Both stop with the server, end when the compass is let go or another search starts, and log a failure. How the compass shows a search in progress stays as close to its own as possible.
   - Where: making their searches fast and off the main thread is a fix we'd want without our progression, so `divine_patches`, `fixes/explorerscompass/` and `fixes/naturescompass/` (D-046, D-050), each with a switch.
4. **The game's own work off the main thread** (`divine_patches`, `fixes/minecraft/`, a switch each).
   - The map's picture drawn off the main thread, the finished map handed over.
   - A search off the main thread asks for the land at a likely spot without the main thread waiting: the main thread only schedules it on the game's own workers, and the search waits.
5. **The stages for every finder** (`divine_worldgen`; the part for each compass in `compat/explorerscompass/`, `compat/naturescompass/`).
   - What can't exist right now is answered at once: through the game's search for Explorer's Compass (step 1 of D-081 is already there); for Nature's Compass, a biome the dimension can't hold.
   - The lists: Explorer's Compass shows the structures that can exist in the dimension now, and a stage's join it when it opens, sent to every player; Nature's Compass shows the biomes the dimension can hold.
6. **The reach** (`divine_worldgen`, set in the design file, D-041; written by `tools\progression.ps1`).
   - For each structure and biome: the finder's own limit until set, a distance, or no limit; every finder off the main thread follows it (Async Locator's searches, both compasses).
   - No limit ends after 10 minutes (checked at each spot, as the stop with the server is), answering "not found", logged.
   - A search still on the main thread (the console's `/locate`, a command block, a mod calling the game's search there) keeps its own limit: a long search there would freeze the game.
   - Async Locator searches one at a time; whether it needs a second thread is judged from step 1's numbers.
7. **The mods into `pack/`** (`tools\pw.ps1`; a row each in `modlist.md`). Async Locator (its settings into `pack/defaultconfigs/`), Structure Layout Optimizer, Resourceful Config, ModernFix, FerriteCore, Explorer's Compass and Nature's Compass (the compasses after their intakes and the owner's approval). Then the boot test, the client test, and the dev client synced (`tools\sync-client.ps1`).
8. **The finders test** (`tools\background-search-test.ps1` extended, or a new tool beside it; the test kit uses a compass as a player does). For each finder:
   - a find past its old limit with no limit set, at the same place as the game's own search from there;
   - what can't exist answered at once;
   - a structure a stage brings in found once the stage opens, and missing from Explorer's Compass's list before (the list through the client test, `tools\client-test.ps1`);
   - the main thread never held longer than a set bound while it searches;
   - the safety stop after its time (shortened for the test);
   - the stop with the server;
   - with the fixes off, each fault showing.

   On vanilla, then on the old instance.
9. **JER's trade display:** its code read; if it runs real map searches just to show trades, a fix proposed to the owner (E-14).
10. **Close.**
    - The docs: `systems/worldgen.md` section 15, `systems/patches.md`, `mods/`, `modlist.md`, D-083, `backlog.md`, `guides/test-tools.md`.
    - A worklog in `archive/`, with this plan moved there.
    - The owner's playtest steps: a cartographer's map, a treasure chest, both compasses near and far, a stage opening, quitting during a search.

## 7. For the owner during the work
- A fix the measurements call for that this plan doesn't cover (E-14).
- How a compass shows a long search, if moving it off the main thread changes what the player sees.
- Whether Async Locator gets a second thread.
- The reach values themselves come with the progression's design (P5): until then each finder keeps its own limit, with no limit available.
