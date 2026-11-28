# Mod Idea - ForgeRock

**What actually becomes manageable**

- Pick Bedrock 1.20 addon format (well documented, stable schemas)
- Pick Forge 1.20.1 as the target
- Your mod becomes a **Forge mod that acts as a runtime** for Bedrock addon files

The JSON parsing side is actually not that bad. Bedrock's behavior pack schemas are well documented on bedrock.dev, and you'd essentially be writing a loader that reads them and registers equivalent Forge content. Entity components, item definitions, recipe files — these are all just JSON, and Forge has APIs for all of those concepts.

**The real hard parts**

The **entity component system** is the biggest chunk of work. Bedrock defines entity behavior entirely through composable JSON components like `minecraft:behavior.nearest_attackable_target` or `minecraft:movement.jump`. Java entities are defined in code through class inheritance. You'd need to build a component-to-behavior mapping layer from scratch, essentially writing a mini ECS (entity component system) on top of Forge's entity model. Doable, but meaty.

The **JavaScript scripting API** is also substantial. You'd need to embed a JS runtime (GraalVM Polyglot would be the modern choice) and then implement enough of the Bedrock Scripting API surface that common scripts actually run — things like `world.getPlayers()`, dimension access, block setting, event subscriptions. You wouldn't need 100% coverage on day one, just enough for the most common patterns.

Resource packs are actually the **easiest** part surprisingly — Java Edition already has a resource pack system and the formats are similar enough that geometry models would be the main conversion challenge. There are already community tools that convert Bedrock geometry JSON to Java model JSON.

---

**Phase 1 — The foundation (hardest to get wrong, easiest to underestimate)**

Before any Bedrock content works, you need a Forge mod that can load `.mcpack`/`.mcaddon` zip files, parse the `manifest.json` inside them, and build an internal registry of what's in the pack. This is boring infrastructure work but everything else sits on top of it. You also need to decide your data model — how you represent a "loaded Bedrock pack" in memory — because changing it later is painful. This phase should also nail down your Molang evaluator, since Molang is Bedrock's expression language used everywhere (animations, conditions, component values). It's a small scripting language but you need a working interpreter for it early because it bleeds into almost everything else.

Estimated effort: 3–6 weeks. Feasibility: straightforward.

---

**Phase 2 — Items and recipes (your first real win)**

