#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CONFIG_FILE="$HOME/.config/gemini-neon-termux/config.env"
SHARE_DIR="$HOME/.local/share/gemini-neon-termux"
NATIVE_REPO="$SHARE_DIR/agy-at-home"
NATIVE_SERVER_DIR="$NATIVE_REPO/server"

UPGRADE_DEPS=0
for arg in "$@"; do
  case "$arg" in
    --upgrade-deps) UPGRADE_DEPS=1 ;;
    -h|--help)
      echo "Usage: ./update.sh [--upgrade-deps]"
      echo "  --upgrade-deps  Also upgrade Python dependencies (mcp/uvicorn) inside native venv"
      exit 0
      ;;
    *)
      echo "Error: Unknown option '$arg'. Use --help for usage." >&2
      exit 1
      ;;
  esac
done

has_ubuntu_proot() {
  local base="${PREFIX:-/data/data/com.termux/files/usr}/var/lib/proot-distro"
  command -v proot-distro >/dev/null 2>&1 && { [[ -d "$base/containers/ubuntu" || -d "$base/installed-rootfs/ubuntu" ]]; }
}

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

echo "==> 2/5 Updating agy-start, agy-stop, agy-status, and apply_patches.py..."
mkdir -p "$SHARE_DIR"
chmod 700 "$SHARE_DIR"
install -m 755 "$SCRIPT_DIR/agy-start" "$PREFIX/bin/agy-start"
install -m 755 "$SCRIPT_DIR/agy-stop" "$PREFIX/bin/agy-stop"
install -m 755 "$SCRIPT_DIR/agy-status" "$PREFIX/bin/agy-status"
install -m 644 "$SCRIPT_DIR/apply_patches.py" "$SHARE_DIR/apply_patches.py"

# Ensure newer config keys exist without overwriting user settings
if ! grep -q '^HANDOFF_MODE=' "$CONFIG_FILE"; then
  echo "HANDOFF_MODE=0" >> "$CONFIG_FILE"
fi
if ! grep -q '^RUNTIME_MODE=' "$CONFIG_FILE"; then
  echo 'RUNTIME_MODE="proot"' >> "$CONFIG_FILE"
fi
if ! grep -q '^NATIVE_ALLOW_PKG_INSTALL=' "$CONFIG_FILE"; then
  echo "NATIVE_ALLOW_PKG_INSTALL=1" >> "$CONFIG_FILE"
fi
chmod 600 "$CONFIG_FILE"

echo "==> 3/5 Updating upstream agy-at-home & cleaning caches..."
if has_ubuntu_proot; then
  proot-distro login ubuntu -- bash -euo pipefail -c "
    su - agy -c '
      set -euo pipefail
      export PATH=\"\$HOME/.local/bin:\$PATH\"
      cd \"\$HOME/agy-at-home\"
      git checkout -- server/server.py 2>/dev/null || true
      old_rev=\"\$(git rev-parse HEAD 2>/dev/null || true)\"
      git pull --ff-only
      new_rev=\"\$(git rev-parse HEAD 2>/dev/null || true)\"
      cd server
      if [[ \"$UPGRADE_DEPS\" == \"1\" || \"\$old_rev\" != \"\$new_rev\" || ! -x .venv/bin/python ]]; then
        uv sync --quiet
      fi
      rm -rf \"\$HOME/.cache/uv\" 2>/dev/null || true
    '
    apt-get clean >/dev/null 2>&1 || true
    rm -rf /var/lib/apt/lists/*
  "
fi

if [[ -d "$NATIVE_REPO/.git" ]]; then
  echo "    Updating native Termux agy-at-home runtime..."
  git -C "$NATIVE_REPO" checkout -- server/server.py 2>/dev/null || true
  git -C "$NATIVE_REPO" pull --ff-only || true
  if [[ -x "$NATIVE_SERVER_DIR/.venv/bin/python" ]]; then
    if [[ "$UPGRADE_DEPS" == "1" ]] || ! "$NATIVE_SERVER_DIR/.venv/bin/python" -c "import mcp, uvicorn" >/dev/null 2>&1; then
      "$NATIVE_SERVER_DIR/.venv/bin/pip" install --quiet --no-cache-dir "mcp>=2.3.0" "uvicorn>=0.54.0" || true
    fi
  fi
fi

echo "==> 4/5 Re-applying Android, privacy, and token-saving patches..."
if has_ubuntu_proot; then
  proot-distro login ubuntu -- python3 - < "$SCRIPT_DIR/apply_patches.py"
fi
if [[ -f "$NATIVE_SERVER_DIR/server.py" ]]; then
  python3 "$SCRIPT_DIR/apply_patches.py" "$NATIVE_SERVER_DIR/server.py"
fi

echo "==> 5/5 Finishing up..."
if [[ "$WAS_RUNNING" == "1" ]]; then
  echo "    Restarting Gemini MCP server..."
  agy-stop
  agy-start
else
  echo "    Update complete! Your config, ngrok token, and Gemini OAuth session were preserved."
  echo "    Run: agy-start (or agy-start --native to try native Termux mode)"
fi
