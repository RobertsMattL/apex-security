#!/bin/bash
# Starts scripts/run-server.sh detached, unless it is already running. Opened in iTerm at
# login by ~/Library/LaunchAgents/com.apexsecurity.server.plist, so the server inherits
# iTerm's macOS Local Network permission (a process launchd starts directly doesn't get it).
DIR="$(cd "$(dirname "$0")" && pwd)"
if pgrep -f "$DIR/run-server.sh" >/dev/null; then
  echo "Apex Security server already running."
else
  nohup "$DIR/run-server.sh" >/dev/null 2>&1 &
  disown
  echo "Apex Security server started (log: $DIR/../data/server.log)."
fi
sleep 2
