# Release Notes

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
