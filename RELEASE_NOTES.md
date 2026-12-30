# Release Notes

## v1.3.3 (2026-12-31) — Connection Stability Fixes & Optional `agy-mesh` Add-on

Improves connection stability during long sessions and restarts without changing your existing Termux workflow, and bundles the multi-account `agy-mesh` toolkit as an opt-in add-on under `addons/agy-mesh/`.

### Core Stability & Performance Fixes
* **Watchdog `tunnel_live` 2-strike debounce (`agy-start`):** Waits 4 seconds and re-checks before restarting `ngrok`, preventing brief network hiccups from causing sudden mid-session drops.
* **Port-release wait loop (`agy-start`):** Polls until `:8791` and `:4040` actually close before starting the new process, avoiding `Address already in use` errors on restart.
* **Exact PID-file tracking (`agy-start` & `agy-stop`):** Stops verified `mcp.pid` and `ngrok.pid` processes first and removes overly broad `.venv/bin/python.*server\.py` `pkill` matching.
* **Safe `ngrok` config check (`agy-start`):** Keeps `ngrok` in Ubuntu `proot` on unrooted Android (where standard Linux Go binaries hit `SIGSYS` on `faccessat2`), and only uses an external native `ngrok` binary if it is explicitly configured with a valid `authtoken:`.
* **Termux Safety Guard v4 (`apply_patches.py`):** Scopes the auth-file regex to `agy-at-home/passphrase` and adds an opt-in `MESH_MODE=1` prompt hook (default `0`).

### Optional Add-on (Not Installed Automatically)
* **`addons/agy-mesh/`:** Standalone, zero-dependency multi-account shared-memory and `git worktree` toolkit (`agy-ctl`, `prompts/`, `tests/`, `install.sh`, `uninstall.sh`, and a full beginner-friendly `README.md`).

---

## v1.3.2 (2026-12-26) — Automatic IPv6 + IPv4 DNS Fallback for ngrok

Fixes `lookup connect.ngrok-agent.com: i/o timeout` and `network is unreachable` errors inside Ubuntu `proot` on IPv6-only Wi-Fi, mobile hotspots, or networks that block IPv4 UDP DNS.

### Changes
* **Automatic IPv6 + IPv4 DNS (`agy-start`):** Ensures Ubuntu `proot`'s `/etc/resolv.conf` includes IPv6 DNS (`2606:4700:4700::1111`, `2001:4860:4860::8888`) alongside IPv4 DNS (`1.1.1.1`, `8.8.8.8`) before starting `ngrok`, so tunnels connect seamlessly on both IPv6-only and IPv4 networks.

---

## v1.3.1 (2026-12-26) — Automatic Python 3.14 Native Build & Cleanup

Fixes first-time `agy-start --native` installs on Termux Python 3.14 (where prebuilt Android wheels for `pydantic-core` and `rpds-py` aren't published yet).

### Changes
* **Automatic temporary Rust build + cleanup (`agy-start`):** If `pip install` cannot find prebuilt Android wheels, `agy-start --native` now temporarily installs Termux `rust` + `binutils`, compiles `mcp` dependencies cleanly, and automatically removes those temporary build packages + `~/.cargo` afterward (~650 MB reclaimed) without touching pre-existing user installs.
* **Self-healing native venv (`agy-start`):** Checks `import mcp, uvicorn` instead of only checking if `.venv/bin/python` exists, so any interrupted first-time setup recovers automatically on the next `agy-start --native`.

---

## v1.3.0 (2026-12-26) — Optional Native Termux Mode & Safety Guard v3

Adds an optional, non-breaking switch to run the `agy-at-home` MCP server directly in native Termux for faster local speed and direct Termux/`adb` access—while keeping Ubuntu `proot` as the default and intact on standby.

### Highlights
* **Optional `--native` / `--proot` switch (`agy-start`):**
  * `agy-start --native` switches `RUNTIME_MODE="native"` in `config.env`, bootstraps a clean native Termux venv (reusing prebuilt `python-pydantic-core` and `python-cryptography` when available), and starts the MCP server directly in Termux.
  * `agy-start --proot` switches back to Ubuntu `proot` anytime.
  * Default remains `RUNTIME_MODE="proot"`, so existing installs and workflows are unaffected.
* **Zero re-pairing on switch:** Automatically migrates existing `passphrase` and `oauth.json` from Ubuntu `proot` to `~/.local/state/agy-at-home/` on first native launch.
* **Dynamic bash lookup (`apply_patches.py`):** Uses `$PREFIX/bin/bash` in native Termux and `/bin/bash` in Ubuntu `proot`.
* **Termux Safety Guard v3 (`apply_patches.py`):**
  * Blocks destructive package removals (`pkg`/`apt`/`apt-get`/`dpkg` `uninstall`, `remove`, `purge`, `autoremove`, `-r`, `-P`) and `termux-reset`.
  * Blocks `rm` and shell redirections (`>`, `>>`) targeting `$PREFIX` / `/data/data/com.termux/files/usr`.
  * Protects `~/.local/share/gemini-neon-termux` and `~/.local/state/agy-at-home` from shell tampering (without blocking the `~/gemini-neon-termux` git repo).
  * Optional `NATIVE_ALLOW_PKG_INSTALL=0` toggle in `config.env` to also block `pkg install`/`upgrade`.
* **Complete tooling updates (`agy-status`, `agy-stop`, `install.sh`, `update.sh`):**
  * `agy-status` displays the active `Runtime Mode`.
  * `agy-stop --revoke` clears OAuth tokens and passphrases in both `proot` and native state directories.
  * `update.sh` preserves all user settings, adds new config defaults safely, and updates/re-patches both `proot` and native runtimes.

### Upgrade
```bash
cd ~/gemini-neon-termux && ./update.sh
```
Then optionally try native mode:
```bash
agy-start --native
```
