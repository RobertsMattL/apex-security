#!/bin/bash
# Apex Security server installer (macOS). Run it from a clone, or with the one-liner:
#   gh api repos/RobertsMattL/apex-security/contents/install.sh -H 'Accept: application/vnd.github.raw' | bash
#
# Installs the dependencies (Homebrew: node, ffmpeg, mediamtx, python@3.12), clones the repo with
# its submodule (unless run from inside a clone), creates the detector's Python venv, writes .env,
# installs the server's npm packages and starts the server. Safe to re-run: it updates in place.
#
# Environment:
#   APEX_DIR=~/apex-security   where to clone (ignored when run from inside a clone)
#   APEX_NO_START=1            install only, don't start the server
set -euo pipefail

REPO="RobertsMattL/apex-security"
PY_FORMULA="python@3.12"

say()  { printf '\033[1;36m==>\033[0m %s\n' "$*"; }
die()  { printf '\033[1;31mError:\033[0m %s\n' "$*" >&2; exit 1; }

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
    if command -v gh >/dev/null 2>&1 && gh auth status >/dev/null 2>&1; then
      gh repo clone "$REPO" "$ROOT"
    else
      git clone "https://github.com/$REPO.git" "$ROOT"
    fi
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

if [ "${APEX_NO_START:-}" = "1" ]; then
  say "Installed. Start the server with:  nohup $ROOT/scripts/run-server.sh >/dev/null 2>&1 &"
elif pgrep -f "$ROOT/scripts/run-server.sh" >/dev/null; then
  say "The server is already running. Restart it to pick up changes:"
  echo "    pkill -f run-server.sh; pkill -f 'tsx src/index.ts'; nohup $ROOT/scripts/run-server.sh >/dev/null 2>&1 &"
else
  say "Starting the server (log: $ROOT/data/server.log)"
  nohup "$ROOT/scripts/run-server.sh" >/dev/null 2>&1 &
  disown || true
fi

ip="$(ipconfig getifaddr en0 2>/dev/null || true)"
echo
echo "Done. Open http://${ip:-<this-machine>}:8780 in a browser, or the Android app,"
echo "to create the admin account. Setup details: $ROOT/README.md"
