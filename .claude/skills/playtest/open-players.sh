#!/usr/bin/env bash
# Opens Safari tabs for a manual multiplayer playtest of Worldwide Walter.
#
#   ./open-players.sh                 # opens 1 tab for the host, at the welcome screen
#   ./open-players.sh ABCD            # opens 3 more tabs that join game ABCD
#   ./open-players.sh --players 5 ABCD
#   ./open-players.sh --url http://localhost:8080 ABCD
#
# The host tab has to create the game first: the game id only exists afterwards.
set -euo pipefail

URL="http://localhost:4200"
PLAYERS=3
GAME_ID=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --url) URL="${2:?--url needs a value}"; shift 2 ;;
    --players) PLAYERS="${2:?--players needs a value}"; shift 2 ;;
    -h|--help) sed -n '2,9p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    -*) echo "unknown option: $1" >&2; exit 1 ;;
    *) GAME_ID="$1"; shift ;;
  esac
done

URL="${URL%/}"

if [[ -n "$GAME_ID" ]]; then
  GAME_ID="$(printf '%s' "$GAME_ID" | tr '[:lower:]' '[:upper:]')"
  if [[ ! "$GAME_ID" =~ ^[A-Z0-9]{4}$ ]]; then
    echo "Game id must be 4 characters (got '$GAME_ID')." >&2
    exit 1
  fi
fi

# Any HTTP answer counts as "running" — the backend alone returns 404 on /.
if ! curl -s -o /dev/null --max-time 3 "$URL" 2>/dev/null; then
  echo "No app answering at $URL — start it first (see the playtest skill)." >&2
  exit 1
fi

urls=()
if [[ -z "$GAME_ID" ]]; then
  urls+=("$URL")
else
  for ((i = 0; i < PLAYERS; i++)); do
    urls+=("$URL/?gameId=$GAME_ID")
  done
fi

# Build the AppleScript: one new window, one tab per url.
script="tell application \"Safari\"
  activate
  make new document with properties {URL:\"${urls[0]}\"}
  set targetWindow to front window
"
for u in "${urls[@]:1}"; do
  script+="  tell targetWindow to make new tab with properties {URL:\"$u\"}
"
done
script+="end tell"

osascript -e "$script" >/dev/null

if [[ -z "$GAME_ID" ]]; then
  cat <<TXT
Opened the host tab at $URL.
Enter a name, create the game, read the 4-character game id from the lobby, then:

  $0 <GAME_ID>
TXT
else
  echo "Opened $PLAYERS player tab(s) for game $GAME_ID. Each tab needs its own player name."
fi
