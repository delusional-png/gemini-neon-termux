#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if [[ -n "${PREFIX:-}" && -d "${PREFIX}/bin" ]]; then
  BIN_DIR="${PREFIX}/bin"
else
  BIN_DIR="${HOME}/.local/bin"
  mkdir -p "$BIN_DIR"
fi

echo "==> Installing optional agy-ctl into ${BIN_DIR}/agy-ctl..."
install -m 755 "${SCRIPT_DIR}/agy-ctl" "${BIN_DIR}/agy-ctl"

if command -v termux-fix-shebang >/dev/null 2>&1; then
  termux-fix-shebang "${BIN_DIR}/agy-ctl"
fi

if command -v proot-distro >/dev/null 2>&1 && proot-distro login ubuntu -- true >/dev/null 2>&1; then
  echo "==> Installing agy-ctl into Ubuntu proot (/usr/local/bin/agy-ctl)..."
  proot-distro login ubuntu -- bash -c 'cat > /usr/local/bin/agy-ctl && chmod 755 /usr/local/bin/agy-ctl' < "${SCRIPT_DIR}/agy-ctl" || true
fi

mkdir -p "${HOME}/.agy-mesh"/{projects,worktrees,locks,logs}
chmod 700 "${HOME}/.agy-mesh"

echo "==> Running agy-ctl doctor..."
"${BIN_DIR}/agy-ctl" doctor

echo ""
echo "Optional agy-mesh add-on installed! Your MCP server and config.env were NOT modified."
echo "Next step (when you want to use it on a repo):"
echo "  agy-ctl init ~/your-repo"
