# Modpack - Performance

- **All The Leaks** — fixes memory leaks in Minecraft, mods, and Forge itself. Designed to address memory leaks that cause players to eventually need to close or crash the game after long sessions. [CurseForge](https://www.curseforge.com/minecraft/mc-mods/alltheleaks)
- **Bad Optimizations** — a compatibility/fix layer for performance mod conflicts
- Chloride
- Clumps
- Connectivity
- DespawnTweaker
- Embeddium
- **FerriteCore** — RAM usage reduction, considered essential in any modded setup
- Flerovium
- **FixGPUMemoryLeak** — fixes memory leaks on the client side [CurseForge](https://www.curseforge.com/minecraft/mc-mods/fix-gpu-memory-leak), one of the most downloaded mods in this category
- **ImmediatelyFast** — speeds up immediate mode rendering on the client
- Immersive Optimizations
- **Krypton Reforged** — networking stack optimization (Forge port of Krypton)
- **Load My fucking Tags**
- **ModernFix** — one of the best all-around mods; reduces memory and startup time while fixing many bugs
- **PacketFixer** — fixes packet-related issues and crashes
- **Radium Reforged** — Forge port of Lithium, optimizes mob AI, ticks, and physics
- Recipe Essentials
- Redirected
- **Sodium/Embeddium Dynamic Lights** — dynamic lighting addon for the renderer
- Structure Essentials

### 🧠 Memory & Stability

**All The Leaks**
Fixes memory leaks in Minecraft, mods, and Forge itself. Targets the RAM creep that causes performance to degrade over long play sessions and eventually forces crashes or restarts. Works by patching known leak sources in both vanilla code and common mod patterns. When the original mod implements its own fix, All The Leaks disables its patch to avoid conflicts.
*Known issues: None significant. Pairs best with FixGPUMemoryLeak for full coverage of both RAM and VRAM.*

**FixGPUMemoryLeak**
Fixes client-side GPU memory (VRAM) leaks that vanilla Minecraft and some mods fail to clean up. Complements All The Leaks which focuses on system RAM — together they cover both memory pools. One of the most downloaded mods in this category with no known incompatibilities.
*Known issues: None reported. No configuration needed.*

**FerriteCore**
Reduces RAM usage through memory deduplication — specifically targeting how Minecraft stores block states and model data, which multiplies aggressively in modded environments. The more mods you have, the more impactful this becomes. Considered non-negotiable in any serious modpack.
*Known issues: None. One of the safest and most universally compatible performance mods available.*

**Redirected**
An updated multiloader port of Redirector. Reduces memory usage by preventing the unnecessary creation of enum value arrays — a technique also used internally by Sodium and Lithium. In heavily modded environments the number of enums multiplies significantly, making this more impactful than it sounds. Works on both client and server.
*Known issues: None significant. Safe to run alongside all other mods on this list.*

---

### ⚙️ General Performance

**ModernFix**
One of the most impactful all-around performance mods available for Forge 1.20.1. Reduces memory usage, significantly speeds up game startup and world loading, fixes a large number of vanilla bugs, and improves general runtime performance. Considered essential in virtually every serious performance setup.
*Known issues: Occasionally conflicts with mods that patch the same startup systems. If you get crashes on launch, ModernFix is worth checking first.*

**Bad Optimizations**
A compatibility and bugfix layer specifically designed to resolve conflicts that arise when running multiple performance mods together. Patches issues that other optimization mods inadvertently create when they interact. Somewhat ironically named — it fixes bad interactions between good optimizations.
*Known issues: None. This is a passive compatibility layer with no gameplay changes.*

**Radium Reforged**
Forge port of Lithium, one of the most respected optimization mods in the ecosystem. Optimizes mob AI pathfinding, game tick scheduling, physics calculations, and various server-side systems. Delivers consistent TPS improvements with no changes to vanilla gameplay behavior.
*Known issues: Incompatible with some other AI-overhaul mods. If you use a dedicated mob AI mod, test for conflicts.*

**Immersive Optimization**
A lightweight entity-tick-scheduler that reduces server load by skipping or throttling entity ticks for mobs that are far away or outside the player's viewport. Can significantly improve TPS in entity-heavy situations. Actively maintained with Forge 1.20.1 support.
*Known issues: Create is blacklisted by default, meaning Create entities won't be optimized to avoid compatibility issues. Projectiles are excluded by default but this is configurable. Some modded entities may require manual whitelist/blacklist tuning.*

**Clumps**
Groups XP orbs together into a single entity to reduce lag when many are present in a small area — such as near mob farms or after a large fight. Also makes XP orbs collect instantly on contact instead of floating around. Server-side only for 1.17+.
*Known issues: None significant. One of the most battle-tested performance mods with 300M+ downloads.*

**DespawnTweaker**
Adjusts and improves mob despawn rules to keep entity counts from growing unchecked. Helps prevent TPS degradation in worlds that have been played for a long time or have many loaded chunks with lingering mobs. Server-side only.
*Known issues: Can interfere with mods that intentionally prevent specific mobs from despawning. May require config tuning depending on your modpack.*

---

### 🎨 Rendering & FPS

**Embeddium**
The standard Forge port of Sodium — the backbone of your entire rendering stack. Rewrites Minecraft's rendering pipeline for dramatically better GPU utilization and FPS. Most other rendering mods on this list depend on or integrate with Embeddium. Focuses specifically on mod compatibility compared to other Sodium forks.
*Known issues: Incompatible with OptiFine — this replaces it. Some visual mods that hook into the vanilla renderer may need Embeddium-specific patches to work correctly.*

**Chloride (Embeddium++)**
An addon for Embeddium that adds additional performance features and quality-of-life options including entity culling, leaves culling, faster animated model rendering, borderless fullscreen, overlay controls, and more. Essentially a feature pack built on top of Embeddium.
*Known issues: Some internal mixins have been documented to cause more problems than they solve and can occasionally make performance worse. Explicitly incompatible with Sodium Extras and Xenon — do not run alongside either. Has had crash bugs with specific mods including Create 0.6.1, Cubes without Borders, and Forgery. Worth monitoring after updates.*

**Flerovium**
Significantly improves rendering speed for items, particles, and entities. Benchmarks show over 50% faster item rendering, approximately 50% faster particle rendering, and around 30% faster entity rendering. One of the most impactful FPS mods on this list for client-side rendering.
*Known issues: None widely reported. Actively maintained.*

**ImmediatelyFast**
Optimizes immediate mode rendering — the system Minecraft uses to draw GUIs, text, overlays, and HUD elements. Lightweight and universally compatible. Noticeable improvement in any modpack with complex HUDs or many GUI mods.
*Known issues: None significant. Very safe mod with broad compatibility.*

**Sodium/Embeddium Dynamic Lights**
Adds dynamic lighting to Embeddium, allowing held items like torches and glowstone to illuminate the world around them in real time. Requires Embeddium to function.
*Known issues: Can cause minor FPS drops in situations with many simultaneous dynamic light sources. Configurable.*

---

### 🌐 Networking & Connectivity

**Krypton Reforged**
Forge port of Krypton. Optimizes Minecraft's networking stack by improving how packets are encoded and sent. Reduces bandwidth usage and improves connection stability, especially noticeable on servers with many players or high tick rates.
*Known issues: None significant for 1.20.1.*

**Connectivity**
Fixes a wide range of network connection problems including login timeouts, packet size errors, payload errors, and ghostblocks. 133M+ downloads makes it one of the most widely used network fix mods. Actively maintained.
*Known issues: Significant overlap with PacketFixer — running both is not recommended as they can conflict. Also has overlap with RandomPatches and requires a mixin blacklist entry in the RandomPatches config if used together.*

**PacketFixer**
Fixes packet and NBT errors that commonly occur in large or heavily modded setups, specifically targeting oversized chunk packets and NBT data that exceeds vanilla limits.
*⚠️ Known issues: Significant functional overlap with Connectivity. A past changelog explicitly noted a fix for "compatibility with Connectivity," indicating active conflicts between the two. Running both simultaneously is not recommended — consider dropping this in favour of Connectivity which covers more ground.*

---

### 🍳 Recipe & Structure

**Recipe Essentials**
Caches recipe lookups to prevent lag spikes during autocrafting and heavy furnace use. Reduces the size of recipe packets sent to the client, which helps in modpacks with hundreds or thousands of recipes. Also improves item comparison performance server-side.
*Known issues: Explicitly incompatible with FastSuite and Not Enough Recipe Book. If either of those are in your modpack, remove Recipe Essentials or the conflicting mod.*

**Structure Essentials**
Improves structure search performance, preventing the server lag spikes caused by treasure maps and /locate commands. Adds configurable timeouts to prevent structure searches from crashing the server. Improves compatibility between structure mods and biome mods automatically.
*Known issues: Most useful in modpacks with many structure mods. In a lightly modded or vanilla-adjacent pack the benefits are minimal. No significant incompatibilities reported.*

---

### 🏷️ Loading & Tags

**Load My F***ing Tags**
Speeds up the tag loading phase during Minecraft startup, which becomes a significant bottleneck in modpacks with large numbers of tags. The more mods you have, the more noticeable the improvement.
*Known issues: Development has been inconsistent — verify the version you're using is up to date for 1.20.1. No gameplay changes.*

Add: Noisium?, Spark?, nether portal fix, too fast?, Bocchium?, Calm The Leaks?, Fast Painting?, , TerraBlenderFix? **AsyncParticles(Archived)? FastSuite ? Structure Layout Optimizer?**

Mods to watch out for: Chloride, immersive optimization, despawn tweaker