Items are defined in a JSON file inside a behavior pack, and all attributes must be defined using item components [Bedrock](https://bedrock.dev/docs/stable/Item) — things like `minecraft:max_stack_size`, `minecraft:fuel`, `minecraft:food`. These map very cleanly to Forge's item registration API. You parse the JSON, read the components, and call the equivalent Forge methods. Recipes (crafting, smelting, stonecutter) are also pure JSON with well-defined schemas and Forge has direct equivalents for all of them.

This is the phase where you get something **visibly working** for the first time, which matters for motivation and for attracting contributors. A Bedrock item with a texture showing up in a Forge inventory is a compelling demo.

Estimated effort: 4–8 weeks. Feasibility: high.

---

**Phase 3 — Blocks**

Blocks are slightly harder than items because of blockstates (Bedrock has its own `minecraft:block_states` component system), geometry references, and the fact that blocks can have custom collision boxes and render shapes. But the JSON schema is well documented and Forge's block registration is expressive enough to cover most cases. Custom block geometry (non-cube shapes) is where you'll hit friction — Bedrock geometry is defined in a JSON format that doesn't directly match Java's model system.

Estimated effort: 6–10 weeks. Feasibility: high for simple blocks, medium for complex geometry.

---

**Phase 4 — Resource pack rendering**

Textures are easy — it's just file mapping. The hard part is Bedrock's geometry format. Client entity definitions define what resources a mob requires, referencing render controllers, geometry, and textures by name. [Bedrock](https://bedrock.dev/docs/stable/Entities) Bedrock geometry files define bones and pivots in a JSON structure that's quite different from Java's per-face model JSON. You'd need a converter that bakes Bedrock geometry into Java-compatible model JSON at load time. There are community tools that do this for static conversion — you'd want to integrate that logic into your runtime loader.

Estimated effort: 6–12 weeks. Feasibility: medium. Animation playback (walking cycles etc.) would be a stretch goal here.

---

**Phase 5 — Entities (the big one)**

This is the hardest phase by far. Components are logical building blocks that make up Minecraft entities — things like setting the size of an entity or giving it the ability to swim. It is impossible to create your own components; the entire list is hard-coded by Microsoft. [Bedrock Wiki](https://wiki.bedrock.dev/entities/entity-intro-bp) There are over 100 behavior components (`minecraft:behavior.nearest_attackable_target`, `minecraft:movement.jump`, `minecraft:ageable`, etc.). You'd need to implement each one as a Forge-side AI goal or attribute modifier. You wouldn't need all 100 on day one — a useful 80/20 approach would be implementing the ~20 most commonly used components that cover the majority of addon entities in the wild.

The entity event system (add/remove component groups dynamically) also needs to work because that's how Bedrock entities change state — a zombie becoming a drowned, a baby growing up, etc.

Estimated effort: 3–6 months of focused work. Feasibility: achievable for a subset, full parity is very long-term.

---

**Phase 6 — Scripting API**

The JavaScript layer is optional for a first release since many popular addons don't use it heavily. When you get to it, GraalVM Polyglot is the right choice for embedding a JS runtime in a Java/Kotlin Forge mod. You'd then need to implement the Bedrock Scripting API surface — world access, entity queries, event subscriptions — as Java objects exposed to the JS context. Start with the most-used APIs and expand from there.

Estimated effort: 2–4 months for useful coverage. Feasibility: medium.

---

**Overall feasibility verdict**

A genuinely useful v0.1 — loading addon items, blocks, recipes, textures, and simple entities — is probably **6–9 months of serious part-time work** for one skilled person who knows both Forge modding and is willing to read Bedrock documentation deeply. The schema is well documented, Forge is expressive, and the problem is mostly about volume of work rather than unsolvable technical puzzles.

The realistic failure mode isn't technical impossibility — it's losing motivation during Phase 5 when entities get tedious. That's almost certainly what happened with FabricRock.

---

**Items: ~45 components**

The full list is actually quite manageable. Things like `minecraft:food`, `minecraft:fuel`, `minecraft:durability`, `minecraft:enchantable`, `minecraft:wearable`, `minecraft:shooter`, `minecraft:throwable`, `minecraft:damage`, `minecraft:digger`, `minecraft:max_stack_size`, `minecraft:cooldown`, `minecraft:projectile`, `minecraft:repairable`... The complete list comes to about 45 usable components. Nearly every single one has a direct Forge equivalent. This is genuinely the easy part of the project.

**Blocks: ~35 components**

Similarly compact. `minecraft:collision_box`, `minecraft:destructible_by_mining`, `minecraft:flammable`, `minecraft:friction`, `minecraft:geometry`, `minecraft:light_emission`, `minecraft:loot`, `minecraft:placement_filter`, `minecraft:crafting_table`, `minecraft:tick`, `minecraft:redstone_conductivity`... Around 35 usable ones. Again, Forge has APIs for essentially all of these.

**Entities: ~175 components**

With over 175 different components available, entity components are the heart of how you customize mobs. [Microsoft Learn](https://learn.microsoft.com/en-us/minecraft/creator/documents/entitycomponentsguide?view=minecraft-bedrock-stable) This is where the number jumps significantly. They break down into rough categories:

- **Attribute components** (~30): health, movement speed, attack damage, knockback resistance, follow range — these map directly to Forge's attribute system, very straightforward
- **AI behavior components** (~80): everything prefixed with `minecraft:behavior.*` — random walk, follow owner, nearest attackable target, flee sun, etc. These each map to a Forge `Goal` class, most of which already exist in Java
- **Sensor/trigger components** (~20): environment sensor, damage sensor, block sensor — these map to Forge event listeners
- **Physical property components** (~25): breathable, buoyant, burns in daylight, can climb, can fly, collision box — these are attributes or capability flags in Forge
- **Interaction components** (~20): rideable, breedable, ageable, tameable, interact — these have Forge equivalents but vary in complexity

**The 80/20 reality**

The important insight is that across all ~175 entity components, probably 25-30 of them appear in the vast majority of custom addon entities. Things like `minecraft:health`, `minecraft:movement`, `minecraft:collision_box`, `minecraft:behavior.random_stroll`, `minecraft:behavior.nearest_attackable_target`, `minecraft:ageable`, `minecraft:tameable`, `minecraft:breedable`, `minecraft:damage_sensor`, `minecraft:type_family`. If you implement those ~30 well, you cover probably 80%+ of real-world addon entities.

**Total scope in numbers**

| Category | Total components | Forge equivalent complexity |
| --- | --- | --- |
| Items | ~45 | Low — mostly 1:1 |
| Blocks | ~35 | Low-medium |
| Entity attributes | ~30 | Low — direct attribute mapping |
| Entity AI behaviors | ~80 | Medium — Forge Goals exist, need wiring |
| Entity sensors/triggers | ~20 | Medium — event system mapping |
| Entity physical/interaction | ~25 | Low-medium |
| **Total** | **~235** |  |

So the full scope is about 235 components across everything, but realistically a useful v1 only needs to implement maybe 80-100 of the most common ones. That's a large but entirely enumerable and finite body of work — which is exactly what makes this different from the Java compat problem where the surface area is unbounded.