#!/bin/bash
# Apex Security server installer (macOS). Run it from a clone, or with the one-liner:
#   curl -fsSL https://raw.githubusercontent.com/RobertsMattL/apex-security/main/install.sh | bash
#
# Installs the dependencies (Homebrew: node, ffmpeg, mediamtx, python@3.12), clones the repo with
# its submodule (unless run from inside a clone), creates the detector's Python venv, writes .env,
# installs the server's npm packages, starts the server and creates its admin account. Safe to re-run: it updates in place.
#
# Environment:
#   APEX_DIR=~/apex-security   where to clone (ignored when run from inside a clone)
#   APEX_NO_START=1            install only, don't start the server
#   APEX_ADMIN_USER / APEX_ADMIN_PASS
#                              the server's admin account; asked for when unset
set -euo pipefail

REPO="RobertsMattL/apex-security"
PY_FORMULA="python@3.12"

say()  { printf '\033[1;36m==>\033[0m %s\n' "$*"; }
die()  { printf '\033[1;31mError:\033[0m %s\n' "$*" >&2; exit 1; }

# Everything runs inside main(), called on the last line: with `curl ... | bash`, bash reads the
# script from stdin as it goes, so a command that reads stdin (brew does) would swallow the rest
# of it. Defining main first makes bash read the whole script before running any of it, and
# main's stdin is /dev/null. Prompts read from /dev/tty.
main() {
[ "$(uname -s)" = "Darwin" ] || die "this installer supports macOS only."

# --- Homebrew -------------------------------------------------------------------------------
if ! command -v brew >/dev/null 2>&1; then
  for b in /opt/homebrew/bin/brew /usr/local/bin/brew; do [ -x "$b" ] && eval "$("$b" shellenv)" && break; done
fi
command -v brew >/dev/null 2>&1 || die "Homebrew is required: https://brew.sh"

# --- System dependencies --------------------------------------------------------------------
node_ok() {
  command -v node >/dev/null 2>&1 || return 1
  node -e 'const [a,b]=process.versions.node.split(".").map(Number); process.exit(a>22||(a===22&&b>=13)?0:1)'
}
say "Installing dependencies with Homebrew"
pkgs=(ffmpeg mediamtx "$PY_FORMULA")
node_ok || pkgs+=(node)
for p in "${pkgs[@]}"; do
  brew list --formula "$p" >/dev/null 2>&1 || brew install "$p"
done
node_ok || die "Node.js 22.13 or newer is required (found $(node -v 2>/dev/null || echo none))."
PYTHON="$(brew --prefix "$PY_FORMULA")/bin/python3.12"
[ -x "$PYTHON" ] || die "couldn't find $PYTHON"

# --- Source ---------------------------------------------------------------------------------
script_dir="$(cd "$(dirname "${BASH_SOURCE[0]:-$0}")" 2>/dev/null && pwd || true)"
if [ -n "$script_dir" ] && [ -f "$script_dir/server/package.json" ] && [ -d "$script_dir/.git" ]; then
  ROOT="$script_dir"
  say "Using the clone at $ROOT"
else
  ROOT="${APEX_DIR:-$HOME/apex-security}"
  if [ -d "$ROOT/.git" ]; then
    say "Updating $ROOT"
    git -C "$ROOT" pull --ff-only
  else
    say "Cloning $REPO into $ROOT"
    git clone "https://github.com/$REPO.git" "$ROOT"
  fi
fi
cd "$ROOT"
git submodule update --init --recursive

# --- Detector venv --------------------------------------------------------------------------
YOLO="$ROOT/vendor/tacticalRtsp/yolo"
VENV="$YOLO/.venv"
if [ ! -x "$VENV/bin/python" ]; then
  say "Creating the detector's Python venv"
  "$PYTHON" -m venv "$VENV"
fi
say "Installing detector packages (PyTorch and YOLO: this can take a few minutes)"
"$VENV/bin/pip" install --quiet --upgrade pip
"$VENV/bin/pip" install --quiet -r "$YOLO/requirements.txt"

# --- .env -----------------------------------------------------------------------------------
if [ ! -f .env ]; then
  say "Writing .env"
  sed -e "s|^DETECTOR_PYTHON=.*|DETECTOR_PYTHON=$VENV/bin/python|" \
      -e "s|^DETECTOR_MODEL=.*|DETECTOR_MODEL=yolo11s.pt|" \
      .env.example > .env
else
  say "Keeping the existing .env"
fi

# --- Server ---------------------------------------------------------------------------------
say "Installing server packages"
(cd server && npm install --no-audit --no-fund --loglevel=error)
mkdir -p data

# --- Where the server is reachable ---------------------------------------------------------
# A setting from .env, or nothing if it isn't set (always succeeds, so set -e doesn't stop the script).
env_val() { grep -E "^$1=" .env 2>/dev/null | tail -1 | cut -d= -f2- | sed -e "s/^[\"']//" -e "s/[\"']$//" || true; }
PORT="$(env_val PORT)"; PORT="${PORT:-8780}"
SCHEME=http; CURL=(curl -fsS)
if [ -n "$(env_val TLS_CERT)" ]; then SCHEME=https; CURL+=(-k); fi
BASE="$SCHEME://127.0.0.1:$PORT"
RTSP_PORT="$(env_val RTSP_PORT)"; RTSP_PORT="${RTSP_PORT:-8564}"
API_PORT="$(env_val MEDIAMTX_API_PORT)"; API_PORT="${API_PORT:-9987}"
WS_SCHEME=ws; [ "$SCHEME" = https ] && WS_SCHEME=wss

# "label address" lines: PUBLIC_HOST, then LAN and VPN (100.64.0.0/10) IPv4 addresses.
host_lines() {
  local pub; pub="$(env_val PUBLIC_HOST)"
  [ -n "$pub" ] && echo "PUBLIC_HOST $pub"
  ifconfig 2>/dev/null | awk '/inet /{print $2}' | while read -r a; do
    case "$a" in
      127.*) ;;
      10.*|192.168.*|172.1[6-9].*|172.2[0-9].*|172.3[01].*) echo "LAN $a" ;;
      100.6[4-9].*|100.[7-9][0-9].*|100.1[01][0-9].*|100.12[0-7].*) echo "VPN $a" ;;
      *) echo "other $a" ;;
    esac
  done
}

