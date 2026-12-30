#!/usr/bin/env bash
set -euo pipefail

if [[ -n "${PREFIX:-}" && -f "${PREFIX}/bin/agy-ctl" ]]; then
  rm -f "${PREFIX}/bin/agy-ctl"
  echo "Removed ${PREFIX}/bin/agy-ctl"
fi

if [[ -f "${HOME}/.local/bin/agy-ctl" ]]; then
  rm -f "${HOME}/.local/bin/agy-ctl"
  echo "Removed ${HOME}/.local/bin/agy-ctl"
fi

if command -v proot-distro >/dev/null 2>&1 && proot-distro login ubuntu -- true >/dev/null 2>&1; then
  proot-distro login ubuntu -- rm -f /usr/local/bin/agy-ctl 2>/dev/null || true
  echo "Removed /usr/local/bin/agy-ctl inside Ubuntu proot"
fi

if [[ "${1:-}" == "--purge" ]]; then
  rm -rf "${HOME}/.agy-mesh"
  echo "Purged ${HOME}/.agy-mesh (shared notes & locks)."
else
  echo "Kept ${HOME}/.agy-mesh (pass --purge if you also want to delete saved notes)."
fi

echo "Done. Your git repos, MCP server, and config.env were not touched."
