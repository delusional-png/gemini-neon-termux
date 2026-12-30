# Release Notes

## v1.3.4 (2026-12-31) — Race-Free Starts, Stamp-Cached Native Boot & Faster Failover

Makes startups, restarts, diagnostics, and updates noticeably faster and race-free while keeping 0 MB extra background RAM and full compatibility with existing workflows.

### Efficiency & Reliability Upgrades
* **Race-free `flock` startup lock (`agy-start`):** Serializes overlapping starts/restarts (double-taps or watchdog collisions) using `flock -w 12` and closes the lock FD (`9>&-`) on background daemons so they never hold the lock.
* **Stamp-cached native bootstrap (`agy-start`):** Skips redundant Python import and `apply_patches.py` forks (~1–1.5s saved per `--native` restart) when `.venv`, auth state, and the `apply_patches.py` + `server.py` size/mtime stamp all match—auto-healing immediately on any change.
* **Faster DNS failover in `proot` (`agy-start`):** Adds `options timeout:2 attempts:2` to Ubuntu `proot`'s `/etc/resolv.conf`, cutting dead-nameserver stall time from 5s to 2s per attempt on Wi-Fi ↔ mobile network transitions.
* **Fail-fast startup diagnostics (`agy-start`):** Detects early `server.py` or `ngrok` exit inside the startup loop instead of waiting 15s and prints the last 5 lines of the failing log.
* **Verified watchdog PID cleanup & instant `--revoke` (`agy-start` & `agy-stop`):** Verifies `/proc/<pid>/cmdline` before killing `watchdog.pid` (protecting against recycled PIDs) and revokes `proot` auth files directly from the rootfs.
* **Live PID & RAM telemetry (`agy-status`):** Displays live PID and RSS memory usage (MB) for MCP and `ngrok` directly from `/proc/<pid>/status`.
* **Instant Pause (`agy-stop --tunnel-only`) & JSON status (`agy-ctl status --json`):** Cuts external tunnel access while keeping `server.py` warm locally so `agy-start` resumes without losing active sessions, and adds structured JSON output to `addons/agy-mesh/agy-ctl` for companion UIs.
* **Commit-aware `uv sync` skipping (`update.sh`):** Only runs `proot` `uv sync` when upstream `agy-at-home` actually pulled new commits, `.venv` is missing, or `--upgrade-deps` is passed.

### Optional Add-on: `AGY Control` Companion App (`addons/agy-app/`)
* **~41 KB pure-Java Android APK** (auto-built via `.github/workflows/build-agy-control.yml` and attached to releases): persistent notification panel with task/build progress bar and 1-tap **Pause/Resume**, **Refresh**, and **Stop** buttons, Android Quick Settings tile, and a 4-tab touch UI covering every `agy-start`/`agy-stop` and `agy-ctl` command with zero hardcoded paths or extra Termux background RAM.

### Upgrade
```bash
cd ~/gemini-neon-termux && ./update.sh
```

---

## v1.3.3 (2026-12-31) — Smarter Watchdog, Faster Starts & Optional `agy-mesh` Add-on

Improves connection stability, startup speed, and battery efficiency during long sessions and restarts without changing your existing Termux workflow, and bundles the multi-account `agy-mesh` toolkit as an opt-in add-on under `addons/agy-mesh/`.

### Core Stability & Efficiency Fixes
* **Smart adaptive watchdog (`agy-start`):** Requires 2 consecutive `tunnel_live` failures (`6s` apart, giving `ngrok`'s internal reconnect loop time to self-heal) before restarting `ngrok`, and backs off polling (`20s -> 40s -> 60s -> 120s`) while offline before resetting to `20s` immediately once online—preventing sudden drops and saving battery.
* **Single-boot `proot` `ngrok` launch (`agy-start`):** Replaces 3 separate `proot-distro login ubuntu` calls per launch/reconnect with a 0ms rootfs check and one combined DNS-seed + `exec su - agy` boot, cutting reconnect latency by ~2–3s.
* **Zero-duplicate native bootstrap & instant status (`agy-start` & `agy-status`):** Memoizes `ensure_native_runtime` so `--native` startups don't import/patch twice, verifies watchdog PIDs via `/proc/<pid>/cmdline`, and reads `proot` auth state directly from the rootfs without spawning Ubuntu.
* **Clean port-release wait & exact PID tracking (`agy-start` & `agy-stop`):** Polls until `:8791` and `:4040` close before relaunching on restart, tracks verified `mcp.pid`/`ngrok.pid`, and removes overly broad `.venv/bin/python.*server\.py` `pkill` matching.
* **Faster updates (`update.sh`):** Skips redundant native `pip install` network round-trips when `mcp` and `uvicorn` are already installed (pass `./update.sh --upgrade-deps` to force dependency upgrades).
* **Safe `ngrok` config check (`agy-start`):** Keeps `ngrok` in Ubuntu `proot` on unrooted Android (where standard Linux Go binaries hit `SIGSYS` on `faccessat2`), and only uses an external native `ngrok` binary if explicitly configured with a valid `authtoken:`.
* **Termux Safety Guard v4 (`apply_patches.py`):** Scopes the auth-file regex to `agy-at-home/passphrase` and adds an opt-in `MESH_MODE=1` prompt hook (default `0`).

### Optional Add-on (Not Installed Automatically)
* **`addons/agy-mesh/`:** Standalone, zero-dependency multi-account shared-memory and `git worktree` toolkit (`agy-ctl`, `prompts/`, `tests/`, `install.sh`, `uninstall.sh`, and a full beginner-friendly `README.md`).

### Upgrade
```bash
cd ~/gemini-neon-termux && ./update.sh
```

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
