#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CONFIG_FILE="$HOME/.config/gemini-neon-termux/config.env"

if [[ ! -d "/data/data/com.termux" ]]; then
  echo "Error: Run this updater inside Termux on Android." >&2
  exit 1
fi

if [[ ! -f "$CONFIG_FILE" ]]; then
  echo "Error: Existing install not found ($CONFIG_FILE). Run ./install.sh first." >&2
  exit 1
fi

# shellcheck source=/dev/null
source "$CONFIG_FILE"
PORT="${AGY_MCP_PORT:-8791}"

WAS_RUNNING=0
if (exec 3<>"/dev/tcp/127.0.0.1/$PORT") 2>/dev/null; then
  exec 3>&- 3<&-
  WAS_RUNNING=1
fi

echo "==> 1/5 Pulling latest gemini-neon-termux..."
git -C "$SCRIPT_DIR" pull --ff-only

echo "==> 2/5 Updating agy-start, agy-stop, and agy-status..."
install -m 755 "$SCRIPT_DIR/agy-start" "$PREFIX/bin/agy-start"
install -m 755 "$SCRIPT_DIR/agy-stop" "$PREFIX/bin/agy-stop"
install -m 755 "$SCRIPT_DIR/agy-status" "$PREFIX/bin/agy-status"

# Ensure HANDOFF_MODE exists in config.env without overwriting user settings
if ! grep -q '^HANDOFF_MODE=' "$CONFIG_FILE"; then
  echo "HANDOFF_MODE=0" >> "$CONFIG_FILE"
fi

echo "==> 3/5 Updating upstream agy-at-home & cleaning caches..."
proot-distro login ubuntu -- bash -euo pipefail -c "
  su - agy -c '
    set -euo pipefail
    export PATH=\"\$HOME/.local/bin:\$PATH\"
    cd \"\$HOME/agy-at-home\"
    git checkout -- server/server.py 2>/dev/null || true
    git pull --ff-only
    cd server
    uv sync --quiet
    rm -rf \"\$HOME/.cache/uv\" 2>/dev/null || true
  '
  apt-get clean >/dev/null 2>&1 || true
  rm -rf /var/lib/apt/lists/*
"

echo "==> 4/5 Re-applying Android proot, privacy, and token-saving patches..."
proot-distro login ubuntu -- python3 - < "$SCRIPT_DIR/apply_patches.py"

echo "==> 5/5 Finishing up..."
if [[ "$WAS_RUNNING" == "1" ]]; then
  echo "    Restarting Gemini MCP server..."
  agy-stop
  agy-start
else
  echo "    Update complete! Your config, ngrok token, and Gemini OAuth session were preserved."
  echo "    Run: agy-start"
fi
