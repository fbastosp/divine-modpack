---
paths:
  - "tools/**"
  - "tests/**"
---

# Our tools and test scripts (`tools/`, `tests/`)

What this PC has: Java 17 (single-file programs), Windows PowerShell 5.1, Git Bash with Perl. No Python, Node or jq.

## A tool of ours
- Its header says what it is for, when to run it and what its exit code means. It warns about what it can see by itself (another server running, too little memory) instead of leaving that to a rule.
- It gets a row in `docs/guides/tools.md` (for what, when, how long). If it tests a feature, also a row in the `test` skill's table: that is where the next session looks.
- Its report goes to `analysis/`, its working files to `.cache/`.
- A check, a measurement or a script for the test client: `.claude/skills/test/writing-a-test.md` says how to make one whose result can be believed.
- `tools/hooks/` runs inside Claude Code, `tools/git-hooks/` at a commit. They remind; only `pre-commit` refuses, for what can't be taken back (D-085).

## Traps we fell into
**PowerShell 5.1**
- A script without a byte-order mark is read in the system's code page: keep scripts plain ASCII and build other characters in code (`[char]0x00A7`), or save with the mark (E-12). Minecraft's own logs are in the system's code page too.
- `Get-Content -Raw` and writing back damages accents and arrows: edit documents with the file tools or Git Bash.
- Double quotes inside `git commit -m` get mangled: write the message to `.cache\commit-msg.txt` and use `git commit -F`.
- An `if` that gives a one-item list gives the item: write `@($x) + $list`.
- .NET calls (`[IO.File]::ReadAllText`) resolve a relative path from where the process started, not from the `cd` folder: give full paths.
- `powershell -File script.ps1 -Only a,b,c` hands over one word, `a,b,c`: split it in the script.

**Text with backslashes** (paths, regular expressions) goes through the file tools, not `sed` or a here-document passed between shells: they are eaten on the way, silently (E-13).

**Perl one-liners:** delimit with `s#...#...#`, since `\|` turns into "or" when `|` is the delimiter. An `@Override` in the replacement is read as an array and vanishes: write `\@`.

**Java single files** are read as Windows-1252: plain ASCII, the rest as `\uXXXX`. They print status to stdout and errors to stderr, since PowerShell treats redirected stderr as an error. A search-and-replace on full class names also rewrites the `import` lines.

**Files and git**
- A shell whose folder is inside a run's folder stops Windows from deleting it, and the next run fails at its cleanup: read results by full path.
- `git add a b c` stages nothing when one of the paths doesn't exist: look at `git status --short` before the commit.
- Windows refuses a write to a file another process has open at that instant: a run writes its own log with retries (T-33).
