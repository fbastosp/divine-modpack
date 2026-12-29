# Vision and principles

> **Status:** current · **Updated:** 2026-12-29
> **Scope:** what the pack is and must be. Part 1 is the owner's pitch, verbatim. Part 2 is every principle he has
> stated while we built, one line each, with its source.
> **Read when:** before designing, reviewing a mod, or building anything a player will meet. Every design, mod
> review and piece of code is checked against this page.
> **Who changes it:** only the owner decides what goes here. A new principle gets a decision in `decisions.md`
> and a line in part 2. A proposal that bends a principle says so, names it, and waits for the owner.

# Part 1: the pitch

> Transcribed verbatim from the owner's Notion page "Modpack - Roadmap" (exported 2026-11-28; see
> `reference/notion-export/`).

## The Goal

Integrate my favorite adventure mods into a smooth, balanced experience.

What I love most about Minecraft is its simplicity. Most adventure RPG modpacks strip that away through sheer volume of content and bloat — everything thrown at the player at once. This modpack still has an ambitious amount of content, too much for many, but it's designed to be evenly spread across the gameplay. The adventure should feel as simple and minimal as possible.

Every interaction between the player and the world must feel **intentional, exciting, and novel**. For that to happen the gameplay needs to feel extremely grounded — which vanilla excels at — so that every event feels impactful and different. Mods should be obviously well integrated, and the experience should feel smooth, cohesive, and immersive, without GUI bloat or too many things happening at once.

## Core Principles

**Adventure only, no magic or tech**
Magic and tech mods create complex self-contained systems that isolate themselves from the base game and inflate overall complexity. This pack focuses exclusively on adventure mods.

**No bloat**
Most packs are filled with utility mods that make little difference to gameplay, and mods padded with useless features — excessive blocks, biomes, items — that add noise without adding substance. Everything in this pack earns its place.

**Integration over addition**
Mods should interact with each other and with vanilla. This means custom recipes, triggered events, and deliberate connections between systems — not a collection of parallel, isolated mods.

**Rarity and scarcity**
Everything is made more rare, sparse, and gated — without becoming frustrating. This prevents the player from getting overwhelmed and keeps the world feeling novel even in the late game.

**Smooth, consistent difficulty**
Most packs follow the same pattern: a punishing early game, followed by a sudden mid-game power spike that makes the player overpowered for the rest of the run. This pack inverts that. The early game is simple and forgiving. Challenges scale gradually and meaningfully as the game progresses.

**Minimal convenience**
Utility and convenience mods — minimaps and similar — take away immersion and cause players to take the world for granted. This pack keeps convenience intentionally limited.

## Structure & Progression

The pack uses a smooth, slow progression divided into three sections: **early game, mid game, and late game**. New content and mechanics are unlocked as the player advances, most often gated behind defeating bosses. The pacing is deliberately gradual to ensure the world never stops feeling like a place worth exploring.

## Owner's roadmap (as written)
> The order of the work today, made from this list and the owner's later notes: `docs/roadmap.md` (D-070).

- Utility mods list (check fantasia modpack)
- Pitch for vision of the modpack (cohesion)
- Mod list for progression and tweaking
- Structure/mod generation progression mod
- Alternate Dimension mod
- Porting mods (aoa, dawncraftmobs, eternalstarlight)
- Modifying mods (dungeons combat, epic fight)
- Tweak progression and scaling

## Side projects (separate from the pack, documented in `reference/notion-export/`)
- **ForgeRock**: a Forge runtime for Bedrock add-on files.
- **AwakenModels**: a Forge runtime for MythicMobs / ModelEngine boss configs.
- **Server Architecture**: a multi-version megaserver network (Velocity, a broker, a launcher agent, an inventory vault).

# Part 2: principles stated while building

Part 1's core principles stand as written. These were added since; the full wording and reasoning of each is in
its decision (`decisions.md`).

