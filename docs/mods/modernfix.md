# ModernFix: does it work with our mods?

> **Status:** current · **Updated:** 2026-12-20
> **Scope:** ModernFix 5.28.14 for Forge 1.20.1 (2026-12-19), the version the pack would take, against our four shipping mods. Read in its code (the `1.20` branch at `cacfbcd`, 2026-12-19). The old instance holds 5.25.1, 193 changes older; our runs on the old instance used that one. Not yet run with 5.28.14: running it needs the jar (below).
> **Asked by:** the owner, 2026-12-20: "i will probably use modernfix, check if it actually works with our stuff".

## How ModernFix is built
- **A switch per patch** (`config/modernfix-mixins.properties`). Every patch is on unless its list says otherwise.
- **Off by default:** dynamic resources, the integrated server's lockstep, spawn-chunk removal outside a development setup, and a few others.
- **Beta patches,** marked in its code, stay off unless `stability_level=BETA`. Among them: the flat climate search, the climate column cache, faster biome lookups, and skipping enclosed water ticks.
- **Stepping aside:** some patches step aside on their own for named mods (C2ME, Lithium, Radium, OptiFine, CraftTweaker, and others).
- **It is the model of our `divine_patches`:** a switch per fix (`docs/guides/code-principles.md`).

## Where it meets our mods (read in the code)
The same game methods: three, all already there in 5.25.1, with which our old-instance runs passed. The same classes, other methods: a handful. The patches that touch what our mods do, one by one:

| Patch (on by default unless said) | What it does | Our side | Verdict |
|---|---|---|---|
| `faster_structure_location` | asks a structure's grid, before the game's prediction, whether a chunk is a spot at all (vanilla bug MC-249136) | our grid answer (D-047) says "no" where every structure of a set gave the spot up, so searches skip those spots; our own search hook is on another call of the same method and chains | works with ours (measured on the old instance, 2026-12-20) |
| `remove_biome_temperature_cache` | replaces `Biome.getTemperature` (an `@Overwrite`) | our hook at that method's start (Tectonic's snow line where Tectonic is left out) still applies | works (the `-Terrain` test passed with 5.25.1) |
| the level's constructor (`ServerLevel.<init>`) | two patches wrap calls in it | our hook there is on another call | chains |
| `cache_strongholds` (new) | keeps strongholds' ring positions in a file in each dimension's folder, keyed by the placement, the dimension's biome map and the seed | each copy has its own folder and seed, so its own entry; our hooks on the same class are on other methods | works by reading |
| `optimize_surface_rules` (new) | where every biome of a chunk is from one mod, TerraBlender's per-mod surface rule is applied directly instead of looked up at each block | our code doesn't touch surface rules; a copy keeps each biome's own mod name | works by reading |
| `potential_spawns_alloc` | Forge's last-moment spawn event no longer copies the list unless someone changes it | the list our filter made (before the pick, D-033) passes through as it is | works by reading |
| `faster_ingredients` | a tag ingredient is tested by the tag directly | our code reads ingredients (`getItems()`) to decide which recipes a stage keeps out: the same answers | works by reading |
| `faster_loot_loading` (new) | works out faster which loot tables are a mod's or vanilla's own | Forge's own rule, kept; our loot by stage hooks loot modifiers at the roll, another method | works by reading |
| `smart_ingredient_sync` (new; steps aside for CraftTweaker) | on a real network connection, with ModernFix on the player's side too, a recipe ingredient that is a tag is sent as the tag's name. At joining, the tag and recipe events reach the client in another order | single player sends nothing over a network, so it changes nothing there. Our recipe viewer (D-034) writes the recipes that don't exist yet itself, in vanilla's form, and reads them back the same way | single player: no effect. A dedicated server with players: our viewer's start at joining is untested there, as is all of the dedicated-server case (`docs/backlog.md`, P6) |
| `flat_climate_search` (new, beta: off) | biome lookups through a flat copy of the game's search tree, built with each tree | our biome values (parked) put a freshly built tree in place, so a flat copy comes with it | works by reading, if ever switched on |
| `attribute_supplier_dedup` (new) | mobs with identical default attributes share one set | nothing of ours edits default attributes. If `divine_scaling` ever did (step 5), it would have to edit each mob, not the shared set | a note for step 5 |
| `integrated_server_watchdog` | in single player, a tick over 40 s writes a thread dump to the log; nothing is stopped | none | harmless; the dumps help find what froze the game |

Nothing of ours is in a patch's list of mods to step aside for. Of the other mods our code hooks, ModernFix hooks only TerraBlender, and only its surface rule (above), a class we don't hook. It talks to JEI through JEI's public plugin interface (the creative menu's search backed by JEI's), not by hooks. The items our recipe viewer hides from JEI are probably hidden from that search too; not checked, and the client test would show it.

## Our hook check with ModernFix
Our test tools start the game with Mixin's injection count, which proves every hook of ours applied (D-053). With 5.25.1, one ModernFix hook never applied on Forge 47.4.28 (`fast_registry_validation`'s `skipMultipleRemap`), so the tools had to boot without the count whenever ModernFix was in the set. 5.28 no longer has that hook. It still has 17 hooks allowed not to apply; whether any of them misses on Forge 47.4.28 shows only in a boot. If none does, the count works again with ModernFix. If one does, the patch holding it can be switched off in the pack's settings for the tests.

## What has been run
- **With 5.25.1, inside the old instance's 152 jars:**
  - the rates test, 3,563 checks passing (2026-12-08);
  - the paired-hooks test (2026-12-11);
  - the terrain test;
  - the search measurements of 2026-12-20.
- **Safety (S-03), 2026-12-20:** Modgrade's verdict on `modernfix-forge-5.28.14+mc1.20.1.jar` is "Passed": checked 2026-12-19, its code read, nothing harmful, no warnings. All 742 ModernFix files Modgrade has seen passed. The jar was downloaded from Modrinth into `.cache\downloads\modernfix-5.28.14\` with the owner's yes; its SHA-1 (`569a4145...`) and SHA-512 match the file Modgrade checked.
- **With 5.28.14:** the runs started 2026-12-20 (the owner: "yes download it and test"):
  1. a boot with our mods under the injection count;
  2. the rates test with a copy;
  3. the paired-hooks test;
  4. the twelve searches;
  5. the automated client test of the recipe viewer when a stage opens.
