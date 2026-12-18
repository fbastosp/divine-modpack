#!/bin/sh
# Claude Code hook (PostToolUse on Edit|Write, set in .claude/settings.json), D-067: the first time a session changes
# our mods' code (mods-src/), the code principles are put in front of Claude, so they are applied while the code is
# written, not only checked at the end. The commit is checked too: tools/git-hooks/commit-msg refuses a commit that
# changes mods-src/ without a "Principles:" line. Reads the hook's JSON on stdin; prints the context to add, or nothing.
input=$(cat)
case "$input" in
  *mods-src*) ;;
  *) exit 0 ;;
esac
# only our mods' code and build files, by the path the tool wrote
printf '%s' "$input" | grep -Eq '"file_path" *: *"[^"]*mods-src[^"]*\.(java|json|toml|gradle|properties)"' || exit 0
sid=$(printf '%s' "$input" | sed -n 's/.*"session_id" *: *"\([^"]*\)".*/\1/p')
dir="${CLAUDE_PROJECT_DIR:-.}/.cache/hooks"
mkdir -p "$dir" || exit 0
mark="$dir/principles-${sid:-unknown}"
[ -f "$mark" ] && exit 0
: > "$mark"
find "$dir" -name 'principles-*' -mtime +7 -delete 2>/dev/null
cat <<'EOF'
{"hookSpecificOutput": {"hookEventName": "PostToolUse", "additionalContext": "This session is changing our mods' code (mods-src/). The code principles bind it (D-051, D-067). Before writing more: read the review card (docs/guides/code-principles.md, section 2.1), find the rows that match this change, and keep their Must principles while writing, not only at the end. Every commit that changes mods-src/ needs a line 'Principles: C-## (how it holds), ...' naming each principle the change touches (tools/git-hooks/commit-msg refuses it otherwise), and the report goes through the checklist (docs/workflow.md, part 2) and names them."}}
EOF
