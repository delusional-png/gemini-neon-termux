# gemini-neon-termux

**Connect Gemini (including Gemini Neon), Claude, ChatGPT, Cursor, or any MCP-compatible AI agent to your Android Termux workspace over official MCP + OAuth 2.1—no root, no PC, no rotating URLs, and built-in token-saving guardrails.**

Built on top of [Wizhill05/agy-at-home](https://github.com/Wizhill05/agy-at-home), tailored specifically for **Android + Termux**:

* **Works with any remote MCP + OAuth 2.1 client:** Built on standard Streamable HTTP MCP with Dynamic Client Registration—connect **Gemini (including Gemini Neon)**, **Claude (claude.ai)**, **ChatGPT**, **Cursor**, **VS Code**, or any other compatible AI client to the same server.
* **Zero browser-automation risk:** Uses official remote MCP connectors—no headless Chrome/CDP bots scraping web chats.
* **Zero Chromium bloat:** Skips desktop `agent-browser` / Chromium downloads (saves ~410 MB on your phone or tablet).
* **Connect once, never copy-paste again:** Uses a free static `ngrok` dev domain instead of rotating `trycloudflare.com` links. Close Termux whenever you want; next time you run `agy-start`, your AI client reconnects automatically.
* **Built-in token-saving guardrails:** Automatically caps verbose tool outputs so a single log dump or directory listing won't burn through your context window or usage quota.
* **Privacy & safety guardrails:** Enforces blocked/hidden folders (`.ssh`, `.android`, keystores, etc.) in workspace mode and adds a best-effort shell guard (blocking hidden paths, destructive `pkg`/`apt` removals, `termux-reset`, and `$PREFIX` tampering).

> **Disclaimer:** Not affiliated with or endorsed by Google, Anthropic, OpenAI, ngrok, or Termux.

---

## How It Works

### Architecture & Request Flow

When you run `agy-start` in Termux, your AI client talks to your Android workspace through a 3-stage local bridge:

```text
Gemini / Claude / ChatGPT / Cursor  (Web, Mobile App, or Desktop)
        │  HTTPS POST /mcp  (Streamable HTTP MCP + OAuth 2.1 Bearer token)
        ▼
ngrok Static Tunnel  (Ubuntu proot · local API on 127.0.0.1:4040)
        │  Forwards https://<your-domain>/mcp -> 127.0.0.1:8791
        ▼
agy-at-home MCP Server  (127.0.0.1:8791 · Ubuntu proot OR --native Termux)
        │  Patched by apply_patches.py (token caps, hidden paths, Safety Guard v4)
        ▼
Your Termux Workspace  ($WORKSPACE_DIR, default: $HOME)
```

1. **One-Time OAuth 2.1 Pairing:** On first connection, your AI client discovers OAuth endpoints at `https://<your-domain>/mcp`, redirects you to enter your random 24-character passphrase, and stores an OAuth token in `oauth.json`. Because your `ngrok` dev domain is static, you never have to re-pair after closing Termux.
2. **MCP Server (`server.py` on `127.0.0.1:8791`):** Runs either inside Ubuntu `proot` (default) or directly in native Termux (`agy-start --native`). It exposes 6 core tools—`list_files`, `read_file`, `edit_file`, `write_file`, `search`, and `run_command`—with `apply_patches.py` enforcing workspace boundaries, hidden paths, Safety Guard v4, and compact output caps.
3. **Why `ngrok` Stays in Ubuntu `proot` (Even in `--native` Mode):** On unrooted Android, running standard prebuilt Linux `arm64` Go binaries like `ngrok` directly in Termux hits Android's `seccomp` filter (`SIGSYS: bad system call` on `faccessat2`) and fails DNS/TLS lookups because Android has no root `/etc/resolv.conf` or `/etc/ssl/certs/`. Running `ngrok` inside Ubuntu `proot` translates those syscalls cleanly and provides `/etc/resolv.conf` (automatically seeded by `agy-start` with IPv6 + IPv4 resolvers) and system CA certificates. In `--native` mode, you still get full native Termux speed and direct tool access for `server.py`, while `ngrok` stays reliably inside `proot`.

### How Sessions Stay Alive (Anti-Drop Design)

Mobile networks, Android Doze, and reverse proxies normally cause frequent MCP disconnects. This repo stacks four lightweight safeguards to keep long chats connected:

* **`uvicorn` Keep-Alive (`timeout_keep_alive=75`):** Raises keep-alive from `uvicorn`'s 5-second default to 75 seconds to stop idle TCP resets behind `ngrok`.
* **No Idle Session Expiry (`session_idle_timeout=None`):** Prevents the MCP SDK from evicting stateful sessions during long pauses.
* **Stale-Session Resurrection (`apply_patches.py`):** If `server.py` restarts while Gemini still caches an old `mcp-session-id`, patched `_handle_stateful_request` transparently serves authenticated `POST /mcp` calls via stateless fallback (`200 OK` with the same session header) instead of returning `404` and triggering Gemini's `404 -> 401` disconnect spiral.
* **Debounced Adaptive Watchdog + Wake-Lock (`agy-start`):** Holds `termux-wake-lock` while active and probes every 20 seconds when online. It requires **2 consecutive failures** (`6s` apart for `ngrok`'s `/api/tunnels` so `ngrok`'s own reconnect loop can self-heal, `3s` apart for port `8791`) before restarting a component, backs off (`20s -> 40s -> 60s -> 120s`) while offline to save battery (resetting to `20s` immediately once back online), and keeps `server.py` untouched if only `ngrok` drops.

### Repository Map (What Each File Does)

| File | Role |
| :--- | :--- |
| `install.sh` | First-time setup: installs Termux packages + Ubuntu `proot-distro`, creates the `agy` user, clones `agy-at-home` (MCP server only), installs `ngrok`, patches `server.py`, saves `config.env` (`0600`), and installs `agy-*` commands into `$PREFIX/bin`. |
| `agy-start` | Starts or heals the bridge, acquires `termux-wake-lock`, switches between `--proot` and `--native` (migrating OAuth tokens automatically), tracks exact `mcp.pid`/`ngrok.pid`, waits for ports to close cleanly on restarts, and launches the watchdog. |
| `agy-stop` | Stops the watchdog, `ngrok`, and `server.py` via verified PID files (with scoped fallbacks so other dev servers aren't killed) and releases `termux-wake-unlock`. `--revoke` wipes OAuth tokens and rotates the passphrase across both modes. |
| `agy-status` | Prints active runtime mode, `:8791` server state, live `ngrok` tunnel health (`127.0.0.1:4040/api/tunnels`), watchdog PID, permanent MCP URL, and passphrase. |
| `apply_patches.py` | Idempotent patcher for upstream `server.py` (hidden-folder enforcement in workspace mode, Android `$PREFIX/bin/bash` fallback replacing `bwrap`, Safety Guard v4, token-saving caps, keep-alive, and stale-session resurrection). |
| `update.sh` | Safe one-command updater: pulls latest repo & upstream `agy-at-home`, updates CLI commands, re-patches both `proot` and native runtimes, clears `uv`/`apt` caches, and preserves `config.env` + OAuth sessions. |
| `addons/agy-mesh/` | Opt-in multi-account shared-memory & `git worktree` add-on (`agy-ctl`). Never installed automatically by `install.sh` or `update.sh`. |

### Where Local State, Config, and Logs Live

| Path | Contents |
| :--- | :--- |
| `~/.config/gemini-neon-termux/config.env` | Your `NGROK_DOMAIN`, `AGY_MCP_PORT`, `WORKSPACE_DIR`, `HIDDEN_FOLDERS`, `RUNTIME_MODE`, and optional toggles (`0600`). |
| `~/.config/gemini-neon-termux/{mcp,ngrok,watchdog}.pid` | Active process PIDs tracked by `agy-start` and `agy-stop`. |
| `~/.local/state/agy-at-home/{passphrase,oauth.json}` | Native-mode auth state (mirrored from Ubuntu `proot`'s `/home/agy/.local/state/agy-at-home/` on first `--native` run). |
| `~/agy_mcp.log` & `~/ngrok.log` | Live logs for debugging MCP requests or tunnel reconnects. |

---

## What You Can Do

Once connected, your AI client (Gemini, Claude, ChatGPT, or any MCP agent) acts as a live coding and shell agent directly inside your Termux workspace—no PC required:

* **Full coding agent on Android:** Browse repositories, search with regex, read targeted line slices, apply small `edit_file` patches, and run builds or tests in a loop.
* **End-to-end Git & GitHub workflow:** Inspect diffs, stage changes, commit, create repositories, and push via `git` and `gh` directly from chat.
* **Shell & workspace maintenance:** Run scripts, audit storage usage, clean up build caches or temp folders, and organize files across your projects.
* **Uses your existing AI subscription:** No extra API keys or per-token billing—runs through your client's built-in remote MCP connector (counting against your normal subscription limits, which the built-in token caps help stretch).

### Practical Limits

* **Shell context (`proot` vs. `--native`):** In default `proot` mode, `run_command` runs inside Ubuntu `proot` (so native Termux tools and `pkg` must be run in Termux directly). Switching to `agy-start --native` gives direct Termux shell access (including `pkg install` unless `NATIVE_ALLOW_PKG_INSTALL=0`), while destructive package removals (`pkg uninstall` / `apt remove` / `termux-reset`) stay blocked by the safety guard and still require Termux directly.
* **Non-interactive commands only:** Works great for compilers, scripts, `git`, `gh`, and CLI tools—not interactive TUIs (`vim`, `nano`, `htop`).
* **On-demand only:** Tools only work while `agy-start` is active; run `agy-stop` or close Termux anytime to cut access immediately.

---

## Prerequisites

1. **Android device** (no root required) with Termux installed (use the GitHub or F-Droid build, not the outdated Play Store version).
2. A free **ngrok** account (`dashboard.ngrok.com`, no credit card needed for HTTP static dev domains).
3. An **MCP-compatible AI client** that supports remote MCP + OAuth 2.1 (e.g. **Gemini** with Custom Connectors at `gemini.google.com/customize/connectors`, **Claude** custom integrations, **ChatGPT** MCP connectors, **Cursor**, or **VS Code**).

---

## Quick Start (5 Minutes)

### 1. Grab your free ngrok Authtoken & Static Domain

1. Sign up or log in at `dashboard.ngrok.com`.
2. Under **Your Authtoken**, copy your personal authtoken.
3. Under **Domains**, copy your free permanent dev domain (e.g. `your-random-name.ngrok-free.dev`). ngrok creates one automatically for every new account.

### 2. Install in Termux

```bash
pkg upgrade -y && pkg install -y git
git clone https://github.com/delusional-png/gemini-neon-termux.git
cd gemini-neon-termux
chmod +x install.sh
./install.sh
```

The installer will:
1. Install Ubuntu inside `proot-distro` (if not already present).
2. Create an isolated `agy` user, install `uv`, clone `agy-at-home` (MCP server only), and install `ngrok`.
3. Apply the token-saving and privacy patches to `server.py`.
4. Prompt for your ngrok authtoken, static domain, workspace folder, and protected folders (stored locally in `~/.config/gemini-neon-termux/config.env`—never committed to git).
5. Install `agy-start`, `agy-stop`, and `agy-status` commands into Termux.

### 3. Start the server and connect Gemini (one time only)

```bash
agy-start
```

It will print your permanent **MCP Server URL** and **Passphrase**:

```text
MCP Server URL : https://your-name.ngrok-free.dev/mcp
Passphrase     : <24-char-random-passphrase>
```

Now connect it in **Gemini** (or any other remote MCP client) **once**:
1. Open `gemini.google.com/customize/connectors` (or your client's remote MCP / Custom Connectors settings, e.g. Claude, ChatGPT, Cursor, or VS Code).
2. Tap **`+ Custom`** (or Add MCP Server) and paste your **MCP Server URL** (`https://<your-domain>/mcp`).
3. When the ngrok free-tier warning screen (`ERR_NGROK_6024`) appears during OAuth, tap **Visit Site**. *(You only see this once in the browser—backend MCP API calls bypass it automatically.)*
4. Paste your **Passphrase**, tap **Authorize**, name the connector (e.g. `Termux MCP`), and tap **Connect**.

---

## Everyday Usage

You do **not** need to keep Termux awake in the background. Close Termux whenever you're done; your Gemini connector stays saved permanently.

```bash
agy-start           # Start/heal MCP server + static ngrok tunnel + auto-reconnect watchdog
agy-start --native  # Switch to optional native Termux mode (faster, direct Termux access)
agy-start --proot   # Switch back to Ubuntu proot mode (default)
agy-start --restart # Force a clean restart of both MCP server and ngrok
agy-status          # Check runtime mode, MCP server, live tunnel health, watchdog & passphrase
agy-stop            # Stop MCP server, tunnel, and watchdog cleanly (releases wake-lock)
agy-stop --revoke   # Stop, wipe OAuth tokens (both modes), and rotate passphrase on next start
```

### Optional: Native Termux Mode (`agy-start --native`)

By default, `agy-at-home` runs inside Ubuntu `proot` (`RUNTIME_MODE="proot"`). If you want faster file/Git/Python performance and direct access to native Termux tools (`pkg`, Wireless `adb`, local scripts) while keeping Ubuntu `proot` intact on standby, switch on demand:

```bash
agy-start --native   # One-time native venv bootstrap + migrates OAuth session automatically
agy-start --proot    # Switch back to Ubuntu proot anytime
```

* **Zero re-pairing:** Switching to `--native` automatically copies your existing `passphrase` and `oauth.json` so your connected Gemini/MCP client stays paired.
* **Termux system guardrails:** Safety Guard v4 blocks `pkg`/`apt`/`dpkg` uninstall/remove/purge, `termux-reset`, `rm` or shell redirections targeting `$PREFIX` (`/data/data/com.termux/files/usr`), and direct access to the native MCP runtime/state directories. To also block `pkg install`/`upgrade` in native mode, set `NATIVE_ALLOW_PKG_INSTALL=0` in `~/.config/gemini-neon-termux/config.env` and restart.

### Safe One-Command Update (Preserves Config & Auth)

To update `gemini-neon-termux`, `agy-at-home`, and the installed commands **without** re-entering your ngrok token or re-linking Gemini (and to clean up `uv`/`apt` caches):

```bash
cd ~/gemini-neon-termux
chmod +x update.sh
./update.sh
```

### Optional: Multiple Gemini Accounts & `HANDOFF.md`

`agy-at-home`'s OAuth server supports multiple simultaneous clients, so you can link more than one Gemini account to the same `https://<your-domain>/mcp` URL and passphrase (only link accounts you personally control, since all linked accounts share the same workspace).

If you switch accounts or start fresh chats often, enable opt-in handoff mode in `~/.config/gemini-neon-termux/config.env`:

```bash
HANDOFF_MODE=1
```

Then restart with `agy-stop && agy-start`. With `HANDOFF_MODE=1`, Gemini is instructed to keep a concise `HANDOFF.md` in your workspace root after major milestones so another chat or account can pick up immediately with *"Read HANDOFF.md and continue."* (Off by default so single-account users don't spend extra tokens.)

### Optional: One-tap Home Screen Button (Termux:Widget)

If you have **Termux:Widget** installed, `./install.sh` can drop `Start-Gemini-MCP.sh` and `Stop-Gemini-MCP.sh` into `~/.shortcuts/` so you can start or stop the bridge directly from your home screen.

---

## Token-Saving Guardrails

Running an MCP server in a long chat can chew through context and usage limits if a tool dumps a 50,000-character build log or a 2,000-line file. `apply_patches.py` applies these defaults automatically to `agy-at-home/server/server.py`:

| Setting | Upstream Default | Patched Default |
| :--- | :--- | :--- |
| `run_command` max output | `30,000` chars | **`12,000` chars** (keeps head + tail) |
| `read_file` default slice | `2,000` lines | **`300` lines** |
| `list_files` depth / cap | depth `3` / `1,000` items | **depth `2` / `200` items** |
| `search` default matches | `200` matches | **`50` matches** |
| Server prompt instructions | Standard | Instructs Gemini to search before reading and filter verbose shell output |

**Tip:** Start a fresh Gemini chat whenever you switch repos or tasks so earlier file reads and command outputs aren't re-sent on every turn.

---

## Privacy & Security

No AI agent with shell access is 100% risk-free. Here is an honest breakdown of what this setup protects and where real risks remain.

### What Is Safe

* **Google account / ToS safety:** Uses Gemini's official **Custom Connectors (MCP)** rather than headless browser automation or cookie scraping.
* **Android app isolation:** Unrooted Termux cannot access other Android apps' private data (banking apps, messaging apps, browser passwords/cookies, etc.).
* **OAuth 2.1 + brute-force lockout:** Connecting requires your random 24-character passphrase, and upstream `agy-at-home` locks out logins after 10 failed attempts in 15 minutes.
* **Off means zero access:** Tools only work while `agy-start` is running. Running `agy-stop` or closing Termux shuts down both the MCP server and the ngrok tunnel immediately.
* **Protected folders (file tools) + best-effort shell guard:** `apply_patches.py` enforces `AGY_AT_HOME_HIDDEN` in workspace mode so file tools (`list_files`, `read_file`, `write_file`, `edit_file`, `search`) refuse to access configured sensitive paths (default: `.ssh`, `.android`, `.gnupg`, `.aws`, `.config/gh`). It also patches `server.py` for Android `proot` compatibility (replacing `bwrap`, which requires kernel user namespaces unavailable in unrooted `proot`) and adds a lightweight regex blocklist in `run_command` to catch destructive `rm -rf` targets and direct references to sensitive credential paths. Edit `~/.config/gemini-neon-termux/config.env` and restart to customize hidden folders.

### Real Risks to Know

* **`run_command` is not kernel-sandboxed on Android:** On desktop Linux, `agy-at-home` uses `bubblewrap` to lock shell commands to one folder. Android `proot` cannot enforce that kernel sandbox—so while `AGY_AT_HOME_HIDDEN` blocks the **file tools**, a bash command in `run_command` still has the same filesystem visibility as Termux (including `/sdcard` if you previously ran `termux-setup-storage`).
* **Prompt injection from untrusted repos:** If Gemini reads a malicious file, issue, or script from an untrusted repository while `run_command` is set to **Always allow**, hidden instructions could trick it into running destructive commands or reading local credentials (such as `~/.ssh` or `~/.config/gh`).
* **AI mistakes:** Even without an attacker, an AI can accidentally run a bad `rm`, overwrite uncommitted changes, or break a config file.
* **Public tunnel exposure:** While `agy-start` is active, your static ngrok URL is publicly reachable on the internet, and ngrok terminates TLS on its servers (standard for managed tunnels).

### Recommended Safety Habits

1. **Keep `run_command` on "Ask every time"** when working on untrusted repos or near sensitive files.
2. **Run `agy-stop` when you're done** instead of leaving the tunnel open 24/7.
3. **Commit or back up important work** before letting the agent run bulk edits or cleanup commands.
4. **Skip `termux-setup-storage`** if you don't need Termux (or shell commands) to access `/sdcard`.

---

### Prevent Mid-Session Drops (Recommended for Long Chats)

1. **Disable Android battery throttling on Termux:** Open **Android Settings → Apps → Termux → Battery** and set it to **Unrestricted** (and enable **Allow background activity** / **Allow auto-launch** on OnePlus/Xiaomi/Samsung devices). On Android, most mid-session `heartbeat timeout` or DNS `i/o timeout` errors in `~/ngrok.log` happen because Android Doze suspends Termux's network socket while the screen is off or you switch apps.
2. **Heal with `agy-start` instead of `agy-start --restart`:** If your tunnel drops after switching Wi-Fi/mobile networks, running plain `agy-start` restarts only `ngrok` while keeping `server.py` (and Gemini's active session) alive.
3. **Keep `ngrok` inside Ubuntu `proot` on unrooted Android:** Do not replace `proot` `ngrok` with the standard Linux `arm64` binary in Termux—Android's seccomp filter kills it with `SIGSYS` (`faccessat2`) and it lacks `/etc/resolv.conf` and `/etc/ssl/certs/`. `agy-start` automatically seeds Ubuntu `proot`'s `/etc/resolv.conf` with IPv6 + IPv4 resolvers so `proot` `ngrok` works reliably across Wi-Fi and mobile data.

---

## Optional Add-on: Multi-Account Shared Memory (`addons/agy-mesh`)

Want to use **multiple Gemini accounts** on the same project with shared context memory (`MEMORY.md`, `BOARD.md`, `HANDOFF.md`, `DECISIONS.md`), isolated `git worktree` folders, RAM-safe build locking, and secret checks—with **0 MB background RAM**?

* **100% opt-in:** Not installed or enabled by `./install.sh` or `./update.sh`.
* **How it works:** All connected Gemini accounts share your single `agy-start` MCP server and sync context in 1 tool call (`agy-ctl brief <repo>`) without overwriting each other's files or running two heavy builds at once.
* **Install anytime (1 command):**
  ```bash
  cd ~/gemini-neon-termux/addons/agy-mesh && chmod +x install.sh && ./install.sh
  ```
* **Uninstall anytime:**
  ```bash
  cd ~/gemini-neon-termux/addons/agy-mesh && chmod +x uninstall.sh && ./uninstall.sh
  ```
* **Full step-by-step guide, prompts, & command reference:** See [`addons/agy-mesh/README.md`](addons/agy-mesh/README.md).

## Optional Add-on: `AGY Control` Android App (`addons/agy-app`)

Want a tiny (~41 KB) native Android companion app with a **persistent notification panel** (task/build progress bar + 1-tap **Pause/Resume**, **Refresh**, **Stop**), an Android **Quick Settings tile**, and a 4-tab touch UI for every `agy-start`/`agy-stop` and `agy-ctl` command?

* **Works for any Termux + `gemini-neon-termux` setup:** Zero hardcoded paths or domains, talks directly to Termux via `com.termux.permission.RUN_COMMAND`, and adds **0 MB** of extra Termux background RAM.
* **Download prebuilt APK:** Grab `AGY-Control.apk` from [GitHub Releases](https://github.com/delusional-png/gemini-neon-termux/releases), or build it locally in Termux in ~3 seconds (`addons/agy-app/build-local.sh`).
* **Full setup & build guide:** See [`addons/agy-app/README.md`](addons/agy-app/README.md).

---

## Updates

### v1.3.4 (2026-12-31)
* **Race-free `flock` startup lock (`agy-start`):** Serializes overlapping `agy-start` calls (such as double-taps or watchdog collisions) with `flock -w 12` and closes the lock FD (`9>&-`) on background daemons so restarts can never race or spawn duplicate watchdogs.
* **Stamp-cached native bootstrap (`agy-start`):** Caches a lightweight `apply_patches.py` + `server.py` size/mtime stamp so unchanged `--native` starts skip cold Python import/patch forks (~1–1.5s faster restarts) while still auto-healing whenever either file changes.
* **Faster DNS failover in `proot` (`agy-start`):** Seeds `options timeout:2 attempts:2` in Ubuntu `proot`'s `/etc/resolv.conf` alongside IPv6 + IPv4 resolvers, cutting dead-nameserver stalls from 5s to 2s per attempt across Wi-Fi/mobile switches.
* **Fail-fast startup diagnostics (`agy-start`):** Exits early instead of waiting 15s if a freshly launched `server.py` or `ngrok` process dies immediately, printing the last 5 lines of the relevant log.
* **Verified watchdog PID stop & instant `--revoke` (`agy-start` / `agy-stop`):** Verifies `/proc/<pid>/cmdline` before killing `watchdog.pid`, and removes `proot` auth files directly from the rootfs during `--revoke` without booting Ubuntu.
* **Live PID & RAM readout (`agy-status`):** Shows live PID and RSS memory usage (MB) from `/proc/<pid>/status` for MCP and `ngrok` at 0ms overhead.
* **Instant Pause mode (`agy-stop --tunnel-only`) & JSON status (`agy-ctl status --json`):** Stops only `ngrok` + watchdog while keeping local `server.py` warm for session-preserving resumes, and adds machine-readable JSON output to `addons/agy-mesh/agy-ctl` for companion UIs.
* **Commit-aware `uv sync` skip (`update.sh`):** Skips slow `proot` `uv sync` runs when upstream `agy-at-home` has no new commits and `.venv/bin/python` already exists (pass `--upgrade-deps` to force).
* **Optional `AGY Control` Android companion app (`addons/agy-app/`):** Added a ~41 KB pure-Java Android APK (with automated GitHub Actions build workflow) providing a persistent notification panel (progress bar + Pause/Resume, Refresh, Stop), Quick Settings tile, and 4-tab touch UI for MCP + `agy-mesh` controls.

### v1.3.3 (2026-12-31)
* **Smart adaptive watchdog (`agy-start`):** Requires 2 consecutive `tunnel_live` failures (`6s` apart) before restarting `ngrok`, and backs off polling (`20s -> 40s -> 60s -> 120s`) while offline before resetting to `20s` once online.
* **Single-boot `proot` `ngrok` launch (`agy-start`):** Collapses 3 separate `proot-distro login ubuntu` calls into a 0ms rootfs check + 1 combined DNS-seed & `exec su - agy` boot (~2–3s faster tunnel recovery).
* **Zero-duplicate native bootstrap & instant status (`agy-start` / `agy-status`):** Memoizes `ensure_native_runtime`, verifies watchdog PIDs via `/proc/<pid>/cmdline`, and reads `proot` auth state directly from the rootfs without spawning Ubuntu.
* **Clean port-release wait & exact PID-file shutdown (`agy-start` / `agy-stop`):** Waits for `:8791` and `:4040` to close before relaunching on restart and tracks verified `mcp.pid`/`ngrok.pid` instead of broad `.venv/bin/python.*server\.py` `pkill` scans.
* **Faster updates (`update.sh`):** Skips redundant native `pip install` network round-trips when `mcp` and `uvicorn` are already installed (pass `--upgrade-deps` to force upgrades).
* **Safe `ngrok` config check (`agy-start`):** Keeps `ngrok` in Ubuntu `proot` on unrooted Android (where standard Linux Go binaries hit `SIGSYS` on `faccessat2`), and only uses an external native `ngrok` binary if it is explicitly configured with a valid `authtoken:`.
* **Termux Safety Guard v4 (`apply_patches.py`):** Scopes the auth-file regex to `agy-at-home/passphrase` so normal `grep`/git commands aren't falsely blocked, and adds an opt-in `MESH_MODE=1` prompt hook (default `0`).
* **Optional multi-account add-on (`addons/agy-mesh/`):** Added `agy-ctl`, copy-paste prompts, audit tests, and standalone `install.sh` / `uninstall.sh` as an opt-in add-on (not auto-installed into Termux).

### v1.3.2 (2026-12-26)
* **Automatic IPv6 + IPv4 DNS fallback (`agy-start`):** Ensures Ubuntu `proot`'s `/etc/resolv.conf` includes IPv6 DNS (`2606:4700:4700::1111`, `2001:4860:4860::8888`) alongside IPv4 DNS (`1.1.1.1`, `8.8.8.8`) before launching `ngrok`, preventing `lookup connect.ngrok-agent.com: i/o timeout` and `network is unreachable` errors on IPv6-only Wi-Fi or mobile hotspots.

### v1.3.1 (2026-12-26)
* **Automatic Python 3.14 native build + cleanup (`agy-start`):** When prebuilt Android wheels for `pydantic-core`/`rpds-py` aren't available on newer Termux Python versions (such as Python 3.14), `agy-start --native` now automatically installs Termux's `rust` + `binutils` temporarily to compile them, then uninstalls those temporary build tools and clears `~/.cargo` afterward to reclaim ~650 MB (leaving existing user-installed `rust`/`binutils` untouched).
* **Self-healing native venv check (`agy-start`):** Verifies `import mcp, uvicorn` instead of only checking whether `.venv/bin/python` exists, so interrupted or partial first-time setups recover automatically on retry.

### v1.3.0 (2026-12-26)
* **Optional native Termux mode (`agy-start --native` / `--proot`):** Added an opt-in `RUNTIME_MODE` switch (default remains `proot` so existing workflows are untouched). Switching to `--native` runs `agy-at-home` directly in native Termux for faster file/Git/Python performance and direct Termux/`adb` access while keeping Ubuntu `proot` intact on standby.
* **Seamless OAuth session migration:** First-time switch to `--native` automatically copies `passphrase` and `oauth.json` from Ubuntu `proot` into `~/.local/state/agy-at-home/` so connected MCP clients stay paired without re-linking.
* **Native `$PREFIX/bin/bash` compatibility (`apply_patches.py`):** Replaced hardcoded `/bin/bash` fallback with dynamic `$PREFIX/bin/bash` detection so `run_command` works cleanly in both native Termux and Ubuntu `proot`.
* **Termux safety guard v3 (`apply_patches.py`):** Upgrades v1/v2 guards in place to block `pkg`/`apt`/`dpkg` removals (`uninstall`/`remove`/`purge`/`-r`/`-P`), `termux-reset`, `rm`/redirections targeting `$PREFIX` (`/data/data/com.termux/files/usr`), and direct access to `~/.local/share/gemini-neon-termux` and `~/.local/state/agy-at-home`. Added opt-in `NATIVE_ALLOW_PKG_INSTALL=0` toggle in `config.env` to also block package installs/upgrades.
* **Full multi-mode support in `agy-status`, `agy-stop`, `install.sh`, and `update.sh`:** Displays active runtime mode, revokes tokens across both modes on `--revoke`, and updates/re-patches both `proot` and native runtimes automatically.

### v1.2.4 (2026-12-23)
* **Stale-session resurrection (`apply_patches.py`):** Patches `StreamableHTTPSessionManager._handle_stateful_request` so valid OAuth-authenticated `POST /mcp` requests with a missing `mcp-session-id` (e.g. after `server.py` restarts or Android kills it) are transparently served via `_handle_stateless_request` with `200 OK` and the same session ID header instead of returning `404` and triggering Gemini's `404 -> 401` disconnect loop.
* **Watchdog debounce (`agy-start`):** Requires 2 consecutive `port_open` failures (3s apart) before restarting `server.py` so brief busy blips never kill a healthy MCP server.

### v1.2.3 (2026-12-23)
* **Disable idle session expiry (`apply_patches.py`):** Patches `server.py` from `session_idle_timeout=3 * 24 * 3600` to `session_idle_timeout=None` (officially supported by the MCP SDK) so stateful sessions are never reaped on idle gaps and cannot trigger the Gemini `404 -> 401` reconnect spiral.
* **Resilient watchdog (`agy-start`):** Updated `start_watchdog` to run in a shell subshell with `set +e`, `trap '' HUP`, and `|| true` guards around `start_ngrok`/`start_mcp` so the watchdog inherits all helper functions, ignores terminal close (`SIGHUP`), and never exits silently on transient probe/restart errors.

### v1.2.2 (2026-12-22)
* **Session-preserving restarts (`agy-start`):** Running `agy-start` when only `ngrok` dropped no longer kills a healthy `server.py` (preserving Gemini's 3-day cached MCP session ID so active chats stay connected). Added `agy-start --restart` for explicit full restarts.
* **Auto-reconnect watchdog & live tunnel check:** `agy-start` now checks ngrok's local API (`127.0.0.1:4040/api/tunnels`) instead of port 4040 alone and runs a lightweight background watchdog that automatically restarts dropped/stale tunnels (and is stopped cleanly by `agy-stop`). `agy-status` now reports live tunnel health and watchdog state.
* **Keep-alive stability (`apply_patches.py`):** Patched `uvicorn.run` with `timeout_keep_alive=75` (up from uvicorn's 5s default) to reduce idle TCP resets behind `ngrok` during long chats.

### v1.2.1 (2026-12-21)
* **Instant cache cleanup:** Replaced `uv cache clean` with `rm -rf "$HOME/.cache/uv"` in `update.sh` and `install.sh` so updating while an older `uv run server.py` instance is running never stalls on `uv`'s cache lock.
* **Multi-client MCP docs:** Updated README and repository metadata to highlight support for any remote MCP + OAuth 2.1 client (Gemini / Neon, Claude, ChatGPT, Cursor, VS Code), and noted that Gemini custom MCP apps are added on the web once and then work in the Gemini Android app too.

### v1.2.0 (2026-12-21)
* **Faster startup & status:** `agy-start` now launches `.venv/bin/python server.py` directly (skipping `uv run` overhead), replaces per-poll Python forks with bash `/dev/tcp` checks, reads the passphrase directly instead of scanning `/home/agy`, and sets ngrok `--log-level=warn`.
* **Auto wake-lock:** `agy-start` acquires `termux-wake-lock` and `agy-stop` releases it with `termux-wake-unlock` so Android Doze doesn't drop active sessions.
* **Security upgrades:** Added `agy-stop --revoke` to wipe OAuth tokens and rotate the passphrase in one command, and synced the `proot` shell guard dynamically with `HIDDEN_FOLDERS` (`AGY_AT_HOME_HIDDEN`).
* **Opt-in multi-account handoff (`HANDOFF_MODE=1`):** Documented multi-account support and added an opt-in `HANDOFF.md` checkpoint toggle in `config.env`.
* **Safe updater & cache cleanup:** Added `update.sh` (preserves `config.env`, ngrok token, and Gemini OAuth session) and automatic `uv`/`apt` cache cleanup to save ~50–150 MB of storage.

### v1.1.0 (2026-12-21)
* **Upstream `agy-at-home` `bwrap` compatibility:** `apply_patches.py` now automatically patches out the mandatory `bwrap` check on Android `proot` and falls back to `/bin/bash -lc` in `run_command`.
* **`proot-distro 5.11.0+` support:** Fixed Ubuntu detection and `apply_patches.py` execution to work with both `containers/` and legacy `installed-rootfs/` layouts.
* **Best-effort `proot` shell guard:** Added a lightweight regex blocklist in `run_command` to catch destructive `rm -rf` targets, `mkfs`/`dd if=`, and direct references to sensitive credential paths.
* **Smoother first-time installs:** `install.sh` now runs `pkg upgrade -y` (preventing `libcrypto.so.4` link errors on older Termux installs) and auto-strips pasted `ngrok config add-authtoken ` prefixes.

---

## Troubleshooting

* **`ERR_NGROK_6024` during OAuth:** Normal on ngrok's free tier. Tap **Visit Site** to proceed to the passphrase screen.
* **"An app with this name is already connected":** Delete/disconnect the old connector card in `gemini.google.com/customize/connectors` first, then add the new one.
* **Tools disconnect mid-chat or return `not-found` after restarting:** Gemini caches MCP session IDs in-chat, so if Android kills `server.py` under heavy background load, starting a fresh chat (or refreshing the connector) re-establishes a new session. To prevent Android from killing Termux in the background, set **Termux → App info → Battery → Unrestricted**.
* **Server won't come online:** Run `agy-status` or inspect `~/ngrok.log` and `~/agy_mcp.log`. Double-check that you pasted your real ngrok authtoken (not a placeholder) and exact static domain.
* **Re-applying patches after updating `agy-at-home`:**
  ```bash
  proot-distro login ubuntu -- su - agy -c "cd ~/agy-at-home && git pull"
  proot-distro login ubuntu -- python3 - < ~/gemini-neon-termux/apply_patches.py
  agy-stop && agy-start
  ```

---

## Credits

* Core MCP server & OAuth 2.1 implementation: [Wizhill05/agy-at-home](https://github.com/Wizhill05/agy-at-home)
* Static HTTPS tunneling: ngrok

## License

MIT — see [LICENSE](LICENSE).
