---
name: tidy
description: Tidy our own rules, skills and tools list - count how sessions really used them, find what contradicts, repeats or went stale, and bring the owner a short table. Started by the owner, at the end of a phase or when something feels off.
disable-model-invocation: true
---

# Tidy: keep the way we work small and true

Rules only grow if nobody looks. The owner starts this at the end of a phase, or when work feels slow or a rule was missed.

1. **Count.** `perl tools/session-stats.pl` (Git Bash, under a minute) reads the logs Claude Code keeps on this PC and says, for each stretch between summaries: which skills were used, which folder rules and documents were opened, before or after the first edit. Compare with the last count, in `docs/workflow.md`, "How it is going". Opened isn't followed: say so.
2. **Read** `CLAUDE.md`, `.claude/rules/`, `.claude/skills/`, `docs/workflow.md` and Claude's memory notes, as someone new would. Look for:
   - two that disagree: the model may pick either;
   - the same rule in two places: keep the one that is open when it's needed;
   - one that no longer matches the tools, or that a tool now does by itself;
   - a file, tool or number that no longer exists;
   - a rule nobody needed this phase: into the archive, its number kept;
   - "?" in the `test` skill's table that the last runs can fill.
3. **Sizes.** `CLAUDE.md` under 200 lines; a folder file under 10 KB; a `SKILL.md` under 14 KB, since only its first 5,000 tokens come back after a summary.
4. **Does it still fit the phase?** The table "What each phase brings" in `docs/roadmap.md`: which tools were built, which procedure was done twice by hand and wants a skill, which skill nobody used.
5. **Bring the owner one table:** what, why, what you'd do. Change what he says yes to. Small slips (a dead path, a wrong time) are simply fixed.
6. **Afterwards:** the counts in `docs/workflow.md`, and his pages "How we work" and "A content mod's journey" updated in place (Claude's memory has the links).

He can also type `/doctor prompt-audit`: Claude Code's own check of the same files. It changes nothing by itself.
