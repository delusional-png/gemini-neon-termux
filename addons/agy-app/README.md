# Optional Add-on: `AGY Control` Android App (`addons/agy-app`)

**Ultra-lightweight (~200 KB) native Android companion app for any `gemini-neon-termux` + `agy-mesh` user.**

Talks directly to Termux via `com.termux.permission.RUN_COMMAND`—no extra background server, no WebView bloat, **0 MB** extra Termux RAM, and zero hardcoded paths or domains.

---

## Features

* **Persistent Notification Control Panel:**
  * Live status header (`ONLINE` / `PAUSED` / `OFFLINE`, runtime mode, active repos/workers).
  * Progress bar showing shared `BOARD.md` task completion (`done / total`)—automatically switches to an active build bar while `build.lock` is held.
  * 3 one-tap shade buttons: **`Pause`/`Resume`** (`agy-stop --tunnel-only` / `agy-start`), **`Refresh`**, and **`Stop`**.
* **Android Quick Settings Tile (`AGY MCP`):** Toggle Pause / Resume directly from your Quick Settings pull-down.
* **4-Tab Touch UI:**
  1. **Control:** Live MCP & `ngrok` PID/RAM readout, Pause/Refresh/Restart/Stop, `proot` ↔ `native` mode toggle, 1-tap Copy MCP URL / Passphrase, quick log tail (`agy_mcp.log`, `ngrok.log`), Revoke & Rotate, 1-tap `Install agy-mesh`, and Termux Battery Settings shortcut.
  2. **Workers:** `+ Init Repo`, `+ Spawn Worker` (auto-copies the printed Worker prompt to clipboard), and per-worker `Copy Prompt`, `Guard`, `Merge (--no-ff)`, and `Clean` actions.
  3. **Brain:** `View Brief`, `Copy Relay Prompt`, interactive `BOARD.md` task list (tap to cycle `todo → doing → review → done`), `+ Task`, `+ Handoff` (`--sync-home`), `+ Note` (`remember`), and `+ Decide`.
  4. **Tools:** Live RAM Build Lock status, `Run Queued Build` (`--worker`, `--nowait`), optional `Dispatch CLI Worker` (`opencode`), and `Doctor`.

---

## Prerequisite (One-Time in Termux)

Enable external app commands in Termux so `AGY Control` can invoke `agy-start`, `agy-stop`, `agy-status`, and `agy-ctl`:

```bash
mkdir -p ~/.termux
grep -q '^allow-external-apps=true' ~/.termux/termux.properties 2>/dev/null || echo 'allow-external-apps=true' >> ~/.termux/termux.properties
termux-reload-settings
```

---

## Build Locally on Android in Termux (~3 Seconds, No Gradle)

```bash
pkg install -y aapt2 openjdk-17 d8 apksigner zip
cd ~/gemini-neon-termux/addons/agy-app
chmod +x build-local.sh
./build-local.sh
```

The signed APK is written to `/sdcard/Download/AGY-Control.apk`.
