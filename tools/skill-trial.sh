#!/bin/sh
# Does the right skill start? (D-087) Opens a short trial conversation on this folder with a sentence as the owner would
# write it, stops it after half a minute, and prints its first steps and the folder rules that loaded. Run it when a
# skill is new or its description changed, from Git Bash, in the repo:
#
#   sh tools/skill-trial.sh "i wanna try the compass myself in the game"
#   sh tools/skill-trial.sh "check this mod for me: <link>" 60        (seconds; default 32)
#
# It can only read (no commands, no changes), is not kept in the list of conversations, and costs a little of the
# owner's usage: a few sentences, not dozens. A sentence that needs no skill should start none: try one of those too.
[ -n "$1" ] || { echo "give a sentence, as the owner would write it"; exit 2; }
cd "$(git rev-parse --show-toplevel)" || exit 2
out=.cache/skill-trials; mkdir -p "$out"; id=$(date +%H%M%S)-$$
log="$out/$id.jsonl"; loaded="$(cygpath -m "$PWD")/$out/$id.loaded"
settings="{\"hooks\":{\"InstructionsLoaded\":[{\"hooks\":[{\"type\":\"command\",\"command\":\"cat >> '$loaded'; echo >> '$loaded'\"}]}]}}"
timeout "${2:-32}" claude -p "$1" --model opus --effort low --no-session-persistence --settings "$settings" --strict-mcp-config \
  --tools "Read,Glob,Grep,Skill" --allowedTools "Read,Glob,Grep,Skill" --output-format stream-json --verbose < /dev/null > "$log" 2>/dev/null
echo "\"$1\""
echo "first steps:"
grep -o '"type":"tool_use","id":"[^"]*","name":"[^"]*","input":{.\{0,110\}' "$log" | head -n 5 |
  sed 's/.*"name":"\([^"]*\)","input":{/  \1  /; s/"caller".*//; s/[\\"{}]\{1,\}/ /g'
echo "folder rules that loaded:"
grep '"path_glob_match"' "$loaded" 2>/dev/null | grep -o 'rules[\\/]*[a-z-]*\.md' | sort -u | sed 's/.*[\\/]/  /'
rm -f "$loaded"
