# When a stage opens: how the recipe viewer catches up

Status: **options for the owner, 2026-12-05. Nothing here is decided.** Asked for by the owner: "build me a document with all the options, explain how they work, their limitations and consequences."

## The problem
When a stage opens, new recipes start to exist. The server knows at once (7 ms). The player's recipe viewer (JEI) has to learn about them too. Today that makes JEI rebuild everything it knows, and while it does, the game freezes.

What is measured:

| Where | The freeze |
|---|---|
| Our test set (JEI 15.20, Alex's Mobs, JER, JEP, JEED), automated client test | one frame of 531 ms when the stage opens |
| The old instance's own logs, about 180 mods | JEI took 2 to 3 s for a later start in a session, 8 to 11 s for the first |

So the freeze grows with the mod list, and a stage usually opens at the worst moment: when a boss dies.

## Two facts everything below rests on
1. **JEI rebuilds itself whenever the game tells it "the recipes changed".** It has no "here are a few more" mode for other mods' pages: each mod's JEI part builds its own pages once, when JEI starts.
2. **JEI's rebuild happens in one block on the game's main thread.** It can't be spread out or moved to the background from outside JEI.

## The options

### A. Send the new list at once (what is built)
**How it works.** When a stage opens, the server sends every player the new recipe list. The game tells JEI the recipes changed, and JEI rebuilds itself.

**What the player experiences.** A freeze at the moment the stage opens, as long as JEI's rebuild.

**Limitations.**
- The freeze grows with the mod list.
- It lands at the moment of the unlock, often mid-fight.

**Consequences.** Nothing extra to maintain. Every principle is kept: a locked recipe exists nowhere on the player's computer. JEI is always built from the true state of the world.

**Status.** Built and measured.

### B. Send the new list at a calm moment
**How it works.** The server is right at once, as in A. Each player's game gets the new list later, at a moment where a pause isn't felt. Two variants:
- **B1, the next screen:** when the player next opens a screen (inventory, crafting table, chest), or at once if one is open.
- **B2, a natural break:** when the player sleeps, dies, changes dimension or joins; with B1 as the fallback if none of those happens within a few minutes.

**What the player experiences.** No freeze in the fight. The same freeze later: on opening the inventory (B1), or under a fade or loading screen where it is expected (B2). With B2 the new content "arrives overnight".

**Limitations.**
- The freeze isn't smaller, only moved. With a large pack, B1 means the inventory takes seconds to open once after each unlock.
- Between the unlock and the update, the player's JEI is out of date. Crafting is unaffected (the server decides), but a recipe that already works isn't shown yet.
- B2 delays when the player can look the new things up. On a server, each player gets it at their own moment.

**Consequences.** Little to maintain. Every principle is kept. B2 touches how an unlock feels, which belongs to the guidance system the owner is still designing.

**Status.** Not built. Simple to build.

### C. Send everything from the start, hide in JEI
**How it works.** Players' games receive every recipe when they join, locked ones included. JEI is told to hide the locked ones. When a stage opens, JEI is told to show that stage's recipes. No rebuild.

**What the player experiences.** No freeze when a stage opens.

**Limitations.**
- The locked recipes sit in the game's recipe list on the player's computer, where every mod can read them. Anything that lists recipes on its own could show them: another recipe viewer, a guide book, a machine's hints.
- A mod that previews crafting on the player's side could show a result that the server then refuses. That is a lock the player notices.
- These risks grow with the number of mods, and each new mod has to be checked.
- It is hiding after the fact, not preventing (D-033 broken on the player's side).

**Consequences.** We would be chasing leaks mod by mod. The leak checker could not find them, because they are in other mods' screens.

**Status.** Not built.

### D. Show everything to JEI only
**How it works.** The game's recipe list on the player's computer stays filtered, as in A, so other mods only ever see what exists. The full list is kept aside. It is put in place only during the moment JEI builds itself, then taken out again. JEI hides the locked recipes and, when a stage opens, shows that stage's.

**Does it need a reload?** No. Nothing is reloaded or restarted when a stage opens: JEI already knows the recipes and just stops hiding them. JEI is rebuilt only in the cases where it would be anyway: joining a world, and the rare full datapack reload (`/reload`).

**What the player experiences.** No freeze when a stage opens.

**Limitations.**
- **It needs a patch inside JEI.** To show JEI the full list without other mods seeing it, the swap must wrap exactly the moment JEI builds itself. From outside JEI that moment can't be isolated: other mods react to the same signal. So it means changing one point in JEI's code. The patch depends on JEI's version and must be re-checked at every JEI update.
- **Some pages need a slower check.** Most recipe pages are the game's own recipe objects and can be judged instantly. Pages that a mod wraps in its own format have to be looked at one by one in the background after JEI starts. Until that finishes, just after joining, a locked page of such a mod could be seen. How many mods do this isn't known yet.
- **The locked recipes' data is on the player's computer.** Nothing displays it. Someone inspecting the game's memory could find it.
- **On a server, joining sends about twice the recipe data** (the filtered list for the game, the full one for JEI).

**Consequences.** The most to maintain: a JEI patch, a second list, and the background check. In return, the pause is gone whatever the size of the pack, and other mods' screens stay clean.

**Status.** Not built. Based on reading JEI's code, not on a test.

### E. Tell JEI only about the new recipes
**How it works.** As in A, but without the "recipes changed" signal. The new recipes are added to the game's list quietly, and handed to JEI through its official "add these recipes" door.

**What the player experiences.** No freeze. But some new pages would be missing until the next time JEI starts (the next session).

**Limitations.**
- JEI's official door works for the standard kinds of recipe: crafting, smelting, smithing and the like. A mod's own machine pages are built by that mod's code when JEI starts, and can't be added afterwards from outside.
- So after an unlock, JEI would show the new crafting recipes but not, for example, a new machine's recipes, until the player rejoins. An incomplete JEI is confusing.
- Other things that listen for "recipes changed" (some guide books) wouldn't refresh either.

**Consequences.** No JEI patch and every principle kept, but the result is incomplete. Could serve as a helper to B: show the standard recipes at once, and do the full update at the calm moment.

**Status.** Not built.

### F. A viewer that rebuilds in the background (EMI)
**How it works.** EMI is another recipe viewer. As far as I know it rebuilds itself on a background thread, so a rebuild doesn't freeze the game; it shows "reloading" for a few seconds. With it, option A would cost no freeze.

**Limitations.**
- **Unverified.** I haven't tested EMI's behaviour or measured it.
- JER and JEP are JEI add-ons. For them to work with EMI on this Minecraft version, JEI has to be installed as well, and then JEI would still rebuild itself on the main thread. So the freeze might simply remain.
- It changes the pack's recipe viewer, which is a mod-list decision the owner has open (EMI or JEI).
- Our JEI code (hiding entries) would need an EMI counterpart.

**Consequences.** If it worked, it would solve the problem at its root with the simplest approach (A). It needs a test before it can be counted on.

**Status.** An idea to test.

## Side by side
| | A | B | C | D | E | F |
|---|---|---|---|---|---|---|
| Freeze when a stage opens | grows with the pack | none in the fight; later | none | none | none | none, if it works |
| A locked recipe exists on the player's computer | no | no | yes, visible to mods | yes, but only JEI sees it | no | no |
| Other mods' screens stay clean | yes | yes | no | yes | yes | yes |
| JEI complete after an unlock | yes | yes, after the calm moment | yes | yes | no, until the next session | yes |
| Depends on JEI's inner code | no | no | no | yes | no | no |
| Work to keep it running | none | little | a lot (chasing leaks) | most (a patch per JEI version) | some | an EMI counterpart |
| Tested | yes | no | no | no | no | no |

## What isn't known
- How long JEI's rebuild takes with the final mod list. The old instance suggests seconds.
- How many mods wrap their recipe pages (matters for D's background check).
- Whether EMI, with JEI installed beside it for the add-ons, avoids the freeze (F).
- Whether a newer JEI version rebuilds faster.

All four can be measured with the automated client test (`docs/test-tools.md`): it reports the longest frame when a stage opens, whether JEI restarted, what of a locked mod is visible before its stage, and pages left with a hole.

## Claude's view
- **A alone won't do** for a large pack.
- **C is the one to avoid:** fast, but it gives up the principle in a way that gets worse with every mod.
- **D is the only option that is both instant and clean,** at the price of a patch inside JEI.
- **B is the safe fallback,** and B2 could even feel deliberate ("the world changes while you sleep"), but that is a design choice for the owner.
- **F deserves one test** before anything else is built, because if it holds, the simplest approach is enough.

Proposed order: test F (an hour), then build D behind a switch and measure it against A with the client test, keeping B as the fallback.
