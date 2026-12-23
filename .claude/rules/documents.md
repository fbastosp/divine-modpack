---
paths:
  - "docs/**"
---

# The documents (`docs/`)

They are this project's memory: a conversation ends, these stay. Which one holds what: `docs/README.md`.

- **One current document per topic.** Look for the one that covers it and extend it. A new file needs a topic none of them has, and a row in `docs/README.md`.
- **They say how things are now,** not how they got there. Attempts, measurements and what was dropped go in a worklog, `docs/archive/YYYY-MM-DD-<topic>.md`.
- **What is no longer true moves to `docs/archive/`** with a banner saying what replaced it. Nothing is deleted. When a document moves, fix every reference to it: `git grep` its name in docs, code comments, tools and tests.
- **`docs/decisions.md` is only added to:** the next `D-###`, the date, what was decided, why, the alternatives, the owner's words as he wrote them; and its row in the index by topic. A changed decision is a new entry.
- **`docs/vision.md` changes only when the owner states a principle.**
- **`docs/backlog.md` holds open work only,** each item with its phase. Finished ones go to the worklog.
- **The header** (Status, Updated, Scope, Read when) is kept true: change "Updated" with the content.
- **Written to be read by someone who wasn't here:** plain words, no codes or names that only this conversation knows. The owner reads these too.
- The repo is public: no keys, no invite links, nothing private about anyone.