## How content is gated
| Principle | In short | Source |
|---|---|---|
| **The player never notices a lock** | Content that isn't unlocked yet is hidden or doesn't exist, and appears gradually before the player interacts with it. No lock icons, messages or barriers: "visually locked content kills the sandbox element of the game". | D-031 |
| **The player doesn't know the stage system exists, but may sense the world opening up** | No lock is ever seen (above), and the stage system itself stays out of sight: "i dont want the player to have knowledge of the stage system we have though it shouldrealize sometimes and its unlocking things". How the player senses it is to brainstorm ("we will need to brainstorm this better"). | owner's notes, 2026-12-18 (D-069, refining D-031) |
| **Prevent, don't block** | Wherever the game chooses from a set (recipes, spawns, loot, trades, enchantments, structure pieces), a locked thing is taken out of the set before the choice. Refusing after the fact is only an invisible safety net. | D-033 |
| **Whole mod by default, specifics where the design needs them** | A stage opens whole mods; single items, structures, ores and mobs can be placed independently of their mod. | owner's answers, 2026-12-02 (`systems/stage.md`, section 5) |
| **Progression doesn't follow mod lines** | "do not always seperate progression by mods this kills cohesion and immersion": a mod with a lot of content is split over several stages and questlines. A mod's own progression is kept where it makes sense: "a sweet spot where we dont completetly break the intented prgression of mods and dont rely entirly on them". A whole mod stays the design file's easiest unit (above), not the design's rule. | owner's notes, 2026-12-18 (D-069) |
| **Things appear in new land and everywhere at once** | After a stage: structures and ores in newly generated land, mobs everywhere. So a world is pre-generated only in a small area around spawn, which is early land anyway. | owner's answers, 2026-12-02 (`systems/worldgen.md`, section 1); owner, 2026-12-18 (D-072) |
| **A locked item that slips through stays usable** | The leak is recorded, the player isn't punished. | owner's answers, 2026-12-02 |
| **Every kind of mod is covered** | The pack is heavily modded; the gates must hold for add-ons (JER, JEP, JEED, Just Enough Breeding) and for Fabric mods running through Sinytra Connector, which will be part of the pack. | owner, after the step 3 playtest and on 2026-12-05 |
| **Difficulty comes from stages only** | Mob stats, spawns, structures, ores, loot and the player's power change as stages open, never with distance from spawn or time played ("cheap and lazy designs"). Every one of these is tweakable per stage. An existing item's stats never change; later stages bring new, stronger items. | D-039 |
| **Biomes are not locked by stage (for now)** | A mod that adds biomes is present from the start or kept to a dimension; what is found in its biomes, and its items and recipes, can still be staged. Provisional: the owner is brainstorming it. | D-035 |
| **How common biomes are is fixed when a world is made** | Never by stage: it would leave a line where new land meets old. A world keeps the values it was made with, whatever a later version of the pack says. | D-058 |

## What the player meets
| Principle | In short | Source |
|---|---|---|
| **A disguised boss hunt** | "our pack is essentially a disguised boss hunt": the player fights every boss every mod offers ("yes we will need to list them all"), "in a natural and disguised manner". **"almost all bosses should be mandatory"**: the progression needs something from each, and nobody is told to go. | owner's notes, 2026-12-18 (D-069); owner, 2026-12-24 (D-090) |
| **Hints, not quests** | Quests serve "only as hints and shouldnt be too obvious"; "i dont want to force the progression upon the player". No separate quest screen like FTB Quests': "it takes away from the immersion and its almost like we are making a new game inside minecraft", and "it also makes players hypre focused on progression instead of the normal minecraft experience". | owner's notes, 2026-12-18 (D-069) |
| **The pack speaks for itself** | "players should not have to rely on wikies and information outside the pack or in the internet. the pack should inform": recipes in the recipe viewer, books, hints. The player is never completely lost, though "getting lost from time to time is ok". Every mod's own book and in-game help are looked at when it is judged. | owner's notes, 2026-12-18 (D-069); owner, 2026-12-24 (D-090) |
| **What the progression needs can be found** | Every encounter a step of the progression requires (structures, biomes, mobs, bosses) has a way to be found (a map, a compass, a finder like the eye of ender), "without the player having to always being mindlessly exploring and looking for things and relying on generation luck to find them". | owner's notes, 2026-12-18 (D-069) |

## Vanilla
| Principle | In short | Source |
|---|---|---|
| **Vanilla behaviours stay as players know them** | A preference, not absolute. Every mod review lists what the mod changes in vanilla, for the owner to judge. Our own designs leave vanilla mechanics alone where they can and say so where they can't. | D-032 |
| **The Nether is not gated** | It stays reachable as in vanilla; its progression comes from staging the content mods inside it. | D-032 |
| **Modded dimensions with vanilla-material portals are open from the start** | Like the Nether. No portal patches. | owner's answers, 2026-12-02 |
| **The game's searches always point where the thing is** | `/locate`, and whatever else searches for a biome or a structure, finds it where the land really holds it. | owner, 2026-12-13 ("locate should always work"; D-062) |

