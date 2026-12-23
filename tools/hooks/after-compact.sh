#!/bin/sh
# Claude Code hook (SessionStart, matcher "compact", set in .claude/settings.json), D-087: runs right after a long
# conversation was summarized to make room. CLAUDE.md, the memory index and the start of the skills used last come back by
# themselves (seen in a trial, 2026-12-23), and so can the rules of the last files' folders; the documents and the code that
# were read do not. This prints what is gone, how it comes back, and what is in progress. Facts, not orders; nothing is
# blocked. Reads the hook's JSON on stdin; what it prints is added to the conversation. Pure ASCII, POSIX sh (Git Bash). Try it: echo '{}' | sh tools/hooks/after-compact.sh
input=$(cat)
cd "${CLAUDE_PROJECT_DIR:-.}" 2>/dev/null || exit 0
log=$(printf '%s' "$input" | sed -n 's/.*"transcript_path" *: *"\([^"]*\)".*/\1/p' | sed 's/\\\\/\//g')

changed=$(git status --short 2>/dev/null)
n=$(printf '%s' "$changed" | grep -c .)
last=$(git log -1 --format='%h %s' 2>/dev/null | cut -c1-100)
if [ "$n" -gt 0 ]; then
  files=$(printf '%s\n' "$changed" | head -n 8 | sed 's/^...//' | tr '\n' ',' | sed 's/,$//; s/,/, /g')
  [ "$n" -gt 8 ] && files="$files, and $((n - 8)) more"
  work="$n file(s) not committed: $files."
else
  work="everything is committed."
fi

# the test servers' and test games' own process files, and any other Java the PC runs (tasklist answers in a second)
java=$(tasklist //FO CSV //NH 2>/dev/null | grep -i '^"java' | cut -d, -f1,2 | tr -d '"' | sed 's/,/ /' | tr '\n' ';' | sed 's/;$//; s/;/, /g')
[ -z "$java" ] && java="none"

cat <<EOF
This conversation was just summarized to make room. Here: CLAUDE.md, the memory index, the summary, the start of the skills used last. Not here any more: the documents and the code read before it. A folder's rules (.claude/rules/) come back when a file there is opened with the file tools; a skill, whole, when it is used again.
- Work in progress: $work Last commit: $last
- Java programs running now (test servers, a test game, or the owner's own game): $java
- The summary may shorten what the owner said. A choice he made in this conversation belongs in docs/decisions.md in his own words${log:+; the whole conversation is in $log}
EOF
exit 0