print_endpoints() {
  local first=""
  echo
  printf '\033[1mServer endpoints\033[0m\n'
  echo "  Web console + REST API (also the server address for the Android app):"
  while read -r label addr; do
    [ -z "$first" ] && first="$addr"
    printf '    %-28s %s\n' "$SCHEME://$addr:$PORT" "($label)"
  done < <(host_lines)
  printf '    %-28s %s\n' "$SCHEME://localhost:$PORT" "(this machine)"
  local h="${first:-localhost}"
  echo "  WebSocket:     $WS_SCHEME://$h:$PORT/ws"
  echo "  Health check:  $SCHEME://$h:$PORT/api/health"
  echo "  RTSP (live):   rtsp://$h:$RTSP_PORT/cam_<camera-id>   (needs a stream token from the API)"
  echo "  MediaMTX API:  http://127.0.0.1:$API_PORT   (this machine only)"
  echo "  Server log:    $ROOT/data/server.log"
}

if [ "${APEX_NO_START:-}" = "1" ]; then
  say "Installed. Start the server with:  nohup $ROOT/scripts/run-server.sh >/dev/null 2>&1 &"
  echo "Then create the admin account in the app or the browser console."
  print_endpoints
  exit 0
elif pgrep -f "$ROOT/scripts/run-server.sh" >/dev/null; then
  say "The server is already running. Restart it to pick up changes:"
  echo "    pkill -f run-server.sh; pkill -f 'tsx src/index.ts'; nohup $ROOT/scripts/run-server.sh >/dev/null 2>&1 &"
else
  say "Starting the server (log: $ROOT/data/server.log)"
  nohup "$ROOT/scripts/run-server.sh" >/dev/null 2>&1 &
  disown || true
fi

# --- Admin account --------------------------------------------------------------------------

say "Waiting for the server"
health=""
for _ in $(seq 1 60); do
  health="$("${CURL[@]}" "$BASE/api/health" 2>/dev/null || true)"
  [ -n "$health" ] && break
  sleep 1
done
[ -n "$health" ] || die "the server didn't come up on $BASE: see $ROOT/data/server.log"

if [[ "$health" == *'"setupRequired":true'* ]]; then
  ADMIN_USER="${APEX_ADMIN_USER:-}"
  ADMIN_PASS="${APEX_ADMIN_PASS:-}"
  if [ -z "$ADMIN_USER" ] || [ -z "$ADMIN_PASS" ]; then
    [ -r /dev/tty ] || die "no terminal to ask for the admin account: set APEX_ADMIN_USER and APEX_ADMIN_PASS"
    say "Create the server's admin account"
    while [ -z "$ADMIN_USER" ]; do
      read -r -p "  Username: " ADMIN_USER </dev/tty
    done
    while [ -z "$ADMIN_PASS" ]; do
      read -r -s -p "  Password (8+ characters): " p1 </dev/tty; echo
      if [ "${#p1}" -lt 8 ]; then echo "  Too short."; continue; fi
      read -r -s -p "  Confirm password: " p2 </dev/tty; echo
      if [ "$p1" = "$p2" ]; then ADMIN_PASS="$p1"; else echo "  Passwords don't match."; fi
    done
  fi
  [ "${#ADMIN_PASS}" -ge 8 ] || die "the admin password must be at least 8 characters."
  body="$(ADMIN_USER="$ADMIN_USER" ADMIN_PASS="$ADMIN_PASS" node -e \
    'process.stdout.write(JSON.stringify({username: process.env.ADMIN_USER, password: process.env.ADMIN_PASS}))')"
  if printf '%s' "$body" | "${CURL[@]}" -o /dev/null -X POST "$BASE/api/setup" -H 'content-type: application/json' --data-binary @-; then
    say "Admin account '$ADMIN_USER' created"
  else
    die "creating the admin account failed: see $ROOT/data/server.log"
  fi
else
  say "The server already has an admin account; keeping it"
fi

print_endpoints
echo
echo "Sign in with the admin account in the browser or the Android app."
echo "Setup details: $ROOT/README.md"
}

main "$@" </dev/null
