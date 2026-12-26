#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

CONFIG_DIR="$HOME/.config/gemini-neon-termux"
CONFIG_FILE="$CONFIG_DIR/config.env"
SHARE_DIR="$HOME/.local/share/gemini-neon-termux"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if [[ ! -d "/data/data/com.termux" ]]; then
  echo "Error: Run this installer inside Termux on Android." >&2
  exit 1
fi

echo "==> 1/6 Updating Termux packages and installing prerequisites..."
pkg update -y
pkg upgrade -y -o Dpkg::Options::="--force-confold"
pkg install -y proot-distro git curl python

echo "==> 2/6 Ensuring Ubuntu proot-distro is installed..."
if ! proot-distro login ubuntu -- true >/dev/null 2>&1; then
  proot-distro install ubuntu
else
  echo "    Ubuntu proot-distro already installed."
fi

ARCH="$(uname -m)"
case "$ARCH" in
  aarch64|arm64) NGROK_ARCH="arm64" ;;
  x86_64|amd64)  NGROK_ARCH="amd64" ;;
  armv7l|armhf)  NGROK_ARCH="arm" ;;
  *)
    echo "Error: Unsupported architecture: $ARCH" >&2
    exit 1
    ;;
esac

echo "==> 3/6 Setting up agy user, uv, agy-at-home server, and ngrok ($NGROK_ARCH) in Ubuntu..."
proot-distro login ubuntu -- bash -euo pipefail -c "
  export DEBIAN_FRONTEND=noninteractive
  apt-get update -qq
  apt-get install -y -qq git curl ca-certificates python3 procps >/dev/null

  if ! id -u agy >/dev/null 2>&1; then
    useradd -m -s /bin/bash agy
  fi

  if ! command -v ngrok >/dev/null 2>&1; then
    curl -fsSL \"https://bin.equinox.io/c/bNyj1mQVY4c/ngrok-v3-stable-linux-${NGROK_ARCH}.tgz\" \
      | tar -xz -C /usr/local/bin
  fi

  su - agy -c '
    set -euo pipefail
    export PATH=\"\$HOME/.local/bin:\$PATH\"
    if ! command -v uv >/dev/null 2>&1; then
      curl -LsSf https://astral.sh/uv/install.sh | sh
    fi
    if [ ! -d \"\$HOME/agy-at-home/.git\" ]; then
      git clone https://github.com/Wizhill05/agy-at-home.git \"\$HOME/agy-at-home\"
    else
      git -C \"\$HOME/agy-at-home\" pull --ff-only || true
    fi
    cd \"\$HOME/agy-at-home/server\"
    uv sync --quiet
    rm -rf \"\$HOME/.cache/uv\" 2>/dev/null || true
  '
  apt-get clean >/dev/null 2>&1 || true
  rm -rf /var/lib/apt/lists/*
"

echo "==> 4/6 Applying Android, privacy, and token-saving patches to server.py..."
proot-distro login ubuntu -- python3 - < "$SCRIPT_DIR/apply_patches.py"

echo "==> 5/6 Configuring ngrok & workspace..."
echo ""
read -r -p "Paste your ngrok Authtoken (from dashboard.ngrok.com): " NGROK_TOKEN
NGROK_TOKEN="$(printf '%s' "$NGROK_TOKEN" | xargs)"
NGROK_TOKEN="${NGROK_TOKEN#ngrok config add-authtoken }"
NGROK_TOKEN="$(printf '%s' "$NGROK_TOKEN" | xargs)"
if [[ -z "$NGROK_TOKEN" ]]; then
  echo "Error: ngrok authtoken cannot be empty." >&2
  exit 1
fi

read -r -p "Enter your static ngrok domain (e.g. name.ngrok-free.dev): " NGROK_DOMAIN
NGROK_DOMAIN="${NGROK_DOMAIN#https://}"
NGROK_DOMAIN="${NGROK_DOMAIN#http://}"
NGROK_DOMAIN="${NGROK_DOMAIN%%/mcp}"
NGROK_DOMAIN="${NGROK_DOMAIN%%/}"
if [[ -z "$NGROK_DOMAIN" ]]; then
  echo "Error: ngrok domain cannot be empty." >&2
  exit 1
fi

read -r -p "Workspace folder to expose to Gemini [$HOME]: " WORKSPACE_DIR
WORKSPACE_DIR="${WORKSPACE_DIR:-$HOME}"

DEFAULT_HIDDEN=".ssh,.android,.gnupg,.aws,.config/gh"
read -r -p "Comma-separated sensitive folders to block [$DEFAULT_HIDDEN]: " HIDDEN_LIST
HIDDEN_LIST="${HIDDEN_LIST:-$DEFAULT_HIDDEN}"

proot-distro login ubuntu -- su - agy -c "ngrok config add-authtoken \"$NGROK_TOKEN\""

mkdir -p "$CONFIG_DIR" "$SHARE_DIR"
chmod 700 "$CONFIG_DIR" "$SHARE_DIR"
install -m 644 "$SCRIPT_DIR/apply_patches.py" "$SHARE_DIR/apply_patches.py"
cat > "$CONFIG_FILE" <<EOF
NGROK_DOMAIN="$NGROK_DOMAIN"
AGY_MCP_PORT=8791
WORKSPACE_DIR="$WORKSPACE_DIR"
HIDDEN_FOLDERS="$HIDDEN_LIST"
HANDOFF_MODE=0
RUNTIME_MODE="proot"
NATIVE_ALLOW_PKG_INSTALL=1
EOF
chmod 600 "$CONFIG_FILE"

echo "==> 6/6 Installing agy-start, agy-stop, and agy-status commands..."
install -m 755 "$SCRIPT_DIR/agy-start" "$PREFIX/bin/agy-start"
install -m 755 "$SCRIPT_DIR/agy-stop" "$PREFIX/bin/agy-stop"
install -m 755 "$SCRIPT_DIR/agy-status" "$PREFIX/bin/agy-status"

read -r -p "Create Termux:Widget home-screen shortcuts in ~/.shortcuts? [y/N]: " MAKE_WIDGET
if [[ "${MAKE_WIDGET,,}" == "y" ]]; then
  mkdir -p "$HOME/.shortcuts"
  cat > "$HOME/.shortcuts/Start-Gemini-MCP.sh" <<'EOF'
#!/data/data/com.termux/files/usr/bin/bash
agy-start
read -r -p "Press Enter to close..."
EOF
  cat > "$HOME/.shortcuts/Stop-Gemini-MCP.sh" <<'EOF'
#!/data/data/com.termux/files/usr/bin/bash
agy-stop
read -r -p "Press Enter to close..."
EOF
  chmod +x "$HOME/.shortcuts/Start-Gemini-MCP.sh" "$HOME/.shortcuts/Stop-Gemini-MCP.sh"
  echo "    Shortcuts created in ~/.shortcuts/"
fi

echo ""
echo "Setup complete!"
echo "Next steps:"
echo "  1. Run: agy-start            (Ubuntu proot default)"
echo "     Or : agy-start --native   (optional native Termux mode)"
echo "  2. Open https://gemini.google.com/customize/connectors -> + Custom"
echo "  3. Paste the printed MCP Server URL and Passphrase (one time only)."