## How we build for it
| Principle | In short | Source |
|---|---|---|
| **General mechanisms, not per-mod fixes** | A solution should work for any mod. Per-mod fixes only for what the general mechanism can't reach, and named as exceptions (D-027, D-028 are the recorded ones). | owner, 2026-11-30 (D-025 to D-028) |
| **No mod list yet: our mods must work with mods we haven't met** | The old large pack is test material only; the pack's mod list isn't decided, and many worldgen mods not in any pack yet will be added. Our systems are judged by whether they work with most mods, not with the old pack's. Claude may suggest popular candidate mods and build test sets of its own (mods added or set aside), as long as results are isolated and what was set aside would also work. One system per job, not one per kind of mod. | owner, 2026-12-12 |
| **Decide from the beginning, don't check as you go** | What is locked is determined when the world loads or a stage changes, never while the player is doing something. "Effective and dynamic". | owner, 2026-12-04 (D-033, D-034) |
| **Optimization comes first, on low-end PCs** | "Optimization is the most important part of this project": friends with low-end PCs will play a content-heavy pack. Every mod, content mods above all, is researched and its code read in full before it enters (`workflow.md`, S-04), and its problems fixed in `divine_patches`. Cost is measured, on a large pack, against the weakest PC the pack targets. **The proof is single player on the owner's own PC** (an i7-8750H with 16 GB): the pack is given about 8 GB of memory there, runs comfortably within it, and averages 60 frames a second at the least, its dips measured too ("kinda servers as proof that is well optimized"); the friends play on a dedicated server the owner hosts, and the weakest of their PCs still counts for their frames. | owner, 2026-11-29 (`backlog.md`, performance phase); owner's notes, 2026-12-18 (D-069); owner, 2026-12-18 (D-073, D-077) |
| **Every mod earns its place** | No mod enters `pack/` without a row in `modlist.md`. | part 1 ("No bloat"), `.claude/rules/the-pack.md` |
| **A mod the owner likes is made to fit** | "Usually when i see a mod that i like i will do everything for it to become compatible and to stay", once it is safe (`workflow.md`, S-03) and known (S-04): its problems are fixed, not held against it. | owner's notes, 2026-12-18 (D-069) |
| **Least code first** | config → datapack → KubeJS → custom mod, unless performance or capability demands otherwise. | `CLAUDE.md` |
| **Simple rules that intervene as little as possible** | A system of ours should be a simple heuristic: the less it changes in the game, the better. When a mechanism needs more and more rules to handle its own side effects, or costs the player time (a world taking minutes longer to create), that is a reason to stop and reconsider it, not to add another rule. | owner, 2026-12-18 (biome values parked, D-066) |
| **First see whether it can be done** | An idea that needs a system is checked, and tried small where nobody knows, before anything is built or planned on it: "we need to see if a system is doable before executing the idea, that way we know our scope and what we are dealing with". The list of systems and what is known of each: `systems/README.md`, section 5.1. | owner, 2026-12-29 (D-100) |
| **The vision shapes the tools, never the reverse** | "make sure our tools are compatible with our vision. not the other way around, where the tools shape the vision. our vision will always shape our tools." | owner's notes, 2026-12-18 (D-069) |
| **Progression is always open to change** | "we will also have plenty of differetn iterations and content mods will constatly be removed and added, progression will always be up to change": the design file and our tools take mods coming and going in their stride, and the progression's settings can change in a world already being played ("it needs to be"); biome values excepted, fixed when a world is made (D-058). | owner's notes, 2026-12-18 (D-069) |
| **Design belongs to the owner** | Claude proposes with trade-offs; nothing about progression, theme or mod choice is settled silently. | D-013, `CLAUDE.md` |

## Open, to brainstorm with the owner
- Who owns rates and attributes: our mods, existing mods, or both (`systems/README.md`, "Values by stage"). What they must do is decided (D-039); which of our mods each belongs to is decided (D-040).
- The guidance system: hints, not quests (above); which mod gives them (Questlog is the candidate, in place of FTB Quests), books and a bestiary; how the player senses the world opening up (D-069; `roadmap.md`, prompts 8a and 10).
- How the Nether's content is staged (D-032).
